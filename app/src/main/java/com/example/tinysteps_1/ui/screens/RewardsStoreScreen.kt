package com.example.tinysteps_1.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import com.example.tinysteps_1.data.model.Reward
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import com.example.tinysteps_1.data.repository.RewardRepository
import com.example.tinysteps_1.data.repository.RewardRequestRepository
import com.example.tinysteps_1.data.repository.StarBalanceRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.tinysteps_1.R
import com.example.tinysteps_1.ui.theme.TinyStepsTheme

enum class ChildRewardStatus {
    CAN_ASK,
    WAITING,
    NEED_MORE_STARS
}

data class ChildRewardUi(
    val rewardId: String,
    val name: String,
    val image: String,
    val starsRequired: Int,
    val requestStatus: ChildRewardStatus = ChildRewardStatus.CAN_ASK
)

data class RewardsStoreUiState(
    val childId: String = "",
    val availableStars: Int = 0,
    val rewards: List<ChildRewardUi> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val selectedTab: ChildTab = ChildTab.REWARDS,
    val submitting: Boolean = false,
    val loadFailed: Boolean = false,
    val balanceKnown: Boolean = true,
    val requestsKnown: Boolean = true,
    val balanceError: Boolean = false,
    val requestsError: Boolean = false
)

class RewardsStoreViewModel : ViewModel() {
    private val rewardRepository = RewardRepository()
    private val requestRepository = RewardRequestRepository()
    private val balanceRepository = StarBalanceRepository()
    private var observationJob: Job? = null
    private var submissionJob: Job? = null

    var uiState by mutableStateOf(RewardsStoreUiState(isLoading = true, balanceKnown = false, requestsKnown = false))
        private set

    private var rawRewards = emptyList<Reward>()
    private var pendingIds = emptySet<String>()

    fun initialize(childId: String) {
        if (uiState.childId == childId && observationJob?.isActive == true) return
        startObserving(childId)
    }

    fun retry() {
        if (!uiState.submitting) startObserving(uiState.childId)
    }

    private fun refreshCards() {
        uiState = uiState.copy(rewards = rawRewards.map { reward ->
            ChildRewardUi(reward.rewardId, reward.name, reward.image, reward.starsRequired,
                when {
                    uiState.requestsKnown && reward.rewardId in pendingIds -> ChildRewardStatus.WAITING
                    uiState.balanceKnown && uiState.availableStars >= reward.starsRequired -> ChildRewardStatus.CAN_ASK
                    else -> ChildRewardStatus.NEED_MORE_STARS
                })
        })
    }

    private fun startObserving(childId: String) {
        observationJob?.cancel()
        submissionJob?.cancel()
        rawRewards = emptyList()
        pendingIds = emptySet()
        uiState = RewardsStoreUiState(childId = childId, isLoading = true,
            balanceKnown = false, requestsKnown = false)
        if (childId.isBlank()) {
            uiState = uiState.copy(isLoading = false, loadFailed = true,
                errorMessage = "Please connect your child account first")
            return
        }
        observationJob = viewModelScope.launch {
            launch {
                observe({ rewardRepository.observeChildRewards(childId) }, {
                    uiState = uiState.copy(isLoading = false, loadFailed = true)
                }) { rewards ->
                    rawRewards = rewards
                    uiState = uiState.copy(isLoading = false, loadFailed = false)
                    refreshCards()
                }
            }
            launch {
                observe({ requestRepository.observeChildRequests(childId) }, {
                    uiState = uiState.copy(requestsKnown = false, requestsError = true)
                    refreshCards()
                }) { requests ->
                    pendingIds = requests.filter { it.status == "PENDING" }.map { it.rewardId }.toSet()
                    uiState = uiState.copy(requestsKnown = true, requestsError = false)
                    refreshCards()
                }
            }
            launch {
                observe({ balanceRepository.observeBalance(childId) }, {
                    uiState = uiState.copy(balanceKnown = false, balanceError = true)
                    refreshCards()
                }) { balance ->
                    val valid = balance.childId == childId && balance.parentId.isNotBlank()
                    uiState = uiState.copy(availableStars = balance.availableStars,
                        balanceKnown = valid, balanceError = !valid)
                    refreshCards()
                }
            }
        }
    }

