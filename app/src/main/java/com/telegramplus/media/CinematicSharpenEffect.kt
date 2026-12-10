package com.telegramplus.media

import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import java.util.concurrent.atomic.AtomicReference

enum class SharpnessMode(val level: Int, val label: String, val strength: Float) {
    OFF(0, "Kapalı", 0.0f),
    BALANCED(1, "Dengeli", 0.90f),
    HIGH(2, "Yüksek Netlik", 1.75f);

    companion object {
        fun fromLevel(level: Int): SharpnessMode =
            entries.firstOrNull { it.level == level } ?: OFF
    }
}

// Real-time OpenGL ES Contrast Adaptive Sharpening (CAS) + Bounded Unsharp Masking + De-banding
// implemented as a persistent live-updatable Media3 GlEffect / BaseGlShaderProgram pipeline.
// Keeps a single ExoPlayer & EGLSurface alive when toggling modes so playback never freezes or crashes.
@OptIn(UnstableApi::class)
class CinematicSharpenEffect(
    initialMode: SharpnessMode = SharpnessMode.OFF
) : GlEffect {

    private val modeRef = AtomicReference(initialMode)

    fun setMode(mode: SharpnessMode) {
        modeRef.set(mode)
    }

    fun getMode(): SharpnessMode = modeRef.get()

    // Always attach the lightweight shader program once at player creation so live switches
    // between OFF / BALANCED / HIGH take effect on the very next frame with zero surface rebuild.
    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean = false

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return CinematicSharpenShaderProgram(useHdr = useHdr, modeRef = modeRef)
    }
}

