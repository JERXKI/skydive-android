package com.skydive.agent.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.skydive.agent.agent.LlmClient
import com.skydive.agent.agent.LlmProvider
import com.skydive.agent.data.AppSettings
import com.skydive.agent.data.LanguageMode
import com.skydive.agent.ui.theme.SkydiveColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    existingApiKey: String,
    onSaveProvider: (LlmProvider, String, String, String?) -> Unit,
    onSaveLanguage: (LanguageMode) -> Unit,
    onSaveSpeakReplies: (Boolean) -> Unit,
    onSaveContinuousVoice: (Boolean) -> Unit,
    onSaveConfirmAll: (Boolean) -> Unit,
    onSaveMaxSteps: (Int) -> Unit,
    onSaveSessionMinutes: (Int) -> Unit,
    onTestVoice: (LanguageMode) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val llmClient = remember { LlmClient() }

    var selectedProvider by remember(settings.provider) { mutableStateOf(settings.provider) }
    var model by remember(settings.model) { mutableStateOf(settings.model) }
    var baseUrl by remember(settings.baseUrl) { mutableStateOf(settings.baseUrl) }
    var apiKey by remember { mutableStateOf(existingApiKey) }
    var testStatus by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }

    LaunchedEffect(existingApiKey) {
        if (apiKey.isEmpty() && existingApiKey.isNotEmpty()) apiKey = existingApiKey
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SkydiveColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = SkydiveColors.TextPrimary,
        )
        Spacer(Modifier.height(14.dp))

        // Provider Card
        SectionCard(title = "AI Brain (BYO API Key)") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LlmProvider.values().forEach { provider ->
                    ChoiceChip(
                        label = provider.displayName,
                        selected = selectedProvider == provider,
                        onClick = {
                            selectedProvider = provider
                            if (provider != LlmProvider.LOCAL_ONLY) {
                                model = provider.defaultModel
                                baseUrl = provider.defaultBaseUrl
                            }
                            testStatus = ""
                        },
                    )
                }
            }

            if (selectedProvider != LlmProvider.LOCAL_ONLY) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Quick presets:",
                    style = MaterialTheme.typography.labelSmall,
                    color = SkydiveColors.TextSecondary,
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChoiceChip(
                        label = "Gemini Free",
                        selected = selectedProvider == LlmProvider.GEMINI,
                        onClick = {
                            selectedProvider = LlmProvider.GEMINI
                            baseUrl = "https://generativelanguage.googleapis.com"
                            model = "gemini-2.5-flash"
                        },
                    )
                    ChoiceChip(
                        label = "Groq Free",
                        selected = selectedProvider == LlmProvider.OPENAI_COMPATIBLE && baseUrl.contains("groq.com"),
                        onClick = {
                            selectedProvider = LlmProvider.OPENAI_COMPATIBLE
                            baseUrl = "https://api.groq.com/openai/v1"
                            model = "openai/gpt-oss-120b"
                        },
                    )
                    ChoiceChip(
                        label = "OpenRouter",
                        selected = selectedProvider == LlmProvider.OPENAI_COMPATIBLE && baseUrl.contains("openrouter.ai"),
                        onClick = {
                            selectedProvider = LlmProvider.OPENAI_COMPATIBLE
                            baseUrl = "https://openrouter.ai/api/v1"
                            model = "google/gemini-2.5-flash"
                        },
                    )
                    ChoiceChip(
                        label = "OpenAI",
                        selected = selectedProvider == LlmProvider.OPENAI_COMPATIBLE && baseUrl.contains("api.openai.com"),
                        onClick = {
                            selectedProvider = LlmProvider.OPENAI_COMPATIBLE
                            baseUrl = "https://api.openai.com/v1"
                            model = "gpt-4o-mini"
                        },
                    )
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Model") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL (supports Groq / OpenRouter / Ollama)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key (stored encrypted in Android Keystore)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Runs 100% offline using the built-in English, Hinglish, and Hindi intent engine. Zero data leaves your phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SkydiveColors.TextSecondary,
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        onSaveProvider(selectedProvider, model, baseUrl, apiKey)
                        testStatus = "Saved."
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SkydiveColors.SkyAccent,
                        contentColor = SkydiveColors.Background,
                    ),
                ) {
                    Text("Save")
                }
                OutlinedButton(
                    enabled = !testing,
                    onClick = {
                        testing = true
                        testStatus = "Testing…"
                        onSaveProvider(selectedProvider, model, baseUrl, apiKey)
                        val cfg = settings.copy(
                            provider = selectedProvider,
                            model = model,
                            baseUrl = baseUrl,
                        ).toLlmConfig(apiKey)
                        scope.launch {
                            val result = llmClient.testConnection(cfg)
                            testStatus = result.fold(
                                onSuccess = { "✓ $it" },
                                onFailure = { "✕ ${it.message ?: "Failed"}" },
                            )
                            testing = false
                        }
                    },
                ) {
                    Text(if (testing) "Testing…" else "Test Connection")
                }
            }
            if (testStatus.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = testStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        testStatus.startsWith("✓") || testStatus == "Saved." -> SkydiveColors.Emerald
                        testStatus.startsWith("✕") -> SkydiveColors.Coral
                        else -> SkydiveColors.TextSecondary
                    },
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Voice & Hinglish Card
        SectionCard(title = "Voice & Language") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LanguageMode.values().forEach { mode ->
                    ChoiceChip(
                        label = mode.displayName,
                        selected = settings.languageMode == mode,
                        onClick = { onSaveLanguage(mode) },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            ToggleRow(
                title = "Speak replies aloud",
                subtitle = "Auto-selects Hindi voice for Devanagari and Indian English for Hinglish.",
                checked = settings.speakReplies,
                onCheckedChange = onSaveSpeakReplies,
            )
            Spacer(Modifier.height(8.dp))
            ToggleRow(
                title = "Hands-free continuous voice",
                subtitle = "Automatically listens again after each reply and accepts voice confirmations (\"yes allow\" / \"cancel\").",
                checked = settings.continuousVoice,
                onCheckedChange = onSaveContinuousVoice,
            )
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = { onTestVoice(settings.languageMode) }) {
                Text("Test Voice")
            }
        }

        Spacer(Modifier.height(14.dp))

        // Safety Controls Card
        SectionCard(title = "Safety Guardrails") {
            ToggleRow(
                title = "Confirm every UI tap & type",
                subtitle = "When off, Skydive still pauses before payments, deletes, messages, permissions, and suspicious screens.",
                checked = settings.confirmEveryUiAction,
                onCheckedChange = onSaveConfirmAll,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Max AI steps per task: ${settings.maxSteps}",
                style = MaterialTheme.typography.bodySmall,
                color = SkydiveColors.TextPrimary,
            )
            Slider(
                value = settings.maxSteps.toFloat(),
                onValueChange = { onSaveMaxSteps(it.roundToInt()) },
                valueRange = 2f..20f,
                steps = 17,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Floating bubble auto-stop: ${settings.sessionMinutes} min",
                style = MaterialTheme.typography.bodySmall,
                color = SkydiveColors.TextPrimary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                listOf(2, 5, 10, 15).forEach { mins ->
                    ChoiceChip(
                        label = "${mins}m",
                        selected = settings.sessionMinutes == mins,
                        onClick = { onSaveSessionMinutes(mins) },
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SkydiveColors.Surface)
            .border(1.dp, SkydiveColors.Border, RoundedCornerShape(18.dp))
            .padding(16.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = SkydiveColors.TextPrimary,
        )
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) SkydiveColors.SkyAccent else SkydiveColors.SurfaceElevated)
            .border(
                1.dp,
                if (selected) SkydiveColors.SkyAccent else SkydiveColors.Border,
                RoundedCornerShape(999.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) SkydiveColors.Background else SkydiveColors.TextPrimary,
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = SkydiveColors.TextPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = SkydiveColors.TextSecondary,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
