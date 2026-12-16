package com.netscholar.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netscholar.app.ui.theme.Palette

/** Background colours for posts and questions. Index 0 means "no colour"; 1..10 are these gradients. */
val POST_GRADIENTS: List<List<Color>> = listOf(
    listOf(Color(0xFF2563EB), Color(0xFF1A2F6E)),
    listOf(Color(0xFFF59E0B), Color(0xFFDC2626)),
    listOf(Color(0xFF059669), Color(0xFF0F766E)),
    listOf(Color(0xFF9333EA), Color(0xFFDB2777)),
    listOf(Color(0xFF0EA5E9), Color(0xFF2563EB)),
    listOf(Color(0xFFEF4444), Color(0xFFB91C1C)),
    listOf(Color(0xFF0F172A), Color(0xFF312E81)),
    listOf(Color(0xFF166534), Color(0xFF65A30D)),
    listOf(Color(0xFFBE185D), Color(0xFFF43F5E)),
    listOf(Color(0xFFB45309), Color(0xFFD4AF37))
)

fun postBrush(bg: Int): Brush = Brush.linearGradient(POST_GRADIENTS[(bg - 1).coerceIn(0, POST_GRADIENTS.size - 1)])

@Composable
fun PostBackgroundPicker(selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(36.dp).clip(CircleShape)
                .border(if (selected == 0) 3.dp else 1.dp, if (selected == 0) Palette.Gold else MaterialTheme.colorScheme.outline, CircleShape)
                .clickable { onSelect(0) },
            contentAlignment = Alignment.Center
        ) { Text("none", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        POST_GRADIENTS.indices.forEach { i ->
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(postBrush(i + 1))
                    .border(if (selected == i + 1) 3.dp else 0.dp, Palette.Gold, CircleShape)
                    .clickable { onSelect(i + 1) }
            )
        }
    }
}

/** A colourful post: big centred text on a gradient, like a story card. */
@Composable
fun ColoredPanel(bg: Int, title: String, body: String?, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxWidth().heightIn(min = 140.dp).clip(RoundedCornerShape(14.dp)).background(postBrush(bg)).padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp, textAlign = TextAlign.Center)
            if (!body.isNullOrBlank()) {
                Text(body, color = Color.White.copy(alpha = 0.92f), textAlign = TextAlign.Center, maxLines = 6, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}
