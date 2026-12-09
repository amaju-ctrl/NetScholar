package com.netscholar.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.netscholar.app.ui.theme.Palette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Gold seal with a check mark. Replaces the word "Verified". */
@Composable
fun VerifiedBadge(size: Dp = 16.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.minDimension
        drawCircle(Brush.linearGradient(listOf(Palette.Gold, Palette.Amber)), radius = w / 2)
        val p = Path().apply {
            moveTo(w * 0.28f, w * 0.52f); lineTo(w * 0.44f, w * 0.68f); lineTo(w * 0.74f, w * 0.34f)
        }
        drawPath(p, Color.White, style = Stroke(width = w * 0.13f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Gold star for contributors. */
@Composable
fun ContributorBadge(size: Dp = 16.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.minDimension
        val c = Offset(w / 2, w / 2)
        val star = Path()
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) w / 2 else w * 0.21f
            val a = -PI / 2 + i * PI / 5
            val x = c.x + (r * cos(a)).toFloat()
            val y = c.y + (r * sin(a)).toFloat() + w * 0.03f
            if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
        }
        star.close()
        drawPath(star, Brush.linearGradient(listOf(Palette.Amber, Palette.Gold)))
        drawPath(star, Palette.Navy, style = Stroke(width = w * 0.06f, join = StrokeJoin.Round))
    }
}

/** Badge icon + label, for profiles. kind: "verified" or "contributor". */
@Composable
fun BadgePill(label: String, kind: String) {
    Surface(shape = RoundedCornerShape(50), color = if (kind == "verified") Palette.Gold else Palette.Amber) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            if (kind == "verified") VerifiedBadge(14.dp) else ContributorBadge(14.dp)
            Text(label, Modifier.padding(start = 6.dp), color = Palette.Navy, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}
