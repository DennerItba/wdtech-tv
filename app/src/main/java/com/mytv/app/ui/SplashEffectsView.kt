package com.mytv.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Camada cinematográfica 60fps para a tela de abertura WDTECH TV:
 * - Aura volumétrica pulsante (Azul Elétrico + Violeta Neon)
 * - 60 partículas cósmicas luminosas em movimento contínuo
 * - Anéis orbitais duplos contra-rotativos com gradiente neon
 * - Ondas de choque expansivas sincronizadas com o impacto do logotipo
 * - Feixes horizontais de energia convergindo para o centro
 */
class SplashEffectsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private data class Particle(
        var x: Float,
        var y: Float,
        val vx: Float,
        val vy: Float,
        val radius: Float,
        val color: Int,
        val phase: Float,
        val twinkleSpeed: Float
    )

    private data class Shockwave(
        val startTimeMs: Long,
        val durationMs: Long,
        val color: Int
    )

    private val particles = mutableListOf<Particle>()
    private val shockwaves = mutableListOf<Shockwave>()

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowCyanPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPurplePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val outerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val innerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val shockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val sparkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val beamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private val ringRectOuter = RectF()
    private val ringRectInner = RectF()
    private val shaderMatrix = Matrix()

    private var outerSweep: SweepGradient? = null
    private var innerSweep: SweepGradient? = null
    private var startMs = SystemClock.uptimeMillis()
    private var lastFrameMs = startMs
    private var isRunning = false

    private var logoCenterX = 0f
    private var logoCenterY = 0f
    private var logoBaseRadius = 115f

    private val palette = intArrayOf(
        Color.parseColor("#00E5FF"), // Cyan elétrico
        Color.parseColor("#38BDF8"), // Azul celeste neon
        Color.parseColor("#6366F1"), // Índigo elétrico
        Color.parseColor("#A855F7"), // Violeta neon
        Color.parseColor("#E879F9"), // Magenta glow
        Color.parseColor("#FFFFFF")  // Brilho estelar
    )

    fun setLogoAnchor(cx: Float, cy: Float, radius: Float) {
        logoCenterX = cx
        logoCenterY = cy
        logoBaseRadius = radius
        rebuildRingShaders()
    }

    fun triggerPulse(usePurple: Boolean = false) {
        val color = if (usePurple) Color.parseColor("#A855F7") else Color.parseColor("#00E5FF")
        shockwaves.add(Shockwave(SystemClock.uptimeMillis(), 1150L, color))
        postInvalidateOnAnimation()
    }

    fun startAnimationLoop() {
        if (isRunning) return
        isRunning = true
        startMs = SystemClock.uptimeMillis()
        lastFrameMs = startMs
        postInvalidateOnAnimation()
    }

    fun stopAnimationLoop() {
        isRunning = false
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        val density = resources.displayMetrics.density
        if (logoCenterX == 0f || logoCenterY == 0f) {
            logoCenterX = w * 0.5f
            logoCenterY = h * 0.37f
            logoBaseRadius = min(w, h) * 0.19f
        }

        // Fundo cósmico profundo
        bgPaint.shader = RadialGradient(
            w * 0.5f, h * 0.40f, maxOf(w, h) * 0.78f,
            intArrayOf(
                Color.parseColor("#0B1633"),
                Color.parseColor("#050B1C"),
                Color.parseColor("#02040B")
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )

        glowCyanPaint.shader = RadialGradient(
            w * 0.36f, h * 0.36f, min(w, h) * 0.58f,
            intArrayOf(
                Color.argb(95, 0, 229, 255),
                Color.argb(30, 0, 140, 255),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )

        glowPurplePaint.shader = RadialGradient(
            w * 0.64f, h * 0.42f, min(w, h) * 0.58f,
            intArrayOf(
                Color.argb(90, 168, 85, 247),
                Color.argb(28, 124, 58, 237),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )

        outerRingPaint.strokeWidth = 3.5f * density
        innerRingPaint.strokeWidth = 2.0f * density
        beamPaint.strokeWidth = 1.5f * density

        rebuildRingShaders()
        initParticles(w.toFloat(), h.toFloat(), density)
    }

    private fun rebuildRingShaders() {
        if (logoCenterX <= 0f || logoCenterY <= 0f) return
        outerSweep = SweepGradient(
            logoCenterX, logoCenterY,
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb(120, 0, 229, 255),
                Color.parseColor("#00E5FF"),
                Color.parseColor("#FFFFFF"),
                Color.parseColor("#A855F7"),
                Color.argb(90, 168, 85, 247),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.0f, 0.25f, 0.45f, 0.52f, 0.72f, 0.88f, 1.0f)
        )
        innerSweep = SweepGradient(
            logoCenterX, logoCenterY,
            intArrayOf(
                Color.TRANSPARENT,
                Color.parseColor("#A855F7"),
                Color.TRANSPARENT,
                Color.parseColor("#00E5FF"),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f)
        )
    }

    private fun initParticles(w: Float, h: Float, density: Float) {
        particles.clear()
        val rng = Random(2026)
        repeat(60) {
            val angle = rng.nextFloat() * (2f * PI.toFloat())
            val speed = (10f + rng.nextFloat() * 28f) * density
            particles.add(
                Particle(
                    x = rng.nextFloat() * w,
                    y = rng.nextFloat() * h,
                    vx = cos(angle) * speed * 0.45f,
                    vy = -kotlin.math.abs(sin(angle) * speed) - (8f * density),
                    radius = (1.3f + rng.nextFloat() * 3.0f) * density,
                    color = palette[rng.nextInt(palette.size)],
                    phase = rng.nextFloat() * 6.28f,
                    twinkleSpeed = 2.0f + rng.nextFloat() * 4.5f
                )
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastFrameMs).coerceIn(1L, 50L)) / 1000f
        val elapsedSec = (now - startMs) / 1000f
        lastFrameMs = now

        val density = resources.displayMetrics.density

        // 1. Fundo espacial
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // 2. Auras volumétricas respirando suavemente (Cyan + Violeta)
        val cyanPulse = 0.65f + 0.35f * sin(elapsedSec * 2.1f)
        val purplePulse = 0.65f + 0.35f * cos(elapsedSec * 1.8f)
        glowCyanPaint.alpha = (cyanPulse * 255).toInt().coerceIn(80, 255)
        glowPurplePaint.alpha = (purplePulse * 255).toInt().coerceIn(80, 255)
        canvas.drawRect(0f, 0f, w, h, glowCyanPaint)
        canvas.drawRect(0f, 0f, w, h, glowPurplePaint)

        // 3. Feixes horizontais de energia convergindo para o logotipo
        val beamAlpha = (85 + 65 * sin(elapsedSec * 3.2f)).toInt().coerceIn(40, 175)
        val outerR = logoBaseRadius * 1.18f
        beamPaint.color = Color.argb(beamAlpha, 0, 229, 255)
        canvas.drawLine(0f, logoCenterY, (logoCenterX - outerR - 14f * density).coerceAtLeast(0f), logoCenterY, beamPaint)
        beamPaint.color = Color.argb(beamAlpha, 168, 85, 247)
        canvas.drawLine((logoCenterX + outerR + 14f * density).coerceAtMost(w), logoCenterY, w, logoCenterY, beamPaint)

        // 4. Partículas cósmicas luminosas
        for (p in particles) {
            p.x += p.vx * dt
            p.y += p.vy * dt
            if (p.y < -12f) {
                p.y = h + 12f
                p.x = (p.x + w * 0.37f) % w
            }
            if (p.x < -12f) p.x = w + 12f
            if (p.x > w + 12f) p.x = -12f

            val twinkle = 0.30f + 0.70f * (0.5f + 0.5f * sin(elapsedSec * p.twinkleSpeed + p.phase))
            val alpha = (twinkle * 215).toInt().coerceIn(25, 230)
            particlePaint.color = p.color
            particlePaint.alpha = alpha
            canvas.drawCircle(p.x, p.y, p.radius, particlePaint)

            // Halo suave ao redor das partículas maiores
            if (p.radius > 2.6f * density) {
                particlePaint.alpha = (alpha * 0.28f).toInt()
                canvas.drawCircle(p.x, p.y, p.radius * 2.5f, particlePaint)
            }
        }

        // 5. Ondas de choque expansivas (Shockwaves)
        val iter = shockwaves.iterator()
        while (iter.hasNext()) {
            val sw = iter.next()
            val t = (now - sw.startTimeMs).toFloat() / sw.durationMs.toFloat()
            if (t >= 1f) {
                iter.remove()
                continue
            }
            val eased = 1f - (1f - t) * (1f - t)
            val rad = logoBaseRadius * (0.95f + eased * 1.55f)
            val alpha = ((1f - t) * (1f - t) * 210f).toInt().coerceIn(0, 255)
            shockPaint.color = sw.color
            shockPaint.alpha = alpha
            shockPaint.strokeWidth = (4.5f * (1f - t * 0.65f)) * density
            canvas.drawCircle(logoCenterX, logoCenterY, rad, shockPaint)
        }

        // 6. Anéis orbitais duplos contra-rotativos ao redor do logotipo
        val outerAngle = (elapsedSec * 78f) % 360f
        val innerAngle = (-elapsedSec * 52f) % 360f

        outerSweep?.let { sweep ->
            shaderMatrix.setRotate(outerAngle, logoCenterX, logoCenterY)
            sweep.setLocalMatrix(shaderMatrix)
            outerRingPaint.shader = sweep
            ringRectOuter.set(
                logoCenterX - outerR, logoCenterY - outerR,
                logoCenterX + outerR, logoCenterY + outerR
            )
            canvas.drawOval(ringRectOuter, outerRingPaint)

            // Ponto luminoso de cometa na borda do anel externo
            val headRad = Math.toRadians((outerAngle + 187.0))
            val hx = logoCenterX + (cos(headRad) * outerR).toFloat()
            val hy = logoCenterY + (sin(headRad) * outerR).toFloat()
            sparkPaint.color = Color.argb(90, 0, 229, 255)
            canvas.drawCircle(hx, hy, 10f * density, sparkPaint)
            sparkPaint.color = Color.WHITE
            canvas.drawCircle(hx, hy, 3.6f * density, sparkPaint)
        }

        innerSweep?.let { sweep ->
            shaderMatrix.setRotate(innerAngle, logoCenterX, logoCenterY)
            sweep.setLocalMatrix(shaderMatrix)
            innerRingPaint.shader = sweep
            val innerR = logoBaseRadius * 1.31f
            ringRectInner.set(
                logoCenterX - innerR, logoCenterY - innerR,
                logoCenterX + innerR, logoCenterY + innerR
            )
            canvas.drawArc(ringRectInner, innerAngle, 75f, false, innerRingPaint)
            canvas.drawArc(ringRectInner, innerAngle + 120f, 60f, false, innerRingPaint)
            canvas.drawArc(ringRectInner, innerAngle + 240f, 75f, false, innerRingPaint)
        }

        if (isRunning) {
            postInvalidateOnAnimation()
        }
    }
}
