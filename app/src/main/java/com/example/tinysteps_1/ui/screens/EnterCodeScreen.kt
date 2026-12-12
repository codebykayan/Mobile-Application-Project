package com.example.tinysteps_1.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.tinysteps_1.R
import com.example.tinysteps_1.data.repository.AuthRepository
import com.example.tinysteps_1.data.repository.PairingRequestRepository
import com.example.tinysteps_1.ui.theme.TinyStepsTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import java.security.MessageDigest

object MockPairingRepository {
    private val activeCodes = mutableMapOf<String, String>(
        "482913" to "1",
        "123456" to "2"
    )

    fun registerCode(code: String, childId: String, previousCode: String? = null) {
        if (!previousCode.isNullOrBlank()) {
            activeCodes.remove(previousCode)
        }
        activeCodes[code] = childId
    }

    fun validateAndConsumeCode(code: String): String? {
        val childId = activeCodes[code]
        if (childId != null) {
            activeCodes.remove(code)
            return childId
        }
        return null
    }

    fun isCodeValid(code: String): Boolean {
        return activeCodes.containsKey(code)
    }
}

data class EnterCodeUiState(
    val enteredCode: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val isConnected: Boolean = false,
    val requestId: String? = null,
    val linkedChildId: String? = null
)

class EnterCodeViewModel : ViewModel() {
    var uiState by mutableStateOf(EnterCodeUiState())
        private set

    init {
        restoreExistingPairing()
    }

