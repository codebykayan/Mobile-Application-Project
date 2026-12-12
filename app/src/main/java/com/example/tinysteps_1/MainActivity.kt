package com.example.tinysteps_1

import android.app.LocaleManager
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.example.tinysteps_1.navigation.AppNavigation
import com.example.tinysteps_1.ui.theme.TinyStepsTheme
import com.example.tinysteps_1.data.repository.ChildRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var languageJob: Job? = null
    private var observedDeviceUid: String? = null

    private val authListener = FirebaseAuth.AuthStateListener { auth ->
        val user = auth.currentUser
        val deviceUid = user?.takeIf { it.isAnonymous }?.uid

        if (observedDeviceUid != deviceUid) {
            languageJob?.cancel()
            observedDeviceUid = deviceUid

            if (deviceUid != null) {
                languageJob = lifecycleScope.launch {
                    try {
                        ChildRepository()
                            .observeLinkedLanguage(deviceUid)
                            .distinctUntilChanged()
                            .collect { language ->
                                if (Firebase.auth.currentUser?.uid == deviceUid) {
                                    applyChildLanguage(language)
                                }
                            }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("TinyStepsLanguage", "Language sync failed", e)
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        Firebase.auth.addAuthStateListener(authListener)

        setContent {
            TinyStepsTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppNavigation()
                }
            }
        }
    }

    private fun applyChildLanguage(language: String) {
        if (language != "ar" && language != "en") return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val manager = getSystemService(LocaleManager::class.java)
            val locales = LocaleList.forLanguageTags(language)

            if (manager != null && manager.applicationLocales != locales) {
                manager.applicationLocales = locales
            }
        } else {
            val locales = LocaleListCompat.forLanguageTags(language)

            if (AppCompatDelegate.getApplicationLocales() != locales) {
                AppCompatDelegate.setApplicationLocales(locales)
            }
        }
    }

    override fun onDestroy() {
        Firebase.auth.removeAuthStateListener(authListener)
        languageJob?.cancel()
        super.onDestroy()
    }
}