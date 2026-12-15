package com.devforge.ai.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import java.io.File

/** "IDE dark" palette. */
object Dev {
    val Bg = Color(0xFF0D1117)
    val Panel = Color(0xFF161B22)
    val Panel2 = Color(0xFF1C2330)
    val CodeBg = Color(0xFF0A0E13)
    val Border = Color(0xFF2A3342)
    val Text = Color(0xFFE6EDF3)
    val Muted = Color(0xFF8B98A9)
    val Accent = Color(0xFF3FB68B)
    val AccentDim = Color(0x333FB68B)
    val Blue = Color(0xFF58A6FF)
    val Danger = Color(0xFFF85149)
    val Warn = Color(0xFFE3B341)
}

@Composable
fun DevForgeTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = Dev.Accent,
        onPrimary = Color(0xFF04110B),
        secondary = Dev.Blue,
        onSecondary = Color.Black,
        background = Dev.Bg,
        onBackground = Dev.Text,
        surface = Dev.Panel,
        onSurface = Dev.Text,
        surfaceVariant = Dev.Panel2,
        onSurfaceVariant = Dev.Muted,
        outline = Dev.Border,
        outlineVariant = Dev.Border,
        error = Dev.Danger
    )
    MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
}

fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("DevForge", text))
}

fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    val chooser = Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(chooser)
}

fun shareZip(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/zip"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("project", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(send, "Share project ZIP")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(chooser)
}
