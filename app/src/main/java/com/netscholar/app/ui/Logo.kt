package com.netscholar.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp

// Same geometry as res/drawable/ic_launcher_foreground.xml (108 viewport), so the in-app logo matches the home-screen icon.
private val N_POINTS = listOf(
    34f to 78f, 34f to 30f, 46f to 30f, 62f to 58f, 62f to 30f,
    74f to 30f, 74f to 78f, 62f to 78f, 46f to 50f, 46f to 78f
)

@Composable
fun NetScholarLogo(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val s = this.size.minDimension / 72f // crop the 108 viewport to its central 72 units

        drawRoundRect(
            brush = Brush.linearGradient(
                listOf(Color(0xFF2563EB), Color(0xFF1A2F6E), Color(0xFF0F1E4A)),
                start = Offset(0f, 0f),
                end = Offset(w, w)
            ),
            cornerRadius = CornerRadius(w * 0.24f)
        )

        fun nPath(dx: Float, dy: Float): Path = Path().apply {
            N_POINTS.forEachIndexed { i, (x, y) ->
                val px = (x - 18f + dx) * s
                val py = (y - 18f + dy) * s
                if (i == 0) moveTo(px, py) else lineTo(px, py)
            }
            close()
        }

        drawPath(nPath(2.2f, 2.6f), Color(0xFF0B1530))   // depth shadow
        drawPath(nPath(1.1f, 1.3f), Color(0xFFB8941F))   // gold side edge
        drawPath(
            nPath(0f, 0f),
            Brush.linearGradient(
                listOf(Color.White, Color(0xFFDCE6FF)),
                start = Offset(0f, 0f),
                end = Offset(w, w)
            )
        )                                                  // front face
    }
}
