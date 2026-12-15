package com.devforge.ai.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devforge.ai.project.ProjectStack

@Composable
fun ProjectDialog(
    modelReady: Boolean,
    onDismiss: () -> Unit,
    onStart: (description: String, stackId: String) -> Unit
) {
    var description by rememberSaveable { mutableStateOf("") }
    var stackId by rememberSaveable { mutableStateOf(ProjectStack.ANDROID.id) }
    val stack = ProjectStack.from(stackId)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Dev.Panel,
        title = { Text("Build a complete project", color = Dev.Text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Describe what to build. The AI plans the files, writes them one by one and packs everything into a ZIP with a README.",
                    color = Dev.Muted, fontSize = 13.sp, lineHeight = 19.sp
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 6,
                    placeholder = { Text("e.g. Expense tracker with categories and monthly totals", color = Dev.Muted) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Dev.Text, unfocusedTextColor = Dev.Text,
                        focusedBorderColor = Dev.Accent, unfocusedBorderColor = Dev.Border,
                        cursorColor = Dev.Accent
                    )
                )
                Text("Stack", color = Dev.Text, fontSize = 13.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProjectStack.entries.forEach { st ->
                        Pill(st.label, st.id == stackId) { stackId = st.id }
                    }
                }
                Spacer(Modifier.height(2.dp))
                if (!modelReady) {
                    Text("Load a model first (menu → Models).", color = Dev.Warn, fontSize = 12.sp)
                }
                Text(
                    "Each file is generated separately, so it can take several minutes on a phone. " +
                        "Keep the screen on. You can stop at any time and still get the files written so far.",
                    color = Dev.Muted, fontSize = 12.sp, lineHeight = 18.sp
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onStart(description, stackId) },
                enabled = description.isNotBlank() && modelReady
            ) { Text("Start", color = if (description.isNotBlank() && modelReady) Dev.Accent else Dev.Muted) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
