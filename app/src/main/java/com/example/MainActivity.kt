package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.smartfileexplorer.SmartExplorerShell
import com.example.smartfileexplorer.SmartFileExplorerApp
import com.example.smartfileexplorer.core.datastore.AppSettings
import com.example.smartfileexplorer.core.datastore.ThemeMode
import com.example.ui.theme.SmartFileExplorerTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as SmartFileExplorerApp).container
        container.playbackController.connect()

        setContent {
            val settings by container.settingsDataStore.settingsFlow
                .collectAsStateWithLifecycle(initialValue = AppSettings())

            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            SmartFileExplorerTheme(
                darkTheme = darkTheme,
                dynamicColor = settings.dynamicColor
            ) {
                SmartExplorerShell(container = container)
            }
        }
    }
}
