

package com.example.tinysteps_1.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.example.tinysteps_1.R
import kotlinx.coroutines.CancellationException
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
        if (_uiState.value.isLoading) return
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

    fun signInWithGoogle(context: Context) {
        if (_uiState.value.isLoading) return
        _uiState.value = SignInViewModelState(isLoading = true)
        viewModelScope.launch {
            try {
                val option = GetSignInWithGoogleOption.Builder(
                    context.getString(R.string.default_web_client_id)
                ).build()
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(option)
                    .build()
                val credential = CredentialManager.create(context)
                    .getCredential(context = context, request = request).credential
                check(credential is CustomCredential &&
                        credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    "Unsupported Google credential"
                }
                val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                val role = authRepository.signInWithGoogle(token)
                _uiState.value = SignInViewModelState(isSuccess = true, userRole = role)
            } catch (e: GetCredentialCancellationException) {
                _uiState.value = SignInViewModelState()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("TinyStepsAuth", "Google sign-in failed", e)
                _uiState.value = SignInViewModelState(
                    errorMessage = (e as? FirebaseAuthException)?.errorCode
                        ?: e.localizedMessage ?: "Google sign-in failed. Please try again."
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
