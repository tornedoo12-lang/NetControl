package com.personal.netcontrol

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.personal.netcontrol.ui.navigation.NetControlApp
import com.personal.netcontrol.ui.theme.NetControlTheme
import com.personal.netcontrol.ui.theme.ThemeMode
import com.personal.netcontrol.viewmodel.MainViewModel
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        com.personal.netcontrol.data.storage.CrashGuard.install(applicationContext)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applyRefreshRatePreference(viewModel.uiState.value.highRefreshEnabled)
        setContent {
            val state by viewModel.uiState.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val resolvedDark = when (state.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> systemDark
            }
            LaunchedEffect(state.highRefreshEnabled) {
                applyRefreshRatePreference(state.highRefreshEnabled)
            }
            NetControlTheme(
                darkTheme = resolvedDark,
                darkPalette = state.darkPalette,
                glassBlurPercent = state.glassBlurPercent
            ) {
                NetControlApp(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applyRefreshRatePreference(viewModel.uiState.value.highRefreshEnabled)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyRefreshRatePreference(viewModel.uiState.value.highRefreshEnabled)
    }

    /**
     * Requests the highest refresh rate supported at the display's current physical resolution
     * when enabled, or resets to the system default mode when disabled.
     */
    private fun applyRefreshRatePreference(enableMax: Boolean) {
        runCatching {
            val currentDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            } ?: return

            val currentMode = currentDisplay.mode
            val supported = currentDisplay.supportedModes
            val sameResModes = supported.filter {
                it.physicalWidth == currentMode.physicalWidth &&
                    it.physicalHeight == currentMode.physicalHeight
            }
            val bestMode = sameResModes.maxByOrNull { it.refreshRate }
                ?: supported.maxByOrNull { it.refreshRate }
                ?: return

            viewModel.updateMaxDisplayHz(bestMode.refreshRate.roundToInt())

            val attrs = window.attributes
            if (enableMax) {
                if (attrs.preferredDisplayModeId != bestMode.modeId ||
                    attrs.preferredRefreshRate != bestMode.refreshRate
                ) {
                    attrs.preferredDisplayModeId = bestMode.modeId
                    attrs.preferredRefreshRate = bestMode.refreshRate
                    window.attributes = attrs
                }
            } else {
                if (attrs.preferredDisplayModeId != 0 || attrs.preferredRefreshRate != 0f) {
                    attrs.preferredDisplayModeId = 0
                    attrs.preferredRefreshRate = 0f
                    window.attributes = attrs
                }
            }
        }
    }
}
