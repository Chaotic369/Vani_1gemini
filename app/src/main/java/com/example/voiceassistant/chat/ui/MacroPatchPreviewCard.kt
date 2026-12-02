package com.example.voiceassistant.chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.voiceassistant.macro.ConfigPatch
import com.example.voiceassistant.macro.PatchSummary

@Composable
fun MacroPatchPreviewCard(
    patch: ConfigPatch,
    onSave: () -> Unit,
    onDismiss: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF0D0E12), RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Text(
            text = "COMPILED PATCH PREVIEW",
            style = MaterialTheme.typography.labelMedium,
            color = Color(0xFFA855F7)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = PatchSummary.describe(patch),
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFFCCCCCC)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row {
            Button(
                onClick = onSave,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFA855F7),
                    contentColor = Color.White
                )
            ) {
                Text("Save & Backup")
            }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(onClick = onDismiss) {
                Text("Discard", color = Color(0xFFCCCCCC))
            }
        }
    }
}