    private suspend fun <T> observe(source: () -> Flow<T>, onError: () -> Unit,
                                    onData: (T) -> Unit) = coroutineScope {
        val watchdog = launch { delay(15000L); onError() }
        try {
            source().collect { value -> watchdog.cancel(); onData(value) }
            onError()
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { onError() }
        finally { watchdog.cancel() }
    }

    fun requestReward(rewardId: String) {
        if (uiState.submitting || uiState.isLoading || uiState.loadFailed || !uiState.balanceKnown || !uiState.requestsKnown) return
        val reward = uiState.rewards.find { it.rewardId == rewardId } ?: return
        if (reward.requestStatus != ChildRewardStatus.CAN_ASK ||
            uiState.availableStars < reward.starsRequired) return
        val childId = uiState.childId
        uiState = uiState.copy(submitting = true, errorMessage = null)
        submissionJob = viewModelScope.launch {
            try {
                requestRepository.requestReward(childId, rewardId)
                // Successful repository write: prevent another tap before the listener updates.
                pendingIds = pendingIds + rewardId
                refreshCards()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                uiState = uiState.copy(errorMessage = e.message ?: "Unable to request reward")
            } finally {
                if (uiState.childId == childId) uiState = uiState.copy(submitting = false)
            }
        }
    }

    fun onTabSelected(tab: ChildTab) {
        uiState = uiState.copy(selectedTab = tab)
    }
}

@Composable
fun RewardsStoreRoute(
    childId: String,
    onMyRewardsClick: () -> Unit,
    onTabSelected: (ChildTab) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RewardsStoreViewModel = viewModel()
) {
    LaunchedEffect(childId) {
        viewModel.initialize(childId)
    }

    RewardsStoreScreen(
        uiState = viewModel.uiState,
        onRequestReward = viewModel::requestReward,
        onMyRewardsClick = onMyRewardsClick,
        onTabSelected = { tab ->
            viewModel.onTabSelected(tab)
            onTabSelected(tab)
        },
        modifier = modifier,
        onRetry = viewModel::retry
    )
}

@Composable
fun RewardsStoreScreen(
    uiState: RewardsStoreUiState,
    onRequestReward: (String) -> Unit,
    onMyRewardsClick: (() -> Unit)? = null,
    onTabSelected: (ChildTab) -> Unit,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = {}
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color(0xFFF1FAF4), // Soft mint background
        bottomBar = {
            ChildBottomBar(
                selectedTab = uiState.selectedTab,
                onTabSelected = onTabSelected
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(span = { GridItemSpan(2) }) {
                    Column {
                        // Heading: Rewards
                        Text(
                            text = stringResource(id = R.string.rewards_title),
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontSize = 32.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        // Large Yellow Stars Balance Banner
                        StarsBalanceBanner(
                            availableStars = uiState.availableStars,
                            balanceKnown = uiState.balanceKnown,
                            onClick = onMyRewardsClick
                        )

                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }

                uiState.errorMessage?.let { message ->
                    item(span = { GridItemSpan(2) }) {
                        Text(message, color = MaterialTheme.colorScheme.error)
                    }
                }
                if (!uiState.balanceKnown || !uiState.requestsKnown || uiState.loadFailed) {
                    item(span = { GridItemSpan(2) }) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxWidth()) {
                            Text(when {
                                uiState.loadFailed -> "Unable to load rewards."
                                uiState.balanceError || uiState.requestsError -> "Unable to check stars or requests."
                                else -> "Checking stars and requests…"
                            }, textAlign = TextAlign.Center)
                            if (uiState.loadFailed || uiState.balanceError || uiState.requestsError) {
                                Button(onClick = onRetry, enabled = !uiState.submitting) { Text("Retry") }
                            }
                        }
                    }
                }
                if (uiState.isLoading) {
                    item(span = { GridItemSpan(2) }) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                } else if (!uiState.loadFailed && uiState.rewards.isEmpty()) {
                    item(span = { GridItemSpan(2) }) {
                        Text("No rewards available yet", modifier = Modifier.fillMaxWidth().padding(24.dp),
                            textAlign = TextAlign.Center)
                    }
                }
                // 2-Column Reward Cards List
                items(if (uiState.loadFailed) emptyList() else uiState.rewards, key = { it.rewardId }) { reward ->
                    ChildRewardCard(
                        reward = reward,
                        availableStars = uiState.availableStars,
                        onRequest = { onRequestReward(reward.rewardId) },
                        requestEnabled = !uiState.submitting && uiState.balanceKnown && uiState.requestsKnown,
                        balanceKnown = uiState.balanceKnown,
                        requestsKnown = uiState.requestsKnown
                    )
                }

                item(span = { GridItemSpan(2) }) {
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
fun StarsBalanceBanner(
    availableStars: Int,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    balanceKnown: Boolean = true
) {
    val bannerModifier = if (onClick != null) {
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    } else {
        modifier.fillMaxWidth()
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF3C7)), // Light yellow
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = bannerModifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Star,
                contentDescription = null,
                tint = Color(0xFFEAB308),
                modifier = Modifier.size(44.dp)
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column {
                Text(
                    text = stringResource(id = R.string.my_stars_label),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    color = Color(0xFF5B6474)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (balanceKnown) availableStars.toString() else "—",
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color(0xFFD97706)
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            Text(
                text = stringResource(id = R.string.finish_tasks_get_more),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 18.sp
                ),
                color = Color(0xFFB45309),
                textAlign = TextAlign.End,
                modifier = Modifier.width(120.dp)
            )
        }
    }
}

@Composable
fun ChildRewardCard(
    reward: ChildRewardUi,
    availableStars: Int,
    onRequest: () -> Unit,
    modifier: Modifier = Modifier,
    requestEnabled: Boolean = true,
    balanceKnown: Boolean = true,
    requestsKnown: Boolean = true
) {
    val neededMore = (reward.starsRequired - availableStars).coerceAtLeast(0)

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(264.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Reward Emoji Image Container
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFFF8FAFC)),
                contentAlignment = Alignment.Center
            ) {
                Text(text = reward.image, fontSize = 30.sp)
            }

            // Reward Name
            Text(
                text = reward.name,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 20.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                modifier = Modifier.height(40.dp)
            )

            // Star Price Row
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = Color(0xFFEAB308),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = reward.starsRequired.toString(),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color(0xFFD97706)
                )
            }

            // Progress Bar
            if (balanceKnown) RewardProgressBar(
                availableStars = availableStars,
                starsRequired = reward.starsRequired
            )

            // Action Button
            when {
                reward.requestStatus == ChildRewardStatus.WAITING -> {
                    // Yellow Waiting Button
                    Button(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                        shape = RoundedCornerShape(22.dp),
                        colors = ButtonDefaults.buttonColors(
                            disabledContainerColor = Color(0xFFFEF3C7),
                            disabledContentColor = Color(0xFFD97706)
                        )
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Schedule,
                                contentDescription = null,
                                tint = Color(0xFFD97706),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(id = R.string.btn_waiting),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = Color(0xFFD97706)
                            )
                        }
                    }
                }
                !balanceKnown || !requestsKnown -> {
                    Button(onClick = {}, enabled = false,
                        modifier = Modifier.fillMaxWidth().height(44.dp)) {
                        Text("Unavailable", fontSize = 12.sp)
                    }
                }
                availableStars >= reward.starsRequired -> {
                    // Green Ask For It Button
                    Button(
                        onClick = onRequest,
                        enabled = requestEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                        shape = RoundedCornerShape(22.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = Color.White
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 1.dp)
                    ) {
                        Text(
                            text = stringResource(id = R.string.btn_ask_for_it),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
                else -> {
                    // Muted Grey Button (e.g. "5 more ★")
                    Button(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                        shape = RoundedCornerShape(22.dp),
                        colors = ButtonDefaults.buttonColors(
                            disabledContainerColor = Color(0xFFF1F5F9),
                            disabledContentColor = Color(0xFF64748B)
                        )
                    ) {
                        Text(
                            text = stringResource(id = R.string.more_stars_needed_format, neededMore),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = Color(0xFF64748B)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RewardProgressBar(
    availableStars: Int,
    starsRequired: Int,
    modifier: Modifier = Modifier
) {
    val isEnough = availableStars >= starsRequired
    val progressRatio = if (starsRequired > 0) (availableStars.toFloat() / starsRequired).coerceIn(0.0f, 1.0f) else 0f
    val barColor = if (isEnough) MaterialTheme.colorScheme.primary else Color(0xFFF59E0B)
    val trackBg = if (isEnough) Color(0xFFE8F5EE) else Color(0xFFE2E8F0)

    LinearProgressIndicator(
        progress = { progressRatio },
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(CircleShape),
        color = barColor,
        trackColor = trackBg
    )
}

@Preview(showBackground = true)
@Composable
private fun RewardsStoreAvailablePreview() {
    TinyStepsTheme {
        RewardsStoreScreen(
            uiState = RewardsStoreUiState(
                availableStars = 45,
                rewards = listOf(
                    ChildRewardUi("r1", "Ice cream trip", "🍦", 30, ChildRewardStatus.WAITING),
                    ChildRewardUi("r2", "30 min extra game time", "🎮", 20, ChildRewardStatus.CAN_ASK),
                    ChildRewardUi("r3", "Afternoon at the park", "🌳", 50, ChildRewardStatus.NEED_MORE_STARS),
                    ChildRewardUi("r4", "A new story book", "📚", 60, ChildRewardStatus.NEED_MORE_STARS)
                )
            ),
            onRequestReward = {},
            onTabSelected = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun RewardsStorePendingPreview() {
    TinyStepsTheme {
        RewardsStoreScreen(
            uiState = RewardsStoreUiState(
                availableStars = 45,
                rewards = listOf(
                    ChildRewardUi("r1", "Ice cream trip", "🍦", 30, ChildRewardStatus.WAITING),
                    ChildRewardUi("r2", "30 min extra game time", "🎮", 20, ChildRewardStatus.WAITING)
                )
            ),
            onRequestReward = {},
            onTabSelected = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun RewardsStoreInsufficientStarsPreview() {
    TinyStepsTheme {
        RewardsStoreScreen(
            uiState = RewardsStoreUiState(
                availableStars = 10,
                rewards = listOf(
                    ChildRewardUi("r1", "Ice cream trip", "🍦", 30, ChildRewardStatus.NEED_MORE_STARS),
                    ChildRewardUi("r2", "30 min extra game time", "🎮", 20, ChildRewardStatus.NEED_MORE_STARS)
                )
            ),
            onRequestReward = {},
            onTabSelected = {}
        )
    }
}
