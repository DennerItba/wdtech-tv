package com.mytv.app

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import coil.load
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.TsExtractor
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.mytv.app.adapter.PlaybackHistoryAdapter
import com.mytv.app.utils.AppSettings
import android.widget.RadioButton
import android.widget.RadioGroup
import android.util.TypedValue
import androidx.appcompat.app.AlertDialog
import androidx.media3.common.C
import androidx.media3.ui.CaptionStyleCompat

import com.mytv.app.data.PlaybackRepository
import com.mytv.app.model.Channel
import com.mytv.app.model.EpgProgram
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class PlayerActivity : AppCompatActivity() {

    private var player: ExoPlayer? = null
    private var playerIsVodMode: Boolean? = null
    private lateinit var playerView: PlayerView
    private lateinit var overlayView: View
    private lateinit var bufferingProgress: ProgressBar
    private lateinit var btnBack: Button
    private lateinit var btnAspectRatio: Button

    private val bufferingHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var bufferingLabelText: String = "CONECTANDO SINAL..."
    private val showBufferingRunnable = Runnable {
        bufferingProgress.visibility = android.view.View.VISIBLE
        findViewById<TextView>(R.id.txt_player_buffering_speed)?.apply {
            text = bufferingLabelText
            visibility = android.view.View.VISIBLE
        }
    }

    private fun showBufferingWithDebounce(delayMs: Long = 700L, customText: String? = null) {
        bufferingLabelText = customText ?: when {
            isSeriesEpisode() -> "CARREGANDO EPISÓDIO..."
            isCurrentVod() -> "CARREGANDO FILME..."
            else -> "CONECTANDO SINAL..."
        }
        bufferingHandler.removeCallbacks(showBufferingRunnable)
        bufferingHandler.postDelayed(showBufferingRunnable, delayMs)
    }

    private fun hideBuffering() {
        bufferingHandler.removeCallbacks(showBufferingRunnable)
        bufferingProgress.visibility = android.view.View.GONE
        findViewById<View>(R.id.txt_player_buffering_speed)?.visibility = android.view.View.GONE
    }

    private val vodHudHandler = Handler(Looper.getMainLooper())
    private val vodHudRunnable = object : Runnable {
        override fun run() {
            if (!isFinishing && !isDestroyed && overlayView.visibility == View.VISIBLE && isCurrentVod()) {
                currentChannel?.let { updatePlayerHUD(it) }
                vodHudHandler.postDelayed(this, 1000L)
            }
        }
    }

    // Navegacao por Canais (Zapping)
    private var channelList: ArrayList<Channel> = arrayListOf()
    private var currentChannelIndex: Int = -1
    private var currentResizeMode: Int = AspectRatioFrameLayout.RESIZE_MODE_FIT

    // Componentes de Playback / 7 Dias Gravados
    private lateinit var txtBadgeMode: TextView
    private lateinit var txtPlaybackBadge: TextView
    private lateinit var layoutPlaybackControls: View
    private lateinit var btnRewind: Button
    private lateinit var btnForward: Button
    private lateinit var btnRestart: Button
    private lateinit var btnLive: Button
    private lateinit var btnHistory: Button
    private lateinit var txtPlaybackStatus: TextView

    // Estado do Playback / Timeshift
    private var isPlaybackMode = false
    private var playbackOffsetSeconds: Long = 0L
    private var playbackProgramTitle: String? = null
    private var currentStreamUrl: String? = null

    // Componentes do Card de Erro / Reconexão
    private lateinit var errorLayout: View
    private lateinit var txtErrorTitle: TextView
    private lateinit var txtErrorMessage: TextView
    private lateinit var txtErrorCountdown: TextView
    private lateinit var btnErrorRetry: Button
    private lateinit var btnErrorBack: Button

    private var currentChannel: Channel? = null
    private var retryCount = 0
    private val maxAutoRetries = 6
    private val retryHandler = Handler(Looper.getMainLooper())
    private var retryRunnable: Runnable? = null

    private val hideHandler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable {
        overlayView.animate().alpha(0f).setDuration(300).withEndAction {
            overlayView.visibility = View.GONE
        }.start()
    }

    private fun updatePlayerHUD(channel: Channel) {
        val isVod = channel.id.startsWith("vod_") ||
                    currentStreamUrl?.contains("/movie/") == true ||
                    currentStreamUrl?.contains("/series/") == true ||
                    channel.category.contains("Filmes", ignoreCase = true) ||
                    channel.category.contains("Séries", ignoreCase = true)

        val num = channel.number.toIntOrNull()
        findViewById<TextView>(R.id.txt_player_channel_number)?.text = if (isVod) (if (channel.category.contains("Série", ignoreCase = true)) "🍿" else "🎬") else (num?.toString() ?: channel.number)
        findViewById<TextView>(R.id.txt_player_channel_title)?.text = channel.title.uppercase()

        val imgLogo = findViewById<ImageView>(R.id.img_player_channel_logo)
        if (imgLogo != null) {
            if (!channel.logoUrl.isNullOrEmpty()) {
                imgLogo.load(channel.logoUrl) {
                    crossfade(false)
                    placeholder(R.drawable.logo)
                    error(R.drawable.logo)
                }
            } else {
                imgLogo.setImageResource(R.drawable.logo)
            }
        }

        if (isVod) {
            val isSeries = channel.category.contains("Série", ignoreCase = true) || channel.id.startsWith("vod_ep_")
            findViewById<TextView>(R.id.txt_player_label_atual)?.text = if (isSeries) "Série: " else "Filme: "
            findViewById<TextView>(R.id.txt_player_epg_now_title)?.text = channel.title
            findViewById<TextView>(R.id.txt_player_label_proximo)?.visibility = View.GONE
            findViewById<TextView>(R.id.txt_player_epg_next)?.apply {
                visibility = View.VISIBLE
                text = if (isSeries && channelList.size > 1) {
                    "◀◀ -15s  •  [OK] Play/Pause  •  +15s ▶▶  •  CH± Episódio"
                } else {
                    "◀◀ -15s  •  [OK] Play/Pause  •  +15s ▶▶  •  [MENU] Áudio/Legenda"
                }
            }
            val dur = player?.duration ?: 0L
            val pos = player?.currentPosition ?: 0L
            if (dur > 0) {
                findViewById<TextView>(R.id.txt_player_epg_time)?.text = "${formatDurationMs(pos)} / ${formatDurationMs(dur)}"
                findViewById<ProgressBar>(R.id.pb_player_epg)?.progress = ((pos * 100) / dur).toInt().coerceIn(0, 100)
            } else {
                findViewById<TextView>(R.id.txt_player_epg_time)?.text = "CINEMA HD"
                findViewById<ProgressBar>(R.id.pb_player_epg)?.progress = 0
            }
            return
        }

        findViewById<TextView>(R.id.txt_player_label_atual)?.text = "Atual: "
        findViewById<TextView>(R.id.txt_player_label_proximo)?.visibility = View.VISIBLE
        findViewById<TextView>(R.id.txt_player_epg_next)?.visibility = View.VISIBLE

        val epg = channel.currentProgram
        if (epg != null) {
            findViewById<TextView>(R.id.txt_player_epg_now_title)?.text = epg.title
            findViewById<TextView>(R.id.txt_player_epg_time)?.text = "${epg.startTime} - ${epg.endTime}"
            findViewById<ProgressBar>(R.id.pb_player_epg)?.progress = epg.getProgressPercent().coerceIn(5, 95)
        } else {
            findViewById<TextView>(R.id.txt_player_epg_now_title)?.text = "Transmissão Ao Vivo (${channel.quality})"
            findViewById<TextView>(R.id.txt_player_epg_time)?.text = "24 Horas"
            findViewById<ProgressBar>(R.id.pb_player_epg)?.progress = 50
        }

        val nextEpg = channel.nextProgram
        if (nextEpg != null) {
            findViewById<TextView>(R.id.txt_player_epg_next)?.text = "${nextEpg.title} (${nextEpg.startTime})"
        } else {
            findViewById<TextView>(R.id.txt_player_epg_next)?.text = "Programação contínua 24H"
        }
    }

    private fun formatDurationMs(ms: Long): String {
        val totalSec = ms / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) String.format("%02d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_player)

        playerView = findViewById(R.id.player_view)
        overlayView = findViewById(R.id.player_overlay)
        bufferingProgress = findViewById(R.id.player_buffering)
        btnBack = findViewById(R.id.btn_player_back)
        btnAspectRatio = findViewById(R.id.btn_player_aspect_ratio)
        btnAspectRatio.setOnClickListener {
            toggleAspectRatio()
        }
        val btnPlayerSettings = findViewById<Button>(R.id.btn_player_settings)
        btnPlayerSettings?.setOnClickListener {
            showPlaybackSettingsDialog()
        }

        // Controles de Playback
        txtBadgeMode = findViewById(R.id.txt_player_badge_mode)
        txtPlaybackBadge = findViewById(R.id.txt_player_playback_badge)
        layoutPlaybackControls = findViewById(R.id.layout_player_playback_controls)
        btnRewind = findViewById(R.id.btn_player_rewind)
        btnForward = findViewById(R.id.btn_player_forward)
        btnRestart = findViewById(R.id.btn_player_restart)
        btnLive = findViewById(R.id.btn_player_live)
        btnHistory = findViewById(R.id.btn_player_history)
        txtPlaybackStatus = findViewById(R.id.txt_player_playback_status)

        // Inicializa controles do Card de Erro
        errorLayout = findViewById(R.id.player_error_layout)
        txtErrorTitle = findViewById(R.id.txt_player_error_title)
        txtErrorMessage = findViewById(R.id.txt_player_error_message)
        txtErrorCountdown = findViewById(R.id.txt_player_error_countdown)
        btnErrorRetry = findViewById(R.id.btn_player_error_retry)
        btnErrorBack = findViewById(R.id.btn_player_error_back)

        btnErrorRetry.setOnClickListener {
            retryCount = 0
            val ch = currentChannel ?: return@setOnClickListener
            errorLayout.visibility = View.GONE
            startStream(ch, null)
        }

        btnErrorBack.setOnClickListener {
            finish()
        }

        val channel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getSerializableExtra(EXTRA_CHANNEL, Channel::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getSerializableExtra(EXTRA_CHANNEL) as? Channel
        }

        if (channel == null || channel.streamUrl.isEmpty()) {
            Toast.makeText(this, R.string.error_stream, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        // Garante enriquecimento com Playback
        val enriched = if (channel.currentProgram == null || !channel.hasPlayback) {
            com.mytv.app.data.EpgRepository.enrichChannel(channel)
        } else {
            channel
        }

        this.currentChannel = enriched

        // Recebe a lista completa de canais para zapping direto pelo controle remoto
        val extraList = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getSerializableExtra(EXTRA_CHANNEL_LIST, ArrayList::class.java) as? ArrayList<Channel>
        } else {
            @Suppress("DEPRECATION")
            intent.getSerializableExtra(EXTRA_CHANNEL_LIST) as? ArrayList<Channel>
        }
        if (!extraList.isNullOrEmpty()) {
            this.channelList = extraList
            this.currentChannelIndex = intent.getIntExtra(EXTRA_CHANNEL_INDEX, -1)
            if (this.currentChannelIndex == -1) {
                this.currentChannelIndex = extraList.indexOfFirst { it.id == channel.id }
            }
        }

        updatePlayerHUD(enriched)

        // Busca assincronamente o EPG ao vivo no player
        lifecycleScope.launch {
            val livePrograms = com.mytv.app.data.EpgRepository.fetchLiveEpg(enriched)
            if (livePrograms != null && !isFinishing && !isDestroyed) {
                val liveNow = livePrograms.first
                val liveNext = livePrograms.second
                findViewById<TextView>(R.id.txt_player_epg_now_title)?.text = liveNow.title
                findViewById<TextView>(R.id.txt_player_epg_time)?.text = "${liveNow.startTime} - ${liveNow.endTime}"
                findViewById<ProgressBar>(R.id.pb_player_epg)?.progress = liveNow.getProgressPercent().coerceIn(5, 95)
                if (liveNext != null) {
                    findViewById<TextView>(R.id.txt_player_epg_next)?.text = "${liveNext.title} (${liveNext.startTime})"
                }
            }
        }

        // Configuração visual dos recursos de Playback
        if (enriched.hasPlayback) {
            txtPlaybackBadge.visibility = View.VISIBLE
            layoutPlaybackControls.visibility = View.VISIBLE

            btnRewind.setOnClickListener { rewind(60) }
            btnForward.setOnClickListener { forward(60) }
            btnRestart.setOnClickListener { restartProgram() }
            btnLive.setOnClickListener { playLiveStream() }
            btnHistory.setOnClickListener {
                val pIntent = android.content.Intent(this, PlaybackActivity::class.java).apply {
                    putExtra(PlaybackActivity.EXTRA_SELECTED_CHANNEL, enriched)
                    putExtra(PlaybackActivity.EXTRA_CHANNEL_LIST, ArrayList(channelList))
                }
                startActivity(pIntent)
            }
        } else {
            txtPlaybackBadge.visibility = View.GONE
            layoutPlaybackControls.visibility = View.GONE
        }

        btnBack.setOnClickListener {
            finish()
        }

        val playbackOffset = intent.getLongExtra(EXTRA_PLAYBACK_OFFSET, 0L)
        val playbackTitle = intent.getStringExtra(EXTRA_PLAYBACK_TITLE)
        if (playbackOffset > 0L) {
            playTimeshift(playbackOffset, playbackTitle)
        } else {
            startStream(enriched, null)
        }
        showOverlayTemporarily()
    }

    private fun toggleAspectRatio() {
        currentResizeMode = when (currentResizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        playerView.resizeMode = currentResizeMode
        val label = when (currentResizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FIT -> "Original (16:9)"
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom (Sem Bordas)"
            else -> "Esticar (Preencher)"
        }
        btnAspectRatio.text = "📐 $label"
        Toast.makeText(this, "Formato: $label", Toast.LENGTH_SHORT).show()
        showOverlayTemporarily()
    }

    private fun zapChannel(direction: Int) {
        if (channelList.isEmpty()) return
        val newIndex = (currentChannelIndex + direction).coerceIn(0, channelList.size - 1)
        if (newIndex == currentChannelIndex) return
        zapToIndex(newIndex)
    }

    private fun zapToIndex(newIndex: Int) {
        if (newIndex < 0 || newIndex >= channelList.size) return
        currentChannelIndex = newIndex
        val nextChannel = channelList[newIndex]
        nextEpisodePromptShown = false

        val enriched = if (nextChannel.currentProgram == null || !nextChannel.hasPlayback) {
            com.mytv.app.data.EpgRepository.enrichChannel(nextChannel)
        } else nextChannel
        this.currentChannel = enriched
        com.mytv.app.data.UserLibraryRepository.addRecentChannel(this, enriched.id)

        updatePlayerHUD(enriched)

        if (enriched.hasPlayback) {
            txtPlaybackBadge.visibility = View.VISIBLE
            layoutPlaybackControls.visibility = View.VISIBLE
        } else {
            txtPlaybackBadge.visibility = View.GONE
            layoutPlaybackControls.visibility = View.GONE
        }

        startStream(enriched, null)
        showOverlayTemporarily()
        Toast.makeText(this, "CH ${enriched.number} • ${enriched.title}", Toast.LENGTH_SHORT).show()
    }

    
    // --- Tecnologia Netflix: Stall Watchdog & Multi-CDN Auto-Failover ---
    private val stallWatchdogHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var stallWatchdogRunnable: Runnable? = null
    private var streamCandidates: List<String> = emptyList()
    private var currentCandidateIndex: Int = 0

    private fun cancelStallWatchdog() {
        stallWatchdogRunnable?.let { stallWatchdogHandler.removeCallbacks(it) }
        stallWatchdogRunnable = null
    }

    private fun startStallWatchdog(channel: Channel) {
        cancelStallWatchdog()
        val isVod = isCurrentVod()
        val timeoutMs = if (isVod) 28_000L else 18_000L
        val bufferedBefore = player?.bufferedPosition ?: 0L
        val runnable = Runnable {
            val active = currentChannel ?: channel
            val p = player
            if (!isFinishing && !isDestroyed && p != null && (p.playbackState == Player.STATE_BUFFERING || p.playbackState == Player.STATE_IDLE)) {
                // Se o buffer continuou recebendo dados de vídeo, NÃO derruba a conexão — aguarda o 1º quadro!
                if (p.bufferedPosition > bufferedBefore + 500L) {
                    startStallWatchdog(active)
                    return@Runnable
                }
                android.util.Log.w("WDTECH_NETFLIX", "Stall real detectado (${timeoutMs / 1000}s sem dados) em ${active.title}. Acionando recuperação...")
                triggerAutoFailover(active, "Stall de buffer (${timeoutMs / 1000}s sem dados)")
            }
        }
        stallWatchdogRunnable = runnable
        stallWatchdogHandler.postDelayed(runnable, timeoutMs)
    }

    private fun buildStreamCandidates(channel: Channel, customUrl: String? = null): List<String> {
        val result = mutableListOf<String>()
        val activeHost = com.mytv.app.data.ChannelRepository.getActiveServerHost()
        val base = com.mytv.app.data.XtreamAccountManager.getServerBase(this)
        val baseHost = com.mytv.app.data.XtreamAccountManager.getServerHost(this)
        val user = com.mytv.app.data.XtreamAccountManager.getUsername(this)
        val pass = com.mytv.app.data.XtreamAccountManager.getPassword(this)

        if (!customUrl.isNullOrEmpty()) {
            result.add(customUrl)
        }

        val primaryUrl = customUrl ?: channel.streamUrl
        val isVod = channel.id.startsWith("vod_") ||
            primaryUrl.contains("/movie/") ||
            primaryUrl.contains("/series/") ||
            primaryUrl.endsWith(".mp4", ignoreCase = true) ||
            primaryUrl.endsWith(".mkv", ignoreCase = true)

        if (isVod) {
            if (channel.streamUrl.isNotEmpty() && !result.contains(channel.streamUrl)) {
                result.add(channel.streamUrl)
            }
            // Rota alternativa no servidor upstream oficial (para failover de VOD sem perder o filme)
            val vodPath = Regex("""(/(?:movie|series)/[^?#]+)$""").find(primaryUrl)?.groupValues?.get(1)
            if (!vodPath.isNullOrEmpty() && activeHost.isNotBlank() && !activeHost.equals(baseHost, ignoreCase = true)) {
                val altUpstream = "http://$activeHost:80$vodPath"
                if (!result.contains(altUpstream)) result.add(altUpstream)
            }
            for (b in channel.backupUrls) {
                if (b.isNotEmpty() && !result.contains(b)) result.add(b)
            }
            return result
        }

        val sid = channel.id.removePrefix("ch_").removePrefix("ch_jogos_")
            .ifEmpty { Regex("""/(\d+)(?:\.ts|\.m3u8)?$""").find(primaryUrl)?.groupValues?.get(1) ?: "" }

        if (sid.isNotEmpty()) {
            // 1º) Servidor Principal TS Direto
            val u1 = "$base/live/$user/$pass/$sid.ts"
            if (!result.contains(u1)) result.add(u1)

            // 2º) Servidor Principal HLS M3U8 (rota oficial /live/)
            val u2 = "$base/live/$user/$pass/$sid.m3u8"
            if (!result.contains(u2)) result.add(u2)

            // 3º) Servidor Upstream Oficial TS (atualizado dinamicamente via API)
            val u3 = "http://$activeHost:80/live/$user/$pass/$sid.ts"
            if (!result.contains(u3)) result.add(u3)

            // 4º) Servidor Upstream Oficial HLS M3U8
            val u4 = "http://$activeHost:80/live/$user/$pass/$sid.m3u8"
            if (!result.contains(u4)) result.add(u4)

            // 5º) Rota Alternativa TS curta
            val u5 = "$base/$user/$pass/$sid.ts"
            if (!result.contains(u5)) result.add(u5)

            // 6º) Raw Stream Fallback
            val u6 = "http://$baseHost/$user/$pass/$sid"
            if (!result.contains(u6)) result.add(u6)
        }

        if (channel.streamUrl.isNotEmpty() && !result.contains(channel.streamUrl)) {
            result.add(channel.streamUrl)
        }
        for (b in channel.backupUrls) {
            if (b.isNotEmpty() && !result.contains(b)) {
                result.add(b)
            }
        }
        return result
    }

    private fun triggerAutoFailover(channel: Channel, reason: String) {
        if (isFinishing || isDestroyed) return
        cancelStallWatchdog()
        if (streamCandidates.isEmpty()) {
            streamCandidates = buildStreamCandidates(channel)
        }
        if (streamCandidates.isEmpty()) {
            hideBuffering()
            return
        }

        val isVod = isCurrentVod()
        val isAuthLimit = reason.contains("401", ignoreCase = true) || reason.contains("403", ignoreCase = true)

        if (isVod) {
            // Preserva o segundo exato do filme/episódio para continuar sem voltar ao 00:00!
            val curPos = player?.currentPosition ?: 0L
            if (curPos > 5_000L) {
                channel.resumePositionMs = curPos
                saveCurrentWatchProgress()
            }

            retryCount++
            if (retryCount > 4) {
                try { player?.stop() } catch (_: Throwable) {}
                hideBuffering()
                txtErrorTitle.text = if (isAuthLimit) "Limite de Telas da Conta Atingido" else "Instabilidade no Servidor de Vídeo"
                txtErrorMessage.text = if (isAuthLimit) {
                    "Sua conta atingiu o limite máximo de conexões simultâneas em outro aparelho.\nFeche o app em outra TV/celular e pressione 'Tentar Novamente'."
                } else {
                    "O servidor interrompeu temporariamente o envio deste título.\nSeu progresso foi salvo — clique em 'Tentar Novamente' para retomar."
                }
                txtErrorCountdown.text = "Aguarde 3 segundos antes de tentar novamente."
                errorLayout.visibility = View.VISIBLE
                btnErrorRetry.requestFocus()
                return
            }

            // Fecha a conexão anterior imediatamente para liberar o slot no servidor (evita HTTP 403!)
            try {
                player?.stop()
            } catch (_: Throwable) {}

            currentCandidateIndex = (currentCandidateIndex + 1) % streamCandidates.size
            val nextUrl = streamCandidates[currentCandidateIndex]
            val backoffMs = 2_200L * retryCount
            android.util.Log.i("WDTECH_NETFLIX", "Recuperação VOD [$retryCount/4] em ${backoffMs}ms -> $nextUrl ($reason)")

            showBufferingWithDebounce(100L, "ESTABILIZANDO CONEXÃO ($retryCount/4)...")
            errorLayout.visibility = View.GONE

            retryHandler.removeCallbacksAndMessages(null)
            retryHandler.postDelayed({
                if (!isFinishing && !isDestroyed) {
                    startStreamInternal(channel, nextUrl)
                }
            }, backoffMs)
            return
        }

        // TV Ao Vivo: fecha socket antigo antes de abrir novo para nunca estourar as conexões simultâneas (HTTP 401)
        try {
            player?.stop()
        } catch (_: Throwable) {}

        retryCount++
        if (retryCount > maxAutoRetries) {
            hideBuffering()
            txtErrorTitle.text = if (isAuthLimit) "Limite de Telas da Conta Atingido" else "Canal Temporariamente Indisponível"
            txtErrorMessage.text = if (isAuthLimit) {
                "Todas as conexões simultâneas desta conta estão ocupadas no momento (HTTP 401).\nFeche o app em outro dispositivo ou tente novamente em instantes."
            } else {
                "O servidor do canal ${channel.title} não respondeu após $maxAutoRetries rotas.\nTente novamente ou escolha outro canal/qualidade (HD/SD)."
            }
            txtErrorCountdown.text = "Pressione OK em 'Tentar Novamente' ou Voltar à Grade."
            errorLayout.visibility = View.VISIBLE
            btnErrorRetry.requestFocus()
            return
        }

        currentCandidateIndex = (currentCandidateIndex + 1) % streamCandidates.size
        val nextUrl = streamCandidates[currentCandidateIndex]
        val delayMs = if (isAuthLimit) 2_800L else 1_400L
        android.util.Log.i("WDTECH_NETFLIX", "Failover TV [$retryCount/$maxAutoRetries] em ${delayMs}ms -> $nextUrl ($reason)")

        val statusLabel = if (isAuthLimit) {
            "AGUARDANDO VAGA NO SERVIDOR ($retryCount/$maxAutoRetries)..."
        } else {
            "BUSCANDO ROTA ALTERNATIVA ($retryCount/$maxAutoRetries)..."
        }
        showBufferingWithDebounce(100L, statusLabel)
        errorLayout.visibility = View.GONE

        retryHandler.removeCallbacksAndMessages(null)
        retryHandler.postDelayed({
            if (!isFinishing && !isDestroyed) {
                startStreamInternal(channel, nextUrl)
            }
        }, delayMs)
    }

    private fun startStream(channel: Channel, customUrl: String? = null) {
        cancelStallWatchdog()
        retryHandler.removeCallbacksAndMessages(null)
        retryCount = 0
        streamCandidates = buildStreamCandidates(channel, customUrl)
        currentCandidateIndex = 0
        val targetUrl = streamCandidates.firstOrNull() ?: channel.streamUrl
        if (targetUrl.isEmpty()) {
            hideBuffering()
            return
        }
        startStreamInternal(channel, targetUrl)
    }

    private fun startStreamInternal(channel: Channel, targetUrl: String) {
        this.currentStreamUrl = targetUrl

        // Limpa estado de erro anterior
        retryHandler.removeCallbacksAndMessages(null)
        errorLayout.visibility = View.GONE

        val isVodMedia = targetUrl.endsWith(".mp4", ignoreCase = true) ||
                         targetUrl.endsWith(".mkv", ignoreCase = true) ||
                         targetUrl.contains("/movie/") ||
                         targetUrl.contains("/series/") ||
                         (currentChannel?.id?.startsWith("vod_") == true) ||
                         (currentChannel?.category?.contains("Filmes", ignoreCase = true) == true) ||
                         (currentChannel?.category?.contains("Séries", ignoreCase = true) == true)

        showBufferingWithDebounce(
            delayMs = 150L,
            customText = when {
                isSeriesEpisode() -> "CARREGANDO EPISÓDIO..."
                isVodMedia -> "CARREGANDO FILME..."
                else -> "CONECTANDO SINAL..."
            }
        )

        val dataSourceFactory = if (isVodMedia) {
            com.mytv.app.network.TurboNetworkFactory.createVodDataSourceFactory(this)
        } else {
            com.mytv.app.network.TurboNetworkFactory.createDataSourceFactory(this)
        }

        // Recria o player se mudou de modo (TV Ao Vivo <-> Cinema VOD) para aplicar o LoadControl ideal
        if (player != null && playerIsVodMode != isVodMedia) {
            try {
                player?.release()
            } catch (_: Throwable) {}
            player = null
        }

        val loadControl = if (isVodMedia) {
            // Buffer Cinema Netflix: início rápido (1.5s), 90s de folga à frente e 15s de back-buffer para -15s instantâneo
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    25_000,  // minBufferMs
                    90_000,  // maxBufferMs (1m30s de proteção anti-travamento)
                    1_500,   // bufferForPlaybackMs (abertura veloz)
                    4_000    // bufferForPlaybackAfterRebufferMs (retomada estável sem engasgos)
                )
                .setTargetBufferBytes(32 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(true)
                .setBackBuffer(15_000, true)
                .build()
        } else {
            val bufCfg = AppSettings.getBufferConfig(this)
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    bufCfg.minBufferMs,
                    bufCfg.maxBufferMs,
                    bufCfg.bufferForPlaybackMs,
                    bufCfg.afterRebufferMs
                )
                .setPrioritizeTimeOverSizeThresholds(true)
                .setBackBuffer(0, false)
                .build()
        }

        val trackSelector = androidx.media3.exoplayer.trackselection.DefaultTrackSelector(this).apply {
            setParameters(
                buildUponParameters()
                    .setAllowVideoMixedMimeTypeAdaptiveness(true)
                    .setAllowVideoNonSeamlessAdaptiveness(true)
                    .setExceedRendererCapabilitiesIfNecessary(true)
                    .setTunnelingEnabled(false)
            )
        }

        val renderersFactory = DefaultRenderersFactory(this).apply {
            setEnableDecoderFallback(true)
            setAllowedVideoJoiningTimeMs(5000)
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
        }

        val exo = player ?: ExoPlayer.Builder(this, renderersFactory)
            .setLoadControl(loadControl)
            .setTrackSelector(trackSelector)
            .build().apply {
            playerIsVodMode = isVodMedia
            playWhenReady = true
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    val activeCh = currentChannel ?: channel
                    when (state) {
                        Player.STATE_BUFFERING -> {
                            showBufferingWithDebounce(if (isCurrentVod()) 900L else 500L)
                            startStallWatchdog(activeCh)
                        }
                        Player.STATE_READY -> {
                            cancelStallWatchdog()
                            hideBuffering()
                            errorLayout.visibility = View.GONE
                            retryCount = 0
                            if (activeCh.resumePositionMs > 0L) {
                                val targetPos = activeCh.resumePositionMs
                                activeCh.resumePositionMs = 0L
                                this@apply.seekTo(targetPos)
                                Toast.makeText(this@PlayerActivity, "▶ Continuando de onde parou", Toast.LENGTH_SHORT).show()
                            }
                            updatePlayerHUD(activeCh)
                            startProgressTracking()
                        }
                        Player.STATE_ENDED -> {
                            cancelStallWatchdog()
                            hideBuffering()
                            val dur = this@apply.duration
                            if (dur > 0) {
                                com.mytv.app.data.WatchProgressRepository.removeProgress(this@PlayerActivity, activeCh.id)
                            }
                            if (isSeriesEpisode() && currentChannelIndex + 1 < channelList.size) {
                                Toast.makeText(this@PlayerActivity, "⏭ Iniciando próximo episódio...", Toast.LENGTH_SHORT).show()
                                zapToIndex(currentChannelIndex + 1)
                            } else if (!isPlaybackMode && !isCurrentVod()) {
                                triggerAutoFailover(activeCh, "Stream finalizado pelo servidor (EOF)")
                            }
                        }
                        Player.STATE_IDLE -> {
                            hideBuffering()
                        }
                    }
                }

                override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                    updateRealTechOsd(videoSize.width, videoSize.height)
                }

                override fun onPlayerError(error: PlaybackException) {
                    cancelStallWatchdog()
                    val activeCh = currentChannel ?: channel
                    val httpCode = (error.cause as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode
                    val detail = if (httpCode != null) "HTTP $httpCode (${error.errorCodeName})" else error.errorCodeName
                    triggerAutoFailover(activeCh, "Erro no player: $detail")
                }
            })
        }

        val extractorsFactory = DefaultExtractorsFactory().apply {
            setTsExtractorMode(TsExtractor.MODE_MULTI_PMT)
            setTsExtractorFlags(
                DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                DefaultTsPayloadReaderFactory.FLAG_IGNORE_SPLICE_INFO_STREAM
            )
            setConstantBitrateSeekingEnabled(true)
        }

        val mediaItemBuilder = MediaItem.Builder().setUri(targetUrl)
        if (targetUrl.endsWith(".ts") || targetUrl.contains(".ts?")) {
            mediaItemBuilder.setMimeType(MimeTypes.VIDEO_MP2T)
        }
        val mediaItem = mediaItemBuilder.build()

        val errorPolicy = androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy(if (isVodMedia) 6 else 4)

        val mediaSource = if (targetUrl.contains(".m3u8")) {
            HlsMediaSource.Factory(dataSourceFactory)
                .setAllowChunklessPreparation(true)
                .setLoadErrorHandlingPolicy(errorPolicy)
                .createMediaSource(mediaItem)
        } else if (isVodMedia) {
            androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(dataSourceFactory, extractorsFactory)
                .setLoadErrorHandlingPolicy(errorPolicy)
                .createMediaSource(mediaItem)
        } else {
            DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
                .setLoadErrorHandlingPolicy(errorPolicy)
                .createMediaSource(mediaItem)
        }

        exo.stop()
        exo.clearMediaItems()
        exo.setPlaybackSpeed(1.0f)
        startStallWatchdog(channel)
        exo.setMediaSource(mediaSource)
        exo.prepare()
        exo.play()

        playerView.player = exo
        this.player = exo
    }

    private fun playTimeshift(offsetSeconds: Long, progTitle: String? = null) {
        val channel = currentChannel ?: return
        isPlaybackMode = true
        playbackOffsetSeconds = offsetSeconds.coerceAtLeast(60).coerceAtMost(7 * 24 * 3600)
        playbackProgramTitle = progTitle

        txtBadgeMode.text = "⟲ REPLAY"
        txtBadgeMode.setBackgroundResource(R.drawable.badge_playback)

        val offsetHours = playbackOffsetSeconds / 3600
        val offsetMinutes = (playbackOffsetSeconds % 3600) / 60
        val offsetText = if (offsetHours > 0) {
            "-${offsetHours}h ${offsetMinutes}m"
        } else {
            "-${offsetMinutes}m"
        }

        val status = if (!progTitle.isNullOrEmpty()) {
            "⟲ Gravado: $progTitle ($offsetText) • [Ao Vivo] p/ voltar"
        } else {
            "⟲ Replay: $offsetText atrás • [Ao Vivo] p/ voltar"
        }
        txtPlaybackStatus.text = status

        val timeshiftUrl = PlaybackRepository.getPlaybackUrl(channel, playbackOffsetSeconds)
        startStream(channel, timeshiftUrl)
        showOverlayTemporarily()
    }

    private fun playProgram(program: EpgProgram) {
        val now = System.currentTimeMillis()
        val offset = ((now - program.startTimestamp) / 1000).coerceAtLeast(60)
        Toast.makeText(this, "▶ Reproduzindo gravação: ${program.title}", Toast.LENGTH_SHORT).show()
        playTimeshift(offset, program.title)
    }

    private fun playLiveStream() {
        val channel = currentChannel ?: return
        isPlaybackMode = false
        playbackOffsetSeconds = 0
        playbackProgramTitle = null

        txtBadgeMode.text = "AO VIVO"
        txtBadgeMode.setBackgroundResource(R.drawable.badge_live)
        txtPlaybackStatus.text = "Controle remoto: ◀ e ▶ para retroceder / avançar"

        Toast.makeText(this, "🔴 Transmissão Ao Vivo", Toast.LENGTH_SHORT).show()
        startStream(channel, null)
        showOverlayTemporarily()
    }

    private fun rewind(seconds: Long) {
        val channel = currentChannel ?: return
        if (!channel.hasPlayback) {
            Toast.makeText(this, "Este canal não possui suporte a Playback gravado", Toast.LENGTH_SHORT).show()
            return
        }
        val newOffset = if (!isPlaybackMode) {
            seconds
        } else {
            playbackOffsetSeconds + seconds
        }
        Toast.makeText(this, "⏮ Retrocedendo ${seconds / 60}m...", Toast.LENGTH_SHORT).show()
        playTimeshift(newOffset)
    }

    private fun forward(seconds: Long) {
        val channel = currentChannel ?: return
        if (!channel.hasPlayback) return
        if (!isPlaybackMode) {
            Toast.makeText(this, "Você já está na transmissão Ao Vivo", Toast.LENGTH_SHORT).show()
            return
        }
        val newOffset = playbackOffsetSeconds - seconds
        if (newOffset <= 30) {
            playLiveStream()
        } else {
            Toast.makeText(this, "⏭ Avançando ${seconds / 60}m...", Toast.LENGTH_SHORT).show()
            playTimeshift(newOffset)
        }
    }

    private fun restartProgram() {
        val channel = currentChannel ?: return
        if (!channel.hasPlayback) {
            Toast.makeText(this, "Este canal não possui suporte a Playback", Toast.LENGTH_SHORT).show()
            return
        }
        val currentProg = channel.currentProgram
        if (currentProg != null) {
            val now = System.currentTimeMillis()
            val offset = ((now - currentProg.startTimestamp) / 1000).coerceAtLeast(60)
            Toast.makeText(this, "⟲ Reiniciando: ${currentProg.title}", Toast.LENGTH_SHORT).show()
            playTimeshift(offset, currentProg.title)
        } else {
            rewind(1800)
        }
    }

    private fun showPlaybackHistoryDialog(channel: Channel) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_playback_history)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.88).toInt(),
            (resources.displayMetrics.heightPixels * 0.85).toInt()
        )

        val txtTitle = dialog.findViewById<TextView>(R.id.txt_dialog_title)
        val txtSubtitle = dialog.findViewById<TextView>(R.id.txt_dialog_subtitle)
        val btnClose = dialog.findViewById<Button>(R.id.btn_dialog_close)
        val layoutDays = dialog.findViewById<LinearLayout>(R.id.layout_dialog_days)
        val rvPrograms = dialog.findViewById<RecyclerView>(R.id.rv_dialog_programs)
        val txtEmpty = dialog.findViewById<TextView>(R.id.txt_dialog_empty)

        txtTitle.text = "Guia Playback • ${channel.title}"
        txtSubtitle.text = "Exibindo os últimos 7 dias de gravações disponíveis na nuvem. Selecione um programa para assistir."

        btnClose.setOnClickListener {
            dialog.dismiss()
            showOverlayTemporarily()
        }

        rvPrograms.layoutManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        val historyAdapter = PlaybackHistoryAdapter(emptyList()) { selectedProgram ->
            dialog.dismiss()
            playProgram(selectedProgram)
        }
        rvPrograms.adapter = historyAdapter

        // Cria os botões para os 7 dias (0 = Hoje, 1 = Ontem, 2..6)
        val dayButtons = mutableListOf<Button>()
        val cal = Calendar.getInstance(TimeZone.getTimeZone("America/Sao_Paulo"))
        val dayFormat = SimpleDateFormat("dd/MM (EEE)", Locale("pt", "BR"))
        dayFormat.timeZone = TimeZone.getTimeZone("America/Sao_Paulo")

        fun loadDay(dayOffset: Int) {
            val programs = PlaybackRepository.getProgramHistory(channel, dayOffset)
            historyAdapter.updateData(programs)
            txtEmpty.visibility = if (programs.isEmpty()) View.VISIBLE else View.GONE
            dayButtons.forEachIndexed { idx, btn ->
                btn.isSelected = (idx == dayOffset)
            }
        }

        val btnHeightPx = (38 * resources.displayMetrics.density).toInt()
        val marginPx = (6 * resources.displayMetrics.density).toInt()
        val paddingPx = (14 * resources.displayMetrics.density).toInt()

        for (i in 0 until 7) {
            val c = cal.clone() as Calendar
            c.add(Calendar.DAY_OF_YEAR, -i)
            val label = when (i) {
                0 -> "Hoje"
                1 -> "Ontem"
                else -> dayFormat.format(c.time).replaceFirstChar { it.uppercase() }
            }

            val btnDay = Button(this).apply {
                text = label
                textSize = 12f
                setTextColor(Color.WHITE)
                background = ContextCompat.getDrawable(this@PlayerActivity, R.drawable.bg_tab_pill)
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    btnHeightPx
                ).apply {
                    setMargins(marginPx, 0, marginPx, 0)
                }
                setPadding(paddingPx, 0, paddingPx, 0)
                setOnClickListener {
                    loadDay(i)
                }
                setOnFocusChangeListener { _, hasFocus ->
                    if (hasFocus) {
                        loadDay(i)
                    }
                }
            }
            dayButtons.add(btnDay)
            layoutDays.addView(btnDay)
        }

        // Carrega Hoje por padrão
        loadDay(0)
        dialog.show()
        if (dayButtons.isNotEmpty()) {
            dayButtons[0].requestFocus()
        }
    }

        private fun handleLiveStreamEnded(channel: Channel) {
        if (isFinishing || isDestroyed) return
        triggerAutoFailover(channel, "Fim de transmissão ao vivo inesperado (EOF)")
    }

    private fun handlePlaybackError(error: PlaybackException, channel: Channel) {
        if (isFinishing || isDestroyed) return
        triggerAutoFailover(channel, "Erro no player: ${error.errorCodeName}")
    }

    private fun showOverlayTemporarily() {
        overlayView.alpha = 1f
        overlayView.visibility = View.VISIBLE
        if (isCurrentVod()) {
            currentChannel?.let { updatePlayerHUD(it) }
            vodHudHandler.removeCallbacks(vodHudRunnable)
            vodHudHandler.postDelayed(vodHudRunnable, 1000L)
        }

        hideHandler.removeCallbacks(hideRunnable)
        hideHandler.postDelayed(hideRunnable, 6000)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (overlayView.visibility == View.VISIBLE) {
                hideHandler.removeCallbacks(hideRunnable)
                hideHandler.postDelayed(hideRunnable, 6000)
            }
            when (event.keyCode) {
                KeyEvent.KEYCODE_MENU,
                KeyEvent.KEYCODE_SETTINGS -> {
                    showPlaybackSettingsDialog()
                    return true
                }
                KeyEvent.KEYCODE_BACK -> {
                    if (overlayView.visibility == View.VISIBLE) {
                        hideHandler.removeCallbacks(hideRunnable)
                        overlayView.visibility = View.GONE
                        return true
                    }
                    finish()
                    return true
                }
                KeyEvent.KEYCODE_CHANNEL_UP -> {
                    if (channelList.isNotEmpty()) {
                        zapChannel(-1)
                        return true
                    }
                }
                KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                    if (channelList.isNotEmpty()) {
                        zapChannel(1)
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (isCurrentVod()) {
                        showOverlayTemporarily()
                        return true
                    } else if (channelList.isNotEmpty()) {
                        zapChannel(-1)
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (isCurrentVod()) {
                        showOverlayTemporarily()
                        return true
                    } else if (channelList.isNotEmpty()) {
                        zapChannel(1)
                        return true
                    }
                }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_MEDIA_PLAY,
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    player?.let {
                        if (it.isPlaying) {
                            it.pause()
                            Toast.makeText(this, "⏸ Pausado", Toast.LENGTH_SHORT).show()
                        } else {
                            it.play()
                            Toast.makeText(this, "▶ Reproduzindo", Toast.LENGTH_SHORT).show()
                        }
                    }
                    showOverlayTemporarily()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_REWIND,
                KeyEvent.KEYCODE_MEDIA_STEP_BACKWARD -> {
                    currentChannel?.let { if (it.hasPlayback) rewind(60) }
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
                KeyEvent.KEYCODE_MEDIA_STEP_FORWARD -> {
                    currentChannel?.let { if (it.hasPlayback) forward(60) }
                    return true
                }
                KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> { onNumericKeyPressed('0'); return true }
                KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_1 -> { onNumericKeyPressed('1'); return true }
                KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_NUMPAD_2 -> { onNumericKeyPressed('2'); return true }
                KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_NUMPAD_3 -> { onNumericKeyPressed('3'); return true }
                KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_NUMPAD_4 -> { onNumericKeyPressed('4'); return true }
                KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_NUMPAD_5 -> { onNumericKeyPressed('5'); return true }
                KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_NUMPAD_6 -> { onNumericKeyPressed('6'); return true }
                KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_NUMPAD_7 -> { onNumericKeyPressed('7'); return true }
                KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_NUMPAD_8 -> { onNumericKeyPressed('8'); return true }
                KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_NUMPAD_9 -> { onNumericKeyPressed('9'); return true }
                KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_INFO -> {
                    if (!isCurrentVod() && channelList.size > 1) {
                        showMiniChannelGuide()
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    val isVod = isCurrentVod()
                    if (isVod) {
                        player?.let { p ->
                            val target = (p.currentPosition - 15000L).coerceAtLeast(0)
                            p.seekTo(target)
                            val sec = target / 1000
                            Toast.makeText(this, "⏮ ${sec / 60}:${String.format("%02d", sec % 60)}", Toast.LENGTH_SHORT).show()
                            showOverlayTemporarily()
                            return true
                        }
                    } else if (overlayView.visibility != View.VISIBLE) {
                        val ch = currentChannel
                        if (ch != null && ch.hasPlayback && isPlaybackMode) {
                            rewind(60)
                            return true
                        } else if (channelList.size > 1) {
                            showMiniChannelGuide()
                            return true
                        }
                    }
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val isVod = currentChannel?.id?.startsWith("vod_") == true || currentStreamUrl?.contains("/movie/") == true || currentStreamUrl?.contains("/series/") == true
                    if (isVod) {
                        player?.let { p ->
                            val dur = p.duration
                            val target = (p.currentPosition + 15000L).coerceAtMost(if (dur > 0) dur else Long.MAX_VALUE)
                            p.seekTo(target)
                            val sec = target / 1000
                            Toast.makeText(this, "⏭ ${sec / 60}:${String.format("%02d", sec % 60)}", Toast.LENGTH_SHORT).show()
                            showOverlayTemporarily()
                            return true
                        }
                    } else if (overlayView.visibility != View.VISIBLE) {
                        currentChannel?.let {
                            if (it.hasPlayback && isPlaybackMode) {
                                forward(60)
                                return true
                            }
                        }
                    }
                }
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    if (overlayView.visibility != View.VISIBLE) {
                        player?.let { p ->
                            if (p.isPlaying) {
                                p.pause()
                                Toast.makeText(this, "⏸ Pausado", Toast.LENGTH_SHORT).show()
                            } else {
                                p.play()
                                Toast.makeText(this, "▶ Reproduzindo", Toast.LENGTH_SHORT).show()
                            }
                        }
                        showOverlayTemporarily()
                        return true
                    }
                }
            }

            if (overlayView.visibility != View.VISIBLE) {
                showOverlayTemporarily()
                return true
            } else {
                showOverlayTemporarily()
            }
        }
        return super.dispatchKeyEvent(event)
    }

    // --- Zapping Numérico (0-9), Mini-Guia em Tela Cheia, Próximo Episódio & OSD Real ---
    private val numericBuffer = StringBuilder()
    private val numericHandler = Handler(Looper.getMainLooper())
    private var numericCommitRunnable: Runnable? = null
    private var nextEpisodePromptShown = false
    private var miniGuideDialog: AlertDialog? = null

    private fun isCurrentVod(): Boolean {
        val ch = currentChannel
        val url = currentStreamUrl ?: ch?.streamUrl ?: ""
        return ch?.id?.startsWith("vod_") == true ||
            url.contains("/movie/") ||
            url.contains("/series/") ||
            url.endsWith(".mp4", ignoreCase = true) ||
            url.endsWith(".mkv", ignoreCase = true)
    }

    private fun isSeriesEpisode(): Boolean {
        val ch = currentChannel ?: return false
        return ch.id.startsWith("vod_ep_") ||
            (currentStreamUrl ?: ch.streamUrl).contains("/series/") ||
            ch.category.contains("Série", ignoreCase = true)
    }

    private fun updateRealTechOsd(width: Int, height: Int) {
        if (width <= 0 || height <= 0 || isFinishing || isDestroyed) return
        val resTag = when {
            height >= 2000 -> "4K UHD"
            height >= 1000 -> "1080p FHD"
            height >= 700 -> "720p HD"
            else -> "${height}p SD"
        }
        val fps = player?.videoFormat?.frameRate?.takeIf { it > 1f }?.let { " • ${it.toInt()}fps" } ?: ""
        val prefix = when {
            isPlaybackMode -> "⟲ REPLAY"
            isCurrentVod() -> "▶ VOD"
            else -> "● AO VIVO"
        }
        txtBadgeMode.text = "$prefix • $resTag$fps"
    }

    private fun onNumericKeyPressed(digit: Char) {
        if (channelList.isEmpty() || isCurrentVod()) return
        if (numericBuffer.length >= 4) numericBuffer.clear()
        numericBuffer.append(digit)
        val typed = numericBuffer.toString()
        Toast.makeText(this, "🔢 Canal: $typed", Toast.LENGTH_SHORT).show()

        numericCommitRunnable?.let { numericHandler.removeCallbacks(it) }
        val commit = Runnable {
            val code = numericBuffer.toString().trimStart('0').ifEmpty { "0" }
            numericBuffer.clear()
            val byNumberIdx = channelList.indexOfFirst {
                it.number.trimStart('0').ifEmpty { "0" } == code
            }
            val targetIdx = if (byNumberIdx >= 0) {
                byNumberIdx
            } else {
                (code.toIntOrNull()?.minus(1) ?: -1).takeIf { it in channelList.indices } ?: -1
            }
            if (targetIdx >= 0) {
                zapToIndex(targetIdx)
            } else {
                Toast.makeText(this, "Canal $code não encontrado nesta categoria", Toast.LENGTH_SHORT).show()
            }
        }
        numericCommitRunnable = commit
        numericHandler.postDelayed(commit, 1300L)
    }

    private fun showMiniChannelGuide() {
        if (isFinishing || isDestroyed || channelList.isEmpty()) return
        miniGuideDialog?.dismiss()

        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setBackgroundColor(android.graphics.Color.parseColor("#E6081022"))
            setPadding(28, 28, 28, 24)
        }

        val header = TextView(this).apply {
            text = "📺 Mini-Guia • ${currentChannel?.category ?: "Canais"} (${channelList.size})"
            setTextColor(android.graphics.Color.parseColor("#00E5FF"))
            textSize = 17f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(8, 0, 8, 16)
        }

        val listView = android.widget.ListView(this).apply {
            divider = android.graphics.drawable.ColorDrawable(android.graphics.Color.parseColor("#223458"))
            dividerHeight = 1
        }

        val items = channelList.mapIndexed { idx, ch ->
            val marker = if (idx == currentChannelIndex) "▶ " else "   "
            "$marker${ch.number} • ${ch.title}"
        }

        val adapter = object : android.widget.ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, items) {
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                val tv = super.getView(position, convertView, parent) as TextView
                val isCur = position == currentChannelIndex
                tv.setTextColor(if (isCur) android.graphics.Color.parseColor("#00E5FF") else android.graphics.Color.WHITE)
                tv.setTypeface(null, if (isCur) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                tv.textSize = 15f
                tv.setPadding(16, 14, 16, 14)
                return tv
            }
        }
        listView.adapter = adapter
        listView.setSelection(currentChannelIndex.coerceAtLeast(0))

        container.addView(header)
        container.addView(listView)

        val dlg = AlertDialog.Builder(this)
            .setView(container)
            .create()

        listView.setOnItemClickListener { _, _, position, _ ->
            dlg.dismiss()
            if (position != currentChannelIndex) {
                zapToIndex(position)
            }
        }

        dlg.show()
        dlg.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            setGravity(android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL)
            setLayout(
                (resources.displayMetrics.widthPixels * 0.42).toInt(),
                (resources.displayMetrics.heightPixels * 0.88).toInt()
            )
        }
        miniGuideDialog = dlg
        listView.requestFocus()
    }

    private fun checkNextEpisodePrompt(posMs: Long, durMs: Long) {
        if (nextEpisodePromptShown || !isSeriesEpisode() || durMs <= 60_000L) return
        val remaining = durMs - posMs
        if (remaining in 1_000L..20_000L && currentChannelIndex + 1 < channelList.size) {
            nextEpisodePromptShown = true
            val nextEp = channelList[currentChannelIndex + 1]
            AlertDialog.Builder(this)
                .setTitle("⏭ Próximo Episódio")
                .setMessage("Deseja iniciar agora:\n${nextEp.title}?")
                .setPositiveButton("▶ Assistir Agora") { _, _ ->
                    zapToIndex(currentChannelIndex + 1)
                }
                .setNegativeButton("Continuar", null)
                .show()
        }
    }

    // --- Rastreamento do Progresso de Visualização (Continue Assistindo) ---
    private val progressHandler = Handler(Looper.getMainLooper())
    private val progressRunnable = object : Runnable {
        override fun run() {
            saveCurrentWatchProgress()
            player?.let { p ->
                if (p.duration > 0 && p.currentPosition > 0) {
                    checkNextEpisodePrompt(p.currentPosition, p.duration)
                }
            }
            progressHandler.postDelayed(this, 5000L)
        }
    }

    private fun startProgressTracking() {
        progressHandler.removeCallbacks(progressRunnable)
        progressHandler.postDelayed(progressRunnable, 5000L)
    }

    private fun saveCurrentWatchProgress() {
        val ch = currentChannel ?: return
        val p = player ?: return
        val dur = p.duration
        val pos = p.currentPosition
        if (dur > 0 && pos > 0) {
            val pct = ((pos * 100) / dur).toInt().coerceIn(0, 100)
            com.mytv.app.data.WatchProgressRepository.saveProgress(
                context = this,
                mediaId = ch.id,
                title = ch.title,
                category = ch.category,
                progressPercent = pct,
                positionMs = pos,
                durationMs = dur,
                coverImage = ch.logoUrl,
                streamUrl = currentStreamUrl ?: ch.streamUrl,
                isSeries = ch.category.contains("Série", ignoreCase = true)
            )
        }
    }

    override fun onPause() {
        cancelStallWatchdog()
        super.onPause()
        progressHandler.removeCallbacks(progressRunnable)
        saveCurrentWatchProgress()
    }

    override fun onStop() {
        super.onStop()
        progressHandler.removeCallbacks(progressRunnable)
        saveCurrentWatchProgress()
        player?.stop()
        player?.clearMediaItems()
    }

    override fun onResume() {
        super.onResume()
        startProgressTracking()
        if (player != null && player?.currentMediaItem == null && currentChannel != null) {
            currentChannel?.let { startStream(it, currentStreamUrl) }
        }
    }

    override fun onDestroy() {
        cancelStallWatchdog()
        vodHudHandler.removeCallbacks(vodHudRunnable)
        numericCommitRunnable?.let { numericHandler.removeCallbacks(it) }
        miniGuideDialog?.dismiss()
        super.onDestroy()
        progressHandler.removeCallbacks(progressRunnable)
        hideHandler.removeCallbacks(hideRunnable)
        retryHandler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
        playerIsVodMode = null
    }

    private var playerSettingsDialog: AlertDialog? = null
    private var subtitleDelayOffsetSeconds: Float = 0.0f

    fun showPlaybackSettingsDialog() {
        if (isFinishing || isDestroyed) return
        playerSettingsDialog?.dismiss()

        val dialogView = layoutInflater.inflate(R.layout.dialog_player_settings, null)
        val dialog = AlertDialog.Builder(this, R.style.Theme_MyTvApp_Dialog)
            .setView(dialogView)
            .create()

        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        val rbAudioPt = dialogView.findViewById<RadioButton>(R.id.rb_audio_pt)
        val rbAudioEn = dialogView.findViewById<RadioButton>(R.id.rb_audio_en)

        val rbSubOff = dialogView.findViewById<RadioButton>(R.id.rb_sub_off)
        val rbSubPt = dialogView.findViewById<RadioButton>(R.id.rb_sub_pt)
        val rbSubEn = dialogView.findViewById<RadioButton>(R.id.rb_sub_en)

        val btnDelayMinus = dialogView.findViewById<Button>(R.id.btn_sub_delay_minus)
        val btnDelayPlus = dialogView.findViewById<Button>(R.id.btn_sub_delay_plus)
        val txtDelayVal = dialogView.findViewById<TextView>(R.id.txt_sub_delay_value)

        val rbSizeNormal = dialogView.findViewById<RadioButton>(R.id.rb_size_normal)
        val rbSizeLarge = dialogView.findViewById<RadioButton>(R.id.rb_size_large)
        val rbSizeSmall = dialogView.findViewById<RadioButton>(R.id.rb_size_small)

        val rbStyleWhite = dialogView.findViewById<RadioButton>(R.id.rb_style_white)
        val rbStyleYellow = dialogView.findViewById<RadioButton>(R.id.rb_style_yellow)
        val rbStyleBox = dialogView.findViewById<RadioButton>(R.id.rb_style_box)

        val btnExit = dialogView.findViewById<Button>(R.id.btn_settings_exit)

        txtDelayVal?.text = String.format(Locale.US, "%.1f s", subtitleDelayOffsetSeconds)

        // Seleção de Áudio
        rbAudioPt?.setOnClickListener {
            player?.trackSelectionParameters = player?.trackSelectionParameters
                ?.buildUpon()
                ?.setPreferredAudioLanguage("por")
                ?.build() ?: return@setOnClickListener
            Toast.makeText(this, "Áudio: Português", Toast.LENGTH_SHORT).show()
        }
        rbAudioEn?.setOnClickListener {
            player?.trackSelectionParameters = player?.trackSelectionParameters
                ?.buildUpon()
                ?.setPreferredAudioLanguage("eng")
                ?.build() ?: return@setOnClickListener
            Toast.makeText(this, "Áudio: Inglês", Toast.LENGTH_SHORT).show()
        }

        // Seleção de Legenda
        rbSubOff?.setOnClickListener {
            player?.trackSelectionParameters = player?.trackSelectionParameters
                ?.buildUpon()
                ?.setIgnoredTextSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                ?.setPreferredTextLanguage(null)
                ?.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                ?.build() ?: return@setOnClickListener
            playerView.subtitleView?.visibility = View.GONE
            Toast.makeText(this, "Legendas desativadas", Toast.LENGTH_SHORT).show()
        }
        rbSubPt?.setOnClickListener {
            playerView.subtitleView?.visibility = View.VISIBLE
            player?.trackSelectionParameters = player?.trackSelectionParameters
                ?.buildUpon()
                ?.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                ?.setPreferredTextLanguage("por")
                ?.build() ?: return@setOnClickListener
            Toast.makeText(this, "Legenda: Português", Toast.LENGTH_SHORT).show()
        }
        rbSubEn?.setOnClickListener {
            playerView.subtitleView?.visibility = View.VISIBLE
            player?.trackSelectionParameters = player?.trackSelectionParameters
                ?.buildUpon()
                ?.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                ?.setPreferredTextLanguage("eng")
                ?.build() ?: return@setOnClickListener
            Toast.makeText(this, "Legenda: Inglês", Toast.LENGTH_SHORT).show()
        }

        // Sincronia de Legendas (Delay)
        btnDelayMinus?.setOnClickListener {
            subtitleDelayOffsetSeconds = (subtitleDelayOffsetSeconds - 0.5f).coerceAtLeast(-10.0f)
            txtDelayVal?.text = String.format(Locale.US, "%.1f s", subtitleDelayOffsetSeconds)
        }
        btnDelayPlus?.setOnClickListener {
            subtitleDelayOffsetSeconds = (subtitleDelayOffsetSeconds + 0.5f).coerceAtMost(10.0f)
            txtDelayVal?.text = String.format(Locale.US, "%.1f s", subtitleDelayOffsetSeconds)
        }

        // Tamanho da legenda
        rbSizeNormal?.setOnClickListener {
            playerView.subtitleView?.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        }
        rbSizeLarge?.setOnClickListener {
            playerView.subtitleView?.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
        }
        rbSizeSmall?.setOnClickListener {
            playerView.subtitleView?.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        }

        // Estilo de cores da legenda
        rbStyleWhite?.setOnClickListener {
            playerView.subtitleView?.setStyle(
                CaptionStyleCompat(
                    Color.WHITE,
                    Color.TRANSPARENT,
                    Color.TRANSPARENT,
                    CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                    Color.BLACK,
                    null
                )
            )
        }
        rbStyleYellow?.setOnClickListener {
            playerView.subtitleView?.setStyle(
                CaptionStyleCompat(
                    Color.YELLOW,
                    Color.TRANSPARENT,
                    Color.TRANSPARENT,
                    CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                    Color.BLACK,
                    null
                )
            )
        }
        rbStyleBox?.setOnClickListener {
            playerView.subtitleView?.setStyle(
                CaptionStyleCompat(
                    Color.WHITE,
                    Color.parseColor("#CC000000"),
                    Color.TRANSPARENT,
                    CaptionStyleCompat.EDGE_TYPE_NONE,
                    Color.BLACK,
                    null
                )
            )
        }

        btnExit?.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
        btnExit?.requestFocus()
        playerSettingsDialog = dialog
    }

    companion object {
        const val EXTRA_CHANNEL = "extra_channel"
        const val EXTRA_CHANNEL_LIST = "extra_channel_list"
        const val EXTRA_CHANNEL_INDEX = "extra_channel_index"
        const val EXTRA_PLAYBACK_OFFSET = "extra_playback_offset"
        const val EXTRA_PLAYBACK_TITLE = "extra_playback_title"
        private val STREAM_FALLBACKS = mapOf(
            "5676601" to "5726132", // SporTV 4K
            "5676611" to "5726142", // Premiere 4K
            "5676603" to "5726138", // Telecine 4K
            "5676591" to "5726122", // Discovery 4K
            "5676596" to "5726127", // Globo 4K
            "5298055" to "5726100", // RedeTV
            // Corruptx FHD <-> HD Pairs
            "8735" to "8736",   // Discovery Channel FHD -> HD
            "8755" to "8756",   // Discovery Turbo FHD -> HD
            "8739" to "8740",   // Discovery H&H FHD -> HD
            "8745" to "8746",   // Discovery Science FHD -> HD
            "8748" to "8751",   // Discovery Theater FHD -> HD
            "8758" to "8759",   // Discovery World FHD -> HD
            "8932" to "8933",   // ID Investigacao FHD -> HD
            "8698" to "8699",   // Cartoon Network FHD -> HD
            "8687" to "8688",   // Cartoonito FHD -> HD
            "8742" to "8743",   // Discovery Kids FHD -> HD
            "8887" to "8888",   // Gloob FHD -> HD
            "9126" to "9127",   // Telecine Action FHD -> HD
            "9135" to "9136",   // Telecine Touch FHD -> HD
            "9131" to "9132",   // Telecine Pipoca FHD -> HD
            "9130" to "30138",  // Telecine Fun FHD -> HD
            "24534" to "9128",  // Telecine Cult FHD -> HD
            "8902" to "8903",   // HBO FHD -> HD
            "8897" to "8898",   // HBO 2 FHD -> HD
            "24592" to "11771", // HBO Plus FHD -> HD
            "8901" to "8900",   // HBO Family FHD -> HD
            "8912" to "8914",   // HBO Signature FHD -> HD
            "8904" to "8905",   // HBO Mundi FHD -> HD
            "24593" to "8911",  // HBO Pop FHD -> HD
            "13535" to "8916",  // HBO Xtreme FHD -> HD
            "9107" to "9111",   // SporTV FHD -> HD
            "9103" to "30123",  // SporTV 2 FHD -> HD
            "30124" to "9104",  // SporTV 3 HD -> FHD
            "9037" to "94194",  // Premiere Clubes FHD -> HD
            "9022" to "69028",  // Premiere 2 FHD -> HD
            "13577" to "69031", // Premiere 3 FHD -> HD
            "108295" to "108296", // Premiere 4 FHD -> HD
            "108303" to "108304", // Premiere 5 HD -> HD
            "108307" to "108309", // Premiere 6 FHD -> HD
            "108313" to "108315", // Premiere 7 FHD -> HD
            "13582" to "9036",  // Premiere 8 FHD -> HD
            "8661" to "8662",   // BandSports FHD -> HD
            "8714" to "8716",   // Combate FHD -> HD
            "304494" to "304496", // History FHD -> HD
            "304498" to "304500", // History 2 FHD -> HD
            "304491" to "304492", // Animal Planet FHD -> HD
            "9219" to "9220",   // Warner FHD -> HD
            "21682" to "9212",  // Universal TV FHD -> HD
            "8961" to "8962",   // Megapix FHD -> HD
            "9098" to "9099",   // Sony FHD -> HD
            "9115" to "9117",   // Studio Universal FHD -> HD
            "8708" to "8709"    // Cinemax FHD -> HD
        )

        private val CROSS_CDN_FALLBACKS = mapOf(
            // Formula 1 (UniTV CDN Band SP HD <-> CDN9 BandSports)
            "band-sp-hd" to "http://cdn9.my:80/live/726hjvc/693bjjz/24351656.ts",
            "8661.m3u8" to "https://cdn1.uniredes.com.br/hls/band-sp-hd/index.m3u8?token=2d3232fe89d2b637a2093703",

            // UniTV Discovery <-> CDN9 Discovery
            "discovery-hd" to "http://cdn9.my:80/live/726hjvc/693bjjz/24351656.ts",
            "8736.m3u8" to "https://cdn1.uniredes.com.br/hls/discovery-hd/index.m3u8?token=2d3232fe89d2b637a2093703",
            "discovery-turbo-hd" to "http://cdn9.my:80/live/726hjvc/693bjjz/24351656.ts",
            "8756.m3u8" to "https://cdn1.uniredes.com.br/hls/discovery-turbo-hd/index.m3u8?token=2d3232fe89d2b637a2093703",
            "discovery-hh" to "http://cdn9.my:80/live/726hjvc/693bjjz/24351656.ts",
            "8740.m3u8" to "https://cdn1.uniredes.com.br/hls/discovery-hh/index.m3u8?token=2d3232fe89d2b637a2093703",
            "tlc-hd" to "http://cdn9.my:80/live/726hjvc/693bjjz/24351656.ts",
            "8754.m3u8" to "https://cdn1.uniredes.com.br/hls/tlc-hd/index.m3u8?token=2d3232fe89d2b637a2093703",

            // UniTV ESPN <-> CDN9 ESPN
            "espn-hd" to "http://cdn9.my:80/live/726hjvc/693bjjz/24351656.ts",
            "598914.m3u8" to "https://cdn1.uniredes.com.br/hls/espn-hd/index.m3u8?token=2d3232fe89d2b637a2093703",

            // UniTV Globo SP <-> CDN9 Globo SP
            "globo-sp-hd" to "http://cdn9.my:80/live/726hjvc/693bjjz/24351656.ts",
            "1168918.m3u8" to "https://cdn1.uniredes.com.br/hls/globo-sp-hd/index.m3u8?token=2d3232fe89d2b637a2093703",

            // Kids
            "x1colegal.com" to "https://stmv2.srvif.com/nicktoons/nicktoons/playlist.m3u8"
        )

        fun getFallbackUrl(url: String): String? {
            // 1. Tenta transição para versão HD/FHD alternativa do mesmo canal (reduz bitrate e alivia TV Box)
            for ((fhdId, hdId) in STREAM_FALLBACKS) {
                if (url.contains("/$fhdId.m3u8")) {
                    return url.replace("/$fhdId.m3u8", "/$hdId.m3u8")
                }
                if (url.contains("/$hdId.m3u8")) {
                    return url.replace("/$hdId.m3u8", "/$fhdId.m3u8")
                }
                if (url.contains("/$fhdId.ts")) {
                    return url.replace("/$fhdId.ts", "/$hdId.ts")
                }
                if (url.contains("/$hdId.ts")) {
                    return url.replace("/$hdId.ts", "/$fhdId.ts")
                }
            }
            // 2. Alternância entre CDNs cruzadas (UniTV <-> Corruptx)
            for ((key, target) in CROSS_CDN_FALLBACKS) {
                if (url.contains(key)) {
                    return target
                }
            }
            // 3. Fallback inteligente de extensao m3u8 <-> ts
            if (url.endsWith(".m3u8")) {
                return url.replace(".m3u8", ".ts")
            } else if (url.endsWith(".ts")) {
                return url.replace(".ts", ".m3u8")
            }
            return null
        }}
}