    private fun restoreExistingPairing() {
        val auth = AuthRepository()
        val uid = auth.currentUserId ?: return
        if (!auth.isAnonymous) return
        uiState = uiState.copy(isLoading = true)
        viewModelScope.launch {
            try {
                val request = PairingRequestRepository().getRequest(uid)
                if (request?.status == "revoked") {
                    auth.signOut()
                    uiState = EnterCodeUiState()
                    return@launch
                }
                if (request != null && request.deviceUid == uid && request.requestId == uid &&
                    request.status in listOf("approved", "pending")) {
                    uiState = uiState.copy(isLoading = false, requestId = uid)
                    observeApproval(uid)
                } else {
                    uiState = uiState.copy(isLoading = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                uiState = uiState.copy(isLoading = false, errorMessage = "Unable to check existing device connection. Please try again.")
            }
        }
    }

    fun onDigitEntered(digit: Int) {
        if (!uiState.isLoading && uiState.requestId == null && uiState.enteredCode.length < 6) {
            val updatedCode = uiState.enteredCode + digit
            uiState = uiState.copy(enteredCode = updatedCode, errorMessage = null)
        }
    }

    fun onDeleteDigit() {
        if (!uiState.isLoading && uiState.requestId == null && uiState.enteredCode.isNotEmpty()) {
            val updatedCode = uiState.enteredCode.dropLast(1)
            uiState = uiState.copy(enteredCode = updatedCode, errorMessage = null)
        }
    }

    // This submits a request; it does NOT validate the six-digit code.
    // Do not grant child data access until secure parent approval is implemented.
    fun submitPairingRequest() {
        val code = uiState.enteredCode
        if (code.length != 6 || !code.all { it in '0'..'9' }) {
            uiState = uiState.copy(errorMessage = "Please enter all 6 digits")
            return
        }
        if (uiState.isLoading || uiState.requestId != null) return

        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, errorMessage = null)
            try {
                val auth = AuthRepository()
                if (!auth.isAnonymous || auth.currentUserId == null) {
                    auth.signInAnonymously()
                }
                var uid = auth.currentUserId ?: error("Child sign-in failed")
                check(auth.isAnonymous) { "Child account required" }
                var existing = PairingRequestRepository().getRequest(uid)
                if (existing?.status == "revoked") {
                    auth.signOut()
                    uid = auth.signInAnonymously()
                    existing = null
                }
                if (existing != null && existing.deviceUid == uid && existing.requestId == uid &&
                    existing.status in listOf("approved", "pending")) {
                    uiState = uiState.copy(isLoading = false, requestId = uid)
                    observeApproval(uid)
                    return@launch
                }

                val bytes = MessageDigest.getInstance("SHA-256")
                    .digest(code.toByteArray(Charsets.UTF_8))
                val codeHash = bytes.joinToString("") {
                    "%02x".format(it.toInt() and 0xff)
                }

                val requestId = PairingRequestRepository().createRequest(codeHash)
                uiState = uiState.copy(isLoading = false, requestId = requestId)
                observeApproval(requestId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                uiState = uiState.copy(
                    isLoading = false,
                    errorMessage = "Oops! This code doesn't work. Ask your parent for a new code and try again."
                )
            }
        }
    }

    // Observe approval and navigate only after the device-specific request is approved.
    private fun observeApproval(requestId: String) {
        viewModelScope.launch {
            try {
                PairingRequestRepository()
                    .observeRequest(requestId)
                    .collectLatest { request ->
                        if (request == null) {
                            uiState = uiState.copy(
                                isConnected = false,
                                errorMessage = "Pairing request was not found."
                            )
                            return@collectLatest
                        }

                        val currentUid = AuthRepository().currentUserId
                        if (request.deviceUid != currentUid || request.requestId != requestId) {
                            uiState = uiState.copy(
                                isConnected = false,
                                errorMessage = "Pairing request does not match this device."
                            )
                            return@collectLatest
                        }

                        when (request.status) {
                            "pending" -> {
                                uiState = uiState.copy(
                                    isConnected = false,
                                    errorMessage = null
                                )
                            }
                            "approved" -> {
                                if (request.childId.isNotBlank() && request.parentId.isNotBlank()) {
                                    uiState = uiState.copy(
                                        isConnected = true,
                                        linkedChildId = request.childId,
                                        errorMessage = null
                                    )
                                } else {
                                    uiState = uiState.copy(
                                        isConnected = false,
                                        errorMessage = "Approval data is incomplete."
                                    )
                                }
                            }
                            "revoked" -> {
                                AuthRepository().signOut()
                                uiState = EnterCodeUiState()
                                throw CancellationException("Device unlinked")
                            }
                            "rejected" -> {
                                uiState = uiState.copy(
                                    isConnected = false,
                                    errorMessage = "Pairing request was rejected."
                                )
                            }
                            else -> {
                                uiState = uiState.copy(
                                    isConnected = false,
                                    errorMessage = "Unknown pairing request status."
                                )
                            }
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                uiState = uiState.copy(
                    isConnected = false,
                    errorMessage = "Unable to check approval status."
                )
            }
        }
    }

}

@Composable
fun EnterCodeRoute(
    onConnectSuccess: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: EnterCodeViewModel = viewModel()
) {
    // Navigate only when the approved request belongs to this device and child.
    val linkedChildId = viewModel.uiState.linkedChildId
    LaunchedEffect(linkedChildId, viewModel.uiState.isConnected) {
        if (viewModel.uiState.isConnected && !linkedChildId.isNullOrBlank()) {
            onConnectSuccess(linkedChildId)
        }
    }

    EnterCodeScreen(
        uiState = viewModel.uiState,
        onDigitEntered = viewModel::onDigitEntered,
        onDeleteDigit = viewModel::onDeleteDigit,
        onConnect = viewModel::submitPairingRequest,
        onBack = onBack,
        modifier = modifier
    )
}

@Composable
fun EnterCodeScreen(
    uiState: EnterCodeUiState,
    onDigitEntered: (Int) -> Unit,
    onDeleteDigit: () -> Unit,
    onConnect: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFF1FAF4)) // Soft mint background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            // Header Bar: Back Arrow
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(id = R.string.back_content_description),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Three Animal Avatars Row (Fox 🦊, Panda 🐼, Frog 🐸)
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Fox 🦊
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFFEDD5)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "🦊", fontSize = 28.sp)
                }

                // Panda 🐼
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF1F5F9)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "🐼", fontSize = 28.sp)
                }

                // Frog 🐸
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFDCFCE7)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "🐸", fontSize = 28.sp)
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // One screen, two visual states: code entry or request submitted.
            val isWaitingForApproval = uiState.requestId != null

            Text(
                text = if (isWaitingForApproval) "Almost there! 🎉"
                else stringResource(id = R.string.connect_heading),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = if (isWaitingForApproval) "Your request was sent."
                else stringResource(id = R.string.connect_subtitle),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(24.dp))

            if (uiState.errorMessage != null) {
                Text(
                    text = uiState.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }

            if (isWaitingForApproval) {
                // The request is pending, NOT an authenticated/approved child session.
                PairingWaitingCard(
                    requestId = requireNotNull(uiState.requestId),
                    approved = uiState.isConnected
                )
            } else {
                // Original code entry UI remains unchanged.
                CodeInputRow(code = uiState.enteredCode)

                Spacer(modifier = Modifier.height(36.dp))

                NumberKeypad(
                    onDigitClick = onDigitEntered,
                    onDeleteClick = onDeleteDigit
                )

                Spacer(modifier = Modifier.weight(1f, fill = false))
                Spacer(modifier = Modifier.height(28.dp))

                val isCodeComplete = uiState.enteredCode.length == 6
                Button(
                    onClick = onConnect,
                    enabled = isCodeComplete && !uiState.isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.White,
                        disabledContainerColor = Color(0xFFA8D5BA),
                        disabledContentColor = Color.White
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp)
                ) {
                    if (uiState.isLoading) {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.5.dp
                        )
                    } else {
                        Text(
                            text = stringResource(id = R.string.btn_connect),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

// UI-only confirmation: approval polling and navigation are not yet implemented.
@Composable
private fun PairingWaitingCard(requestId: String, approved: Boolean = false) {
    val clipboard = LocalClipboardManager.current

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFE4F6E9))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Schedule,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp)
            )
            Text(
                text = if (approved) "Parent approved!" else "Waiting for approval...",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center
            )
            Text(
                text = if (approved) "Finishing setup is still required before you can enter." else "Ask Mom or Dad to approve your device.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(text = "Request ID", style = MaterialTheme.typography.labelMedium)
                    Text(
                        text = requestId,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(requestId))
                    }) {
                        Text("Copy Request ID")
                    }
                }
            }
            Text(
                text = if (approved) "Approval received. Access is not enabled yet." else "Your device isn't connected yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun CodeInputRow(
    code: String,
    codeLength: Int = 6,
    modifier: Modifier = Modifier
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        val currentFocusIndex = code.length.coerceAtMost(codeLength - 1)

        for (i in 0 until codeLength) {
            val digit = code.getOrNull(i)
            val isFocused = (i == currentFocusIndex && code.length < codeLength)

            CodeDigitBox(
                digit = digit,
                isFocused = isFocused
            )
        }
    }
}

