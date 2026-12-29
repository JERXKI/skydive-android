package com.skydive.agent

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skydive.agent.agent.AgentPhase
import com.skydive.agent.data.AppSettings
import com.skydive.agent.data.LanguageMode
import com.skydive.agent.service.OverlayService
import com.skydive.agent.service.ServiceRegistry
import com.skydive.agent.ui.screens.ActivityLogScreen
import com.skydive.agent.ui.screens.HomeScreen
import com.skydive.agent.ui.screens.PermissionsScreen
import com.skydive.agent.ui.screens.SettingsScreen
import com.skydive.agent.ui.theme.SkydiveColors
import com.skydive.agent.ui.theme.SkydiveTheme
import kotlinx.coroutines.launch

private enum class NavTab(val label: String, val icon: ImageVector) {
    HOME("Skydive", Icons.Rounded.AutoAwesome),
    ACTIVITY("Log", Icons.Rounded.History),
    SETUP("Setup", Icons.Rounded.Security),
    SETTINGS("Settings", Icons.Rounded.Settings),
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as SkydiveApplication

        setContent {
            SkydiveTheme {
                val context = LocalContext.current
                val lifecycleOwner = LocalLifecycleOwner.current
                val scope = rememberCoroutineScope()

                val uiState by app.orchestrator.uiState.collectAsStateWithLifecycle()
                val settings by app.settingsRepository.settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())
                val accessibilityConnected by ServiceRegistry.isAccessibilityConnected.collectAsStateWithLifecycle()

                var currentTab by remember { mutableStateOf(NavTab.HOME) }
                var overlayReady by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
                var micReady by remember {
                    mutableStateOf(
                        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    )
                }
                var notifReady by remember {
                    mutableStateOf(
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                    )
                }

                val micLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    micReady = granted
                    if (granted) app.orchestrator.startVoiceCommand()
                }

                val notifLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    notifReady = granted
                }

                // Refresh special permissions whenever returning from Android Settings.
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            overlayReady = Settings.canDrawOverlays(context)
                            micReady = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            notifReady = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                Scaffold(
                    containerColor = SkydiveColors.Background,
                    bottomBar = {
                        NavigationBar(containerColor = SkydiveColors.Surface) {
                            NavTab.values().forEach { tab ->
                                NavigationBarItem(
                                    selected = currentTab == tab,
                                    onClick = { currentTab = tab },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) },
                                )
                            }
                        }
                    },
                ) { innerPadding ->
                    androidx.compose.foundation.layout.Box(modifier = Modifier.padding(innerPadding)) {
                        when (currentTab) {
                            NavTab.HOME -> HomeScreen(
                                uiState = uiState,
                                settings = settings,
                                accessibilityReady = accessibilityConnected,
                                overlayReady = overlayReady,
                                micReady = micReady,
                                onOrbClick = {
                                    if (uiState.isBusy || uiState.phase == AgentPhase.LISTENING) {
                                        app.orchestrator.stopImmediately()
                                    } else if (micReady) {
                                        app.orchestrator.startVoiceCommand()
                                    } else {
                                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                onSubmitCommand = { app.orchestrator.submitCommand(it) },
                                onStop = { app.orchestrator.stopImmediately() },
                                onConfirmAction = { app.orchestrator.confirmPendingAction() },
                                onCancelAction = { app.orchestrator.cancelPendingAction() },
                                onToggleOverlay = { enable ->
                                    if (enable) {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifReady) {
                                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                        OverlayService.start(context)
                                    } else {
                                        OverlayService.stop(context)
                                    }
                                },
                                onToggleContinuousVoice = { enabled ->
                                    scope.launch { app.settingsRepository.saveContinuousVoice(enabled) }
                                    if (enabled && micReady) {
                                        app.orchestrator.startVoiceCommand()
                                    } else if (!enabled) {
                                        app.orchestrator.stopImmediately()
                                    } else {
                                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                onOpenPermissions = { currentTab = NavTab.SETUP },
                                onOpenSettings = { currentTab = NavTab.SETTINGS },
                            )

                            NavTab.ACTIVITY -> ActivityLogScreen(
                                entries = uiState.log,
                                onClear = { app.orchestrator.clearLog() },
                            )

                            NavTab.SETUP -> PermissionsScreen(
                                accessibilityReady = accessibilityConnected,
                                overlayReady = overlayReady,
                                micReady = micReady,
                                notificationsReady = notifReady,
                                disclosureAccepted = settings.disclosureAccepted,
                                onAcceptDisclosure = { accepted ->
                                    scope.launch { app.settingsRepository.setDisclosureAccepted(accepted) }
                                },
                                onOpenAccessibilitySettings = {
                                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                },
                                onOpenOverlaySettings = {
                                    val intent = Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:$packageName"),
                                    )
                                    startActivity(intent)
                                },
                                onRequestMic = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                onRequestNotifications = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                            )

                            NavTab.SETTINGS -> {
                                val cachedApiKey = remember { app.settingsRepository.readApiKey() }
                                SettingsScreen(
                                    settings = settings,
                                    existingApiKey = cachedApiKey,
                                onSaveProvider = { provider, model, baseUrl, key ->
                                    scope.launch {
                                        app.settingsRepository.saveProviderConfig(provider, model, baseUrl, key)
                                    }
                                },
                                onSaveLanguage = { mode ->
                                    scope.launch { app.settingsRepository.saveLanguageMode(mode) }
                                },
                                onSaveSpeakReplies = { enabled ->
                                    scope.launch { app.settingsRepository.saveSpeakReplies(enabled) }
                                },
                                onSaveContinuousVoice = { enabled ->
                                    scope.launch { app.settingsRepository.saveContinuousVoice(enabled) }
                                },
                                onSaveConfirmAll = { enabled ->
                                    scope.launch { app.settingsRepository.saveConfirmEveryUiAction(enabled) }
                                },
                                onSaveMaxSteps = { steps ->
                                    scope.launch { app.settingsRepository.saveMaxSteps(steps) }
                                },
                                onSaveSessionMinutes = { mins ->
                                    scope.launch { app.settingsRepository.saveSessionMinutes(mins) }
                                },
                                onTestVoice = { mode ->
                                    val sample = when (mode) {
                                        LanguageMode.HI_IN -> "नमस्ते, मैं स्काइडाइव हूँ। बताइए क्या करना है?"
                                        LanguageMode.EN_US -> "Hi, I'm Skydive. What would you like me to do?"
                                        else -> "Namaste! I'm Skydive. Camera kholo, timer lagao, ya kuch bhi poochho."
                                    }
                                    app.voiceController.speak(sample, mode)
                                },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
