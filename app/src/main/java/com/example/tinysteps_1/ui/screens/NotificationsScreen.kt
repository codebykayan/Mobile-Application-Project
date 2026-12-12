package com.example.tinysteps_1.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tinysteps_1.data.repository.NotificationRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Calendar
import java.util.Locale
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.tinysteps_1.R
import com.example.tinysteps_1.ui.theme.TinyStepsTheme

enum class NotificationType {
    REWARD_REQUEST,
    STEP_COMPLETED,
    TASK_STARTED,
    STARS_EARNED,
    TASK_COMPLETED,
    BADGE_EARNED
}

data class NotificationUi(
    val id: String,
    val type: NotificationType,
    val title: String,
    val description: String,
    val timestamp: String,
    val isRead: Boolean = false,
    val relatedId: String? = null,
    val section: String = "TODAY"
)

data class NotificationsUiState(
    val todayNotifications: List<NotificationUi> = emptyList(),
    val yesterdayNotifications: List<NotificationUi> = emptyList(),
    val unreadCount: Int = 0,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val earlierNotifications: List<NotificationUi> = emptyList()
)

class NotificationsViewModel : ViewModel() {
    private val repository = NotificationRepository()
    private val _uiState = MutableStateFlow(NotificationsUiState(isLoading = true))
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                repository.observeMyNotifications().collect { entries ->
                    val today = Calendar.getInstance().apply {
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    val yesterday = (today.clone() as Calendar).apply {
                        add(Calendar.DAY_OF_YEAR, -1)
                    }
                    val items = entries.mapNotNull { entry ->
                        val type = NotificationType.values().firstOrNull {
                            it.name == entry.type.trim().uppercase(Locale.ROOT)
                        }
                        if (type == null || entry.notificationId.isBlank()) {
                            android.util.Log.w("TinyStepsNotifications", "Unsupported notification type or missing ID")
                            return@mapNotNull null
                        }
                        val date = entry.createdAt?.toDate()
                        val section = when {
                            date == null -> "EARLIER"
                            date.time >= today.timeInMillis -> "TODAY"
                            date.time >= yesterday.timeInMillis -> "YESTERDAY"
                            else -> "EARLIER"
                        }
                        val time = date?.let {
                            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(it)
                        }.orEmpty()
                        NotificationUi(
                            id = entry.notificationId,
                            type = type,
                            title = entry.title,
                            description = listOf(entry.description, time)
                                .filter { it.isNotBlank() }.joinToString(" · "),
                            timestamp = time,
                            isRead = entry.read,
                            relatedId = entry.relatedId.takeIf { it.isNotBlank() },
                            section = section
                        )
                    }
                    _uiState.update { it.copy(
                        todayNotifications = items.filter { n -> n.section == "TODAY" },
                        yesterdayNotifications = items.filter { n -> n.section == "YESTERDAY" },
                        earlierNotifications = items.filter { n -> n.section == "EARLIER" },
                        unreadCount = items.count { n -> !n.isRead },
                        isLoading = false,
                        errorMessage = if (items.size != entries.size)
                            "Some notifications have an unsupported type or missing ID." else null
                    ) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    private fun showError(e: Exception) {
        _uiState.update { it.copy(isLoading = false,
            errorMessage = e.localizedMessage ?: "Unable to load or update notifications.") }
    }

    fun markAllRead() {
        viewModelScope.launch {
            try {
                repository.markAllRead()

                _uiState.update { state ->
                    state.copy(
                        todayNotifications = state.todayNotifications.map {
                            it.copy(isRead = true)
                        },
                        yesterdayNotifications = state.yesterdayNotifications.map {
                            it.copy(isRead = true)
                        },
                        earlierNotifications = state.earlierNotifications.map {
                            it.copy(isRead = true)
                        },
                        unreadCount = 0,
                        errorMessage = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    fun markRead(id: String, onSuccess: (NotificationUi) -> Unit) {
        val state = _uiState.value
        val notification = (state.todayNotifications + state.yesterdayNotifications +
                state.earlierNotifications).firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            try {
                if (!notification.isRead) repository.markRead(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showError(e)
                return@launch
            }
            onSuccess(notification)
        }
    }
}

@Composable
fun NotificationsRoute(
    onNotificationClick: (String, NotificationType, String?) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NotificationsViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    NotificationsScreen(
        uiState = uiState,
        onNotificationClick = { id ->
            viewModel.markRead(id) { notification ->
                if (notification.type == NotificationType.REWARD_REQUEST ||
                    !notification.relatedId.isNullOrBlank()) {
                    onNotificationClick(notification.id, notification.type, notification.relatedId)
                }
            }
        },
        onMarkAllRead = viewModel::markAllRead,
        onBack = onBack,
        modifier = modifier
    )
}

@Composable
fun NotificationsScreen(
    uiState: NotificationsUiState,
    onNotificationClick: (String) -> Unit,
    onMarkAllRead: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.White)
    ) {
        if (uiState.isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize()
            ) {
                item {
                    Spacer(modifier = Modifier.height(16.dp))

                    // Header Bar: Back Arrow, Title, Mark All Read
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onBack) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(id = R.string.back_content_description),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(id = R.string.notifications_title),
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Text(
                            text = stringResource(id = R.string.btn_mark_all_read),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onMarkAllRead)
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                }

                uiState.errorMessage?.let { message ->
                    item {
                        Text(text = message, color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                    }
                }

                // Empty State
                if (uiState.todayNotifications.isEmpty() && uiState.yesterdayNotifications.isEmpty() &&
                    uiState.earlierNotifications.isEmpty() && uiState.errorMessage == null) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 32.dp, vertical = 64.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = stringResource(id = R.string.empty_notifications_title),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(id = R.string.empty_notifications_subtitle),
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    // TODAY Section
                    if (uiState.todayNotifications.isNotEmpty()) {
                        item {
                            NotificationSectionHeader(title = stringResource(id = R.string.section_today))
                        }

                        itemsIndexed(uiState.todayNotifications) { index, notification ->
                            NotificationRow(
                                notification = notification,
                                onClick = { onNotificationClick(notification.id) }
                            )
                            if (index < uiState.todayNotifications.size - 1) {
                                HorizontalDivider(
                                    color = Color(0xFFF1F5F9),
                                    thickness = 1.dp
                                )
                            }
                        }
                    }

                    // YESTERDAY Section
                    if (uiState.yesterdayNotifications.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(12.dp))
                            NotificationSectionHeader(title = stringResource(id = R.string.section_yesterday))
                        }

                        itemsIndexed(uiState.yesterdayNotifications) { index, notification ->
                            NotificationRow(
                                notification = notification,
                                onClick = { onNotificationClick(notification.id) }
                            )
                            if (index < uiState.yesterdayNotifications.size - 1) {
                                HorizontalDivider(
                                    color = Color(0xFFF1F5F9),
                                    thickness = 1.dp
                                )
                            }
                        }
                    }
                    if (uiState.earlierNotifications.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(12.dp))
                            NotificationSectionHeader(title = if (Locale.getDefault().language == "ar") "سابقًا" else "EARLIER")
                        }
                        itemsIndexed(uiState.earlierNotifications) { index, notification ->
                            NotificationRow(notification = notification,
                                onClick = { onNotificationClick(notification.id) })
                            if (index < uiState.earlierNotifications.lastIndex) {
                                HorizontalDivider(color = Color(0xFFF1F5F9), thickness = 1.dp)
                            }
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(32.dp))
                }
            }
        }
    }
}

@Composable
fun NotificationSectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFFF8FAFC))
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            ),
            color = Color(0xFF64748B)
        )
    }
}