@Composable
fun CodeDigitBox(
    digit: Char?,
    isFocused: Boolean,
    modifier: Modifier = Modifier
) {
    val borderColor = when {
        isFocused -> MaterialTheme.colorScheme.primary
        digit != null -> Color(0xFFA8D5BA)
        else -> Color(0xFFE2E8F0)
    }
    val borderWidth = if (isFocused) 2.dp else 1.dp

    Box(
        modifier = modifier
            .size(width = 48.dp, height = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .border(borderWidth, borderColor, RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (digit != null) {
            Text(
                text = digit.toString(),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun NumberKeypad(
    onDigitClick: (Int) -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        val rows = listOf(
            listOf(1, 2, 3),
            listOf(4, 5, 6),
            listOf(7, 8, 9)
        )

        rows.forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                row.forEach { number ->
                    KeypadButton(
                        text = number.toString(),
                        onClick = { onDigitClick(number) }
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(modifier = Modifier.size(width = 96.dp, height = 54.dp))

            KeypadButton(
                text = "0",
                onClick = { onDigitClick(0) }
            )

            // Delete Key Box
            Box(
                modifier = Modifier
                    .size(width = 96.dp, height = 54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onDeleteClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Backspace,
                    contentDescription = stringResource(id = R.string.delete_digit_content_desc),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun KeypadButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp),
        modifier = modifier
            .size(width = 96.dp, height = 54.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun EnterCodeEmptyPreview() {
    TinyStepsTheme {
        EnterCodeScreen(
            uiState = EnterCodeUiState(enteredCode = ""),
            onDigitEntered = {},
            onDeleteDigit = {},
            onConnect = {},
            onBack = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun EnterCodePartiallyEnteredPreview() {
    TinyStepsTheme {
        EnterCodeScreen(
            uiState = EnterCodeUiState(enteredCode = "482"),
            onDigitEntered = {},
            onDeleteDigit = {},
            onConnect = {},
            onBack = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun EnterCodeInvalidPreview() {
    TinyStepsTheme {
        EnterCodeScreen(
            uiState = EnterCodeUiState(
                enteredCode = "999999",
                errorMessage = "Invalid or expired code. Please ask Mom or Dad for a new code."
            ),
            onDigitEntered = {},
            onDeleteDigit = {},
            onConnect = {},
            onBack = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun EnterCodeWaitingPreview() {
    TinyStepsTheme {
        EnterCodeScreen(
            uiState = EnterCodeUiState(
                enteredCode = "482913",
                requestId = "example-request-id"
            ),
            onDigitEntered = {},
            onDeleteDigit = {},
            onConnect = {},
            onBack = {}
        )
    }
}
