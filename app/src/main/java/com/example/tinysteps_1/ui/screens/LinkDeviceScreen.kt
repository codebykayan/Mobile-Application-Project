package com.example.tinysteps_1.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.tinysteps_1.R
import com.example.tinysteps_1.data.model.PairingRequest
import com.example.tinysteps_1.data.repository.ChildRepository
import com.example.tinysteps_1.data.repository.PairingCodeRepository
import com.example.tinysteps_1.data.repository.PairingRequestRepository
import com.google.firebase.Timestamp
import com.example.tinysteps_1.ui.theme.TinyStepsTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Date

data class LinkDeviceUiState(
    val childId: String = "",
    val childName: String = "Child",
    // Child model currently has no avatar field, so this remains a UI placeholder.
    val childAvatar: String = "🐰",
    val pairingCode: String = "",
    val remainingSeconds: Int = 600,
    val isLoading: Boolean = false,
    val isCodeReady: Boolean = false,
    val isCodeExpired: Boolean = false,
    val pendingRequests: List<PairingRequest> = emptyList(),
    val isObservingRequests: Boolean = false,
    val errorMessage: String? = null,
    val requestErrorMessage: String? = null
)

private data class CreatedPairingCode(
    val plainCode: String,
    val codeHash: String
)

class LinkDeviceViewModel : ViewModel() {

    private val childRepository = ChildRepository()
    private val pairingCodeRepository = PairingCodeRepository()
    private val pairingRequestRepository = PairingRequestRepository()

    var uiState by mutableStateOf(LinkDeviceUiState())
        private set

    private var timerJob: Job? = null
    private var requestsJob: Job? = null
    private var currentCodeHash: String? = null

    fun initialize(childId: String) {
        if (uiState.childId == childId && (uiState.isLoading || uiState.isCodeReady)) {
            return
        }

        timerJob?.cancel()
        requestsJob?.cancel()
        currentCodeHash = null

        uiState = LinkDeviceUiState(
            childId = childId,
            isLoading = true
        )

        viewModelScope.launch {
            try {
                require(childId.isNotBlank()) { "Child ID is missing." }

                val child = childRepository.getChild(childId)
                    ?: throw IllegalStateException("Child not found.")

                uiState = uiState.copy(
                    childName = child.name,
                    isLoading = true,
                    errorMessage = null
                )

                val createdCode = createAndSaveCode(childId)
                currentCodeHash = createdCode.codeHash

                uiState = uiState.copy(
                    pairingCode = createdCode.plainCode,
                    remainingSeconds = 600,
                    isLoading = false,
                    isCodeReady = true,
                    isCodeExpired = false,
                    errorMessage = null,
                    requestErrorMessage = null,
                    pendingRequests = emptyList()
                )

                startCountdownTimer()
                observePendingRequests(createdCode.codeHash)
            } catch (e: Exception) {
                currentCodeHash = null
                uiState = uiState.copy(
                    isLoading = false,
                    isCodeReady = false,
                    pairingCode = "",
                    remainingSeconds = 0,
                    errorMessage = e.localizedMessage
                        ?: "Unable to create a pairing code."
                )
            }
        }
    }

    fun generateNewCode() {
        val childId = uiState.childId
        if (childId.isBlank() || uiState.isLoading) return

        timerJob?.cancel()
        requestsJob?.cancel()
        currentCodeHash = null

        viewModelScope.launch {
            uiState = uiState.copy(
                isLoading = true,
                isCodeReady = false,
                isCodeExpired = false,
                pendingRequests = emptyList(),
                errorMessage = null,
                requestErrorMessage = null
            )

            try {
                val createdCode = createAndSaveCode(childId)
                currentCodeHash = createdCode.codeHash

                uiState = uiState.copy(
                    pairingCode = createdCode.plainCode,
                    remainingSeconds = 600,
                    isLoading = false,
                    isCodeReady = true,
                    isCodeExpired = false,
                    errorMessage = null
                )

                startCountdownTimer()
                observePendingRequests(createdCode.codeHash)
            } catch (e: Exception) {
                currentCodeHash = null
                uiState = uiState.copy(
                    isLoading = false,
                    isCodeReady = false,
                    pairingCode = "",
                    remainingSeconds = 0,
                    errorMessage = e.localizedMessage
                        ?: "Unable to generate a new pairing code."
                )
            }
        }
    }

