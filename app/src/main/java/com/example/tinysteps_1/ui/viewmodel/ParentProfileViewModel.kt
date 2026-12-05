
package com.example.tinysteps_1.ui.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.tinysteps_1.data.repository.AuthRepository
import com.example.tinysteps_1.data.repository.ParentRepository
import com.example.tinysteps_1.ui.screens.AccountRole
import com.example.tinysteps_1.ui.screens.ChildUi
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

data class ParentProfileUiState(
    val parentId: String = "",
    val fullName: String = "",
    val email: String = "",
    val photoUri: String? = null,
    val isEmailVerified: Boolean = false,
    val selectedRole: AccountRole = AccountRole.PARENT,
    val linkedChildren: List<ChildUi> = emptyList(),
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val successMessage: String? = null
)

class ParentProfileViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val auth = Firebase.auth
    private val authRepository = AuthRepository()
    private val parentRepository = ParentRepository()

    private val preferences = application.getSharedPreferences(
        "tinysteps_parent_profile",
        Context.MODE_PRIVATE
    )

    var uiState by mutableStateOf(
        ParentProfileUiState(
            photoUri = preferences.getString("photo_uri", null)
        )
    )
        private set

    init {
        loadParentProfile()
    }

    private fun loadParentProfile() {
        val user = auth.currentUser
        val uid = authRepository.currentUserId

        if (user == null || uid.isNullOrBlank() || user.isAnonymous) {
            uiState = uiState.copy(
                isLoading = false,
                errorMessage = "Please sign in to view your profile."
            )
            return
        }

        uiState = uiState.copy(
            parentId = uid,
            email = user.email.orEmpty(),
            isEmailVerified = user.isEmailVerified
        )

        viewModelScope.launch {
            parentRepository.getParent(uid)
                .catch { exception ->
                    uiState = uiState.copy(
                        isLoading = false,
                        errorMessage = exception.message
                            ?: "Could not load your profile."
                    )
                }
                .collect { parent ->
                    val currentUser = auth.currentUser

                    uiState = uiState.copy(
                        fullName = parent?.name.orEmpty(),
                        email = currentUser?.email.orEmpty(),
                        isEmailVerified = currentUser?.isEmailVerified
                            ?: false,
                        isLoading = false,
                        errorMessage = null
                    )
                }
        }
    }

    fun onNameChange(newName: String) {
        uiState = uiState.copy(
            fullName = newName,
            errorMessage = null,
            successMessage = null
        )
    }

    fun onRoleSelected(role: AccountRole) {
        // Changes the displayed selection only.
        // It does not change the account permissions.
        uiState = uiState.copy(selectedRole = role)
    }

    fun onPhotoSelected(uriString: String) {
        val uri = Uri.parse(uriString)

        runCatching {
            getApplication<Application>()
                .contentResolver
                .takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
        }

        preferences.edit()
            .putString("photo_uri", uriString)
            .apply()

        uiState = uiState.copy(
            photoUri = uriString,
            errorMessage = null,
            successMessage = null
        )
    }

    fun validateAndSave(onSuccess: () -> Unit) {
        val name = uiState.fullName.trim()

        if (name.isBlank()) {
            uiState = uiState.copy(
                errorMessage = "Please enter your full name.",
                successMessage = null
            )
            return
        }

        val uid = authRepository.currentUserId

        if (uid.isNullOrBlank() || auth.currentUser == null) {
            uiState = uiState.copy(
                errorMessage = "Please sign in again.",
                successMessage = null
            )
            return
        }

        viewModelScope.launch {
            uiState = uiState.copy(
                isLoading = true,
                errorMessage = null,
                successMessage = null
            )

            try {
                parentRepository.updateParent(uid, name)

                uiState = uiState.copy(
                    fullName = name,
                    isLoading = false,
                    successMessage = "Profile updated successfully!",
                    errorMessage = null
                )

                onSuccess()
            } catch (exception: Exception) {
                uiState = uiState.copy(
                    isLoading = false,
                    errorMessage = exception.message
                        ?: "Could not update your profile.",
                    successMessage = null
                )
            }
        }
    }
}
