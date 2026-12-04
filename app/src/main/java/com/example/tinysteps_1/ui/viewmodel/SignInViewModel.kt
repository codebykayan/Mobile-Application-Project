

package com.example.tinysteps_1.ui.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.tinysteps_1.data.model.UserRole
import com.example.tinysteps_1.data.repository.AuthRepository
import com.google.firebase.auth.FirebaseAuthException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SignInViewModelState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null,
    val isSuccess: Boolean = false,
    val userRole: UserRole? = null
)

class SignInViewModel(application: Application) : AndroidViewModel(application) {

    private val authRepository = AuthRepository()

    private val preferences = application.getSharedPreferences(
        "tinysteps_login_preferences",
        Application.MODE_PRIVATE
    )

    private val emailKey = "remembered_email"
    private val rememberMeKey = "remember_me"

    private val _uiState = MutableStateFlow(SignInViewModelState())
    val uiState: StateFlow<SignInViewModelState> = _uiState.asStateFlow()

    fun getRememberedEmail(): String {
        return preferences.getString(emailKey, "") ?: ""
    }

    fun isRememberMeEnabled(): Boolean {
        return preferences.getBoolean(rememberMeKey, false)
    }

    fun updateEmail(email: String) {
        if (isRememberMeEnabled()) {
            preferences.edit()
                .putString(emailKey, email)
                .apply()
        }
    }

    fun setRememberMe(enabled: Boolean, email: String) {
        preferences.edit().apply {
            putBoolean(rememberMeKey, enabled)

            if (enabled) {
                putString(emailKey, email)
            } else {
                remove(emailKey)
            }
        }.apply()
    }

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
                val role = authRepository.getCurrentUserRole()

                when (role) {
                    UserRole.PARENT, UserRole.TEACHER -> {
                        _uiState.value = SignInViewModelState(
                            isSuccess = true,
                            userRole = role
                        )
                    }

                    UserRole.CHILD -> {
                        _uiState.value = SignInViewModelState(
                            errorMessage = "Please use the child sign-in option."
                        )
                    }

                    UserRole.INCOMPLETE -> {
                        _uiState.value = SignInViewModelState(
                            errorMessage = "Account information is incomplete."
                        )
                    }
                }
            } catch (e: Exception) {
                val errorCode = (e as? FirebaseAuthException)?.errorCode

                Log.e(
                    "TinyStepsAuth",
                    "Sign in failed. Error code: $errorCode",
                    e
                )

                _uiState.value = SignInViewModelState(
                    errorMessage = errorCode
                        ?: "Sign in failed. Please try again."
                )
            }
        }
    }

    fun resetPassword(email: String) {
        if (email.isBlank()) {
            _uiState.value = SignInViewModelState(
                errorMessage = "Please enter your email address first."
            )
            return
        }

        viewModelScope.launch {
            _uiState.value = SignInViewModelState(isLoading = true)

            try {
                authRepository.resetPassword(email)

                _uiState.value = SignInViewModelState(
                    successMessage = "Password reset link sent. Please check your email."
                )
            } catch (e: Exception) {
                Log.e("TinyStepsAuth", "Password reset failed", e)

                _uiState.value = SignInViewModelState(
                    errorMessage = e.localizedMessage
                        ?: "Could not send password reset email. Please try again."
                )
            }
        }
    }
}
