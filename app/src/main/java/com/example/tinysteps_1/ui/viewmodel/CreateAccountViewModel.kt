
package com.example.tinysteps_1.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tinysteps_1.data.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CreateAccountViewModelState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val isSuccess: Boolean = false
)

class CreateAccountViewModel : ViewModel() {

    private val authRepository = AuthRepository()

    private val _uiState =
        MutableStateFlow(CreateAccountViewModelState())

    val uiState: StateFlow<CreateAccountViewModelState> =
        _uiState.asStateFlow()

    fun createAccount(
        name: String,
        email: String,
        password: String,
        role: String
    ) {
        if (_uiState.value.isLoading) return

        if (name.isBlank()) {
            showError("Please enter your full name")
            return
        }

        if (email.isBlank() || !email.contains("@") || !email.contains(".")) {
            showError("Please enter a valid email address")
            return
        }

        if (password.length < 8) {
            showError("Password must be at least 8 characters")
            return
        }

        viewModelScope.launch {
            _uiState.value = CreateAccountViewModelState(
                isLoading = true
            )

            try {
                when (role.trim().uppercase()) {

                    "PARENT" -> {
                        authRepository.registerParent(
                            name = name.trim(),
                            email = email.trim(),
                            password = password
                        )
                    }

                    "TEACHER" -> {
                        authRepository.registerTeacher(
                            name = name.trim(),
                            email = email.trim(),
                            password = password
                        )
                    }

                    else -> {
                        showError("Please select a valid account role")
                        return@launch
                    }
                }

                _uiState.value = CreateAccountViewModelState(
                    isSuccess = true
                )

            } catch (e: Exception) {
                showError(
                    e.localizedMessage
                        ?: "Account creation failed. Please try again."
                )
            }
        }
    }

    private fun showError(message: String) {
        _uiState.value = CreateAccountViewModelState(
            errorMessage = message
        )
    }
}
