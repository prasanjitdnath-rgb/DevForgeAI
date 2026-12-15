package com.devforge.ai

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devforge.ai.ui.copyToClipboard
import com.devforge.ai.ui.shareText
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.devforge.ai.data.Screen
import com.devforge.ai.ui.ChatScreen
import com.devforge.ai.ui.Dev
import com.devforge.ai.ui.DevForgeTheme
import com.devforge.ai.ui.ModelsScreen
import com.devforge.ai.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            DevForgeTheme {
                Surface(Modifier.fillMaxSize(), color = Dev.Bg, contentColor = Dev.Text) {
                    val context = LocalContext.current
                    var crash by remember { mutableStateOf(CrashLog.read(context)) }
                    val vm: ChatViewModel = viewModel()
                    val ui by vm.ui.collectAsStateWithLifecycle()
                    BackHandler(enabled = ui.screen != Screen.CHAT) { vm.navigate(Screen.CHAT) }
                    when (ui.screen) {
                        Screen.CHAT -> ChatScreen(vm, ui)
                        Screen.MODELS -> ModelsScreen(vm, ui)
                        Screen.SETTINGS -> SettingsScreen(vm, ui)
                    }
                    crash?.let { trace ->
                        AlertDialog(
                            onDismissRequest = { CrashLog.clear(context); crash = null },
                            containerColor = Dev.Panel,
                            title = { Text("The app crashed last time", color = Dev.Text) },
                            text = {
                                Column(Modifier.verticalScroll(rememberScrollState())) {
                                    Text(
                                        "Copy this report and send it to get the problem fixed:",
                                        color = Dev.Muted, fontSize = 13.sp
                                    )
                                    Text(
                                        trace.take(3500), color = Dev.Text, fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace, lineHeight = 14.sp,
                                        modifier = Modifier.padding(top = 8.dp)
                                    )
                                }
                            },
                            confirmButton = {
                                Row {
                                    TextButton(onClick = { copyToClipboard(context, trace) }) { Text("Copy") }
                                    TextButton(onClick = { shareText(context, trace) }) { Text("Share") }
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { CrashLog.clear(context); crash = null }) { Text("Close") }
                            }
                        )
                    }
                }
            }
        }
    }
}
