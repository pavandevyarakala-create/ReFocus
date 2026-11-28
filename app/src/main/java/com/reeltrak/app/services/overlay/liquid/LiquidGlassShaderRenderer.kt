package com.reeltrak.app.services.overlay.liquid

import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas

/**
 * Android 13+ (API 33+) AGSL RuntimeShader implementation for realistic liquid glass optics.
 *
 * Implements:
 * 1. 3D analytical ellipsoidal surface normals (Nx, Ny, Nz).
 * 2. Volume-preserving squish & stretch deformation aligned with velocity vector.
 * 3. Physical thin-film interference (soap bubble / iridescent refraction).
 * 4. Synthetic dynamic refraction & chromatic dispersion (RGB separation at curved boundary).
 * 5. Fresnel rim edge reflections.
 * 6. Dual-light specular highlights (primary key + secondary fill).
 * 7. Boundary impact ripple shockwaves.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class LiquidGlassShaderRenderer : LiquidGlassSubRenderer {

    companion object {
        const val AGSL_SHADER_SRC = """
            uniform float2 u_resolution;
            uniform float u_time;
            uniform float2 u_velocity;
            uniform float u_deformation;
            uniform float u_angle;
            uniform float u_impact;
            uniform float u_interference;
            uniform float u_refraction;
            uniform float u_fresnel;
            uniform float4 u_baseTint;

            vec4 main(float2 fragCoord) {
                float2 halfRes = u_resolution * 0.5;
                float2 pos = (fragCoord - halfRes) / halfRes;

                float cosA = cos(u_angle);
                float sinA = sin(u_angle);
                float2 rotPos = float2(
                    pos.x * cosA + pos.y * sinA,
                    -pos.x * sinA + pos.y * cosA
                );

                float parallelScale = 1.0 + u_deformation;
                float perpScale = 1.0 / sqrt(max(0.2, parallelScale));

                float teardrop = 1.0 + 0.18 * u_deformation * clamp(rotPos.x, -1.0, 1.0);
                float2 defPos = float2(
                    rotPos.x / (parallelScale * teardrop),
                    rotPos.y / perpScale
                );

                float distFromCenter = length(defPos);
                float ripple = u_impact * 0.06 * sin(distFromCenter * 16.0 - u_time * 12.0) * exp(-distFromCenter * 2.0);
                distFromCenter += ripple;

                float alpha = 1.0 - smoothstep(0.95, 1.0, distFromCenter);
                if (alpha <= 0.001) {
                    return vec4(0.0);
                }

                float Nz = sqrt(max(0.0, 1.0 - distFromCenter * distFromCenter));
                vec3 N = normalize(vec3(defPos.x, defPos.y, Nz));

                // Transform normal from velocity-aligned space back to screen space for lighting
                float2 screenNxy = float2(
                    N.x * cosA - N.y * sinA,
                    N.x * sinA + N.y * cosA
                );
                vec3 screenN = vec3(screenNxy, Nz);

                vec3 viewDir = vec3(0.0, 0.0, 1.0);
                float NdotV = max(0.0, dot(screenN, viewDir));
                float fresnel = pow(1.0 - NdotV, 3.5) * u_fresnel;

                float wave1 = sin(defPos.x * 3.5 + u_time * 0.7) * cos(defPos.y * 3.5 + u_time * 0.5);
                float wave2 = sin(defPos.x * 7.0 - u_time * 1.1) * sin(defPos.y * 7.0 + u_time * 0.9);
                float dFilm = 380.0 * (1.0 + 0.28 * wave1 + 0.12 * wave2 + 0.20 * u_deformation * rotPos.x);

                float nFilm = 1.333;
                float sinThetaT2 = (1.0 - Nz * Nz) / (nFilm * nFilm);
                float cosThetaT = sqrt(max(0.0, 1.0 - sinThetaT2));
                float opd = 2.0 * nFilm * dFilm * cosThetaT;

                float iridR = 0.5 + 0.5 * cos(6.28318 * opd / 650.0);
                float iridG = 0.5 + 0.5 * cos(6.28318 * opd / 532.0);
                float iridB = 0.5 + 0.5 * cos(6.28318 * opd / 450.0);
                vec3 iridescence = vec3(iridR, iridG, iridB);

                vec2 refractOffset = N.xy * (1.0 - Nz) * u_refraction;

                float chromDisp = 0.08 * (1.0 - Nz);
                vec2 rOffset = refractOffset * (1.0 - chromDisp);
                vec2 gOffset = refractOffset;
                vec2 bOffset = refractOffset * (1.0 + chromDisp);

                float causticR = sin((defPos.x + rOffset.x) * 5.0 + u_time * 0.8) * cos((defPos.y + rOffset.y) * 5.0 - u_time * 0.6);
                float causticG = sin((defPos.x + gOffset.x) * 5.0 + u_time * 0.8) * cos((defPos.y + gOffset.y) * 5.0 - u_time * 0.6);
                float causticB = sin((defPos.x + bOffset.x) * 5.0 + u_time * 0.8) * cos((defPos.y + bOffset.y) * 5.0 - u_time * 0.6);
                vec3 internalFluid = 0.5 + 0.5 * vec3(causticR, causticG, causticB);

                vec3 lightDir = normalize(vec3(-0.45, -0.55, 0.70));
                vec3 halfVec = normalize(lightDir + viewDir);
                float NdotH = max(0.0, dot(screenN, halfVec));
                float specularKey = pow(NdotH, 36.0) * 0.85;

                vec3 fillDir = normalize(vec3(0.40, 0.50, 0.60));
                vec3 fillHalf = normalize(fillDir + viewDir);
                float fillSpec = pow(max(0.0, dot(screenN, fillHalf)), 16.0) * 0.28;

                vec3 baseColor = u_baseTint.rgb;
                float baseAlpha = u_baseTint.a;

                vec3 coloredGlass = mix(baseColor, iridescence, u_interference * (1.0 - Nz * 0.6));
                coloredGlass += internalFluid * 0.12 * (1.0 - Nz);

                vec3 rimColor = vec3(0.85, 0.95, 1.0);
                coloredGlass = mix(coloredGlass, rimColor, fresnel * 0.75);
                coloredGlass += vec3(specularKey + fillSpec);

                float finalAlpha = clamp(baseAlpha + fresnel * 0.65 + (specularKey + fillSpec) * 0.85, 0.0, 0.92) * alpha;

                return vec4(coloredGlass * finalAlpha, finalAlpha);
            }
        """
    }

    private var runtimeShader: RuntimeShader? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var isInitialized = false
    private var initializationFailed = false

    init {
        try {
            runtimeShader = RuntimeShader(AGSL_SHADER_SRC)
            paint.shader = runtimeShader
            isInitialized = true
        } catch (e: Throwable) {
            initializationFailed = true
        }
    }

    override fun isAvailable(): Boolean = isInitialized && !initializationFailed && runtimeShader != null

    override fun draw(
        drawScope: DrawScope,
        physicsState: LiquidPhysicsState,
        baseTint: Color,
        interferenceAmount: Float,
        refractionStrength: Float,
        fresnelStrength: Float
    ) {
        val shader = runtimeShader ?: return
        val size = drawScope.size
        if (size.width <= 0f || size.height <= 0f) return

        try {
            shader.setFloatUniform("u_resolution", size.width, size.height)
            shader.setFloatUniform("u_time", physicsState.opticalPhase)
            shader.setFloatUniform("u_velocity", physicsState.velocityX, physicsState.velocityY)
            shader.setFloatUniform("u_deformation", physicsState.deformation)
            shader.setFloatUniform("u_angle", physicsState.angleRad)
            shader.setFloatUniform("u_impact", physicsState.impactEnergy)
            shader.setFloatUniform("u_interference", interferenceAmount)
            shader.setFloatUniform("u_refraction", refractionStrength)
            shader.setFloatUniform("u_fresnel", fresnelStrength)
            shader.setFloatUniform(
                "u_baseTint",
                baseTint.red,
                baseTint.green,
                baseTint.blue,
                baseTint.alpha
            )

            drawScope.drawContext.canvas.nativeCanvas.drawRect(
                0f, 0f, size.width, size.height, paint
            )
        } catch (e: Throwable) {
            initializationFailed = true
        }
    }
}
