package com.devforge.ai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

// ------------------------------------------------------------------ parsing

sealed interface Block {
    data class Prose(val text: String) : Block
    data class Code(val lang: String, val code: String) : Block
}

fun parseBlocks(src: String): List<Block> {
    val out = mutableListOf<Block>()
    val lines = src.split("\n")
    val prose = StringBuilder()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        if (line.trimStart().startsWith("```")) {
            if (prose.isNotBlank()) out += Block.Prose(prose.toString().trim('\n'))
            prose.setLength(0)
            val lang = line.trimStart().removePrefix("```").trim()
            val code = StringBuilder()
            i++
            while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                code.append(lines[i]).append('\n')
                i++
            }
            out += Block.Code(lang, code.toString().trimEnd('\n'))
            i++ // skip the closing fence (if any)
        } else {
            prose.append(line).append('\n')
            i++
        }
    }
    if (prose.isNotBlank()) out += Block.Prose(prose.toString().trim('\n'))
    return out
}

// ------------------------------------------------------------------ syntax highlighting

private val C_COMMENT = Color(0xFF6E7F8D)
private val C_STRING = Color(0xFFA5D6A7)
private val C_NUMBER = Color(0xFF79C0FF)
private val C_KEYWORD = Color(0xFFFF7B72)
private val C_FUNC = Color(0xFFD2A8FF)
private val C_TYPE = Color(0xFFFFA657)
private val C_VAR = Color(0xFF79C0FF)

private val KEYWORDS = setOf(
    "fun", "val", "var", "class", "object", "interface", "return", "if", "else", "for", "while", "when",
    "import", "package", "private", "public", "protected", "static", "void", "int", "bool", "boolean",
    "const", "let", "function", "async", "await", "new", "try", "catch", "finally", "throw", "extends",
    "implements", "namespace", "using", "use", "echo", "foreach", "null", "true", "false", "this", "self",
    "def", "from", "export", "default", "type", "enum", "override", "suspend", "data", "sealed", "abstract",
    "final", "readonly", "struct", "switch", "case", "break", "continue", "do", "in", "is", "as", "throws",
    "string", "float", "double", "long", "char", "var", "fn", "pub", "mut", "impl", "trait", "match",
    "select", "insert", "update", "delete", "where", "join", "create", "table", "into", "values", "set",
    "order", "by", "group", "limit", "and", "or", "not", "on", "alter", "drop", "index", "primary", "key",
    "foreign", "references", "left", "right", "inner", "outer", "having", "distinct", "union", "begin", "end"
)

private val TOKEN = Regex(
    """(//[^\n]*|--[^\n]*|/\*[\s\S]*?(?:\*/|$)|(?:^|[ \t])#[^\n]*)|""" +
        """("(?:\\.|[^"\\\n])*"?|'(?:\\.|[^'\\\n])*'?|`(?:\\.|[^`\\])*`?)|""" +
        """(\b\d[\d_]*(?:\.\d+)?\b)|""" +
        """([A-Za-z_\$][A-Za-z0-9_\$]*)""",
    RegexOption.MULTILINE
)

private fun identColor(t: String, src: String, end: Int): Color? {
    if (t.lowercase() in KEYWORDS) return C_KEYWORD
    var i = end
    while (i < src.length && src[i] == ' ') i++
    if (i < src.length && src[i] == '(') return C_FUNC
    if (t[0] == '$') return C_VAR
    if (t[0].isUpperCase()) return C_TYPE
    return null
}

fun highlight(code: String): AnnotatedString = buildAnnotatedString {
    var last = 0
    for (m in TOKEN.findAll(code)) {
        if (m.range.first > last) append(code.substring(last, m.range.first))
        val t = m.value
        val color: Color? = when {
            m.groups[1] != null -> C_COMMENT
            m.groups[2] != null -> C_STRING
            m.groups[3] != null -> C_NUMBER
            else -> identColor(t, code, m.range.last + 1)
        }
        if (color != null) {
            withStyle(SpanStyle(color = color)) { append(t) }
        } else {
            append(t)
        }
        last = m.range.last + 1
    }
    if (last < code.length) append(code.substring(last))
}

// ------------------------------------------------------------------ inline markdown

private fun styled(text: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        if (text.startsWith("`", i)) {
            val end = text.indexOf('`', i + 1)
            if (end > i) {
                withStyle(
                    SpanStyle(fontFamily = FontFamily.Monospace, background = Dev.Panel2, color = C_TYPE)
                ) { append(text.substring(i + 1, end)) }
                i = end + 1
                continue
            }
        }
        if (text.startsWith("**", i)) {
            val end = text.indexOf("**", i + 2)
            if (end > i) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(i + 2, end)) }
                i = end + 2
                continue
            }
        }
        append(text[i])
        i++
    }
}

// ------------------------------------------------------------------ composables

@Composable
fun MarkdownContent(text: String, modifier: Modifier = Modifier) {
    val blocks = remember(text) { parseBlocks(text) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        blocks.forEach { b ->
            when (b) {
                is Block.Code -> CodeBlock(b.lang, b.code)
                is Block.Prose -> ProseBlock(b.text)
            }
        }
    }
}

@Composable
private fun ProseBlock(text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        text.split("\n").forEach { raw ->
            val line = raw.trimEnd()
            val trimmed = line.trimStart()
            when {
                line.isBlank() -> Spacer(Modifier.height(4.dp))
                trimmed == "---" || trimmed == "***" -> HorizontalDivider(color = Dev.Border)
                line.startsWith("### ") -> Text(
                    styled(line.removePrefix("### ")), color = Dev.Text,
                    fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 22.sp
                )
                line.startsWith("## ") -> Text(
                    styled(line.removePrefix("## ")), color = Dev.Text,
                    fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 24.sp
                )
                line.startsWith("# ") -> Text(
                    styled(line.removePrefix("# ")), color = Dev.Text,
                    fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 26.sp
                )
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    val indent = line.length - trimmed.length
                    Row(Modifier.padding(start = (indent * 4).dp)) {
                        Text("•", color = Dev.Accent, fontSize = 15.sp, modifier = Modifier.width(18.dp))
                        Text(styled(trimmed.drop(2)), color = Dev.Text, fontSize = 15.sp, lineHeight = 22.sp)
                    }
                }
                else -> Text(styled(line), color = Dev.Text, fontSize = 15.sp, lineHeight = 22.sp)
            }
        }
    }
}

@Composable
fun CodeBlock(lang: String, code: String) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Dev.CodeBg)
            .border(1.dp, Dev.Border, shape)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Dev.Panel)
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                lang.ifBlank { "code" }.lowercase(),
                color = Dev.Muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = {
                    copyToClipboard(context, code)
                    copied = true
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
            ) {
                Text(
                    if (copied) "Copied ✓" else "Copy",
                    color = if (copied) Dev.Accent else Dev.Blue, fontSize = 12.sp
                )
            }
        }
        val colored = remember(code) { highlight(code) }
        Box(Modifier.horizontalScroll(rememberScrollState()).padding(12.dp)) {
            Text(
                colored, color = Dev.Text, fontFamily = FontFamily.Monospace,
                fontSize = 12.5.sp, lineHeight = 18.sp, softWrap = false
            )
        }
    }
}
