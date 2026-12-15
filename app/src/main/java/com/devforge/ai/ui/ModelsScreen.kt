package com.devforge.ai.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devforge.ai.ChatViewModel
import com.devforge.ai.UiState
import com.devforge.ai.data.Catalog
import com.devforge.ai.data.MemoryLogic
import com.devforge.ai.data.ModelEntry
import com.devforge.ai.data.Screen
import com.devforge.ai.data.Transfer
import com.devforge.ai.data.formatBytes

@Composable
fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Dev.Text) }
        Text(title, color = Dev.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text.uppercase(), color = Dev.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp)
    )
}

@Composable
fun Pill(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .clip(shape)
            .background(if (selected) Dev.AccentDim else Dev.Panel)
            .border(1.dp, if (selected) Dev.Accent else Dev.Border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            label,
            color = if (selected) Dev.Accent else Dev.Muted,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
fun fitColor(level: Int): androidx.compose.ui.graphics.Color = when (level) {
    0 -> Dev.Accent
    1, 2 -> Dev.Warn
    else -> Dev.Danger
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        color = Dev.Panel, shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Dev.Border), modifier = modifier.fillMaxWidth()
    ) { content() }
}

@Composable
fun ModelsScreen(vm: ChatViewModel, ui: UiState) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importModel(uri)
    }
    var url by rememberSaveable { mutableStateOf("") }
    var toDelete by remember { mutableStateOf<ModelEntry?>(null) }
    val busy = ui.transfer != null

    Column(Modifier.fillMaxSize().background(Dev.Bg).systemBarsPadding()) {
        ScreenHeader("Models") { vm.navigate(Screen.CHAT) }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Card {
                    Text(
                        "Chatting is 100% offline. The internet is used only when you tap Download. " +
                            "Models are stored privately inside this app.",
                        color = Dev.Muted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(14.dp)
                    )
                }
            }
            item {
                Card {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            "This phone: ${formatBytes(ui.ramTotal)} RAM · ${formatBytes(ui.ramFree)} free",
                            color = Dev.Text, fontSize = 13.sp, fontFamily = FontFamily.Monospace
                        )
                        Text(
                            ui.activeProfile?.let { "Active memory profile: ${it.label} (context ${it.ctx} tokens)" }
                                ?: "Memory profile: ${com.devforge.ai.data.MemoryProfile.from(ui.settings.profile).label} — chosen when you load a model",
                            color = Dev.Muted, fontSize = 12.sp
                        )
                        Text(
                            "Bigger models than your RAM can still run: pick a compressed (Q3 / IQ2) model and the Low memory or Extreme profile in Settings. It gets slower, not impossible.",
                            color = Dev.Muted, fontSize = 12.sp, lineHeight = 18.sp,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }
            if (ui.loadingModel) {
                item {
                    Card {
                        Column(Modifier.padding(14.dp)) {
                            Text("Loading model into memory…", color = Dev.Text, fontSize = 14.sp)
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(), color = Dev.Accent, trackColor = Dev.Border
                            )
                        }
                    }
                }
            }
            ui.transfer?.let { t -> item { TransferCard(t) { vm.cancelTransfer() } } }

            item { SectionTitle("Installed models") }
            if (ui.models.isEmpty()) {
                item { Text("No models yet. Add one below.", color = Dev.Muted, fontSize = 13.sp) }
            }
            items(ui.models, key = { it.name }) { m ->
                val loaded = ui.loadedModel == m.name
                Card {
                    Column(Modifier.padding(14.dp)) {
                        Text(m.name, color = Dev.Text, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                        val fit = MemoryLogic.fit(m.sizeBytes, ui.ramTotal)
                        Row {
                            Text(formatBytes(m.sizeBytes) + " · ", color = Dev.Muted, fontSize = 12.sp)
                            Text(fit.label, color = fitColor(fit.level), fontSize = 12.sp)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (loaded) {
                                Text("● Loaded", color = Dev.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.width(8.dp))
                                TextButton(onClick = { vm.unloadModel() }, enabled = !ui.generating) { Text("Unload") }
                            } else {
                                Button(
                                    onClick = { vm.loadModel(m) },
                                    enabled = !ui.loadingModel && !ui.generating,
                                    colors = ButtonDefaults.buttonColors(containerColor = Dev.Accent, contentColor = Dev.Bg)
                                ) { Text("Load") }
                            }
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { toDelete = m }) {
                                Icon(Icons.Default.Delete, "Delete model", tint = Dev.Muted)
                            }
                        }
                    }
                }
            }

            item { SectionTitle("Add a model") }
            item {
                Card {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { picker.launch(arrayOf("*/*")) },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Import .gguf from phone storage") }
                        OutlinedTextField(
                            value = url,
                            onValueChange = { url = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Direct link to a .gguf file") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Dev.Text, unfocusedTextColor = Dev.Text,
                                focusedBorderColor = Dev.Accent, unfocusedBorderColor = Dev.Border,
                                focusedLabelColor = Dev.Accent, unfocusedLabelColor = Dev.Muted,
                                cursorColor = Dev.Accent
                            )
                        )
                        Button(
                            onClick = { vm.downloadModel(url); url = "" },
                            enabled = !busy && url.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = Dev.Accent, contentColor = Dev.Bg),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Download") }
                    }
                }
            }

            item { SectionTitle("Recommended · uncensored coding models") }
            items(Catalog.models, key = { it.fileName }) { c ->
                val have = ui.models.any { it.name == c.fileName }
                Card {
                    Column(Modifier.padding(14.dp)) {
                        Text(c.title, color = Dev.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(c.note, color = Dev.Muted, fontSize = 13.sp, lineHeight = 19.sp)
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val fit = MemoryLogic.fit(c.approxBytes, ui.ramTotal)
                            Column {
                                Text(c.sizeLabel, color = Dev.Muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                                Text(fit.label, color = fitColor(fit.level), fontSize = 12.sp)
                            }
                            Spacer(Modifier.weight(1f))
                            if (have) {
                                Text("Installed ✓", color = Dev.Accent, fontSize = 13.sp)
                            } else {
                                Button(
                                    onClick = { vm.downloadModel(c.url, c.fileName) },
                                    enabled = !busy,
                                    colors = ButtonDefaults.buttonColors(containerColor = Dev.Accent, contentColor = Dev.Bg)
                                ) { Text("Download") }
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    "Tip: the model must fit in free RAM. About 6 GB RAM → 3B models, 12 GB+ → 7B models. " +
                        "Any other GGUF model (Llama, Gemma, Phi, Mistral, DeepSeek…) also works.",
                    color = Dev.Muted, fontSize = 12.sp, lineHeight = 18.sp
                )
            }
        }
    }

    toDelete?.let { m ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            containerColor = Dev.Panel,
            title = { Text("Delete model?", color = Dev.Text) },
            text = { Text("${m.name} (${formatBytes(m.sizeBytes)}) will be removed from this device.", color = Dev.Muted) },
            confirmButton = {
                TextButton(onClick = { vm.deleteModel(m); toDelete = null }) { Text("Delete", color = Dev.Danger) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun TransferCard(t: Transfer, onCancel: () -> Unit) {
    Card {
        Column(Modifier.padding(14.dp)) {
            Text(t.label, color = Dev.Text, fontSize = 13.sp, maxLines = 2)
            Spacer(Modifier.height(8.dp))
            if (t.total > 0) {
                LinearProgressIndicator(
                    progress = { (t.done.toFloat() / t.total.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(), color = Dev.Accent, trackColor = Dev.Border
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Dev.Accent, trackColor = Dev.Border)
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val pct = if (t.total > 0) " (${(t.done * 100 / t.total)}%)" else ""
                Text(
                    formatBytes(t.done) + (if (t.total > 0) " / " + formatBytes(t.total) else "") + pct,
                    color = Dev.Muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onCancel) { Text("Cancel", color = Dev.Danger) }
            }
        }
    }
}
