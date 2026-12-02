
package com.example.tinysteps_1.ui.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.example.tinysteps_1.ui.screens.AccountRole
import com.example.tinysteps_1.ui.screens.ChildUi

data class ParentProfileUiState(
    val parentId: String = "p1",
    val fullName: String = "Huda Alharbi",
    val email: String = "huda@email.com",
    val photoUri: String? = null,
    val isEmailVerified: Boolean = true,
    val selectedRole: AccountRole = AccountRole.PARENT,
    val linkedChildren: List<ChildUi> = listOf(
        ChildUi("1", "Sara", "🐰"),
        ChildUi("2", "Omar", "🐻")
    ),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null
)

class ParentProfileViewModel : ViewModel() {

    var uiState by mutableStateOf(ParentProfileUiState())
        private set

    fun onNameChange(newName: String) {
        uiState = uiState.copy(
            fullName = newName,
            errorMessage = null,
            successMessage = null
        )
    }

    fun onRoleSelected(role: AccountRole) {
        uiState = uiState.copy(selectedRole = role)
    }

    fun onPhotoSelected(uriString: String) {
        uiState = uiState.copy(photoUri = uriString)
    }

    fun validateAndSave(): Boolean {
        val name = uiState.fullName.trim()

        if (name.isBlank()) {
            uiState = uiState.copy(
                errorMessage = "Please enter your full name",
                successMessage = null
            )
            return false
        }

        uiState = uiState.copy(
            fullName = name,
            errorMessage = null,
            successMessage = "Profile updated successfully!"
        )

        return true
    }
}
