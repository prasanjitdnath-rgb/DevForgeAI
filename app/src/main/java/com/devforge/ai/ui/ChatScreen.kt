package com.devforge.ai.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devforge.ai.ChatViewModel
import com.devforge.ai.UiState
import com.devforge.ai.data.ChatMessage
import com.devforge.ai.data.Conversation
import com.devforge.ai.data.Role
import com.devforge.ai.data.Screen
import com.devforge.ai.data.StackMode
import kotlinx.coroutines.launch

private val ZIP_MARKER = Regex("""\[\[zip:([^\]]+)]]""")

private val QUICK_ACTIONS = listOf(
    "Explain" to "Explain this code step by step:\n\n",
    "Debug" to "Find and fix the bug in this code:\n\n",
    "Refactor" to "Refactor this code for readability and performance:\n\n",
    "Tests" to "Write unit tests for this code:\n\n",
    "Optimize" to "Optimize this for speed and memory:\n\n"
)

@Composable
fun ChatScreen(vm: ChatViewModel, ui: UiState) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var input by rememberSaveable { mutableStateOf("") }
    val conv = ui.current
    val busy = ui.generating || ui.loadingModel || ui.transfer != null

    val view = LocalView.current
    SideEffect { view.keepScreenOn = busy }
    val context = LocalContext.current
    var showProject by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(drawerContainerColor = Dev.Panel, modifier = Modifier.width(300.dp)) {
                DrawerContent(
                    ui = ui,
                    onNewChat = { vm.newChat(); scope.launch { drawerState.close() } },
                    onOpen = { vm.openChat(it); scope.launch { drawerState.close() } },
                    onDelete = { vm.deleteChat(it) },
                    onModels = { vm.navigate(Screen.MODELS); scope.launch { drawerState.close() } },
                    onSettings = { vm.navigate(Screen.SETTINGS); scope.launch { drawerState.close() } }
                )
            }
        }
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Dev.Bg)
                .systemBarsPadding()
                .imePadding()
        ) {
            TopBar(
                ui = ui,
                onMenu = { scope.launch { drawerState.open() } },
                onNewChat = { vm.newChat() },
                onModel = { vm.navigate(Screen.MODELS) }
            )
            ModeRow(selected = conv.mode, enabled = !ui.generating, onSelect = { vm.setMode(it) })
            ui.error?.let { ErrorBanner(it) { vm.dismissError() } }
            ui.notice?.let { NoticeBanner(it) { vm.dismissNotice() } }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (conv.messages.isEmpty()) {
                    EmptyState(
                        ui = ui,
                        onOpenModels = { vm.navigate(Screen.MODELS) },
                        onPick = { input = it }
                    )
                } else {
                    MessageList(
                        ui = ui,
                        onSaveZip = { vm.saveZipToDownloads(it) },
                        onShareZip = { shareZip(context, vm.projectFile(it)) }
                    )
                }
            }

            InputBar(
                value = input,
                onValueChange = { input = it },
                generating = ui.generating,
                loading = ui.loadingModel,
                onQuick = { prefix -> input = prefix + input },
                onSend = {
                    vm.send(input)
                    input = ""
                },
                onStop = { vm.stop() },
                onBuildProject = { showProject = true }
            )
        }
    }

    if (showProject) {
        ProjectDialog(
            modelReady = ui.modelReady,
            onDismiss = { showProject = false },
            onStart = { description, stack ->
                showProject = false
                vm.buildProject(description, stack)
            }
        )
    }
}

// ------------------------------------------------------------------ top area

@Composable
private fun TopBar(ui: UiState, onMenu: () -> Unit, onNewChat: () -> Unit, onModel: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onMenu) { Icon(Icons.Default.Menu, "Menu", tint = Dev.Text) }
        Column(Modifier.weight(1f)) {
            Text("DevForge AI", color = Dev.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Row(
                Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onModel),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val dot = when {
                    ui.loadingModel -> Dev.Warn
                    ui.loadedModel != null -> Dev.Accent
                    else -> Dev.Danger
                }
                Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = when {
                        ui.loadingModel -> "Loading model…"
                        ui.loadedModel != null -> ui.loadedModel ?: ""
                        else -> "No model loaded — tap to choose"
                    },
                    color = Dev.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(onClick = onNewChat, enabled = !ui.generating) {
            Icon(Icons.Default.Add, "New chat", tint = if (ui.generating) Dev.Muted else Dev.Text)
        }
    }
}

