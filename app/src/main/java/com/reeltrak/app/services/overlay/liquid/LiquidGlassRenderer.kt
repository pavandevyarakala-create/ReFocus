package com.reeltrak.app.services.overlay.liquid

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * Common rendering interface isolating AGSL RuntimeShader on API 33+
 * from eager class-loading and verification on older Android OS (API 26–32).
 */
internal interface LiquidGlassSubRenderer {
    fun isAvailable(): Boolean
    fun draw(
        drawScope: DrawScope,
        physicsState: LiquidPhysicsState,
        baseTint: Color = Color(0x187BC9E8),
        interferenceAmount: Float = 0.38f,
        refractionStrength: Float = 0.30f,
        fresnelStrength: Float = 0.85f
    )
}

/**
 * Isolated factory for instantiating the API 33+ AGSL shader renderer.
 * On API < 33, this class is never loaded or referenced by the classloader.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object Api33ShaderRendererFactory {
    fun create(): LiquidGlassSubRenderer? {
        return try {
            LiquidGlassShaderRenderer()
        } catch (e: Throwable) {
            null
        }
    }
}

/**
 * Unified renderer delegating to AGSL RuntimeShader on Android 13+ (API 33+)
 * or hardware-accelerated Compose Canvas on older Android OS (API 26–32).
 */
class LiquidGlassRenderer {

    private val agslRenderer: LiquidGlassSubRenderer? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Api33ShaderRendererFactory.create()
    } else {
        null
    }

    private val canvasRenderer = LiquidGlassCanvasRenderer()

    val isUsingAgsl: Boolean
        get() = agslRenderer != null && agslRenderer.isAvailable()

    fun draw(
        drawScope: DrawScope,
        physicsState: LiquidPhysicsState,
        baseTint: Color = Color(0x187BC9E8),
        interferenceAmount: Float = 0.38f,
        refractionStrength: Float = 0.30f,
        fresnelStrength: Float = 0.85f
    ) {
        if (isUsingAgsl) {
            try {
                agslRenderer!!.draw(
                    drawScope = drawScope,
                    physicsState = physicsState,
                    baseTint = baseTint,
                    interferenceAmount = interferenceAmount,
                    refractionStrength = refractionStrength,
                    fresnelStrength = fresnelStrength
                )
                return
            } catch (e: Throwable) {
                // If AGSL fails mid-frame, fall back to canvas
            }
        }
        canvasRenderer.draw(
            drawScope = drawScope,
            physicsState = physicsState,
            baseTint = baseTint
        )
    }
}