    private suspend fun createAndSaveCode(childId: String): CreatedPairingCode {
        val code = (100000..999999).random().toString()
        val codeHash = PairingCodeRepository.hashCode(code)
        val expiresAt = Timestamp(
            Date(System.currentTimeMillis() + 10 * 60 * 1000L)
        )

        pairingCodeRepository.createCode(
            childId = childId,
            codeHash = codeHash,
            expiresAt = expiresAt
        )

        return CreatedPairingCode(
            plainCode = code,
            codeHash = codeHash
        )
    }

    private fun observePendingRequests(codeHash: String) {
        requestsJob?.cancel()
        requestsJob = viewModelScope.launch {
            uiState = uiState.copy(
                isObservingRequests = true,
                requestErrorMessage = null
            )

            try {
                pairingRequestRepository
                    .observePendingRequests(codeHash)
                    .collectLatest { requests ->
                        // Display incoming requests only. Final approval is intentionally
                        // not called here until the team completes validation/authorization.
                        uiState = uiState.copy(
                            pendingRequests = requests,
                            isObservingRequests = true,
                            requestErrorMessage = null
                        )
                    }
            } catch (e: Exception) {
                uiState = uiState.copy(
                    isObservingRequests = false,
                    requestErrorMessage = e.localizedMessage
                        ?: "Unable to monitor pairing requests."
                )
            }
        }
    }

    private fun startCountdownTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (uiState.remainingSeconds > 0 && uiState.isCodeReady) {
                delay(1000L)

                if (uiState.remainingSeconds > 0) {
                    uiState = uiState.copy(
                        remainingSeconds = uiState.remainingSeconds - 1
                    )
                }
            }

            if (uiState.remainingSeconds <= 0) {
                currentCodeHash = null
                requestsJob?.cancel()
                uiState = uiState.copy(
                    isCodeReady = false,
                    isCodeExpired = true,
                    isObservingRequests = false,
                    pendingRequests = emptyList()
                )
            }
        }
    }

    override fun onCleared() {
        timerJob?.cancel()
        requestsJob?.cancel()
        super.onCleared()
    }
}

@Composable
fun LinkDeviceRoute(
    childId: String,
    onDone: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LinkDeviceViewModel = viewModel()
) {
    LaunchedEffect(childId) {
        viewModel.initialize(childId)
    }

    LinkDeviceScreen(
        uiState = viewModel.uiState,
        onGenerateNewCode = viewModel::generateNewCode,
        onDone = onDone,
        onBack = onBack,
        modifier = modifier
    )
}

