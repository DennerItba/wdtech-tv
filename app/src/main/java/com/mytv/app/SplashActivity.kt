package com.mytv.app

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.mytv.app.data.ChannelRepository
import com.mytv.app.ui.SplashEffectsView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@SuppressLint("CustomSplashScreen")
class SplashActivity : AppCompatActivity() {

    private lateinit var splashRoot: View
    private lateinit var effectsView: SplashEffectsView
    private lateinit var layoutLogoContainer: FrameLayout
    private lateinit var viewShimmer: View
    private lateinit var viewLaserLine: View
    private lateinit var layoutBrandTitle: LinearLayout
    private lateinit var txtBrandSubtitle: TextView
    private lateinit var txtVersionBadge: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var txtStatus: TextView
    private lateinit var splashCenterLayout: LinearLayout
    private lateinit var txtFooter: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val runningAnimators = mutableListOf<android.animation.Animator>()
    private var hasNavigated = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_splash)

        bindViews()
        setupVersionInfo()
        prepareInitialAnimationState()
        startCinematicEntrance()
        schedulePreloadAndNavigation()
    }

    private fun bindViews() {
        splashRoot = findViewById(R.id.splash_root_layout)
        effectsView = findViewById(R.id.splash_effects_view)
        layoutLogoContainer = findViewById(R.id.layout_logo_container)
        viewShimmer = findViewById(R.id.view_splash_shimmer)
        viewLaserLine = findViewById(R.id.view_splash_laser_line)
        layoutBrandTitle = findViewById(R.id.layout_brand_title)
        txtBrandSubtitle = findViewById(R.id.txt_brand_subtitle)
        txtVersionBadge = findViewById(R.id.txt_splash_version_badge)
        progressBar = findViewById(R.id.splash_progress)
        txtStatus = findViewById(R.id.txt_splash_status)
        splashCenterLayout = findViewById(R.id.splash_center_layout)
        txtFooter = findViewById(R.id.txt_splash_footer)
    }

    private fun setupVersionInfo() {
        val versionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "3.3.4"
        } catch (_: Exception) {
            "3.3.4"
        }
        txtVersionBadge.text = "VERSÃO $versionName"
        txtFooter.text = "WDTECH TV v$versionName • 4K Ultra HD • Auto-Sync Ao Vivo • Leanback Edition"
    }

    private fun prepareInitialAnimationState() {
        layoutLogoContainer.alpha = 0f
        layoutLogoContainer.scaleX = 0.25f
        layoutLogoContainer.scaleY = 0.25f
        layoutLogoContainer.rotation = -22f

        viewLaserLine.alpha = 0f
        viewLaserLine.scaleX = 0f

        layoutBrandTitle.alpha = 0f
        layoutBrandTitle.translationY = 40f

        txtBrandSubtitle.alpha = 0f
        txtBrandSubtitle.translationY = 24f

        txtVersionBadge.alpha = 0f
        txtVersionBadge.scaleX = 0.7f
        txtVersionBadge.scaleY = 0.7f

        progressBar.alpha = 0f
        progressBar.progress = 0

        txtStatus.alpha = 0f
        txtFooter.alpha = 0f
    }

    private fun startCinematicEntrance() {
        // Alinha o centro dos anéis orbitais exatamente atrás do logotipo oficial após o layout medir
        layoutLogoContainer.post {
            if (isFinishing || isDestroyed) return@post
            val locLogo = IntArray(2)
            val locRoot = IntArray(2)
            layoutLogoContainer.getLocationInWindow(locLogo)
            effectsView.getLocationInWindow(locRoot)
            val cx = (locLogo[0] - locRoot[0]) + layoutLogoContainer.width * 0.5f
            val cy = (locLogo[1] - locRoot[1]) + layoutLogoContainer.height * 0.5f
            val rad = layoutLogoContainer.width * 0.5f
            effectsView.setLogoAnchor(cx, cy, rad)
            effectsView.startAnimationLoop()
        }

        // FASE 1 (0ms - 820ms): Impacto heroico da Logo Oficial WDTECH com bounce elástico
        val logoEntrance = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(layoutLogoContainer, View.ALPHA, 0f, 1f).setDuration(420L),
                ObjectAnimator.ofFloat(layoutLogoContainer, View.SCALE_X, 0.25f, 1f).setDuration(820L),
                ObjectAnimator.ofFloat(layoutLogoContainer, View.SCALE_Y, 0.25f, 1f).setDuration(820L),
                ObjectAnimator.ofFloat(layoutLogoContainer, View.ROTATION, -22f, 0f).setDuration(780L)
            )
            interpolator = OvershootInterpolator(1.45f)
            start()
        }
        runningAnimators.add(logoEntrance)

        // Onda de choque Cyan no momento do impacto
        handler.postDelayed({
            if (!hasNavigated && !isFinishing) effectsView.triggerPulse(usePurple = false)
        }, 320L)

        // FASE 2 (500ms - 1200ms): Expansão da linha laser + entrada cinética da marca e slogan
        val laserAnim = AnimatorSet().apply {
            startDelay = 480L
            playTogether(
                ObjectAnimator.ofFloat(viewLaserLine, View.ALPHA, 0f, 1f).setDuration(300L),
                ObjectAnimator.ofFloat(viewLaserLine, View.SCALE_X, 0f, 1f).setDuration(620L)
            )
            interpolator = DecelerateInterpolator(2f)
            start()
        }
        runningAnimators.add(laserAnim)

        val titleAnim = AnimatorSet().apply {
            startDelay = 580L
            playTogether(
                ObjectAnimator.ofFloat(layoutBrandTitle, View.ALPHA, 0f, 1f).setDuration(500L),
                ObjectAnimator.ofFloat(layoutBrandTitle, View.TRANSLATION_Y, 40f, 0f).setDuration(550L)
            )
            interpolator = DecelerateInterpolator(2f)
            start()
        }
        runningAnimators.add(titleAnim)

        val subtitleAnim = AnimatorSet().apply {
            startDelay = 780L
            playTogether(
                ObjectAnimator.ofFloat(txtBrandSubtitle, View.ALPHA, 0f, 1f).setDuration(450L),
                ObjectAnimator.ofFloat(txtBrandSubtitle, View.TRANSLATION_Y, 24f, 0f).setDuration(480L),
                ObjectAnimator.ofFloat(txtVersionBadge, View.ALPHA, 0f, 1f).setDuration(420L),
                ObjectAnimator.ofFloat(txtVersionBadge, View.SCALE_X, 0.7f, 1f).setDuration(460L),
                ObjectAnimator.ofFloat(txtVersionBadge, View.SCALE_Y, 0.7f, 1f).setDuration(460L),
                ObjectAnimator.ofFloat(txtFooter, View.ALPHA, 0f, 1f).setDuration(500L)
            )
            interpolator = DecelerateInterpolator(1.8f)
            start()
        }
        runningAnimators.add(subtitleAnim)

        // FASE 3 (950ms+): Respiração suave contínua da logo + barra neon fluida + feixes shimmer
        handler.postDelayed({
            if (hasNavigated || isFinishing) return@postDelayed
            startLogoBreathing()
            triggerShimmerSweep()
        }, 950L)

        // Barra de progresso neon + mensagens dinâmicas
        val progressReveal = AnimatorSet().apply {
            startDelay = 950L
            playTogether(
                ObjectAnimator.ofFloat(progressBar, View.ALPHA, 0f, 1f).setDuration(350L),
                ObjectAnimator.ofFloat(txtStatus, View.ALPHA, 0f, 1f).setDuration(350L)
            )
            start()
        }
        runningAnimators.add(progressReveal)

        val progressAnim = ValueAnimator.ofInt(0, 100).apply {
            startDelay = 1000L
            duration = 1900L
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { anim ->
                val v = anim.animatedValue as Int
                progressBar.progress = v
                txtStatus.text = when {
                    v < 35 -> "⚡ Inicializando motor Turbo..."
                    v < 75 -> "📡 Sincronizando canais em Alta Definição..."
                    else -> "✨ WDTECH TV pronto para assistir!"
                }
            }
            start()
        }
        runningAnimators.add(progressAnim)

        // Segundo Shimmer + onda de choque Violeta para máximo brilho visual
        handler.postDelayed({
            if (!hasNavigated && !isFinishing) {
                effectsView.triggerPulse(usePurple = true)
                triggerShimmerSweep()
            }
        }, 1950L)
    }

    private fun startLogoBreathing() {
        val scaleX = ObjectAnimator.ofFloat(layoutLogoContainer, View.SCALE_X, 1f, 1.045f).apply {
            duration = 950L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
        }
        val scaleY = ObjectAnimator.ofFloat(layoutLogoContainer, View.SCALE_Y, 1f, 1.045f).apply {
            duration = 950L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
        }
        val floatY = ObjectAnimator.ofFloat(layoutLogoContainer, View.TRANSLATION_Y, 0f, -8f).apply {
            duration = 1100L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
        }
        val set = AnimatorSet().apply {
            playTogether(scaleX, scaleY, floatY)
            start()
        }
        runningAnimators.add(set)
    }

    private fun triggerShimmerSweep() {
        val travel = (layoutLogoContainer.width.coerceAtLeast(220)) * 1.15f
        viewShimmer.translationX = -travel
        viewShimmer.alpha = 0f

        val sweep = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(viewShimmer, View.TRANSLATION_X, -travel, travel).setDuration(720L),
                ObjectAnimator.ofFloat(viewShimmer, View.ALPHA, 0f, 0.85f, 0f).setDuration(720L)
            )
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
        runningAnimators.add(sweep)
    }

    private fun schedulePreloadAndNavigation() {
        // Pré-aquece os canais em segundo plano sem travar a animação 60fps
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ChannelRepository.getCategories()
            } catch (t: Throwable) {
                Log.e("WDTECH_SPLASH", "Erro no pré-carregamento em background", t)
            }
        }

        // Saída cinematográfica com zoom suave aos 3.05s
        handler.postDelayed({
            performExitTransition()
        }, 3050L)

        // Watchdog de segurança: nunca fica preso na Splash
        handler.postDelayed({
            navigateToMain()
        }, 4000L)
    }

    private fun performExitTransition() {
        if (hasNavigated || isFinishing) return
        val exitAnim = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(splashCenterLayout, View.SCALE_X, 1f, 1.12f).setDuration(320L),
                ObjectAnimator.ofFloat(splashCenterLayout, View.SCALE_Y, 1f, 1.12f).setDuration(320L),
                ObjectAnimator.ofFloat(splashCenterLayout, View.ALPHA, 1f, 0f).setDuration(320L),
                ObjectAnimator.ofFloat(txtFooter, View.ALPHA, 1f, 0f).setDuration(260L)
            )
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
        runningAnimators.add(exitAnim)
        handler.postDelayed({
            navigateToMain()
        }, 310L)
    }

    private fun navigateToMain() {
        if (hasNavigated) return
        hasNavigated = true
        handler.removeCallbacksAndMessages(null)
        effectsView.stopAnimationLoop()
        runningAnimators.forEach { try { it.cancel() } catch (_: Throwable) {} }

        try {
            val intent = Intent(this, MainActivity::class.java)
            startActivity(intent)
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            finish()
        } catch (t: Throwable) {
            Log.e("WDTECH_SPLASH", "Erro ao iniciar MainActivity", t)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        // Qualquer tecla pressionada no controle remoto avança imediatamente
        navigateToMain()
        return true
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        if (::effectsView.isInitialized) {
            effectsView.stopAnimationLoop()
        }
        runningAnimators.forEach { try { it.cancel() } catch (_: Throwable) {} }
        runningAnimators.clear()
    }
}