@Composable
fun NotificationRow(
    notification: NotificationUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left Colored Icon Box
        val (icon, iconTint, bgTint) = when (notification.type) {
            NotificationType.REWARD_REQUEST -> Triple(
                Icons.Outlined.CardGiftcard,
                Color(0xFFD97706), // Gold/Amber
                Color(0xFFFEF3C7)  // Light yellow
            )
            NotificationType.STEP_COMPLETED, NotificationType.TASK_COMPLETED -> Triple(
                Icons.Outlined.Check,
                MaterialTheme.colorScheme.primary, // Green
                Color(0xFFE8F5EE)                  // Light mint
            )
            NotificationType.TASK_STARTED -> Triple(
                Icons.Outlined.Schedule,
                MaterialTheme.colorScheme.tertiary, // Purple
                Color(0xFFEDE9FE)                   // Light purple
            )
            NotificationType.BADGE_EARNED,
            NotificationType.STARS_EARNED -> Triple(
                Icons.Default.Star,
                Color(0xFFEAB308), // Gold
                Color(0xFFFEF3C7)  // Light yellow
            )
        }

        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(bgTint),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(24.dp)
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        // Title & Subtitle Column
        Column(
            modifier = Modifier.weight(1f)
        ) {
            val formattedTitle = buildAnnotatedTitle(notification.copy(title = localizedNotificationTitle(notification)))
            Text(
                text = formattedTitle,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 16.sp,
                    lineHeight = 22.sp
                ),
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(3.dp))

            Text(
                text = localizedNotificationDescription(notification),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Right Unread Green Dot
        if (!notification.isRead) {
            Spacer(modifier = Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    }
}

@Composable
private fun localizedNotificationTitle(notification: NotificationUi): String = when (notification.title) {
    "Task Completed!" -> stringResource(R.string.ts_notice_task)
    "Reward Request" -> stringResource(R.string.ts_notice_request)
    "Reward Earned!" -> stringResource(R.string.ts_notice_reward)
    "New Badge Earned!" -> stringResource(R.string.ts_notice_badge)
    else -> notification.title
}

@Composable
private fun localizedNotificationDescription(notification: NotificationUi): String {
    val time = notification.timestamp
    val raw = if (time.isNotBlank()) notification.description.removeSuffix(" · $time") else notification.description
    val body = raw.removeSuffix(".")
    val separator = when (notification.title) {
        "Task Completed!" -> " completed "
        "Reward Request" -> " requested "
        "Reward Earned!", "New Badge Earned!" -> " earned "
        else -> return notification.description
    }
    val parts = body.split(separator, limit = 2)
    if (parts.size != 2) return notification.description
    val translated = when (notification.title) {
        "Task Completed!" -> stringResource(R.string.ts_notice_task_body, parts[0], parts[1])
        "Reward Request" -> stringResource(R.string.ts_notice_request_body, parts[0], parts[1])
        "Reward Earned!" -> stringResource(R.string.ts_notice_reward_body, parts[0], parts[1])
        else -> {
            val badge = parts[1].removePrefix("the ").removeSuffix(" badge")
            val label = when (badge) {
                "First task" -> stringResource(R.string.ts_badge_first)
                "4 days" -> stringResource(R.string.ts_badge_days)
                "Early bird" -> stringResource(R.string.ts_badge_early)
                "10 tasks" -> stringResource(R.string.ts_badge_ten)
                else -> badge
            }
            stringResource(R.string.ts_notice_badge_body, parts[0], label)
        }
    }
    return listOf(translated, time).filter { it.isNotBlank() }.joinToString(" · ")
}

@Composable
private fun buildAnnotatedTitle(notification: NotificationUi) = buildAnnotatedString {
    val titleText = notification.title
    // Format bold keywords in notification titles
    when (notification.type) {
        NotificationType.REWARD_REQUEST -> {
            // e.g. "Omar asked for 30 min extra game time"
            val parts = titleText.split(" asked for ")
            if (parts.size == 2) {
                withStyle(style = SpanStyle(fontWeight = FontWeight.Bold)) { append(parts[0]) }
                append(" asked for ")
                withStyle(style = SpanStyle(fontWeight = FontWeight.Bold)) { append(parts[1]) }
            } else {
                append(titleText)
            }
        }
        NotificationType.STEP_COMPLETED -> {
            // e.g. "Sara finished step 5 of Get Ready for School"
            val parts = titleText.split(" finished step 5 of ")
            if (parts.size == 2) {
                withStyle(style = SpanStyle(fontWeight = FontWeight.Bold)) { append(parts[0]) }
                append(" finished step 5 of ")
                withStyle(style = SpanStyle(fontWeight = FontWeight.Bold)) { append(parts[1]) }
            } else {
                append(titleText)
            }
        }
        NotificationType.TASK_STARTED -> {
            // e.g. "Omar started Clean My Room"
            val parts = titleText.split(" started ")
            if (parts.size == 2) {
                withStyle(style = SpanStyle(fontWeight = FontWeight.Bold)) { append(parts[0]) }
                append(" started ")
                withStyle(style = SpanStyle(fontWeight = FontWeight.Bold)) { append(parts[1]) }
            } else {
                append(titleText)
            }
        }
        NotificationType.STARS_EARNED -> {
            // e.g. "Sara earned 10 stars for Water the Plants"
            val parts = titleText.split(" earned ")
            if (parts.size == 2) {
                withStyle(style = SpanStyle(fontWeight = FontWeight.Bold)) { append(parts[0]) }
                append(" earned ")
                val subParts = parts[1].split(" for ")
                if (subParts.size == 2) {
                    withStyle(style = SpanStyle(fontWeight = FontWeight.Bold)) { append(subParts[0]) }
                    append(" for ")
                    append(subParts[1])
                } else {
                    append(parts[1])
                }
            } else {
                append(titleText)
            }
        }
        NotificationType.BADGE_EARNED -> {
            withStyle(style = SpanStyle(fontWeight = FontWeight.Bold)) { append(titleText) }
        }
        NotificationType.TASK_COMPLETED -> {
            // e.g. "Omar completed Set the Table"
            val parts = titleText.split(" completed ")
            if (parts.size == 2) {
                withStyle(style = SpanStyle(fontWeight = FontWeight.Bold)) { append(parts[0]) }
                append(" completed ")
                withStyle(style = SpanStyle(fontWeight = FontWeight.Bold)) { append(parts[1]) }
            } else {
                append(titleText)
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun NotificationsDefaultPreview() {
    TinyStepsTheme {
        NotificationsScreen(
            uiState = NotificationsUiState(
                todayNotifications = listOf(
                    NotificationUi("n1", NotificationType.REWARD_REQUEST, "Omar asked for 30 min extra game time", "Tap to approve · 1h", "1h", false),
                    NotificationUi("n2", NotificationType.REWARD_REQUEST, "Sara asked for Ice cream trip", "Tap to approve · 5m", "5m", false),
                    NotificationUi("n3", NotificationType.STEP_COMPLETED, "Sara finished step 5 of Get Ready for School", "Progress 83% · 10m", "10m", false),
                    NotificationUi("n4", NotificationType.TASK_STARTED, "Omar started Clean My Room", "2 of 4 steps · 2h", "2h", true)
                ),
                yesterdayNotifications = listOf(
                    NotificationUi("n5", NotificationType.STARS_EARNED, "Sara earned 10 stars for Water the Plants", "Total 45 stars · 6:10 PM", "6:10 PM", true),
                    NotificationUi("n6", NotificationType.TASK_COMPLETED, "Omar completed Set the Table", "All 3 steps done · 5:30 PM", "5:30 PM", true)
                ),
                unreadCount = 3
            ),
            onNotificationClick = {},
            onMarkAllRead = {},
            onBack = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun NotificationsAllReadPreview() {
    TinyStepsTheme {
        NotificationsScreen(
            uiState = NotificationsUiState(
                todayNotifications = listOf(
                    NotificationUi("n1", NotificationType.REWARD_REQUEST, "Omar asked for 30 min extra game time", "Tap to approve · 1h", "1h", true),
                    NotificationUi("n2", NotificationType.REWARD_REQUEST, "Sara asked for Ice cream trip", "Tap to approve · 5m", "5m", true)
                ),
                yesterdayNotifications = listOf(
                    NotificationUi("n5", NotificationType.STARS_EARNED, "Sara earned 10 stars for Water the Plants", "Total 45 stars · 6:10 PM", "6:10 PM", true)
                ),
                unreadCount = 0
            ),
            onNotificationClick = {},
            onMarkAllRead = {},
            onBack = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun NotificationsEmptyPreview() {
    TinyStepsTheme {
        NotificationsScreen(
            uiState = NotificationsUiState(
                todayNotifications = emptyList(),
                yesterdayNotifications = emptyList(),
                unreadCount = 0
            ),
            onNotificationClick = {},
            onMarkAllRead = {},
            onBack = {}
        )
    }
}
