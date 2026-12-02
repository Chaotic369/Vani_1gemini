package com.example.voiceassistant.chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.voiceassistant.chat.ActionTraceSummary

@Composable
fun ActionTraceCard(trace: ActionTraceSummary, modifier: Modifier = Modifier) {
    val badgeColor = if (trace.success) Color(0xFF00FF88) else Color(0xFFFF5252)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF14161D), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "T${trace.tier} • ${trace.route}" + if (trace.target.isNotBlank()) " → ${trace.target}" else "",
            style = MaterialTheme.typography.labelSmall,
            color = badgeColor,
            maxLines = 1
        )
        Text(
            text = "${trace.latencyMs}ms",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF9AA0A6)
        )
    }
}
