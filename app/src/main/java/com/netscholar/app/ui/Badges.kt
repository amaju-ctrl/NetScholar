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

/** Royal crown for institution ambassadors. */
@Composable
fun AmbassadorBadge(size: Dp = 16.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.minDimension
        val crown = Path().apply {
            moveTo(w * 0.08f, w * 0.78f); lineTo(w * 0.08f, w * 0.28f); lineTo(w * 0.30f, w * 0.52f)
            lineTo(w * 0.50f, w * 0.18f); lineTo(w * 0.70f, w * 0.52f); lineTo(w * 0.92f, w * 0.28f)
            lineTo(w * 0.92f, w * 0.78f); close()
        }
        drawCircle(Palette.RoyalBlue, radius = w / 2)
        val inset = w * 0.18f
        // crown drawn inside the blue disc
        drawContext.transform.translate(inset, inset)
        drawContext.transform.scale(0.64f, 0.64f, Offset.Zero)
        drawPath(crown, Brush.linearGradient(listOf(Palette.Amber, Palette.Gold)))
        drawRect(Palette.Gold, topLeft = Offset(w * 0.08f, w * 0.80f), size = androidx.compose.ui.geometry.Size(w * 0.84f, w * 0.10f))
    }
}

/** Graduation cap for alumni, lecturers and professors. */
@Composable
fun AssociationBadge(kind: String, size: Dp = 16.dp) {
    val bg = when (kind) { "lecturer" -> Color(0xFF0F766E); "professor" -> Color(0xFF7C3AED); else -> Palette.Navy }
    Canvas(Modifier.size(size)) {
        val w = this.size.minDimension
        drawCircle(bg, radius = w / 2)
        val top = Path().apply {
            moveTo(w * 0.50f, w * 0.24f); lineTo(w * 0.86f, w * 0.42f); lineTo(w * 0.50f, w * 0.60f); lineTo(w * 0.14f, w * 0.42f); close()
        }
        drawPath(top, Palette.Gold)
        val base = Path().apply {
            moveTo(w * 0.28f, w * 0.52f); lineTo(w * 0.28f, w * 0.68f); lineTo(w * 0.50f, w * 0.78f); lineTo(w * 0.72f, w * 0.68f); lineTo(w * 0.72f, w * 0.52f)
            lineTo(w * 0.50f, w * 0.62f); close()
        }
        drawPath(base, Palette.Gold)
    }
}

/** Badge icon + label, for profiles. kind: verified, contributor, ambassador, alumni, lecturer or professor. */
@Composable
fun BadgePill(label: String, kind: String) {
    val bg = when (kind) {
        "verified" -> Palette.Gold
        "contributor" -> Palette.Amber
        "ambassador" -> Palette.RoyalBlue
        "alumni" -> Palette.Navy
        "lecturer" -> Color(0xFF0F766E)
        "rep_head" -> Color(0xFFEA580C)
        "rep_assistant" -> Color(0xFFB45309)
        else -> Color(0xFF7C3AED)
    }
    val fg = if (kind == "verified" || kind == "contributor") Palette.Navy else Color.White
    Surface(shape = RoundedCornerShape(50), color = bg) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            when (kind) {
                "verified" -> VerifiedBadge(14.dp)
                "contributor" -> ContributorBadge(14.dp)
                "ambassador" -> AmbassadorBadge(16.dp)
                else -> AssociationBadge(kind, 16.dp)
            }
            Text(label, Modifier.padding(start = 6.dp), color = fg, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}