@OptIn(UnstableApi::class)
private class CinematicSharpenShaderProgram(
    useHdr: Boolean,
    private val modeRef: AtomicReference<SharpnessMode>
) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity = */ 1) {

    private var glProgram: GlProgram? = null
    private var widthPx: Int = 1280
    private var heightPx: Int = 720
    private var shaderFailed: Boolean = false

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        widthPx = inputWidth.coerceAtLeast(1)
        heightPx = inputHeight.coerceAtLeast(1)
        if (glProgram == null && !shaderFailed) {
            try {
                glProgram = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER).apply {
                    setBufferAttribute(
                        "aFramePosition",
                        GlUtil.getNormalizedCoordinateBounds(),
                        GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
                    )
                    val identity = GlUtil.create4x4IdentityMatrix()
                    setFloatsUniform("uTransformationMatrix", identity)
                    setFloatsUniform("uTexTransformationMatrix", identity)
                }
            } catch (_: Throwable) {
                // Safe fallback if GPU driver rejects custom shader: never break video playback
                shaderFailed = true
                glProgram = null
            }
        }
        return Size(widthPx, heightPx)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val program = glProgram ?: return
        val strength = modeRef.get().strength
        program.use()
        program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
        program.setFloatsUniform(
            "uTexelSize",
            floatArrayOf(1.0f / widthPx.toFloat(), 1.0f / heightPx.toFloat())
        )
        program.setFloatUniform("uSharpness", strength)
        program.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()
    }

    override fun release() {
        super.release()
        runCatching { glProgram?.delete() }
        glProgram = null
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aFramePosition;
            uniform mat4 uTransformationMatrix;
            uniform mat4 uTexTransformationMatrix;
            varying vec2 vTexSamplingCoord;
            void main() {
                gl_Position = uTransformationMatrix * aFramePosition;
                vec4 texCoord = vec4(aFramePosition.xy * 0.5 + 0.5, 0.0, 1.0);
                vTexSamplingCoord = (uTexTransformationMatrix * texCoord).xy;
            }
        """

        // Contrast Adaptive Sharpening (CAS) + Soft De-banding + Local-Range Clamped Unsharp Masking
        private const val FRAGMENT_SHADER = """
            #ifdef GL_FRAGMENT_PRECISION_HIGH
            precision highp float;
            #else
            precision mediump float;
            #endif
            uniform sampler2D uTexSampler;
            uniform vec2 uTexelSize;
            uniform float uSharpness;
            varying vec2 vTexSamplingCoord;

            float luma(vec3 c) {
                return dot(c, vec3(0.299, 0.587, 0.114));
            }

            float hash12(vec2 p) {
                vec3 p3 = fract(vec3(p.xyx) * 0.1031);
                p3 += dot(p3, p3.yzx + 33.33);
                return fract((p3.x + p3.y) * p3.z);
            }

            void main() {
                vec2 uv = clamp(vTexSamplingCoord, vec2(0.0), vec2(1.0));
                vec3 c = texture2D(uTexSampler, uv).rgb;
                if (uSharpness <= 0.001) {
                    gl_FragColor = vec4(c, 1.0);
                    return;
                }

                vec2 dx = vec2(uTexelSize.x, 0.0);
                vec2 dy = vec2(0.0, uTexelSize.y);

                vec3 n  = texture2D(uTexSampler, clamp(uv - dy, vec2(0.0), vec2(1.0))).rgb;
                vec3 s  = texture2D(uTexSampler, clamp(uv + dy, vec2(0.0), vec2(1.0))).rgb;
                vec3 w  = texture2D(uTexSampler, clamp(uv - dx, vec2(0.0), vec2(1.0))).rgb;
                vec3 e  = texture2D(uTexSampler, clamp(uv + dx, vec2(0.0), vec2(1.0))).rgb;
                vec3 nw = texture2D(uTexSampler, clamp(uv - dx - dy, vec2(0.0), vec2(1.0))).rgb;
                vec3 ne = texture2D(uTexSampler, clamp(uv + dx - dy, vec2(0.0), vec2(1.0))).rgb;
                vec3 sw = texture2D(uTexSampler, clamp(uv - dx + dy, vec2(0.0), vec2(1.0))).rgb;
                vec3 se = texture2D(uTexSampler, clamp(uv + dx + dy, vec2(0.0), vec2(1.0))).rgb;

                // Soft & hard 3x3 neighborhood envelope for halo-free clamping
                vec3 minCard = min(c, min(min(n, s), min(w, e)));
                vec3 maxCard = max(c, max(max(n, s), max(w, e)));
                vec3 minDiag = min(minCard, min(min(nw, ne), min(sw, se)));
                vec3 maxDiag = max(maxCard, max(max(nw, ne), max(sw, se)));
                vec3 minEnv = 0.5 * (minCard + minDiag);
                vec3 maxEnv = 0.5 * (maxCard + maxDiag);

                // CAS adaptive contrast-aware filter weight
                float lMin = clamp(luma(minEnv), 0.0, 1.0);
                float lMax = clamp(luma(maxEnv), 0.0, 1.0);
                float amp = clamp(min(lMin, 1.0 - lMax) / max(lMax, 0.004), 0.0, 1.0);
                amp = sqrt(amp);

                // Weighted 3x3 Gaussian blur reference for detail extraction
                vec3 blur = (c * 4.0 + (n + s + w + e) * 2.0 + (nw + ne + sw + se)) / 16.0;
                vec3 detail = c - blur;

                // Suppress high-frequency mosquito noise while amplifying true edge detail
                float detailEnergy = abs(luma(c) - luma(blur));
                float noiseGate = smoothstep(0.003, 0.018, detailEnergy);

                // Combine CAS weight + detail clarity with subtle micro-contrast envelope
                vec3 sharpened = c + detail * (uSharpness * mix(0.65, 1.85, amp) * noiseGate);
                vec3 margin = vec3(0.025 * uSharpness);
                sharpened = clamp(sharpened, max(vec3(0.0), minEnv - margin), min(vec3(1.0), maxEnv + margin));

                // Subtle triangular dither de-banding only in flat/dark gradient zones
                float contrastSpan = lMax - lMin;
                float bandMask = 1.0 - smoothstep(0.012, 0.055, contrastSpan);
                float dither = (hash12(mod(gl_FragCoord.xy, vec2(256.0))) - 0.5) * (1.2 / 255.0) * bandMask;

                vec3 finalRgb = clamp(sharpened + vec3(dither), 0.0, 1.0);
                gl_FragColor = vec4(finalRgb, 1.0);
            }
        """
    }
}
