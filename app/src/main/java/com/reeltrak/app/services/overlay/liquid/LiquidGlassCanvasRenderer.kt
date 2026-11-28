package com.reeltrak.app.services.overlay.liquid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.cos
import kotlin.math.sin

/**
 * High-performance hardware-accelerated Compose Canvas fallback for Android 8.0–12L (API 26–32).
 *
 * Implements:
 * 1. Volume-preserving ellipse deformation matching velocity angle.
 * 2. Multi-stop iridescent gradient simulating thin-film interference.
 * 3. Dynamic moving specular highlight following optical phase and deformation.
 * 4. Dual Fresnel-style rim strokes.
 * 5. Zero references to RuntimeShader or RenderEffect to ensure zero linkage errors on older Android OS.
 */
class LiquidGlassCanvasRenderer {

    fun draw(
        drawScope: DrawScope,
        physicsState: LiquidPhysicsState,
        baseTint: Color = Color(0x187BC9E8)
    ) {
        val size = drawScope.size
        if (size.width <= 0f || size.height <= 0f) return

        val width = size.width
        val height = size.height
        val cx = width * 0.5f
        val cy = height * 0.5f

        // Apply volume-preserving transform aligned with velocity angle
        drawScope.withTransform({
            translate(left = cx, top = cy)
            rotate(degrees = Math.toDegrees(physicsState.angleRad.toDouble()).toFloat())
            scale(
                scaleX = physicsState.parallelScale,
                scaleY = physicsState.perpendicularScale,
                pivot = Offset.Zero
            )
            translate(left = -cx, top = -cy)
        }) {
            // 1. Base translucent glass body
            drawOval(
                brush = Brush.linearGradient(
                    colors = listOf(
                        baseTint.copy(alpha = 0.22f),
                        Color(0x1460BDE8),
                        baseTint.copy(alpha = 0.16f)
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(width, height)
                ),
                size = size
            )

            // 2. Simulated thin-film iridescent shimmer (multi-stop gradient shifted by optical phase)
            val shimmerPhase = (sin(physicsState.opticalPhase.toDouble()) * 0.5 + 0.5).toFloat()
            drawOval(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0x22FF9ED2), // Soft magenta/rose
                        Color(0x187BE6FF), // Soft cyan/turquoise
                        Color(0x20FFFB9E), // Soft gold
                        Color(0x1694FFDE)  // Soft aquamarine
                    ),
                    start = Offset(width * (0.2f + shimmerPhase * 0.3f), 0f),
                    end = Offset(width * (0.8f - shimmerPhase * 0.2f), height)
                ),
                size = size
            )

            // 3. Dynamic specular highlight (upper-left key reflection)
            val specShiftX = (cos(physicsState.opticalPhase * 0.7) * width * 0.04f).toFloat()
            val specShiftY = (sin(physicsState.opticalPhase * 0.6) * height * 0.04f).toFloat()
            val highlightRadius = width * 0.32f
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.45f),
                        Color.White.copy(alpha = 0.12f),
                        Color.Transparent
                    ),
                    center = Offset(width * 0.30f + specShiftX, height * 0.24f + specShiftY),
                    radius = highlightRadius
                ),
                topLeft = Offset(width * 0.10f + specShiftX, height * 0.10f + specShiftY),
                size = Size(width * 0.40f, height * 0.28f)
            )

            // 4. Secondary rim bounce highlight (lower-right fill reflection)
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.22f),
                        Color.Transparent
                    ),
                    center = Offset(width * 0.72f, height * 0.76f),
                    radius = width * 0.25f
                ),
                topLeft = Offset(width * 0.55f, height * 0.62f),
                size = Size(width * 0.35f, height * 0.25f)
            )

            // 5. Outer Fresnel rim stroke (bright luminous edge)
            val strokeWidth = 1.2f * drawScope.density
            drawOval(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.65f),
                        Color(0x5582D7F4),
                        Color.White.copy(alpha = 0.40f)
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(width, height)
                ),
                style = Stroke(width = strokeWidth),
                size = size
            )

            // 6. Impact ripple wave (if boundary impact energy is active)
            if (physicsState.impactEnergy > 0.01f) {
                val rippleRadius = (width * 0.5f) * (0.8f + physicsState.impactEnergy * 0.18f)
                drawCircle(
                    color = Color.White.copy(alpha = physicsState.impactEnergy * 0.35f),
                    radius = rippleRadius,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.5f * drawScope.density)
                )
            }
        }
    }
}
