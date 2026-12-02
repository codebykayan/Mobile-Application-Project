
package com.example.tinysteps_1.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tinysteps_1.data.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SignInViewModelState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val isSuccess: Boolean = false
)

class SignInViewModel : ViewModel() {

    private val authRepository = AuthRepository()

    private val _uiState = MutableStateFlow(SignInViewModelState())
    val uiState: StateFlow<SignInViewModelState> = _uiState.asStateFlow()

    fun signIn(email: String, password: String) {

        if (email.isBlank() || password.isBlank()) {
            _uiState.value = SignInViewModelState(
                errorMessage = "Please enter email and password"
            )
            return
        }

        viewModelScope.launch {
            _uiState.value = SignInViewModelState(isLoading = true)

            try {
                authRepository.signIn(email, password)

                _uiState.value = SignInViewModelState(
                    isSuccess = true
                )

            } catch (e: Exception) {
                _uiState.value = SignInViewModelState(
                    errorMessage = e.localizedMessage
                        ?: "Sign in failed. Please try again."
                )
            }
        }
    }
}
