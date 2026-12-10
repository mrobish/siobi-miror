package id.mrobis.siobi.miror.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import kotlin.math.PI
import kotlin.math.sin

/** Ulat kecil yang merayap pelan, dipakai sebagai aksen ramah di layar utama. */
@Composable
fun CaterpillarAnimation(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "ulat")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "gelombang-ulat"
    )

    Canvas(modifier = modifier) {
        val segmentCount = 6
        val baseRadius = size.minDimension * 0.16f
        val startX = size.width * 0.16f
        val endX = size.width * 0.78f
        val stepX = if (segmentCount > 1) (endX - startX) / (segmentCount - 1) else 0f
        val groundY = size.height * 0.72f

        // Daun sederhana di bawah ulat.
        drawLine(
            color = Color(0xFF3E9B4F),
            start = Offset(size.width * 0.08f, groundY + baseRadius * 0.75f),
            end = Offset(size.width * 0.94f, groundY + baseRadius * 0.55f),
            strokeWidth = baseRadius * 0.22f,
            cap = StrokeCap.Round
        )

        for (index in 0 until segmentCount) {
            val wave = sin(phase - index * 0.85f)
            val lift = (wave * 0.5f + 0.5f) * baseRadius * 0.55f
            val radius = baseRadius * (0.82f + index * 0.045f)
            val center = Offset(startX + stepX * index, groundY - lift)
            val color = if (index % 2 == 0) Color(0xFF69C24A) else Color(0xFF8BD450)
            drawCircle(color = color, radius = radius, center = center)
            drawCircle(
                color = Color.White.copy(alpha = 0.28f),
                radius = radius * 0.34f,
                center = center + Offset(-radius * 0.32f, -radius * 0.36f)
            )
        }

        val headWave = sin(phase - (segmentCount - 1) * 0.85f)
        val headLift = (headWave * 0.5f + 0.5f) * baseRadius * 0.55f
        val headRadius = baseRadius * 1.08f
        val head = Offset(endX, groundY - headLift)

        // Antena.
        drawLine(
            color = Color(0xFF2F7D32),
            start = head + Offset(headRadius * 0.25f, -headRadius * 0.75f),
            end = head + Offset(headRadius * 0.62f, -headRadius * 1.35f),
            strokeWidth = headRadius * 0.14f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color(0xFF2F7D32),
            start = head + Offset(-headRadius * 0.05f, -headRadius * 0.85f),
            end = head + Offset(-headRadius * 0.28f, -headRadius * 1.45f),
            strokeWidth = headRadius * 0.14f,
            cap = StrokeCap.Round
        )
        drawCircle(Color(0xFFFFC94D), headRadius * 0.20f, head + Offset(headRadius * 0.62f, -headRadius * 1.38f))
        drawCircle(Color(0xFFFFC94D), headRadius * 0.20f, head + Offset(-headRadius * 0.28f, -headRadius * 1.48f))

        // Mata dan pipi.
        drawCircle(Color.White, headRadius * 0.30f, head + Offset(headRadius * 0.34f, -headRadius * 0.18f))
        drawCircle(Color(0xFF17301B), headRadius * 0.15f, head + Offset(headRadius * 0.42f, -headRadius * 0.18f))
        drawCircle(Color.White, headRadius * 0.07f, head + Offset(headRadius * 0.47f, -headRadius * 0.24f))
        drawCircle(
            Color(0xFFFF9E9E).copy(alpha = 0.75f),
            headRadius * 0.22f,
            head + Offset(headRadius * 0.58f, headRadius * 0.28f)
        )
    }
}