@Composable
private fun ModeRow(selected: String, enabled: Boolean, onSelect: (StackMode) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(StackMode.entries.toList()) { mode ->
            val on = mode.id == selected
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) Dev.AccentDim else Dev.Panel)
                    .border(1.dp, if (on) Dev.Accent else Dev.Border, RoundedCornerShape(50))
                    .clickable(enabled = enabled) { onSelect(mode) }
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    mode.label,
                    color = if (on) Dev.Accent else Dev.Muted,
                    fontSize = 13.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
private fun ErrorBanner(message: String, onClose: () -> Unit) {
    Surface(
        color = Color(0xFF3D1B1B),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Dev.Danger),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, color = Color(0xFFFFB4AB), fontSize = 13.sp, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Dismiss", tint = Color(0xFFFFB4AB)) }
        }
    }
}

@Composable
private fun NoticeBanner(message: String, onClose: () -> Unit) {
    Surface(
        color = Color(0xFF12301F),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Dev.Accent),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, color = Dev.Accent, fontSize = 13.sp, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Dismiss", tint = Dev.Accent) }
        }
    }
}

// ------------------------------------------------------------------ messages

@Composable
private fun MessageList(ui: UiState, onSaveZip: (String) -> Unit, onShareZip: (String) -> Unit) {
    val messages = ui.current.messages
    val reversed = remember(messages) { messages.asReversed() }
    val lastId = messages.lastOrNull()?.id
    LazyColumn(
        reverseLayout = true,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(reversed, key = { it.id }) { m ->
            MessageItem(
                m, streaming = ui.generating && m.id == lastId,
                speed = if (m.id == lastId) ui.speed else null,
                onSaveZip = onSaveZip, onShareZip = onShareZip
            )
        }
    }
}

