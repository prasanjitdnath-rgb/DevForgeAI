package com.devforge.ai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devforge.ai.ChatViewModel
import com.devforge.ai.UiState
import com.devforge.ai.data.MemoryProfile
import com.devforge.ai.data.Screen
import com.devforge.ai.data.formatBytes
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(vm: ChatViewModel, ui: UiState) {
    val s = ui.settings
    var confirmClear by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Dev.Bg).systemBarsPadding()) {
        ScreenHeader("Settings") { vm.navigate(Screen.CHAT) }
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionTitle("Memory & speed")
            Card {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "This phone: ${formatBytes(ui.ramTotal)} RAM · ${formatBytes(ui.ramFree)} free",
                        color = Dev.Text, fontSize = 13.sp, fontFamily = FontFamily.Monospace
                    )
                    Text("Memory profile", color = Dev.Text, fontSize = 13.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MemoryProfile.entries.forEach { p ->
                            Pill(p.label, s.profile == p.id) { vm.updateSettings(s.copy(profile = p.id)) }
                        }
                    }
                    Text(MemoryProfile.from(s.profile).blurb, color = Dev.Muted, fontSize = 12.sp, lineHeight = 18.sp)
                    ui.activeProfile?.let {
                        Text(
                            "Loaded model uses: ${it.label} · context ${it.ctx} tokens",
                            color = Dev.Accent, fontSize = 12.sp, fontFamily = FontFamily.Monospace
                        )
                    }
                    Text("CPU threads", color = Dev.Text, fontSize = 13.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "Auto", 2 to "2", 3 to "3", 4 to "4", 6 to "6").forEach { (n, label) ->
                            Pill(label, s.threads == n) { vm.updateSettings(s.copy(threads = n)) }
                        }
                    }
                    Text(
                        "Changes apply the next time a model is loaded. Fewer threads = cooler phone, more = faster.",
                        color = Dev.Muted, fontSize = 12.sp, lineHeight = 18.sp
                    )
                    if (ui.loadedModel != null) {
                        OutlinedButton(
                            onClick = { vm.reloadModel(); vm.navigate(Screen.CHAT) },
                            enabled = !ui.generating && !ui.loadingModel,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Reload model to apply") }
                    }
                }
            }

            SectionTitle("Generation")
            Card {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SliderRow(
                        "Temperature (lower = more precise code)",
                        String.format(Locale.US, "%.2f", s.temperature), s.temperature, 0f..1.5f
                    ) { vm.updateSettings(s.copy(temperature = (it * 20).roundToInt() / 20f)) }
                    SliderRow(
                        "Top-p", String.format(Locale.US, "%.2f", s.topP), s.topP, 0.1f..1f
                    ) { vm.updateSettings(s.copy(topP = (it * 20).roundToInt() / 20f)) }
                    SliderRow(
                        "Top-k", s.topK.toString(), s.topK.toFloat(), 1f..100f
                    ) { vm.updateSettings(s.copy(topK = it.roundToInt())) }
                    SliderRow(
                        "Max reply length (tokens)", s.maxTokens.toString(), s.maxTokens.toFloat(), 256f..4096f, 14
                    ) { vm.updateSettings(s.copy(maxTokens = (it / 256f).roundToInt() * 256)) }
                }
            }

            SectionTitle("Custom instructions")
            Card {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        "Added to the system prompt of every chat (coding style, preferred libraries, language…).",
                        color = Dev.Muted, fontSize = 12.sp, lineHeight = 18.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = s.customPrompt,
                        onValueChange = { vm.updateSettings(s.copy(customPrompt = it)) },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        maxLines = 8,
                        placeholder = { Text("e.g. Use Kotlin + Jetpack Compose, 4-space indentation, add KDoc.", color = Dev.Muted) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Dev.Text, unfocusedTextColor = Dev.Text,
                            focusedBorderColor = Dev.Accent, unfocusedBorderColor = Dev.Border,
                            cursorColor = Dev.Accent
                        )
                    )
                }
            }

            SectionTitle("App")
            Card {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Load last model on start", color = Dev.Text, fontSize = 14.sp)
                            Text("Skips the model picker next time", color = Dev.Muted, fontSize = 12.sp)
                        }
                        Switch(
                            checked = s.autoLoadLastModel,
                            onCheckedChange = { vm.updateSettings(s.copy(autoLoadLastModel = it)) },
                            colors = SwitchDefaults.colors(checkedTrackColor = Dev.Accent, checkedThumbColor = Dev.Bg)
                        )
                    }
                    OutlinedButton(onClick = { confirmClear = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Delete all chat history", color = Dev.Danger)
                    }
                }
            }

            SectionTitle("About")
            Card {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("DevForge AI 1.1.0", color = Dev.Text, fontSize = 14.sp)
                    Text(
                        "Engine: llama.cpp b13264 · CPU inference · memory profiles 1K–8K context",
                        color = Dev.Muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace
                    )
                    Text(
                        "The app adds no content filter. Behaviour depends entirely on the GGUF model you load.",
                        color = Dev.Muted, fontSize = 12.sp, lineHeight = 18.sp
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = Dev.Panel,
            title = { Text("Delete all chats?", color = Dev.Text) },
            text = { Text("This cannot be undone.", color = Dev.Muted) },
            confirmButton = {
                TextButton(onClick = { vm.clearAllChats(); confirmClear = false }) { Text("Delete", color = Dev.Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SliderRow(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onChange: (Float) -> Unit
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Dev.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(valueText, color = Dev.Accent, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = Dev.Accent, activeTrackColor = Dev.Accent, inactiveTrackColor = Dev.Border
            )
        )
    }
}
