package com.devforge.ai

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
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
                    val vm: ChatViewModel = viewModel()
                    val ui by vm.ui.collectAsStateWithLifecycle()
                    BackHandler(enabled = ui.screen != Screen.CHAT) { vm.navigate(Screen.CHAT) }
                    when (ui.screen) {
                        Screen.CHAT -> ChatScreen(vm, ui)
                        Screen.MODELS -> ModelsScreen(vm, ui)
                        Screen.SETTINGS -> SettingsScreen(vm, ui)
                    }
                }
            }
        }
    }
}