@Composable
private fun MessageItem(
    m: ChatMessage, streaming: Boolean, speed: String?,
    onSaveZip: (String) -> Unit, onShareZip: (String) -> Unit
) {
    val context = LocalContext.current
    val zipName = remember(m.content) { ZIP_MARKER.find(m.content)?.groupValues?.get(1) }
    val shown = remember(m.content) { ZIP_MARKER.replace(m.content, "").trimEnd() }
    if (m.role == Role.USER) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Surface(
                color = Dev.Panel2,
                shape = RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp),
                modifier = Modifier.widthIn(max = 330.dp)
            ) {
                SelectionContainer {
                    Text(
                        m.content, color = Dev.Text, fontSize = 15.sp, lineHeight = 22.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    } else {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(Dev.Accent))
                Spacer(Modifier.width(6.dp))
                Text("DevForge", color = Dev.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(6.dp))
            if (m.content.isEmpty()) {
                Thinking()
            } else {
                SelectionContainer {
                    MarkdownContent(if (streaming) shown + " ▍" else shown)
                }
            }
            if (zipName != null && !streaming) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onSaveZip(zipName) },
                        colors = ButtonDefaults.buttonColors(containerColor = Dev.Accent, contentColor = Dev.Bg)
                    ) { Text("Save ZIP to Downloads") }
                    OutlinedButton(onClick = { onShareZip(zipName) }) { Text("Share ZIP") }
                }
            }
            if (!streaming && m.content.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = { copyToClipboard(context, shown) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) { Text("Copy", color = Dev.Muted, fontSize = 12.sp) }
                    TextButton(
                        onClick = { shareText(context, shown) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) { Text("Share", color = Dev.Muted, fontSize = 12.sp) }
                    if (speed != null) {
                        Spacer(Modifier.weight(1f))
                        Text(speed, color = Dev.Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }
}

@Composable
private fun Thinking() {
    val t = rememberInfiniteTransition(label = "thinking")
    val a by t.animateFloat(
        initialValue = 0.25f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "alpha"
    )
    Text("Thinking…", color = Dev.Muted.copy(alpha = a), fontSize = 14.sp)
}

@Composable
private fun EmptyState(ui: UiState, onOpenModels: () -> Unit, onPick: (String) -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("</>", color = Dev.Accent, fontSize = 42.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Spacer(Modifier.height(4.dp))
            Text("DevForge AI", color = Dev.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Private coding assistant · runs 100% offline", color = Dev.Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            if (!ui.modelReady) {
                Button(
                    onClick = onOpenModels,
                    enabled = !ui.loadingModel,
                    colors = ButtonDefaults.buttonColors(containerColor = Dev.Accent, contentColor = Dev.Bg)
                ) { Text(if (ui.models.isEmpty()) "Get a model" else "Load a model") }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Download or import a .gguf model once. After that everything works without internet.",
                    color = Dev.Muted, fontSize = 13.sp, textAlign = TextAlign.Center
                )
            } else {
                StackMode.from(ui.current.mode).suggestions.forEach { s ->
                    Surface(
                        color = Dev.Panel, shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Dev.Border),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp).clickable { onPick(s) }
                    ) {
                        Text(s, color = Dev.Text, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(14.dp))
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ input

@Composable
private fun InputBar(
    value: String,
    onValueChange: (String) -> Unit,
    generating: Boolean,
    loading: Boolean,
    onQuick: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onBuildProject: () -> Unit
) {
    Column(Modifier.fillMaxWidth().background(Dev.Bg).padding(horizontal = 10.dp, vertical = 6.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
            item {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Dev.AccentDim)
                        .border(1.dp, Dev.Accent, RoundedCornerShape(8.dp))
                        .clickable(enabled = !generating, onClick = onBuildProject)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) { Text("🛠 Build project → ZIP", color = Dev.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
            }
            items(QUICK_ACTIONS) { (label, prefix) ->
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Dev.Panel)
                        .border(1.dp, Dev.Border, RoundedCornerShape(8.dp))
                        .clickable(enabled = !generating) { onQuick(prefix) }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) { Text(label, color = Dev.Muted, fontSize = 12.sp) }
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Ask about your code…", color = Dev.Muted) },
                maxLines = 6,
                shape = RoundedCornerShape(22.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Dev.Text,
                    unfocusedTextColor = Dev.Text,
                    focusedBorderColor = Dev.Accent,
                    unfocusedBorderColor = Dev.Border,
                    focusedContainerColor = Dev.Panel,
                    unfocusedContainerColor = Dev.Panel,
                    cursorColor = Dev.Accent
                )
            )
            Spacer(Modifier.width(8.dp))
            val canSend = value.isNotBlank() && !loading
            Box(
                Modifier
                    .padding(bottom = 4.dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            generating -> Dev.Danger
                            canSend -> Dev.Accent
                            else -> Dev.Panel2
                        }
                    )
                    .clickable(enabled = generating || canSend) { if (generating) onStop() else onSend() },
                contentAlignment = Alignment.Center
            ) {
                if (generating) {
                    Box(Modifier.size(16.dp).background(Color.White, RoundedCornerShape(3.dp)))
                } else {
                    Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = if (canSend) Dev.Bg else Dev.Muted)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ drawer

@Composable
private fun DrawerContent(
    ui: UiState,
    onNewChat: () -> Unit,
    onOpen: (Conversation) -> Unit,
    onDelete: (String) -> Unit,
    onModels: () -> Unit,
    onSettings: () -> Unit
) {
    Column(Modifier.fillMaxHeight().systemBarsPadding()) {
        Text(
            "DevForge AI", color = Dev.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 12.dp)
        )
        Button(
            onClick = onNewChat,
            enabled = !ui.generating,
            colors = ButtonDefaults.buttonColors(containerColor = Dev.Accent, contentColor = Dev.Bg),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        ) {
            Icon(Icons.Default.Add, null)
            Spacer(Modifier.width(8.dp))
            Text("New chat")
        }
        Text(
            "HISTORY", color = Dev.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp)
        )
        LazyColumn(Modifier.weight(1f)) {
            if (ui.conversations.isEmpty()) {
                item {
                    Text(
                        "No saved chats yet", color = Dev.Muted, fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                    )
                }
            }
            items(ui.conversations, key = { it.id }) { c ->
                val selected = c.id == ui.current.id
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (selected) Dev.AccentDim else Color.Transparent)
                        .clickable { onOpen(c) }
                        .padding(start = 20.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(c.title, color = Dev.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            StackMode.from(c.mode).label + " · " + c.messages.size + " messages",
                            color = Dev.Muted, fontSize = 11.sp
                        )
                    }
                    IconButton(onClick = { onDelete(c.id) }, enabled = !ui.generating) {
                        Icon(Icons.Default.Delete, "Delete chat", tint = Dev.Muted)
                    }
                }
            }
        }
        HorizontalDivider(color = Dev.Border)
        DrawerItem("Models", { Icon(Icons.Default.Build, null, tint = Dev.Text) }, onModels)
        DrawerItem("Settings", { Icon(Icons.Default.Settings, null, tint = Dev.Text) }, onSettings)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun DrawerItem(label: String, icon: @Composable () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon()
        Spacer(Modifier.width(14.dp))
        Text(label, color = Dev.Text, fontSize = 15.sp)
    }
}
