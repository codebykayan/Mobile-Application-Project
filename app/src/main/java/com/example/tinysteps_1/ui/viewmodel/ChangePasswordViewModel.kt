package com.example.tinysteps_1.ui.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel

enum class PasswordField {
    CURRENT,
    NEW,
    CONFIRM
}

data class ChangePasswordUiState(
    val currentPassword: String = "",
    val newPassword: String = "",
    val confirmPassword: String = "",
    val isCurrentVisible: Boolean = false,
    val isNewVisible: Boolean = false,
    val isConfirmVisible: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null
)

class ChangePasswordViewModel : ViewModel() {

    var uiState by mutableStateOf(ChangePasswordUiState())
        private set

    fun onCurrentPasswordChange(password: String) {
        uiState = uiState.copy(
            currentPassword = password,
            errorMessage = null,
            successMessage = null
        )
    }

    fun onNewPasswordChange(password: String) {
        uiState = uiState.copy(
            newPassword = password,
            errorMessage = null,
            successMessage = null
        )
    }

    fun onConfirmPasswordChange(password: String) {
        uiState = uiState.copy(
            confirmPassword = password,
            errorMessage = null,
            successMessage = null
        )
    }

    fun onToggleVisibility(field: PasswordField) {
        uiState = when (field) {
            PasswordField.CURRENT ->
                uiState.copy(isCurrentVisible = !uiState.isCurrentVisible)

            PasswordField.NEW ->
                uiState.copy(isNewVisible = !uiState.isNewVisible)

            PasswordField.CONFIRM ->
                uiState.copy(isConfirmVisible = !uiState.isConfirmVisible)
        }
    }

    fun validateAndUpdate(): Boolean {
        if (uiState.currentPassword.isBlank()) {
            uiState = uiState.copy(
                errorMessage = "Please enter your current password"
            )
            return false
        }

        if (uiState.newPassword.length < 8) {
            uiState = uiState.copy(
                errorMessage = "New password must be at least 8 characters"
            )
            return false
        }

        if (!uiState.newPassword.any { it.isDigit() }) {
            uiState = uiState.copy(
                errorMessage = "New password must contain at least one number"
            )
            return false
        }

        if (uiState.newPassword == uiState.currentPassword) {
            uiState = uiState.copy(
                errorMessage = "New password must be different from current password"
            )
            return false
        }

        if (uiState.confirmPassword != uiState.newPassword) {
            uiState = uiState.copy(
                errorMessage = "Password confirmation does not match"
            )
            return false
        }

        uiState = uiState.copy(
            errorMessage = null,
            successMessage = null
        )

        return true
    }
}