@Composable
fun LinkDeviceScreen(
    uiState: LinkDeviceUiState,
    onGenerateNewCode: () -> Unit,
    onDone: () -> Unit,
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(
                                id = R.string.back_content_description
                            ),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = stringResource(
                            id = R.string.link_device_title,
                            uiState.childName
                        ),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                val avatarBgColor = if (uiState.childAvatar.contains("🐰")) {
                    Color(0xFFFEF3C7)
                } else {
                    Color(0xFFDBEAFE)
                }

                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .clip(CircleShape)
                        .background(avatarBgColor),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = uiState.childAvatar, fontSize = 48.sp)
                }

                Spacer(modifier = Modifier.height(16.dp))

                val instructionText = buildAnnotatedString {
                    append(stringResource(id = R.string.instruction_prefix, uiState.childName))
                    withStyle(
                        style = SpanStyle(
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1B2430)
                        )
                    ) {
                        append(stringResource(id = R.string.instruction_child_bold))
                    }
                    append(stringResource(id = R.string.instruction_suffix))
                }

                Text(
                    text = instructionText,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 16.sp,
                        lineHeight = 22.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (uiState.errorMessage != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = uiState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                PairingCodeDisplay(
                    code = if (uiState.isCodeReady) uiState.pairingCode else ""
                )

                if (uiState.isCodeReady) {
                    Spacer(modifier = Modifier.height(16.dp))
                    CountdownDisplay(remainingSeconds = uiState.remainingSeconds)
                } else if (uiState.isCodeExpired) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "The pairing code has expired. Generate a new code to continue.",
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
                PairingInstructionCard(childName = uiState.childName)

                if (uiState.isCodeReady) {
                    Spacer(modifier = Modifier.height(20.dp))
                    PairingRequestsSection(
                        requests = uiState.pendingRequests,
                        isObserving = uiState.isObservingRequests,
                        errorMessage = uiState.requestErrorMessage
                    )
                }

                Spacer(modifier = Modifier.height(36.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onGenerateNewCode,
                        enabled = !uiState.isLoading,
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp),
                        shape = RoundedCornerShape(28.dp),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.primary
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Text(
                            text = stringResource(id = R.string.btn_new_code),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }

                    Button(
                        onClick = onDone,
                        enabled = uiState.isCodeReady,
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp),
                        shape = RoundedCornerShape(28.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = Color.White
                        ),
                        elevation = ButtonDefaults.buttonElevation(
                            defaultElevation = 4.dp
                        )
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(id = R.string.btn_done),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PairingRequestsSection(
    requests: List<PairingRequest>,
    isObserving: Boolean,
    errorMessage: String?
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Device pairing requests",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            when {
                errorMessage != null -> Text(
                    text = errorMessage,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )

                requests.isEmpty() && isObserving -> Text(
                    text = "Waiting for a child device to enter this code...",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )

                requests.isEmpty() -> Text(
                    text = "Pairing requests are not being monitored.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )

                else -> requests.forEach { request ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = Color.White
                        ),
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "New device request",
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Device ID: ${request.deviceUid}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = "Status: ${request.status}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Approval will be enabled after the team completes validation.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PairingCodeDisplay(
    code: String,
    modifier: Modifier = Modifier
) {
    val paddedCode = code.padEnd(6, ' ')

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        paddedCode.forEach { digit ->
            Box(
                modifier = Modifier
                    .size(width = 48.dp, height = 62.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFF1FAF4))
                    .border(
                        1.5.dp,
                        MaterialTheme.colorScheme.primary,
                        RoundedCornerShape(16.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = digit.toString(),
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
fun CountdownDisplay(
    remainingSeconds: Int,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        Icon(
            imageVector = Icons.Outlined.Schedule,
            contentDescription = null,
            tint = Color(0xFF5B6474),
            modifier = Modifier.size(18.dp)
        )

        Spacer(modifier = Modifier.width(6.dp))

        if (remainingSeconds > 0) {
            val minutes = remainingSeconds / 60
            val seconds = remainingSeconds % 60
            val formattedTime = String.format("%02d:%02d", minutes, seconds)

            Text(
                text = stringResource(id = R.string.code_expires_in),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = formattedTime,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        } else {
            Text(
                text = stringResource(id = R.string.code_expired),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = Color(0xFFDC2626)
            )
        }
    }
}

@Composable
fun PairingInstructionCard(
    childName: String,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                StepNumber(number = "1")
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = stringResource(id = R.string.pairing_step_1),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 15.sp,
                        lineHeight = 22.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(verticalAlignment = Alignment.Top) {
                StepNumber(number = "2")
                Spacer(modifier = Modifier.width(14.dp))
                val step2Text = buildAnnotatedString {
                    append(stringResource(id = R.string.pairing_step_2_prefix))
                    withStyle(style = SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(stringResource(id = R.string.pairing_step_2_bold))
                    }
                    append(stringResource(id = R.string.pairing_step_2_suffix))
                }
                Text(
                    text = step2Text,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 15.sp,
                        lineHeight = 22.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(verticalAlignment = Alignment.Top) {
                StepNumber(number = "3")
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = stringResource(id = R.string.pairing_step_3),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 15.sp,
                        lineHeight = 22.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun StepNumber(number: String) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(Color(0xFFE8F5EE)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = number,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LinkDeviceActivePreview() {
    TinyStepsTheme {
        LinkDeviceScreen(
            uiState = LinkDeviceUiState(
                childId = "1",
                childName = "Sara",
                childAvatar = "🐰",
                pairingCode = "482913",
                remainingSeconds = 582,
                isLoading = false,
                isCodeReady = true
            ),
            onGenerateNewCode = {},
            onDone = {},
            onBack = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LinkDeviceExpiredPreview() {
    TinyStepsTheme {
        LinkDeviceScreen(
            uiState = LinkDeviceUiState(
                childId = "1",
                childName = "Sara",
                childAvatar = "🐰",
                pairingCode = "",
                remainingSeconds = 0,
                isLoading = false,
                isCodeReady = false,
                isCodeExpired = true
            ),
            onGenerateNewCode = {},
            onDone = {},
            onBack = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LinkDeviceLoadingPreview() {
    TinyStepsTheme {
        LinkDeviceScreen(
            uiState = LinkDeviceUiState(
                childId = "1",
                childName = "Sara",
                childAvatar = "🐰",
                isLoading = true
            ),
            onGenerateNewCode = {},
            onDone = {},
            onBack = {}
        )
    }
}
