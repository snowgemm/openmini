package com.snowgemm.openmini

import android.os.Bundle
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.lifecycleScope
import com.snowgemm.openmini.diagnostics.CrashDiagnosticsRepository
import com.snowgemm.openmini.diagnostics.CrashReportUploader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.snowgemm.openmini.ui.glass.AppSurfaceStyle
import com.snowgemm.openmini.ui.glass.BottomTabItem
import com.snowgemm.openmini.ui.glass.LiquidBottomBar
import com.snowgemm.openmini.ui.screens.ChatScreen
import com.snowgemm.openmini.ui.screens.ModelsScreen
import com.snowgemm.openmini.ui.screens.PresetsScreen
import com.snowgemm.openmini.ui.screens.SettingsScreen
import com.snowgemm.openmini.ui.state.OpenMiniViewModel
import com.snowgemm.openmini.ui.theme.OpenMiniTheme
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                val diagnostics = CrashDiagnosticsRepository(applicationContext)
                diagnostics.collectPreviousExits()
                CrashReportUploader(diagnostics).uploadPending()
            }
        }
        setContent {
            OpenMiniApp(window = window)
        }
    }
}

@Composable
private fun OpenMiniApp(window: Window, vm: OpenMiniViewModel = viewModel()) {
    val state by vm.uiState.collectAsState()
    val view = LocalView.current
    val isLightSurface = state.glass.surfaceStyle.isLight

    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = isLightSurface
            isAppearanceLightNavigationBars = isLightSurface
        }
    }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val bottomInset by animateDpAsState(
        targetValue = if (isImeVisible) 4.dp else 108.dp,
        label = "bottomBarInset"
    )

    val tabs = listOf(
        BottomTabItem("chat", "Trò chuyện", Icons.Rounded.ChatBubbleOutline),
        BottomTabItem("models", "Mô hình", Icons.Rounded.Cloud),
        BottomTabItem("presets", "Preset", Icons.Rounded.AutoAwesome),
        BottomTabItem("settings", "Cài đặt", Icons.Rounded.Tune)
    )

    OpenMiniTheme(glassConfig = state.glass, appearance = state.appearance) {
        // Establish a readable default foreground for plain Text in every screen.
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        if (state.appearance.reduceMotion) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            val direction = if (targetState >= initialState) 1 else -1
                            (slideInHorizontally(
                                animationSpec = tween(190),
                                initialOffsetX = { width -> direction * width / 7 }
                            ) + fadeIn(animationSpec = tween(190))) togetherWith
                                (slideOutHorizontally(
                                    animationSpec = tween(150),
                                    targetOffsetX = { width -> -direction * width / 7 }
                                ) + fadeOut(animationSpec = tween(150)))
                        }
                    },
                    label = "OpenMiniScreenTransition"
                ) { tab ->
                    when (tab) {
                        0 -> ChatScreen(state = state, viewModel = vm, bottomBarInset = bottomInset)
                        1 -> ModelsScreen(state = state, viewModel = vm, bottomBarInset = bottomInset)
                        2 -> PresetsScreen(
                            state = state,
                            viewModel = vm,
                            onApplied = { selectedTab = 0 },
                            bottomBarInset = bottomInset
                        )
                        else -> SettingsScreen(state = state, viewModel = vm, bottomBarInset = bottomInset)
                    }
                }

                AnimatedVisibility(
                    visible = !isImeVisible,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    LiquidBottomBar(
                        items = tabs,
                        selectedIndex = selectedTab,
                        onSelect = { selectedTab = it },
                        glassConfig = state.glass
                    )
                }
            }
        }
    }
}
