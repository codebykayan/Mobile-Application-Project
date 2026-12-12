

package com.example.tinysteps_1.ui.viewmodel

import android.app.Application
import android.app.LocaleManager
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.tinysteps_1.data.repository.AuthRepository
import com.example.tinysteps_1.data.repository.ParentRepository
import com.example.tinysteps_1.ui.screens.ParentTab
import kotlinx.coroutines.launch

enum class AppLanguage {
    EN, AR
}

data class SettingsUiState(
    val parentName: String = "",
    val notificationsEnabled: Boolean = true,
    val selectedLanguage: AppLanguage = AppLanguage.EN,
    val selectedTab: ParentTab = ParentTab.SETTINGS,
    val isLoading: Boolean = true,
    val errorMessage: String? = null
)

class SettingsViewModel(application: Application) :
    AndroidViewModel(application) {

    private val authRepository = AuthRepository()
    private val parentRepository = ParentRepository()

    var uiState = androidx.compose.runtime.mutableStateOf(
        SettingsUiState()
    )
        private set

    init {
        loadParentSettings()
    }

    private fun loadParentSettings() {
        viewModelScope.launch {
            try {
                val uid = authRepository.currentUserId

                if (uid == null || authRepository.isAnonymous) {
                    uiState.value = uiState.value.copy(
                        isLoading = false,
                        errorMessage = "No signed-in parent found"
                    )
                    return@launch
                }

                parentRepository.getParent(uid).collect { parent ->

                    if (parent != null) {
                        val language = if (parent.language == "ar") {
                            AppLanguage.AR
                        } else {
                            AppLanguage.EN
                        }

                        uiState.value = uiState.value.copy(
                            parentName = parent.name,
                            notificationsEnabled =
                                parent.notificationsEnabled,
                            selectedLanguage = language,
                            isLoading = false
                        )

                        applyAppLanguage(language)
                    } else {
                        uiState.value = uiState.value.copy(
                            isLoading = false,
                            errorMessage = "Parent profile not found"
                        )
                    }
                }
            } catch (e: Exception) {
                uiState.value = uiState.value.copy(
                    isLoading = false,
                    errorMessage = e.localizedMessage
                        ?: "Could not load settings"
                )
            }
        }
    }

    fun onNotificationsChange(enabled: Boolean) {
        uiState.value = uiState.value.copy(
            notificationsEnabled = enabled,
            errorMessage = null
        )

        viewModelScope.launch {
            try {
                val uid = authRepository.currentUserId

                if (uid != null && !authRepository.isAnonymous) {
                    parentRepository.updateNotifications(uid, enabled)
                }
            } catch (e: Exception) {
                uiState.value = uiState.value.copy(
                    notificationsEnabled = !enabled,
                    errorMessage = e.localizedMessage
                        ?: "Could not update notifications"
                )
            }
        }
    }

    fun onLanguageSelected(language: AppLanguage) {
        val languageCode = when (language) {
            AppLanguage.EN -> "en"
            AppLanguage.AR -> "ar"
        }

        uiState.value = uiState.value.copy(
            selectedLanguage = language,
            errorMessage = null
        )

        viewModelScope.launch {
            try {
                val uid = authRepository.currentUserId

                if (uid != null && !authRepository.isAnonymous) {
                    parentRepository.updateLanguage(uid, languageCode)
                    applyAppLanguage(language)
                }
            } catch (e: Exception) {
                uiState.value = uiState.value.copy(
                    errorMessage = e.localizedMessage
                        ?: "Could not update language"
                )
            }
        }
    }

    private fun applyAppLanguage(language: AppLanguage) {
        val languageCode = when (language) {
            AppLanguage.EN -> "en"
            AppLanguage.AR -> "ar"
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager =
                getApplication<Application>()
                    .getSystemService(LocaleManager::class.java)

            localeManager?.applicationLocales =
                android.os.LocaleList.forLanguageTags(languageCode)
        } else {
            AppCompatDelegate.setApplicationLocales(
                LocaleListCompat.forLanguageTags(languageCode)
            )
        }
    }

    fun onTabSelected(tab: ParentTab) {
        uiState.value = uiState.value.copy(
            selectedTab = tab
        )
    }
}
