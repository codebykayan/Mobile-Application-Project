
package com.example.tinysteps_1.ui.viewmodel

import android.app.Application
import android.os.Build
import android.app.LocaleManager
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
    val parentName: String = "Huda Alharbi",
    val notificationsEnabled: Boolean = true,
    val selectedLanguage: AppLanguage = AppLanguage.EN,
    val selectedTab: ParentTab = ParentTab.SETTINGS,
    val isLoading: Boolean = false,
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

    fun onNotificationsChange(enabled: Boolean) {
        uiState.value = uiState.value.copy(
            notificationsEnabled = enabled
        )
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

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager =
                getApplication<Application>()
                    .getSystemService(LocaleManager::class.java)

            localeManager.applicationLocales =
                android.os.LocaleList.forLanguageTags(languageCode)
        } else {
            AppCompatDelegate.setApplicationLocales(
                LocaleListCompat.forLanguageTags(languageCode)
            )
        }

        viewModelScope.launch {
            try {
                val uid = authRepository.currentUserId

                if (uid != null && !authRepository.isAnonymous) {
                    parentRepository.updateLanguage(uid, languageCode)
                }
            } catch (e: Exception) {
                uiState.value = uiState.value.copy(
                    errorMessage = e.localizedMessage
                        ?: "Could not update language"
                )
            }
        }
    }

    fun onTabSelected(tab: ParentTab) {
        uiState.value = uiState.value.copy(
            selectedTab = tab
        )
    }
}
