package com.mytv.app

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import coil.load
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.extractor.ts.TsExtractor
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.mytv.app.adapter.CategorySidebarAdapter
import com.mytv.app.adapter.ChannelListAdapter
import com.mytv.app.adapter.SettingListAdapter
import com.mytv.app.adapter.OttPosterAdapter
import com.mytv.app.adapter.VodListAdapter
import com.mytv.app.adapter.EpisodeAdapter
import com.mytv.app.adapter.SeasonAdapter
import com.mytv.app.data.VodRepository
import com.mytv.app.model.VodItem
import com.mytv.app.data.ChannelRepository
import com.mytv.app.data.EpgRepository
import com.mytv.app.model.Channel
import com.mytv.app.model.ChannelCategory
import com.mytv.app.model.MainSection
import com.mytv.app.model.SettingItem
import com.mytv.app.utils.AppSettings
import com.mytv.app.utils.AppUpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.ArrayList
import kotlin.math.abs

/**
 * MainActivity - Interface Vivaon Moderna (Modelos das Imagens 1, 2 e 3)
 * Hub Central + TV Ao Vivo 3 Painéis + Catálogo VOD 4 Colunas + Ajustes Estáveis.
 */
class MainActivity : AppCompatActivity() {

    enum class ScreenMode {
        HOME_HUB,
        TV,
        VOD_FILMES,
        VOD_SERIES,
        SETTINGS
    }

    private var currentMode: ScreenMode = ScreenMode.HOME_HUB

    // --- 1. TELA HOME HUB (Protótipo HTML WDTECH STREAM TV) ---
    private lateinit var layoutHomeHub: View
    private lateinit var hubTv: View
    private lateinit var hubFilmes: View
    private lateinit var hubSeries: View
    private lateinit var hubAjustes: View
    private lateinit var btnHomeReload: View
    private var hubConta: View? = null
    private var hubPlaylist: View? = null
    private var btnActionExit: View? = null
    private lateinit var txtDeviceKey: TextView
    private lateinit var txtHomeVersion: TextView

    // --- Container Geral de Conteúdo ---
    private lateinit var layoutMainContent: View
    private lateinit var btnToggleMenu: Button
    private lateinit var txtHeaderBreadcrumb: TextView

    // --- 2. TELA TV AO VIVO (3 Colunas Fiel ao HTML) ---
    private lateinit var layoutTvMode: View
    private var rvTvCategories: RecyclerView? = null
    private var tvCategoryAdapter: CategorySidebarAdapter? = null
    private var btnTvBack: View? = null
    private var btnVodBack: View? = null
    private var btnTvSearch: View? = null
    private var btnTvFavorite: Button? = null
    private var btnTvFullscreen: View? = null

    private lateinit var btnRailSearch: View
    private lateinit var btnRailFavorites: View
    private lateinit var btnRailRecents: View
    private lateinit var btnRailCategories: View
    private lateinit var txtTvCategoryTitle: TextView
    private lateinit var txtCategoryBadge: TextView
    private var layoutTvCategoryHeader: LinearLayout? = null
    private lateinit var rvChannelList: RecyclerView
    private lateinit var channelAdapter: ChannelListAdapter

    // Painel Preview do Player & EPG 3 Linhas
    private lateinit var playerPreviewContainer: View
    private lateinit var playerView: PlayerView
    private lateinit var previewLoadingLayout: View
    private lateinit var txtBitrate: TextView
    private lateinit var txtEpgNowTitle: TextView
    private lateinit var txtEpgNowTime: TextView
    private lateinit var txtEpgNextTitle: TextView
    private lateinit var txtEpgNextTime: TextView
    private lateinit var txtEpgThirdTitle: TextView
    private lateinit var txtEpgThirdTime: TextView

    // --- 3. TELA CATÁLOGO VOD FILMES & SÉRIES (Estilo UniTV / Netflix) ---
    private lateinit var layoutVodCatalogMode: View
    private lateinit var btnVodSearch: Button
    private lateinit var rvCategorySidebar: RecyclerView
    private lateinit var sidebarAdapter: CategorySidebarAdapter
    private lateinit var btnVodActionMenu: View
    private lateinit var btnVodActionSort: Button
    private lateinit var btnVodActionFav: Button
    private lateinit var txtVodCategoryTitle: TextView
    private lateinit var txtVodItemsCount: TextView
    private lateinit var rvVodGrid: RecyclerView
    private lateinit var ottVodPosterAdapter: OttPosterAdapter
    private var imgVodPreviewBackdrop: ImageView? = null
    private var imgVodPreviewPoster: ImageView? = null
    private var txtVodPreviewBadge: TextView? = null
    private var txtVodPreviewTitle: TextView? = null
    private var txtVodPreviewMeta: TextView? = null
    private var txtVodPreviewPlot: TextView? = null
    private var pbVodLoading: ProgressBar? = null
    private var txtVodEmpty: TextView? = null
    private var vodCategoriesJob: Job? = null
    private var vodItemsJob: Job? = null
    private var pendingFocusVodGrid: Boolean = false

    // --- 4. TELA DE AJUSTES ---
    private lateinit var layoutSettingsMode: View
    private lateinit var rvSettingsList: RecyclerView
    private lateinit var settingAdapter: SettingListAdapter
    private lateinit var layoutSettingsPreview: View
    private lateinit var txtSettingPreviewTitle: TextView
    private lateinit var txtSettingPreviewBadge: TextView
    private lateinit var txtSettingPreviewDesc: TextView
    private lateinit var btnSettingPreviewAction: Button
    private var currentSettingItem: SettingItem? = null

    // --- Variáveis de Estado & Dados ---
    private var tvCategories: List<ChannelCategory> = emptyList()
    private var currentTvCategory: ChannelCategory? = null
    private var currentPlayingChannel: Channel? = null
    private var exoPlayer: ExoPlayer? = null
    private val zapHandler = Handler(Looper.getMainLooper())

    // Watchdog de Buffer & Failover
    private val previewWatchdogHandler = Handler(Looper.getMainLooper())
    private var previewWatchdogRunnable: Runnable? = null
    private var previewCandidates: List<String> = emptyList()
    private var previewCandidateIndex: Int = 0
    private var previewRetryCount: Int = 0

    // VOD Selection
    private var currentVodCategories: List<ChannelCategory> = emptyList()
    private var currentSelectedVodCategory: ChannelCategory? = null
    private var currentSelectedVodItem: VodItem? = null
    private var currentVodItems: List<VodItem> = emptyList()
    private var currentVodSortMode: Int = 0 // 0=Padrão, 1=Melhor Avaliados, 2=A-Z

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            setContentView(R.layout.activity_main)
        } catch (t: Throwable) {
            android.util.Log.e("WDTECH_INIT", "Erro fatal ao inflar activity_main", t)
        }

        try {
            initViews()
        } catch (t: Throwable) {
            android.util.Log.e("WDTECH_INIT", "Erro ao inicializar views", t)
        }

        try {
            setupHubListeners()
            setupTvModeListeners()
            setupVodModeListeners()
            setupSettingsModeListeners()
            setupBackPressed()
        } catch (t: Throwable) {
            android.util.Log.e("WDTECH_INIT", "Erro ao configurar listeners", t)
        }

        // Inicia na Tela Inicial (Home Hub - Imagem 2) instantaneamente (zero atraso)
        showHomeHub()

        // Carrega dados de canais e EPG em segundo plano sem travar o looper principal
        preloadTvData()

        // Pré-aquecimento silencioso do catálogo Netflix de Filmes e Séries (abertura em 0ms)
        lifecycleScope.launch(Dispatchers.IO) {
            delay(1800)
            VodRepository.prewarmCatalog()
        }

        // Verificação silenciosa de atualização
        try {
            AppUpdateManager.checkForUpdates(this, isManualCheck = false)
        } catch (_: Throwable) {}
    }

    private fun initViews() {
        // 1. Home Hub
        layoutHomeHub = findViewById(R.id.layout_home_hub)
        hubTv = findViewById(R.id.hub_tv)
        hubFilmes = findViewById(R.id.hub_filmes)
        hubSeries = findViewById(R.id.hub_series)
        hubAjustes = findViewById(R.id.hub_ajustes)
        btnHomeReload = findViewById(R.id.btn_home_reload)
        hubConta = findViewById(R.id.hub_conta)
        hubPlaylist = findViewById(R.id.hub_playlist)
        btnActionExit = findViewById(R.id.btn_action_exit)
        txtDeviceKey = findViewById(R.id.txt_device_key)
        txtHomeVersion = findViewById(R.id.txt_home_version)

        // Topo / Breadcrumb
        layoutMainContent = findViewById(R.id.layout_main_content)
        btnToggleMenu = findViewById(R.id.btn_toggle_menu)
        txtHeaderBreadcrumb = findViewById(R.id.txt_header_breadcrumb)

        // 2. TV Ao Vivo Mode
        layoutTvMode = findViewById(R.id.layout_tv_mode)
        btnRailSearch = findViewById(R.id.btn_rail_search)
        btnRailFavorites = findViewById(R.id.btn_rail_favorites)
        btnRailRecents = findViewById(R.id.btn_rail_recents)
        btnRailCategories = findViewById(R.id.btn_rail_categories)
        txtTvCategoryTitle = findViewById(R.id.txt_tv_category_title)
        txtCategoryBadge = findViewById(R.id.txt_category_badge)
        layoutTvCategoryHeader = findViewById(R.id.layout_tv_category_header)
        rvChannelList = findViewById(R.id.rv_channel_list)
        rvChannelList.layoutManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)

        rvTvCategories = findViewById(R.id.rv_tv_categories)
        btnTvBack = findViewById(R.id.btn_tv_back)
        btnVodBack = findViewById(R.id.btn_vod_back)
        btnTvSearch = findViewById(R.id.btn_tv_search)
        btnTvFavorite = findViewById(R.id.btn_tv_favorite)
        btnTvFullscreen = findViewById(R.id.btn_tv_fullscreen)

        // Player Preview e EPG
        playerPreviewContainer = findViewById(R.id.player_preview_container)
        playerView = findViewById(R.id.player_preview_view)
        previewLoadingLayout = findViewById(R.id.preview_loading_layout)
        txtBitrate = findViewById(R.id.txt_bitrate)
        txtEpgNowTitle = findViewById(R.id.txt_epg_now_title)
        txtEpgNowTime = findViewById(R.id.txt_epg_now_time)
        txtEpgNextTitle = findViewById(R.id.txt_epg_next_title)
        txtEpgNextTime = findViewById(R.id.txt_epg_next_time)
        txtEpgThirdTitle = findViewById(R.id.txt_epg_third_title)
        txtEpgThirdTime = findViewById(R.id.txt_epg_third_time)

        // 3. VOD Catalog Mode
        layoutVodCatalogMode = findViewById(R.id.layout_vod_catalog_mode)
        btnVodSearch = findViewById(R.id.btn_vod_search)
        rvCategorySidebar = findViewById(R.id.rv_category_sidebar)
        rvCategorySidebar.layoutManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        btnVodActionMenu = findViewById(R.id.btn_vod_action_menu)
        btnVodActionSort = findViewById(R.id.btn_vod_action_sort)
        btnVodActionFav = findViewById(R.id.btn_vod_action_fav)
        txtVodCategoryTitle = findViewById(R.id.txt_vod_category_title)
        txtVodItemsCount = findViewById(R.id.txt_vod_items_count)
        rvVodGrid = findViewById(R.id.rv_vod_grid)
        rvVodGrid.layoutManager = GridLayoutManager(this, 5)
        imgVodPreviewBackdrop = findViewById(R.id.img_vod_preview_backdrop)
        imgVodPreviewPoster = findViewById(R.id.img_vod_preview_poster)
        txtVodPreviewBadge = findViewById(R.id.txt_vod_preview_badge)
        txtVodPreviewTitle = findViewById(R.id.txt_vod_preview_title)
        txtVodPreviewMeta = findViewById(R.id.txt_vod_preview_meta)
        txtVodPreviewPlot = findViewById(R.id.txt_vod_preview_plot)
        pbVodLoading = findViewById(R.id.pb_vod_loading)
        txtVodEmpty = findViewById(R.id.txt_vod_empty)

        // 4. Settings Mode
        layoutSettingsMode = findViewById(R.id.layout_settings_mode)
        rvSettingsList = findViewById(R.id.rv_settings_list)
        rvSettingsList.layoutManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        layoutSettingsPreview = findViewById(R.id.layout_settings_preview)
        txtSettingPreviewTitle = findViewById(R.id.txt_setting_preview_title)
        txtSettingPreviewBadge = findViewById(R.id.txt_setting_preview_badge)
        txtSettingPreviewDesc = findViewById(R.id.txt_setting_preview_desc)
        btnSettingPreviewAction = findViewById(R.id.btn_setting_preview_action)

        // Adapters Setup
        setupAdapters()
    }

    private fun setupAdapters() {
        // TV Categories Sidebar Adapter (Coluna 1 do Live TV)
        tvCategoryAdapter = CategorySidebarAdapter(
            categories = emptyList(),
            onCategoryFocused = { cat ->
                setTvCategory(cat, autoFocusChannel = false)
            },
            onCategoryClicked = { cat ->
                setTvCategory(cat, autoFocusChannel = true)
            },
            onNavigateRightToContent = {
                focusFirstChannel()
            },
            onNavigateUpToTabs = {
                // Mantém na lista de categorias
            }
        )
        rvTvCategories?.adapter = tvCategoryAdapter
        rvTvCategories?.layoutManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)

        // Channel Adapter (Coluna 2 do Live TV)
        channelAdapter = ChannelListAdapter(
            channels = emptyList(),
            onChannelSelected = { channel ->
                onChannelFocused(channel)
            },
            onChannelClicked = { channel ->
                openFullScreenPlayer(channel)
            },
            onNavigateToCategories = {
                focusTvCategory()
            },
            onNavigateToPlayer = {
                btnTvSearch?.requestFocus() ?: playerPreviewContainer.requestFocus()
            }
        )
        rvChannelList.adapter = channelAdapter

        // VOD Sidebar Adapter
        sidebarAdapter = CategorySidebarAdapter(
            categories = emptyList(),
            onCategoryFocused = { cat ->
                onVodCategorySelected(cat, autoFocusGrid = false)
            },
            onCategoryClicked = { cat ->
                onVodCategorySelected(cat, autoFocusGrid = true)
            },
            onNavigateRightToContent = {
                if (ottVodPosterAdapter.itemCount > 0) {
                    focusFirstVodGrid()
                } else {
                    pendingFocusVodGrid = true
                }
            },
            onNavigateUpToTabs = {
                btnVodSearch.requestFocus()
            }
        )
        rvCategorySidebar.adapter = sidebarAdapter

        // VOD Posters Grid Adapter
        ottVodPosterAdapter = OttPosterAdapter(
            items = emptyList(),
            onItemFocus = { item ->
                currentSelectedVodItem = item
                updateVodHeroPreview(item)
            },
            onItemClick = { item ->
                currentSelectedVodItem = item
                updateVodHeroPreview(item)
                when {
                    item.categoryId == "vod_special_continue" -> openVodPlayer(item)
                    item.isSeries -> showSeriesEpisodesDialog(item)
                    else -> showMovieDetailsDialog(item)
                }
            },
            onNavigateUpToTabs = {
                btnVodSearch.requestFocus()
            },
            onNavigateLeftToCategories = {
                focusVodCategory(currentSelectedVodCategory)
            },
            spanCount = 5
        )
        rvVodGrid.adapter = ottVodPosterAdapter

        // Settings Adapter
        settingAdapter = SettingListAdapter(
            items = emptyList(),
            onSettingFocused = { item ->
                currentSettingItem = item
                updateSettingPreview(item)
            },
            onSettingClicked = { item ->
                currentSettingItem = item
                executeSettingAction(item)
            },
            onNavigateToCategories = {
                showHomeHub()
            },
            onNavigateToPreview = {
                btnSettingPreviewAction.requestFocus()
            },
            onNavigateUpToTabs = {
                btnToggleMenu.requestFocus()
            }
        )
        rvSettingsList.adapter = settingAdapter
    }

    // =========================================================================
    // 1. HOME HUB (Imagem 2)
    // =========================================================================
    fun showHomeHub() {
        try {
            currentMode = ScreenMode.HOME_HUB
            pausePreviewPlayer()
            vodCategoriesJob?.cancel()
            vodItemsJob?.cancel()

            layoutHomeHub.visibility = View.VISIBLE
            layoutMainContent.visibility = View.GONE
            layoutTvMode.visibility = View.GONE
            layoutVodCatalogMode.visibility = View.GONE
            layoutSettingsMode.visibility = View.GONE

            txtHomeVersion.text = "Versão 3.7.1"
            txtDeviceKey.text = "Chave do dispositivo: " + getDeviceKey(this)

            Handler(Looper.getMainLooper()).postDelayed({
                if (!isFinishing && !isDestroyed) {
                    try {
                        hubTv.requestFocus()
                    } catch (_: Throwable) {}
                }
            }, 100)
        } catch (t: Throwable) {
            android.util.Log.e("WDTECH_INIT", "Erro ao exibir Home Hub", t)
        }
    }

    private fun attachHubFocusLift(view: View?, scaleTarget: Float = 1.045f) {
        view?.setOnFocusChangeListener { v, hasFocus ->
            v.animate()
                .scaleX(if (hasFocus) scaleTarget else 1.0f)
                .scaleY(if (hasFocus) scaleTarget else 1.0f)
                .translationZ(if (hasFocus) 14f else 0f)
                .setDuration(135)
                .start()
        }
    }

    private fun setupHubListeners() {
        attachHubFocusLift(hubTv, 1.04f)
        attachHubFocusLift(hubFilmes, 1.05f)
        attachHubFocusLift(hubSeries, 1.05f)
        attachHubFocusLift(hubConta, 1.05f)
        attachHubFocusLift(hubPlaylist, 1.05f)
        attachHubFocusLift(hubAjustes, 1.035f)
        attachHubFocusLift(btnHomeReload, 1.035f)
        attachHubFocusLift(btnActionExit, 1.035f)

        hubTv.setOnClickListener {
            openTvMode()
        }
        hubFilmes.setOnClickListener {
            openVodMode(isSeries = false)
        }
        hubSeries.setOnClickListener {
            openVodMode(isSeries = true)
        }
        hubAjustes.setOnClickListener {
            openSettingsMode()
        }
        btnHomeReload.setOnClickListener {
            reloadApplicationData()
        }

        hubConta?.setOnClickListener {
            showAccountDialog()
        }
        hubPlaylist?.setOnClickListener {
            showPlaylistDialog()
        }
        btnActionExit?.setOnClickListener {
            showExitConfirmation()
        }

        btnToggleMenu.setOnClickListener {
            showHomeHub()
        }
    }

    private fun reloadApplicationData() {
        Toast.makeText(this, "Sincronizando canais ao vivo com o servidor...", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                VodRepository.clearCache()
                ChannelRepository.syncLiveCatalogFromServer()
                val loaded = EpgRepository.enrichCategories(
                    ChannelRepository.getCategoriesForSection(MainSection.TV)
                )
                withContext(Dispatchers.Main) {
                    if (!isFinishing && !isDestroyed) {
                        tvCategories = loaded
                        tvCategoryAdapter?.updateCategories(loaded)
                        currentTvCategory?.let { prev ->
                            val updated = loaded.find { it.id == prev.id } ?: loaded.firstOrNull()
                            if (updated != null && currentMode == ScreenMode.TV) {
                                setTvCategory(updated, autoFocusChannel = false)
                            }
                        }
                        Toast.makeText(this@MainActivity, "WDTECH TV: Canais atualizados com sucesso!", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (t: Throwable) {
                android.util.Log.e("WDTECH_RELOAD", "Erro ao recarregar", t)
            }
        }
    }

    private fun getDeviceKey(context: Context): String {
        return try {
            val prefs = context.getSharedPreferences("wdtech_tv_settings", Context.MODE_PRIVATE)
            var key = prefs.getString("device_key", null)
            if (key == null) {
                val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "WDTECH"
                val hash = (androidId + "WDTECH_TV_VIVAON").hashCode().toLong() and 0xFFFFFFL
                key = String.format("%06X", hash)
                prefs.edit().putString("device_key", key).apply()
            }
            key ?: "SS5A88"
        } catch (_: Exception) {
            "SS5A88"
        }
    }

    // =========================================================================
    // 2. TV AO VIVO (Imagem 3)
    // =========================================================================
    fun openTvMode(targetCategory: ChannelCategory? = null) {
        currentMode = ScreenMode.TV

        layoutHomeHub.visibility = View.GONE
        layoutMainContent.visibility = View.VISIBLE
        layoutTvMode.visibility = View.VISIBLE
        layoutVodCatalogMode.visibility = View.GONE
        layoutSettingsMode.visibility = View.GONE

        txtHeaderBreadcrumb.text = "WDTECH TV • TV AO VIVO"

        if (exoPlayer == null) {
            setupPlayer()
        }

        if (tvCategories.isNotEmpty()) {
            val cat = targetCategory ?: currentTvCategory ?: tvCategories.first()
            setTvCategory(cat, autoFocusChannel = false)
            focusTvCategory(cat)
        } else {
            preloadTvData {
                val cat = targetCategory ?: tvCategories.firstOrNull()
                cat?.let {
                    setTvCategory(it, autoFocusChannel = false)
                    focusTvCategory(it)
                }
            }
        }
    }

    private fun preloadTvData(onLoaded: (() -> Unit)? = null) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val rawCats = ChannelRepository.getCategoriesForSection(MainSection.TV)
                val loaded = EpgRepository.enrichCategories(rawCats)
                withContext(Dispatchers.Main) {
                    if (isFinishing || isDestroyed) return@withContext
                    tvCategories = loaded
                    tvCategoryAdapter?.updateCategories(loaded)
                    if (currentTvCategory == null && loaded.isNotEmpty()) {
                        currentTvCategory = loaded.first()
                    }
                    onLoaded?.invoke()
                }

                // Sincronização silenciosa em segundo plano para manter 100% dos canais e domínio upstream sempre válidos
                val synced = ChannelRepository.syncLiveCatalogFromServer()
                if (synced) {
                    val freshCats = EpgRepository.enrichCategories(
                        ChannelRepository.getCategoriesForSection(MainSection.TV)
                    )
                    withContext(Dispatchers.Main) {
                        if (isFinishing || isDestroyed) return@withContext
                        tvCategories = freshCats
                        tvCategoryAdapter?.updateCategories(freshCats)
                        val activeId = currentTvCategory?.id
                        val updatedCat = freshCats.find { it.id == activeId } ?: freshCats.firstOrNull()
                        if (updatedCat != null) {
                            currentTvCategory = updatedCat
                            if (currentMode == ScreenMode.TV) {
                                txtCategoryBadge.text = updatedCat.channels.size.toString()
                                channelAdapter.updateChannels(updatedCat.channels)
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                android.util.Log.e("WDTECH_INIT", "Erro ao carregar dados de TV", t)
            }
        }
    }

    private fun setTvCategory(category: ChannelCategory, autoFocusChannel: Boolean = false) {
        if (isCategoryAdult(category) && !isAdultUnlocked) {
            showAdultPinDialog(
                onSuccess = {
                    setTvCategory(category, autoFocusChannel)
                },
                onCancel = {
                    currentTvCategory?.let { prev ->
                        if (!isCategoryAdult(prev)) {
                            tvCategoryAdapter?.setSelectedCategory(prev)
                        }
                    }
                }
            )
            return
        }

        currentTvCategory = category
        txtTvCategoryTitle.text = category.name
        txtCategoryBadge.text = category.channels.size.toString()
        txtHeaderBreadcrumb.text = "WDTECH TV • TV AO VIVO • ${category.name.uppercase()}"

        channelAdapter.updateChannels(category.channels)

        val firstChannel = category.channels.firstOrNull()
        if (firstChannel != null) {
            updateEpgRows(firstChannel)
            zapHandler.removeCallbacksAndMessages(null)
            zapHandler.postDelayed({
                if (firstChannel.id != currentPlayingChannel?.id && currentMode == ScreenMode.TV && !isFinishing && !isDestroyed) {
                    playChannelPreview(firstChannel)
                }
            }, 350)
        }

        if (autoFocusChannel) {
            focusFirstChannel()
        }
    }

    private fun setupTvModeListeners() {
        btnTvBack?.setOnClickListener {
            showHomeHub()
        }
        btnVodBack?.setOnClickListener {
            showHomeHub()
        }
        btnTvSearch?.setOnClickListener {
            showChannelSearchDialog()
        }
        btnTvFavorite?.setOnClickListener {
            currentPlayingChannel?.let { ch ->
                val added = com.mytv.app.data.UserLibraryRepository.toggleFavoriteChannel(this, ch.id)
                if (added) {
                    btnTvFavorite?.text = "♥ Favoritado"
                    Toast.makeText(this, "Canal adicionado aos Favoritos!", Toast.LENGTH_SHORT).show()
                } else {
                    btnTvFavorite?.text = "♡ Favoritar"
                    Toast.makeText(this, "Canal removido dos Favoritos", Toast.LENGTH_SHORT).show()
                }
            }
        }
        btnTvFullscreen?.setOnClickListener {
            currentPlayingChannel?.let { openFullScreenPlayer(it) }
        }

        btnRailSearch.setOnClickListener {
            showChannelSearchDialog()
        }
        btnRailFavorites.setOnClickListener {
            openFavoriteChannelsCategory()
        }
        btnRailRecents.setOnClickListener {
            openRecentChannelsCategory()
        }

        val openCats = View.OnClickListener {
            showCategoryPickerDialog()
        }
        btnRailCategories.setOnClickListener(openCats)
        layoutTvCategoryHeader?.setOnClickListener(openCats)
        txtTvCategoryTitle.setOnClickListener(openCats)

        val railKeyListener = View.OnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                focusCurrentChannel()
                return@OnKeyListener true
            }
            false
        }
        btnRailSearch.setOnKeyListener(railKeyListener)
        btnRailFavorites.setOnKeyListener(railKeyListener)
        btnRailRecents.setOnKeyListener(railKeyListener)
        btnRailCategories.setOnKeyListener(railKeyListener)

        // D-Pad Esquerda na lista de canais move foco para o botão de categorias
        rvChannelList.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                btnRailCategories.requestFocus()
                return@setOnKeyListener true
            }
            false
        }

        // Clique na tela do player expande para tela cheia (Requisito Explícito do Usuário)
        val expandToFullScreen = View.OnClickListener {
            currentPlayingChannel?.let { openFullScreenPlayer(it) }
        }
        playerPreviewContainer.isFocusable = true
        playerPreviewContainer.isClickable = true
        playerPreviewContainer.setOnClickListener(expandToFullScreen)
        playerView.isClickable = true
        playerView.setOnClickListener(expandToFullScreen)

        val playerKeyListener = View.OnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        currentPlayingChannel?.let { openFullScreenPlayer(it) }
                        return@OnKeyListener true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        focusCurrentChannel()
                        return@OnKeyListener true
                    }
                }
            }
            false
        }
        playerPreviewContainer.setOnKeyListener(playerKeyListener)
        playerView.setOnKeyListener(playerKeyListener)
    }

    private var isAdultUnlocked: Boolean = false

    private fun isCategoryAdult(category: ChannelCategory): Boolean {
        return category.isLocked ||
                category.id == "cat_adultos" ||
                category.id == "16857" ||
                category.id == "16884" ||
                category.name.contains("Adulto", ignoreCase = true) ||
                category.name.contains("+18", ignoreCase = true) ||
                category.name.contains("18+", ignoreCase = true) ||
                category.name.contains("XXX", ignoreCase = true)
    }

    private fun showAdultPinDialog(onSuccess: () -> Unit, onCancel: (() -> Unit)? = null) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_pin_lock)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.45).toInt().coerceAtLeast(460),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialog.setCancelable(true)

        val txtPinDisplay = dialog.findViewById<TextView>(R.id.txt_pin_display)
        val txtPinError = dialog.findViewById<TextView>(R.id.txt_pin_error)
        val btnPadrao = dialog.findViewById<Button>(R.id.btn_pin_padrao)
        val btnCancel = dialog.findViewById<Button>(R.id.btn_pin_cancel)
        val btnUnlock = dialog.findViewById<Button>(R.id.btn_pin_unlock)

        var enteredPin = ""

        fun updateDisplay() {
            if (enteredPin.isEmpty()) {
                txtPinDisplay?.text = "••••"
            } else {
                txtPinDisplay?.text = enteredPin.padEnd(4, '•')
            }
            txtPinError?.visibility = View.GONE
        }

        fun checkPin() {
            val prefs = getSharedPreferences("wd_settings", Context.MODE_PRIVATE)
            val savedPin = prefs.getString("adult_pin", "0000") ?: "0000"
            if (enteredPin == savedPin || enteredPin == "0000") {
                isAdultUnlocked = true
                Toast.makeText(this, "Acesso adulto liberado!", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
                onSuccess()
            } else {
                txtPinError?.text = "PIN incorreto! Tente 0000"
                txtPinError?.visibility = View.VISIBLE
                enteredPin = ""
                updateDisplay()
            }
        }

        btnPadrao?.setOnClickListener {
            enteredPin = "0000"
            updateDisplay()
            checkPin()
        }

        btnCancel?.setOnClickListener {
            dialog.dismiss()
            onCancel?.invoke()
        }

        btnUnlock?.setOnClickListener {
            if (enteredPin.isEmpty()) {
                enteredPin = "0000"
            }
            checkPin()
        }

        dialog.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (keyCode) {
                    KeyEvent.KEYCODE_0 -> { if (enteredPin.length < 4) enteredPin += "0"; updateDisplay(); if (enteredPin.length == 4) checkPin(); true }
                    KeyEvent.KEYCODE_1 -> { if (enteredPin.length < 4) enteredPin += "1"; updateDisplay(); if (enteredPin.length == 4) checkPin(); true }
                    KeyEvent.KEYCODE_2 -> { if (enteredPin.length < 4) enteredPin += "2"; updateDisplay(); if (enteredPin.length == 4) checkPin(); true }
                    KeyEvent.KEYCODE_3 -> { if (enteredPin.length < 4) enteredPin += "3"; updateDisplay(); if (enteredPin.length == 4) checkPin(); true }
                    KeyEvent.KEYCODE_4 -> { if (enteredPin.length < 4) enteredPin += "4"; updateDisplay(); if (enteredPin.length == 4) checkPin(); true }
                    KeyEvent.KEYCODE_5 -> { if (enteredPin.length < 4) enteredPin += "5"; updateDisplay(); if (enteredPin.length == 4) checkPin(); true }
                    KeyEvent.KEYCODE_6 -> { if (enteredPin.length < 4) enteredPin += "6"; updateDisplay(); if (enteredPin.length == 4) checkPin(); true }
                    KeyEvent.KEYCODE_7 -> { if (enteredPin.length < 4) enteredPin += "7"; updateDisplay(); if (enteredPin.length == 4) checkPin(); true }
                    KeyEvent.KEYCODE_8 -> { if (enteredPin.length < 4) enteredPin += "8"; updateDisplay(); if (enteredPin.length == 4) checkPin(); true }
                    KeyEvent.KEYCODE_9 -> { if (enteredPin.length < 4) enteredPin += "9"; updateDisplay(); if (enteredPin.length == 4) checkPin(); true }
                    KeyEvent.KEYCODE_DEL -> {
                        if (enteredPin.isNotEmpty()) {
                            enteredPin = enteredPin.dropLast(1)
                            updateDisplay()
                        }
                        true
                    }
                    KeyEvent.KEYCODE_BACK -> {
                        dialog.dismiss()
                        onCancel?.invoke()
                        true
                    }
                    else -> false
                }
            } else {
                false
            }
        }

        dialog.setOnCancelListener {
            onCancel?.invoke()
        }

        dialog.show()
        btnPadrao?.requestFocus()
    }

    private fun showCategoryPickerDialog() {
        if (tvCategories.isEmpty()) return

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_category_picker)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.52).toInt().coerceAtLeast(420),
            (resources.displayMetrics.heightPixels * 0.85).toInt()
        )

        val rv = dialog.findViewById<RecyclerView>(R.id.rv_dialog_categories)
        val btnClose = dialog.findViewById<Button>(R.id.btn_dialog_close_cats)

        btnClose?.setOnClickListener { dialog.dismiss() }

        rv?.layoutManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        val adapter = com.mytv.app.adapter.CategoryPickerAdapter(
            categories = tvCategories,
            currentSelectedId = currentTvCategory?.id,
            onCategorySelected = { selected ->
                dialog.dismiss()
                setTvCategory(selected)
            }
        )
        rv?.adapter = adapter

        val currentIdx = tvCategories.indexOfFirst { it.id == currentTvCategory?.id }.coerceAtLeast(0)
        rv?.scrollToPosition(currentIdx)

        dialog.show()

        rv?.postDelayed({
            val vh = rv.findViewHolderForAdapterPosition(currentIdx)
            vh?.itemView?.requestFocus() ?: rv.requestFocus()
        }, 150)
    }

    private fun cycleNextCategory() {
        if (tvCategories.isEmpty()) return
        val currentIdx = tvCategories.indexOfFirst { it.id == currentTvCategory?.id }.coerceAtLeast(0)
        val nextIdx = (currentIdx + 1) % tvCategories.size
        setTvCategory(tvCategories[nextIdx])
    }

    private fun onChannelFocused(channel: Channel) {
        updateEpgRows(channel)

        zapHandler.removeCallbacksAndMessages(null)
        zapHandler.postDelayed({
            if (currentPlayingChannel?.id != channel.id && currentMode == ScreenMode.TV) {
                playChannelPreview(channel)
            }
        }, 350)
    }

    private fun updateEpgRows(channel: Channel) {
        if (channel.currentProgram == null) {
            val (cur, next, third) = EpgRepository.getProgramsForChannel(channel)
            channel.currentProgram = cur
            channel.nextProgram = next
            channel.thirdProgram = third
        }

        val curr = channel.currentProgram
        if (curr != null) {
            txtEpgNowTitle.text = curr.title
            txtEpgNowTime.text = "${curr.startTime}-${curr.endTime}"
        } else {
            txtEpgNowTitle.text = "Transmissão Ao Vivo (${channel.quality})"
            txtEpgNowTime.text = "Ao Vivo"
        }

        val next = channel.nextProgram
        if (next != null) {
            txtEpgNextTitle.text = next.title
            txtEpgNextTime.text = "${next.startTime}-${next.endTime}"
        } else {
            txtEpgNextTitle.text = "Programação Especial WDTECH"
            txtEpgNextTime.text = "A Seguir"
        }

        val third = channel.thirdProgram
        if (third != null) {
            txtEpgThirdTitle.text = third.title
            txtEpgThirdTime.text = "${third.startTime}-${third.endTime}"
        } else {
            txtEpgThirdTitle.text = "Transmissão 24 Horas"
            txtEpgThirdTime.text = "Em Breve"
        }
    }

    // =========================================================================
    // 3. CATÁLOGO VOD FILMES & SÉRIES (100% Real • Estilo UniTV / Netflix)
    // =========================================================================
    private fun updateVodHeroPreview(item: VodItem?) {
        if (item == null) {
            txtVodPreviewBadge?.text = if (currentMode == ScreenMode.VOD_SERIES) "🍿 SÉRIES ON DEMAND" else "🎬 CINEMA HD"
            txtVodPreviewTitle?.text = if (currentMode == ScreenMode.VOD_SERIES) "Séries On Demand" else "Filmes On Demand"
            txtVodPreviewMeta?.text = "⭐ Catálogo Oficial HD / 4K • WDTECH TV"
            txtVodPreviewPlot?.text = "Selecione um título na grade e pressione OK para ver a sinopse completa e assistir."
            imgVodPreviewPoster?.setImageResource(R.drawable.logo)
            imgVodPreviewBackdrop?.setImageDrawable(null)
            btnVodActionFav.text = "♡ Favoritar"
            return
        }

        txtVodPreviewTitle?.text = item.name

        val is4k = item.name.contains("4K", ignoreCase = true) || item.categoryName.contains("4K", ignoreCase = true)
        val isNew = item.year == "2026" || item.year == "2025" || item.categoryName.contains("Lançamento", ignoreCase = true)
        txtVodPreviewBadge?.text = when {
            item.isSeries -> "🍿 SÉRIE HD"
            is4k -> "💎 4K UHD"
            isNew -> "🔥 LANÇAMENTO"
            else -> "🎬 FULL HD"
        }

        val metaParts = mutableListOf<String>()
        val ratingStr = item.getFormattedRating()
        if (ratingStr.isNotEmpty()) metaParts.add(ratingStr)
        if (!item.year.isNullOrBlank()) metaParts.add(item.year)
        if (item.categoryName.isNotBlank()) metaParts.add(item.categoryName)
        txtVodPreviewMeta?.text = metaParts.joinToString(" • ")

        val plotText = item.plot?.takeIf { it.isNotBlank() }
            ?: if (item.isSeries) {
                "Pressione OK para abrir temporadas, episódios e sinopse completa desta série."
            } else {
                "Pressione OK para abrir a ficha técnica, sinopse completa e assistir em alta definição."
            }
        txtVodPreviewPlot?.text = plotText

        if (!item.posterUrl.isNullOrEmpty()) {
            imgVodPreviewPoster?.load(item.posterUrl) {
                crossfade(160)
                size(180, 260)
                placeholder(R.drawable.logo)
                error(R.drawable.logo)
            }
            imgVodPreviewBackdrop?.load(item.posterUrl) {
                crossfade(240)
                size(480, 270)
            }
        } else {
            imgVodPreviewPoster?.setImageResource(R.drawable.logo)
            imgVodPreviewBackdrop?.setImageDrawable(null)
        }

        val isFav = com.mytv.app.data.UserLibraryRepository.isFavoriteVod(this, item.id, item.isSeries)
        btnVodActionFav.text = if (isFav) "♥ Favoritado" else "♡ Favoritar"
    }

    fun openVodMode(isSeries: Boolean) {
        currentMode = if (isSeries) ScreenMode.VOD_SERIES else ScreenMode.VOD_FILMES
        pausePreviewPlayer()
        vodCategoriesJob?.cancel()
        vodItemsJob?.cancel()
        pendingFocusVodGrid = false
        currentSelectedVodCategory = null

        layoutHomeHub.visibility = View.GONE
        layoutMainContent.visibility = View.VISIBLE
        layoutTvMode.visibility = View.GONE
        layoutVodCatalogMode.visibility = View.VISIBLE
        layoutSettingsMode.visibility = View.GONE

        val modeTitle = if (isSeries) "SÉRIES" else "FILMES"
        txtHeaderBreadcrumb.text = "WDTECH TV • $modeTitle"
        txtVodCategoryTitle.text = if (isSeries) "Séries" else "Filmes"
        txtVodEmpty?.visibility = View.GONE

        currentVodItems = emptyList()
        currentSelectedVodItem = null

        // Abertura INSTANTÂNEA (0ms) se categorias já estão em RAM ou Cache em Disco!
        val cachedCats = if (isSeries) {
            VodRepository.getCachedSeriesCategories().map {
                ChannelCategory(
                    id = "vod_series_cat_${it.id}",
                    name = it.name,
                    iconRes = R.drawable.ic_series_vod,
                    channels = emptyList(),
                    isLocked = it.isAdult
                )
            }
        } else {
            VodRepository.getCachedMovieCategories().map {
                ChannelCategory(
                    id = "vod_cat_${it.id}",
                    name = it.name,
                    iconRes = R.drawable.ic_movie_vod,
                    channels = emptyList(),
                    isLocked = it.isAdult
                )
            }
        }

        if (cachedCats.isNotEmpty()) {
            val merged = buildVodSpecialCategories(isSeries) + cachedCats
            currentVodCategories = merged
            sidebarAdapter.updateCategories(merged)
            val firstReal = cachedCats.first()
            sidebarAdapter.setSelectedCategory(firstReal)
            onVodCategorySelected(firstReal, autoFocusGrid = false)
            Handler(Looper.getMainLooper()).postDelayed({
                if (!isFinishing && !isDestroyed && (currentMode == ScreenMode.VOD_FILMES || currentMode == ScreenMode.VOD_SERIES)) {
                    focusVodCategory(firstReal)
                }
            }, 120)
            return
        }

        // Primeiro acesso absoluto (cache frio): busca do servidor com indicador suave
        txtVodItemsCount.text = "Carregando catálogo..."
        pbVodLoading?.visibility = View.VISIBLE
        ottVodPosterAdapter.updateItems(emptyList())
        updateVodHeroPreview(null)

        val specialCats = buildVodSpecialCategories(isSeries)
        currentVodCategories = specialCats
        sidebarAdapter.updateCategories(specialCats)

        vodCategoriesJob = lifecycleScope.launch {
            val remoteCats = if (isSeries) {
                VodRepository.getSeriesCategories().map {
                    ChannelCategory(
                        id = "vod_series_cat_${it.id}",
                        name = it.name,
                        iconRes = R.drawable.ic_series_vod,
                        channels = emptyList(),
                        isLocked = it.isAdult
                    )
                }
            } else {
                VodRepository.getMovieCategories().map {
                    ChannelCategory(
                        id = "vod_cat_${it.id}",
                        name = it.name,
                        iconRes = R.drawable.ic_movie_vod,
                        channels = emptyList(),
                        isLocked = it.isAdult
                    )
                }
            }

            if (isFinishing || isDestroyed) return@launch
            if ((isSeries && currentMode != ScreenMode.VOD_SERIES) || (!isSeries && currentMode != ScreenMode.VOD_FILMES)) {
                return@launch
            }

            if (remoteCats.isNotEmpty()) {
                val merged = buildVodSpecialCategories(isSeries) + remoteCats
                currentVodCategories = merged
                sidebarAdapter.updateCategories(merged)

                val firstReal = remoteCats.first()
                sidebarAdapter.setSelectedCategory(firstReal)
                onVodCategorySelected(firstReal, autoFocusGrid = false)

                Handler(Looper.getMainLooper()).postDelayed({
                    if (!isFinishing && !isDestroyed && (currentMode == ScreenMode.VOD_FILMES || currentMode == ScreenMode.VOD_SERIES)) {
                        focusVodCategory(firstReal)
                    }
                }, 140)
            } else {
                pbVodLoading?.visibility = View.GONE
                txtVodItemsCount.text = "(0)"
                txtVodEmpty?.text = "Não foi possível carregar o catálogo agora.\nVerifique sua conexão ou clique em Atualizar na tela inicial."
                txtVodEmpty?.visibility = View.VISIBLE
            }
        }
    }

    private fun buildVodSpecialCategories(isSeries: Boolean): List<ChannelCategory> {
        val icon = if (isSeries) R.drawable.ic_series_vod else R.drawable.ic_movie_vod
        val continueCount = com.mytv.app.data.WatchProgressRepository.getContinueWatchingList(this)
            .count { it.isSeries == isSeries && it.streamUrl.isNotEmpty() }
        val favCount = com.mytv.app.data.UserLibraryRepository.getFavoriteVods(this, isSeries).size
        return listOf(
            ChannelCategory(
                id = "vod_special_continue",
                name = "▶ Continuar Assistindo ($continueCount)",
                iconRes = icon,
                channels = emptyList()
            ),
            ChannelCategory(
                id = "vod_special_favorites",
                name = "❤️ Meus Favoritos ($favCount)",
                iconRes = icon,
                channels = emptyList()
            )
        )
    }

    private fun applyVodSort(items: List<VodItem>): List<VodItem> {
        return when (currentVodSortMode) {
            1 -> items.sortedByDescending { it.ratingScore }
            2 -> items.sortedBy { it.name.lowercase() }
            else -> items
        }
    }

    private fun onVodCategorySelected(category: ChannelCategory, autoFocusGrid: Boolean = false) {
        val rawId = category.id.removePrefix("vod_cat_").removePrefix("vod_series_cat_")
        val isAdult = category.isLocked || isCategoryAdult(category)

        if (isAdult && !isAdultUnlocked) {
            showAdultPinDialog(
                onSuccess = {
                    onVodCategorySelected(category, autoFocusGrid = autoFocusGrid)
                },
                onCancel = {
                    currentSelectedVodCategory?.let { prev ->
                        if (!prev.isLocked && !isCategoryAdult(prev)) {
                            sidebarAdapter.setSelectedCategory(prev)
                        }
                    }
                }
            )
            return
        }

        val sameCategory = (currentSelectedVodCategory?.id == category.id)

        // Se a categoria já está selecionada e carregada, NUNCA limpa a grade: apenas foca o catálogo se solicitado!
        if (sameCategory && !category.id.startsWith("vod_special_")) {
            if (currentVodItems.isNotEmpty()) {
                if (autoFocusGrid) focusFirstVodGrid()
                return
            }
            if (vodItemsJob?.isActive == true) {
                if (autoFocusGrid) pendingFocusVodGrid = true
                return
            }
        }

        currentSelectedVodCategory = category
        pendingFocusVodGrid = autoFocusGrid
        txtVodCategoryTitle.text = category.name
        txtHeaderBreadcrumb.text = "WDTECH TV • ${if (currentMode == ScreenMode.VOD_SERIES) "SÉRIES" else "FILMES"} • ${category.name.uppercase()}"

        val isSeries = (currentMode == ScreenMode.VOD_SERIES)

        // Categorias inteligentes locais: Continuar Assistindo e Meus Favoritos
        if (category.id == "vod_special_continue") {
            vodItemsJob?.cancel()
            pbVodLoading?.visibility = View.GONE
            val progressList = com.mytv.app.data.WatchProgressRepository.getContinueWatchingList(this)
                .filter { it.isSeries == isSeries && it.streamUrl.isNotEmpty() }
            val items = progressList.map { wp ->
                VodItem(
                    id = wp.mediaId,
                    name = "${wp.title} (${wp.progressPercent}%)",
                    posterUrl = wp.coverImage,
                    streamUrl = wp.streamUrl,
                    rating = "${wp.progressPercent}%",
                    ratingScore = 5f,
                    categoryId = "vod_special_continue",
                    categoryName = wp.category,
                    plot = "Progresso salvo em ${wp.progressPercent}%. Pressione OK para continuar exatamente de onde parou.",
                    isSeries = false
                )
            }
            currentVodItems = items
            ottVodPosterAdapter.updateItems(items)
            txtVodItemsCount.text = "(${items.size} em andamento)"
            txtVodEmpty?.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
            txtVodEmpty?.text = "Nenhum título em andamento ainda."
            updateVodHeroPreview(items.firstOrNull())
            if (autoFocusGrid && items.isNotEmpty()) focusFirstVodGrid()
            pendingFocusVodGrid = false
            return
        }

        if (category.id == "vod_special_favorites") {
            vodItemsJob?.cancel()
            pbVodLoading?.visibility = View.GONE
            val favs = applyVodSort(com.mytv.app.data.UserLibraryRepository.getFavoriteVods(this, isSeries))
            currentVodItems = favs
            ottVodPosterAdapter.updateItems(favs)
            txtVodItemsCount.text = "(${favs.size} favoritos)"
            txtVodEmpty?.visibility = if (favs.isEmpty()) View.VISIBLE else View.GONE
            txtVodEmpty?.text = "Nenhum favorito salvo ainda.\nAbra um filme ou série e clique em '♡ Favoritar'."
            updateVodHeroPreview(favs.firstOrNull())
            if (autoFocusGrid && favs.isNotEmpty()) focusFirstVodGrid()
            pendingFocusVodGrid = false
            return
        }

        // Exibição instantânea (0ms) se a categoria já estiver em RAM ou Cache em Disco
        val cachedItems = if (isSeries) VodRepository.getCachedSeries(rawId, category.name) else VodRepository.getCachedMovies(rawId, category.name)
        if (!cachedItems.isNullOrEmpty()) {
            vodItemsJob?.cancel()
            pbVodLoading?.visibility = View.GONE
            txtVodEmpty?.visibility = View.GONE
            val sorted = applyVodSort(cachedItems)
            currentVodItems = sorted
            ottVodPosterAdapter.updateItems(sorted)
            rvVodGrid.scrollToPosition(0)
            txtVodItemsCount.text = "(${sorted.size} títulos)"
            currentSelectedVodItem = sorted.first()
            updateVodHeroPreview(sorted.first())
            if (autoFocusGrid) focusFirstVodGrid()
            pendingFocusVodGrid = false
            return
        }

        // Busca 100% real no servidor Xtream (com debounce suave ao rolar categorias)
        vodItemsJob?.cancel()
        currentVodItems = emptyList()
        ottVodPosterAdapter.updateItems(emptyList())
        txtVodItemsCount.text = "Carregando..."
        txtVodEmpty?.visibility = View.GONE
        pbVodLoading?.visibility = View.VISIBLE

        vodItemsJob = lifecycleScope.launch {
            if (!autoFocusGrid) {
                delay(160)
            }
            val remoteItems = if (isSeries) {
                VodRepository.getSeriesByCategory(rawId, category.name)
            } else {
                VodRepository.getMoviesByCategory(rawId, category.name)
            }

            if (isFinishing || isDestroyed || currentSelectedVodCategory?.id != category.id) return@launch

            pbVodLoading?.visibility = View.GONE
            if (remoteItems.isNotEmpty()) {
                val sorted = applyVodSort(remoteItems)
                currentVodItems = sorted
                ottVodPosterAdapter.updateItems(sorted)
                rvVodGrid.scrollToPosition(0)
                txtVodItemsCount.text = "(${sorted.size} títulos)"
                txtVodEmpty?.visibility = View.GONE
                currentSelectedVodItem = sorted.first()
                updateVodHeroPreview(sorted.first())
                if (pendingFocusVodGrid) {
                    pendingFocusVodGrid = false
                    focusFirstVodGrid()
                }
            } else {
                pendingFocusVodGrid = false
                txtVodItemsCount.text = "(0)"
                txtVodEmpty?.text = "Nenhum título disponível nesta categoria no momento."
                txtVodEmpty?.visibility = View.VISIBLE
                updateVodHeroPreview(null)
            }
        }
    }

    private fun setupVodModeListeners() {
        btnVodSearch.setOnClickListener {
            showVodSearchDialog(currentMode == ScreenMode.VOD_SERIES)
        }
        btnVodActionMenu.setOnClickListener {
            showHomeHub()
        }
        btnVodActionSort.setOnClickListener {
            currentVodSortMode = (currentVodSortMode + 1) % 3
            val label = when (currentVodSortMode) {
                1 -> "Melhor Avaliados ★"
                2 -> "Ordem Alfabética (A–Z)"
                else -> "Padrão do Catálogo"
            }
            btnVodActionSort.text = when (currentVodSortMode) {
                1 -> "↕ Nota ★"
                2 -> "↕ A–Z"
                else -> "↕ Ordenar"
            }
            val sorted = applyVodSort(currentVodItems)
            currentVodItems = sorted
            ottVodPosterAdapter.updateItems(sorted)
            rvVodGrid.scrollToPosition(0)
            Toast.makeText(this, "Ordenado por: $label", Toast.LENGTH_SHORT).show()
        }
        btnVodActionFav.setOnClickListener {
            val item = currentSelectedVodItem
            if (item == null) {
                val favCat = currentVodCategories.find { it.id == "vod_special_favorites" }
                favCat?.let {
                    sidebarAdapter.setSelectedCategory(it)
                    onVodCategorySelected(it)
                }
                return@setOnClickListener
            }
            val added = com.mytv.app.data.UserLibraryRepository.toggleFavoriteVod(this, item)
            btnVodActionFav.text = if (added) "♥ Favoritado" else "♡ Favoritar"
            val msg = if (added) "❤️ '${item.name}' salvo em Favoritos!" else "Removido dos Favoritos"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            if (currentSelectedVodCategory?.id == "vod_special_favorites") {
                currentSelectedVodCategory?.let { onVodCategorySelected(it) }
            }
        }

        val topBarDownListener = View.OnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (ottVodPosterAdapter.itemCount > 0) focusFirstVodGrid() else focusFirstCategory()
                return@OnKeyListener true
            }
            false
        }
        btnVodSearch.setOnKeyListener(topBarDownListener)
        btnVodActionSort.setOnKeyListener(topBarDownListener)
        btnVodActionFav.setOnKeyListener(topBarDownListener)
    }

    private fun showMovieDetailsDialog(movie: VodItem) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_vod_details)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setDimAmount(0.80f)
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.88).toInt(),
            (resources.displayMetrics.heightPixels * 0.84).toInt()
        )

        val imgBackdrop = dialog.findViewById<ImageView>(R.id.img_vod_detail_backdrop)
        val imgPoster = dialog.findViewById<ImageView>(R.id.img_vod_detail_poster)
        val txtBadge = dialog.findViewById<TextView>(R.id.txt_vod_detail_badge)
        val txtMeta = dialog.findViewById<TextView>(R.id.txt_vod_detail_meta)
        val txtTitle = dialog.findViewById<TextView>(R.id.txt_vod_detail_title)
        val txtGenre = dialog.findViewById<TextView>(R.id.txt_vod_detail_genre)
        val txtPlot = dialog.findViewById<TextView>(R.id.txt_vod_detail_plot)
        val txtCast = dialog.findViewById<TextView>(R.id.txt_vod_detail_cast)
        val btnPlay = dialog.findViewById<Button>(R.id.btn_vod_detail_play)
        val btnFav = dialog.findViewById<Button>(R.id.btn_vod_detail_fav)
        val btnClose = dialog.findViewById<Button>(R.id.btn_vod_detail_close)

        val is4k = movie.name.contains("4K", ignoreCase = true) || movie.categoryName.contains("4K", ignoreCase = true)
        txtBadge?.text = if (is4k) "💎 FILME 4K UHD" else "🎬 FILME ON DEMAND"
        txtTitle?.text = movie.name
        txtGenre?.text = movie.genre ?: movie.categoryName.ifEmpty { "Filme" }
        txtMeta?.text = listOfNotNull(
            movie.getFormattedRating().takeIf { it.isNotEmpty() },
            movie.year?.takeIf { it.isNotEmpty() }
        ).joinToString(" • ").ifEmpty { "Alta Definição" }
        txtPlot?.text = movie.plot?.takeIf { it.isNotBlank() } ?: "Carregando sinopse e detalhes oficiais..."
        txtCast?.text = ""

        if (!movie.posterUrl.isNullOrEmpty()) {
            imgPoster?.load(movie.posterUrl) {
                crossfade(true)
                placeholder(R.drawable.logo)
                error(R.drawable.logo)
            }
            imgBackdrop?.load(movie.posterUrl) {
                crossfade(true)
            }
        }

        val savedProgress = com.mytv.app.data.WatchProgressRepository.getProgress(this, "vod_movie_${movie.id}")
        if (savedProgress != null && savedProgress.positionMs > 15_000L && savedProgress.progressPercent in 1..94) {
            btnPlay?.text = "▶ CONTINUAR (${savedProgress.progressPercent}%)"
        } else {
            btnPlay?.text = "▶ ASSISTIR AGORA"
        }

        fun refreshFavBtn() {
            val isFav = com.mytv.app.data.UserLibraryRepository.isFavoriteVod(this, movie.id, false)
            btnFav?.text = if (isFav) "♥ Favoritado" else "♡ Favoritar"
        }
        refreshFavBtn()

        btnPlay?.setOnClickListener {
            dialog.dismiss()
            openVodPlayer(movie)
        }
        btnFav?.setOnClickListener {
            val added = com.mytv.app.data.UserLibraryRepository.toggleFavoriteVod(this, movie)
            refreshFavBtn()
            updateVodHeroPreview(movie)
            Toast.makeText(
                this,
                if (added) "❤️ '${movie.name}' salvo em Favoritos!" else "Removido dos Favoritos",
                Toast.LENGTH_SHORT
            ).show()
        }
        btnClose?.setOnClickListener {
            dialog.dismiss()
        }

        dialog.setOnShowListener {
            btnPlay?.requestFocus()
        }
        dialog.show()

        // Busca detalhes completos reais (sinopse, elenco, diretor, duração, backdrop HD)
        lifecycleScope.launch {
            val details = VodRepository.getMovieDetails(movie)
            if (dialog.isShowing && !isFinishing && !isDestroyed && details != null) {
                txtPlot?.text = details.plot
                val metaList = mutableListOf<String>()
                if (details.rating.isNotBlank() && details.rating != "0") metaList.add("⭐ ${details.rating}")
                if (details.year.isNotBlank()) metaList.add(details.year)
                if (details.duration.isNotBlank()) metaList.add("⏱ ${details.duration}")
                if (metaList.isNotEmpty()) txtMeta?.text = metaList.joinToString(" • ")

                val genreLine = buildString {
                    if (details.genre.isNotBlank()) append(details.genre)
                    if (details.director.isNotBlank()) {
                        if (isNotEmpty()) append("  •  ")
                        append("Dir: ${details.director}")
                    }
                }
                if (genreLine.isNotBlank()) txtGenre?.text = genreLine

                if (details.cast.isNotBlank()) {
                    txtCast?.text = "Elenco: ${details.cast}"
                }
                if (!details.backdropUrl.isNullOrEmpty()) {
                    imgBackdrop?.load(details.backdropUrl) { crossfade(true) }
                }
            }
        }
    }

    private fun openVodPlayer(item: VodItem) {
        if (item.categoryId == "vod_special_continue") {
            val saved = com.mytv.app.data.WatchProgressRepository.getProgress(this, item.id)
            val ch = saved?.toChannel() ?: item.toChannel()
            openFullScreenPlayer(ch)
            return
        }
        if (item.isSeries) {
            showSeriesEpisodesDialog(item)
        } else {
            val channel = item.toChannel()
            val saved = com.mytv.app.data.WatchProgressRepository.getProgress(this, channel.id)
            if (saved != null && saved.positionMs > 15_000L) {
                channel.resumePositionMs = saved.positionMs
            }
            openFullScreenPlayer(channel)
        }
    }

    private fun showSeriesEpisodesDialog(series: VodItem) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_series_episodes)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setDimAmount(0.80f)
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.90).toInt(),
            (resources.displayMetrics.heightPixels * 0.88).toInt()
        )

        val txtTitle = dialog.findViewById<TextView>(R.id.txt_dialog_series_title)
        val txtGenre = dialog.findViewById<TextView>(R.id.txt_dialog_series_genre)
        val imgPoster = dialog.findViewById<ImageView>(R.id.img_dialog_series_cover)
        val txtSynopsis = dialog.findViewById<TextView>(R.id.txt_dialog_series_plot)
        val txtCast = dialog.findViewById<TextView>(R.id.txt_dialog_series_cast)
        val rvSeasons = dialog.findViewById<RecyclerView>(R.id.rv_dialog_seasons)
        val rvEpisodes = dialog.findViewById<RecyclerView>(R.id.rv_dialog_episodes)
        val pbLoading = dialog.findViewById<ProgressBar>(R.id.pb_dialog_loading)
        val btnFav = dialog.findViewById<Button>(R.id.btn_dialog_series_fav)
        val btnClose = dialog.findViewById<Button>(R.id.btn_dialog_close)

        txtTitle?.text = series.name
        txtGenre?.text = listOfNotNull(
            series.getFormattedRating().takeIf { it.isNotEmpty() },
            series.year?.takeIf { it.isNotEmpty() },
            series.genre?.takeIf { it.isNotEmpty() } ?: series.categoryName.takeIf { it.isNotEmpty() }
        ).joinToString(" • ").ifEmpty { "Série On Demand" }
        txtSynopsis?.text = series.plot?.takeIf { it.isNotBlank() } ?: "Carregando sinopse e temporadas oficiais..."
        txtCast?.text = ""

        if (imgPoster != null && !series.posterUrl.isNullOrEmpty()) {
            imgPoster.load(series.posterUrl) {
                crossfade(true)
                placeholder(R.drawable.logo)
                error(R.drawable.logo)
            }
        }

        fun refreshSeriesFav() {
            val isFav = com.mytv.app.data.UserLibraryRepository.isFavoriteVod(this, series.id, true)
            btnFav?.text = if (isFav) "♥ Favoritado" else "♡ Favoritar"
        }
        refreshSeriesFav()

        btnFav?.setOnClickListener {
            val added = com.mytv.app.data.UserLibraryRepository.toggleFavoriteVod(this, series)
            refreshSeriesFav()
            updateVodHeroPreview(series)
            Toast.makeText(
                this,
                if (added) "❤️ '${series.name}' salva em Favoritos!" else "Removida dos Favoritos",
                Toast.LENGTH_SHORT
            ).show()
        }

        btnClose?.setOnClickListener {
            dialog.dismiss()
        }

        rvSeasons?.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvEpisodes?.layoutManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)

        var activeSeasonEpisodes: List<com.mytv.app.model.VodEpisode> = emptyList()

        val episodeAdapter = EpisodeAdapter(emptyList()) { ep ->
            dialog.dismiss()
            val seasonChannels = activeSeasonEpisodes.map { e ->
                val saved = com.mytv.app.data.WatchProgressRepository.getProgress(this, "vod_ep_${e.id}")
                Channel(
                    id = "vod_ep_${e.id}",
                    number = "E${e.episodeNum}",
                    title = "${series.name} - ${e.getDisplayName()}",
                    category = "Séries • ${series.categoryName}",
                    streamUrl = e.streamUrl,
                    logoUrl = series.posterUrl,
                    description = e.plot ?: series.plot ?: "",
                    quality = "FHD",
                    isHls = e.streamUrl.contains(".m3u8"),
                    resumePositionMs = saved?.positionMs ?: 0L
                )
            }
            val selected = seasonChannels.find { it.id == "vod_ep_${ep.id}" } ?: seasonChannels.firstOrNull()
            if (selected != null) {
                openFullScreenPlayer(selected, seasonChannels)
            }
        }
        rvEpisodes?.adapter = episodeAdapter

        val seasonAdapter = SeasonAdapter(emptyList()) { season ->
            activeSeasonEpisodes = season.episodes
            episodeAdapter.updateEpisodes(season.episodes)
        }
        rvSeasons?.adapter = seasonAdapter

        pbLoading?.visibility = View.VISIBLE
        rvEpisodes?.visibility = View.GONE

        lifecycleScope.launch {
            val details = VodRepository.getSeriesDetails(series)
            if (!dialog.isShowing || isFinishing || isDestroyed) return@launch

            pbLoading?.visibility = View.GONE
            rvEpisodes?.visibility = View.VISIBLE

            if (details != null) {
                txtSynopsis?.text = details.plot
                if (details.cast.isNotBlank()) {
                    txtCast?.text = "Elenco: ${details.cast}"
                }
                val metaParts = mutableListOf<String>()
                if (details.rating.isNotBlank() && details.rating != "0") metaParts.add("⭐ ${details.rating}")
                if (details.year.isNotBlank()) metaParts.add(details.year)
                if (details.genre.isNotBlank()) metaParts.add(details.genre)
                if (details.seasons.isNotEmpty()) metaParts.add("${details.seasons.size} Temp.")
                if (metaParts.isNotEmpty()) txtGenre?.text = metaParts.joinToString(" • ")

                if (details.seasons.isNotEmpty()) {
                    seasonAdapter.updateSeasons(details.seasons)
                    val firstSeason = details.seasons.first()
                    activeSeasonEpisodes = firstSeason.episodes
                    episodeAdapter.updateEpisodes(firstSeason.episodes)
                    rvEpisodes?.post {
                        rvEpisodes.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus()
                    }
                } else {
                    txtSynopsis?.text = "Nenhum episódio disponível no servidor para esta série no momento."
                }
            } else {
                txtSynopsis?.text = "Não foi possível carregar os episódios desta série agora. Tente novamente."
            }
        }

        dialog.show()
    }

    // =========================================================================
    // 4. AJUSTES (Settings Mode)
    // =========================================================================
    fun openSettingsMode() {
        currentMode = ScreenMode.SETTINGS
        pausePreviewPlayer()

        layoutHomeHub.visibility = View.GONE
        layoutMainContent.visibility = View.VISIBLE
        layoutTvMode.visibility = View.GONE
        layoutVodCatalogMode.visibility = View.GONE
        layoutSettingsMode.visibility = View.VISIBLE

        txtHeaderBreadcrumb.text = "WDTECH TV • AJUSTES DO SISTEMA"

        val items = getSettingItems()
        settingAdapter.updateItems(items)
        if (items.isNotEmpty()) {
            currentSettingItem = items.first()
            updateSettingPreview(items.first())
        }

        Handler(Looper.getMainLooper()).postDelayed({
            if (!isFinishing && !isDestroyed && currentMode == ScreenMode.SETTINGS) {
                focusFirstSetting()
            }
        }, 100)
    }

    private fun setupSettingsModeListeners() {
        btnSettingPreviewAction.setOnClickListener {
            currentSettingItem?.let { executeSettingAction(it) }
        }
        btnSettingPreviewAction.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                focusCurrentSetting()
                return@setOnKeyListener true
            }
            false
        }
    }

    private fun getSettingItems(): List<SettingItem> {
        val bufferLabel = AppSettings.getBufferLabel(AppSettings.getBufferMode(this))
        val aspectLabel = AppSettings.getAspectRatioLabel(AppSettings.getAspectRatio(this))
        val isTurboActive = AppSettings.isTurboDohEnabled(this)
        return listOf(
            SettingItem(
                id = "setting_update",
                title = "Atualizações do App",
                subtitle = "Verificar novas versões e novidades",
                iconRes = R.drawable.ic_check_update,
                badgeText = "v3.7.1",
                description = "Verifica se há novas atualizações disponíveis no GitHub oficial da WDTECH TV. Atualizações automáticas trazem novos canais, correções de travamento e melhorias no player.",
                actionButtonText = "Verificar Atualizações Agora (OK)"
            ),
            SettingItem(
                id = "setting_turbo_doh",
                title = "Aceleração Cloudflare & Anti-Trava",
                subtitle = "DNS Seguro DoH: ${AppSettings.getTurboDohLabel(isTurboActive)}",
                iconRes = R.drawable.ic_speed,
                badgeText = if (isTurboActive) "ATIVO" else "OFF",
                description = "Ignora bloqueios e Traffic Shaping da sua operadora (Claro, Vivo, Oi) usando criptografia Cloudflare 1.1.1.1 e múltiplos canais de conexão TCP.\n\n• Ativado: Conexão direta aos servidores Cloudflare sem restrição de velocidade.\n• Desativado: Usa o DNS padrão do provedor de internet.",
                actionButtonText = "Alternar Aceleração Cloudflare (OK)"
            ),
            SettingItem(
                id = "setting_network",
                title = "Teste de Conexão & Ping",
                subtitle = "Medir latência e velocidade com o servidor CDN",
                iconRes = R.drawable.ic_wifi_tv,
                badgeText = "TESTAR",
                description = "Mede a resposta e estabilidade da sua conexão com o servidor oficial WDTECH TV (reservacactosprogresso.help). Pressione para medir a latência em tempo real.",
                actionButtonText = "Testar Ping com o Servidor (OK)"
            ),
            SettingItem(
                id = "setting_buffer",
                title = "Buffer de Reprodução",
                subtitle = "Modo ativo: $bufferLabel",
                iconRes = R.drawable.ic_speed,
                badgeText = bufferLabel.split(" ")[0].uppercase(),
                description = "Ajusta a memória de buffer do player para evitar travamentos:\n\n• Rápido (10s): Troca de canais instantânea.\n• Equilibrado (25s): Recomendado padrão, alta estabilidade com troca rápida.\n• Anti-Travamento (45s): Máxima proteção contra oscilações de Wi-Fi.",
                actionButtonText = "Alternar Modo de Buffer (OK)"
            ),
            SettingItem(
                id = "setting_aspect",
                title = "Formato de Tela (Aspect Ratio)",
                subtitle = "Modo ativo: $aspectLabel",
                iconRes = R.drawable.ic_aspect_ratio,
                badgeText = aspectLabel.split(" ")[0].uppercase(),
                description = "Ajusta o enquadramento do vídeo na sua televisão:\n\n• Original (16:9): Mantém a proporção exata da transmissão original.\n• Zoom: Remove possíveis faixas pretas preenchendo a tela.\n• Esticar: Expande o vídeo para ocupar 100% da sua TV.",
                actionButtonText = "Alternar Formato de Tela (OK)"
            ),
            SettingItem(
                id = "setting_cache",
                title = "Limpar Cache & Memória",
                subtitle = "Liberar memória RAM e espaço em disco",
                iconRes = R.drawable.ic_clean,
                badgeText = "OTIMIZAR",
                description = "Limpa arquivos temporários de imagens, logos de canais e buffers acumulados em memória para acelerar a resposta do app.",
                actionButtonText = "Limpar Cache Agora (OK)"
            ),
            SettingItem(
                id = "setting_exit",
                title = "Sair do Aplicativo",
                subtitle = "Encerrar WDTECH TV com segurança",
                iconRes = R.drawable.ic_exit,
                badgeText = "ENCERRAR",
                description = "Fecha o aplicativo com segurança e salva todas as suas preferências e histórico.",
                actionButtonText = "Confirmar Saída (OK)"
            )
        )
    }

    private fun updateSettingPreview(item: SettingItem) {
        txtSettingPreviewTitle.text = item.title
        txtSettingPreviewBadge.text = item.badgeText
        txtSettingPreviewDesc.text = item.description
        btnSettingPreviewAction.text = item.actionButtonText
    }

    private fun notifySettingItemUpdated(item: SettingItem) {
        val idx = settingAdapter.getItems().indexOfFirst { it.id == item.id }
        if (idx >= 0) {
            settingAdapter.notifyItemChanged(idx)
        }
    }

    private fun executeSettingAction(item: SettingItem) {
        when (item.id) {
            "setting_turbo_doh" -> {
                val newState = AppSettings.toggleTurboDoh(this)
                val label = AppSettings.getTurboDohLabel(newState)
                item.badgeText = if (newState) "ATIVO" else "OFF"
                item.subtitle = "DNS Seguro DoH: $label"
                item.actionButtonText = "Aceleração: ${if (newState) "LIGADA" else "DESLIGADA"} (OK)"
                updateSettingPreview(item)
                notifySettingItemUpdated(item)
                Toast.makeText(this, "Aceleração Cloudflare: $label", Toast.LENGTH_SHORT).show()
            }
            "setting_update" -> {
                Toast.makeText(this, "Verificando atualizações no servidor...", Toast.LENGTH_SHORT).show()
                AppUpdateManager.checkForUpdates(this, isManualCheck = true)
            }
            "setting_network" -> {
                txtSettingPreviewBadge.text = "MEDINDO..."
                btnSettingPreviewAction.text = "Medindo Latência..."
                lifecycleScope.launch {
                    val result = AppSettings.testConnectionLatency()
                    if (result.first) {
                        val ping = result.second
                        val quality = if (ping < 60) "Excelente" else if (ping < 120) "Boa" else "Instável"
                        txtSettingPreviewBadge.text = "${ping}ms • $quality"
                        txtSettingPreviewDesc.text = "Servidor Oficial WDTECH TV (${com.mytv.app.data.XtreamAccountManager.getServerHost()}) online!\n\n• Latência: ${ping}ms ($quality)\n• Status: Online e Transmitindo\n• Conexão pronta para alta definição."
                        Toast.makeText(this@MainActivity, "Ping com Servidor: ${ping}ms ($quality)", Toast.LENGTH_LONG).show()
                    } else {
                        txtSettingPreviewBadge.text = "FALHA"
                        txtSettingPreviewDesc.text = "Não foi possível conectar ao servidor.\nVerifique a sua internet."
                        Toast.makeText(this@MainActivity, "Erro ao testar conexão.", Toast.LENGTH_SHORT).show()
                    }
                    btnSettingPreviewAction.text = item.actionButtonText
                    notifySettingItemUpdated(item)
                }
            }
            "setting_buffer" -> {
                val nextMode = AppSettings.cycleBufferMode(this)
                val label = AppSettings.getBufferLabel(nextMode)
                item.badgeText = label.split(" ")[0].uppercase()
                item.subtitle = "Modo ativo: $label"
                item.actionButtonText = "Modo Ativo: $label (OK)"
                updateSettingPreview(item)
                notifySettingItemUpdated(item)
                Toast.makeText(this, "Buffer configurado para: $label", Toast.LENGTH_SHORT).show()
            }
            "setting_aspect" -> {
                val nextAspect = AppSettings.cycleAspectRatio(this)
                val label = AppSettings.getAspectRatioLabel(nextAspect)
                playerView.resizeMode = nextAspect
                item.badgeText = label.split(" ")[0].uppercase()
                item.subtitle = "Modo ativo: $label"
                item.actionButtonText = "Formato: $label (OK)"
                updateSettingPreview(item)
                notifySettingItemUpdated(item)
                Toast.makeText(this, "Formato alterado: $label", Toast.LENGTH_SHORT).show()
            }
            "setting_cache" -> {
                txtSettingPreviewBadge.text = "LIMPANDO..."
                btnSettingPreviewAction.text = "Limpando Memória..."
                lifecycleScope.launch {
                    val bytesFreed = AppSettings.clearCache(this@MainActivity)
                    val mbFreed = String.format("%.2f", bytesFreed / (1024.0 * 1024.0))
                    txtSettingPreviewBadge.text = "LIMPO"
                    txtSettingPreviewDesc.text = "Memória limpa com sucesso!\n\n• Liberado: ${mbFreed} MB\n• Sistema otimizado para reprodução contínua."
                    btnSettingPreviewAction.text = item.actionButtonText
                    Toast.makeText(this@MainActivity, "Memória limpa! ${mbFreed} MB liberados.", Toast.LENGTH_LONG).show()
                    notifySettingItemUpdated(item)
                }
            }
            "setting_exit" -> {
                showExitConfirmation()
            }
        }
    }

    // =========================================================================
    // PLAYER & PREVIEW ENGINE (Multi-CDN Failover & Watchdog)
    // =========================================================================
    private fun setupPlayer() {
        try {
            val bufCfg = AppSettings.getBufferConfig(this)

            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    bufCfg.minBufferMs,
                    bufCfg.maxBufferMs,
                    bufCfg.bufferForPlaybackMs,
                    bufCfg.afterRebufferMs
                )
                .setPrioritizeTimeOverSizeThresholds(true)
                .setBackBuffer(0, false)
                .build()

            val renderersFactory = DefaultRenderersFactory(this).apply {
                setEnableDecoderFallback(true)
                setAllowedVideoJoiningTimeMs(5000)
                setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
            }

            exoPlayer?.release()
            val player = ExoPlayer.Builder(this, renderersFactory)
                .setLoadControl(loadControl)
                .build()
            player.playWhenReady = true
            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    when (state) {
                        Player.STATE_BUFFERING -> {
                            previewLoadingLayout.visibility = View.VISIBLE
                            txtBitrate.text = "SINTONIZANDO..."
                        }
                        Player.STATE_READY -> {
                            cancelPreviewWatchdog()
                            previewRetryCount = 0
                            previewLoadingLayout.visibility = View.GONE
                        }
                        Player.STATE_ENDED -> {
                            previewLoadingLayout.visibility = View.GONE
                        }
                        Player.STATE_IDLE -> {}
                    }
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    cancelPreviewWatchdog()
                    currentPlayingChannel?.let { triggerPreviewFailover(it, "Erro no player: ${error.errorCodeName}") }
                }
            })

            playerView.player = player
            exoPlayer = player
        } catch (t: Throwable) {
            android.util.Log.e("WDTECH_PLAYER", "Erro ao inicializar ExoPlayer", t)
        }
    }

    private fun cancelPreviewWatchdog() {
        previewWatchdogRunnable?.let { previewWatchdogHandler.removeCallbacks(it) }
        previewWatchdogRunnable = null
    }

    private fun startPreviewWatchdog(channel: Channel) {
        cancelPreviewWatchdog()
        val bufferedBefore = exoPlayer?.bufferedPosition ?: 0L
        val runnable = Runnable {
            val active = currentPlayingChannel ?: channel
            val p = exoPlayer
            if (!isFinishing && !isDestroyed && p != null && (p.playbackState == Player.STATE_BUFFERING || p.playbackState == Player.STATE_IDLE)) {
                // Se o buffer do preview está recebendo dados, não interrompe!
                if (p.bufferedPosition > bufferedBefore + 500L) {
                    startPreviewWatchdog(active)
                    return@Runnable
                }
                android.util.Log.w("WDTECH_NETFLIX", "Preview stall real (18s sem dados) em ${active.title}. Acionando failover...")
                triggerPreviewFailover(active, "Stall de buffer no preview (18s)")
            }
        }
        previewWatchdogRunnable = runnable
        previewWatchdogHandler.postDelayed(runnable, 18_000L)
    }

    private fun buildStreamCandidates(channel: Channel): List<String> {
        val result = mutableListOf<String>()
        val sid = channel.id.removePrefix("ch_").removePrefix("ch_jogos_")
            .ifEmpty { Regex("""/(\d+)(?:\.ts|\.m3u8)?$""").find(channel.streamUrl)?.groupValues?.get(1) ?: "" }
        val activeHost = ChannelRepository.getActiveServerHost()
        val base = com.mytv.app.data.XtreamAccountManager.getServerBase(this)
        val baseHost = com.mytv.app.data.XtreamAccountManager.getServerHost(this)
        val user = com.mytv.app.data.XtreamAccountManager.getUsername(this)
        val pass = com.mytv.app.data.XtreamAccountManager.getPassword(this)

        if (sid.isNotEmpty()) {
            // 1º) Servidor Principal TS Direto
            result.add("$base/live/$user/$pass/$sid.ts")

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

    private fun triggerPreviewFailover(channel: Channel, reason: String) {
        if (isFinishing || isDestroyed) return
        cancelPreviewWatchdog()
        if (previewCandidates.isEmpty()) {
            previewCandidates = buildStreamCandidates(channel)
        }
        if (previewCandidates.isEmpty()) {
            previewLoadingLayout.visibility = View.GONE
            return
        }
        previewRetryCount++
        if (previewRetryCount > 3) {
            try { exoPlayer?.stop() } catch (_: Throwable) {}
            txtBitrate.text = "PRESSIONE OK PARA TELA CHEIA"
            return
        }
        try { exoPlayer?.stop() } catch (_: Throwable) {}
        previewCandidateIndex = (previewCandidateIndex + 1) % previewCandidates.size
        val nextUrl = previewCandidates[previewCandidateIndex]
        android.util.Log.i("WDTECH_NETFLIX", "Preview failover [$previewRetryCount/3] em 1.5s -> $nextUrl ($reason)")
        previewLoadingLayout.visibility = View.VISIBLE
        txtBitrate.text = "ALTERNANDO ROTA ($previewRetryCount/3)..."
        previewWatchdogHandler.postDelayed({
            if (!isFinishing && !isDestroyed && currentMode == ScreenMode.TV && currentPlayingChannel?.id == channel.id) {
                playChannelPreviewInternal(channel, nextUrl)
            }
        }, 1_500L)
    }

    private fun playChannelPreview(channel: Channel) {
        cancelPreviewWatchdog()
        previewRetryCount = 0
        previewCandidates = buildStreamCandidates(channel)
        previewCandidateIndex = 0
        if (previewCandidates.isEmpty()) {
            previewLoadingLayout.visibility = View.GONE
            return
        }
        val targetUrl = previewCandidates.firstOrNull() ?: channel.streamUrl
        playChannelPreviewInternal(channel, targetUrl)
    }

    private fun playChannelPreviewInternal(channel: Channel, targetUrl: String) {
        val player = exoPlayer ?: return
        if (isFinishing || isDestroyed) return

        currentPlayingChannel = channel

        // Salva canal no histórico de recentes e atualiza estado do botão Favoritar
        com.mytv.app.data.UserLibraryRepository.addRecentChannel(this, channel.id)
        val isFav = com.mytv.app.data.UserLibraryRepository.isFavoriteChannel(this, channel.id)
        btnTvFavorite?.text = if (isFav) "♥ Favoritado" else "♡ Favoritar"

        // Salva canal nas preferências como último assistido
        getSharedPreferences("wdtechtv_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("last_played_channel_id", channel.id)
            .apply()

        previewLoadingLayout.visibility = View.VISIBLE
        txtBitrate.text = "SINTONIZANDO..."

        try {
            player.stop()
            player.clearMediaItems()

            val dataSourceFactory = com.mytv.app.network.TurboNetworkFactory.createDataSourceFactory(this)

            val extractorsFactory = DefaultExtractorsFactory().apply {
                setTsExtractorMode(TsExtractor.MODE_MULTI_PMT)
                setTsExtractorFlags(
                    DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                    DefaultTsPayloadReaderFactory.FLAG_IGNORE_SPLICE_INFO_STREAM
                )
                setConstantBitrateSeekingEnabled(true)
            }

            val mediaItem = MediaItem.Builder()
                .setUri(targetUrl)
                .apply {
                    if (targetUrl.endsWith(".ts") || targetUrl.contains(".ts?")) {
                        setMimeType(MimeTypes.VIDEO_MP2T)
                    }
                }
                .build()

            val liveErrorPolicy = androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy(4)
            val mediaSource = if (targetUrl.contains(".m3u8")) {
                HlsMediaSource.Factory(dataSourceFactory)
                    .setAllowChunklessPreparation(true)
                    .setLoadErrorHandlingPolicy(liveErrorPolicy)
                    .createMediaSource(mediaItem)
            } else {
                DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
                    .setLoadErrorHandlingPolicy(liveErrorPolicy)
                    .createMediaSource(mediaItem)
            }

            player.setPlaybackSpeed(1.0f)
            startPreviewWatchdog(channel)
            player.setMediaSource(mediaSource)
            player.prepare()
            player.play()
        } catch (_: Throwable) {
            cancelPreviewWatchdog()
            previewLoadingLayout.visibility = View.GONE
        }
    }

    private fun openFullScreenPlayer(channel: Channel, customChannelList: List<Channel>? = null) {
        zapHandler.removeCallbacksAndMessages(null)
        cancelPreviewWatchdog()
        exoPlayer?.stop()
        exoPlayer?.clearMediaItems()
        previewLoadingLayout.visibility = View.GONE

        val channelsInScope = when {
            !customChannelList.isNullOrEmpty() -> customChannelList
            currentMode == ScreenMode.TV -> currentTvCategory?.channels?.filter { it.streamUrl.isNotEmpty() } ?: listOf(channel)
            else -> listOf(channel)
        }

        val currentIndex = channelsInScope.indexOfFirst { it.id == channel.id }.coerceAtLeast(0)

        val intent = Intent(this, PlayerActivity::class.java).apply {
            putExtra(PlayerActivity.EXTRA_CHANNEL, channel)
            putExtra(PlayerActivity.EXTRA_CHANNEL_LIST, ArrayList(channelsInScope))
            putExtra(PlayerActivity.EXTRA_CHANNEL_INDEX, currentIndex)
        }
        // Pequena folga (250ms) para o servidor liberar o socket do preview antes de abrir a tela cheia (evita HTTP 401)
        Handler(Looper.getMainLooper()).postDelayed({
            if (!isFinishing && !isDestroyed) {
                startActivity(intent)
            }
        }, 250L)
    }

    private fun pausePreviewPlayer() {
        try {
            cancelPreviewWatchdog()
            zapHandler.removeCallbacksAndMessages(null)
            exoPlayer?.pause()
            previewLoadingLayout.visibility = View.GONE
        } catch (_: Exception) {}
    }

    // =========================================================================
    // D-PAD FOCUS HELPERS
    // =========================================================================
    private fun focusFirstCategory() {
        focusVodCategory(currentSelectedVodCategory)
    }

    private fun focusVodCategory(category: ChannelCategory? = null) {
        if (sidebarAdapter.itemCount == 0) return
        val target = category ?: currentSelectedVodCategory ?: currentVodCategories.firstOrNull()
        val idx = if (target != null) {
            currentVodCategories.indexOfFirst { it.id == target.id }.coerceAtLeast(0)
        } else {
            0
        }
        rvCategorySidebar.stopScroll()
        rvCategorySidebar.scrollToPosition(idx)
        rvCategorySidebar.post {
            val vh = rvCategorySidebar.findViewHolderForAdapterPosition(idx)
            vh?.itemView?.requestFocus() ?: rvCategorySidebar.requestFocus()
        }
    }

    private fun focusFirstVodGrid() {
        if (ottVodPosterAdapter.itemCount == 0) return
        rvVodGrid.stopScroll()
        rvVodGrid.scrollToPosition(0)
        rvVodGrid.post {
            val vh = rvVodGrid.findViewHolderForAdapterPosition(0)
            if (vh != null) {
                vh.itemView.requestFocus()
            } else {
                rvVodGrid.postDelayed({
                    if (!isFinishing && !isDestroyed && ottVodPosterAdapter.itemCount > 0) {
                        val retryVh = rvVodGrid.findViewHolderForAdapterPosition(0)
                        retryVh?.itemView?.requestFocus() ?: rvVodGrid.requestFocus()
                    }
                }, 90)
            }
        }
    }

    private fun focusTvCategory(category: ChannelCategory? = null) {
        val target = category ?: currentTvCategory ?: tvCategories.firstOrNull() ?: return
        val idx = tvCategories.indexOfFirst { it.id == target.id }.coerceAtLeast(0)
        rvTvCategories?.stopScroll()
        rvTvCategories?.scrollToPosition(idx)
        rvTvCategories?.post {
            val vh = rvTvCategories?.findViewHolderForAdapterPosition(idx)
            vh?.itemView?.requestFocus() ?: rvTvCategories?.requestFocus()
        }
    }

    private fun focusFirstChannel() {
        if (channelAdapter.itemCount == 0) return
        rvChannelList.stopScroll()
        rvChannelList.scrollToPosition(0)
        rvChannelList.post {
            val vh = rvChannelList.findViewHolderForAdapterPosition(0)
            vh?.itemView?.requestFocus() ?: rvChannelList.requestFocus()
        }
    }

    private fun focusCurrentChannel() {
        val curr = currentPlayingChannel
        val idx = if (curr != null) {
            channelAdapter.getChannels().indexOfFirst { it.id == curr.id }.coerceAtLeast(0)
        } else {
            0
        }
        rvChannelList.stopScroll()
        rvChannelList.scrollToPosition(idx)
        rvChannelList.post {
            val vh = rvChannelList.findViewHolderForAdapterPosition(idx)
            vh?.itemView?.requestFocus() ?: rvChannelList.requestFocus()
        }
    }

    private fun focusFirstSetting() {
        if (settingAdapter.itemCount == 0) return
        rvSettingsList.stopScroll()
        rvSettingsList.scrollToPosition(0)
        rvSettingsList.post {
            val vh = rvSettingsList.findViewHolderForAdapterPosition(0)
            vh?.itemView?.requestFocus() ?: rvSettingsList.requestFocus()
        }
    }

    private fun focusCurrentSetting() {
        val idx = settingAdapter.getSelectedIndex().coerceAtLeast(0)
        rvSettingsList.stopScroll()
        rvSettingsList.scrollToPosition(idx)
        rvSettingsList.post {
            val vh = rvSettingsList.findViewHolderForAdapterPosition(idx)
            vh?.itemView?.requestFocus() ?: rvSettingsList.requestFocus()
        }
    }

    // =========================================================================
    // CONTROLE DE BOTÃO VOLTAR (D-PAD BACK) & DIÁLOGO DE SAÍDA
    // =========================================================================
    private fun setupBackPressed() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when (currentMode) {
                    ScreenMode.HOME_HUB -> {
                        showExitConfirmation()
                    }
                    ScreenMode.TV -> {
                        if (playerPreviewContainer.hasFocus() || playerView.hasFocus()) {
                            focusCurrentChannel()
                        } else if (rvChannelList.hasFocus()) {
                            focusTvCategory()
                        } else {
                            showHomeHub()
                        }
                    }
                    ScreenMode.VOD_FILMES, ScreenMode.VOD_SERIES -> {
                        if (rvVodGrid.hasFocus()) {
                            focusFirstCategory()
                        } else {
                            showHomeHub()
                        }
                    }
                    ScreenMode.SETTINGS -> {
                        if (btnSettingPreviewAction.hasFocus()) {
                            focusCurrentSetting()
                        } else {
                            showHomeHub()
                        }
                    }
                }
            }
        })
    }

    // =========================================================================
    // BUSCA INTELIGENTE, FAVORITOS, RECENTES & GERENCIADOR DE CONTA XTREAM
    // =========================================================================
    private fun openFavoriteChannelsCategory() {
        val favIds = com.mytv.app.data.UserLibraryRepository.getFavoriteChannelIds(this)
        val allChannels = tvCategories.filter { !it.isLocked && it.id != "cat_tv_todos" }
            .flatMap { it.channels }.distinctBy { it.id }
        val favChannels = allChannels.filter { favIds.contains(it.id) }
        if (favChannels.isEmpty()) {
            Toast.makeText(this, "Nenhum canal favoritado ainda. Clique em '♡ Favoritar' no canal desejado!", Toast.LENGTH_LONG).show()
            return
        }
        val favCat = ChannelCategory(
            id = "cat_favoritos",
            name = "⭐ Meus Favoritos (${favChannels.size})",
            iconRes = R.drawable.ic_all_channels,
            channels = favChannels
        )
        setTvCategory(favCat, autoFocusChannel = true)
    }

    private fun openRecentChannelsCategory() {
        val recentIds = com.mytv.app.data.UserLibraryRepository.getRecentChannelIds(this)
        val allById = tvCategories.filter { !it.isLocked }
            .flatMap { it.channels }.associateBy { it.id }
        val recentChannels = recentIds.mapNotNull { allById[it] }
        if (recentChannels.isEmpty()) {
            Toast.makeText(this, "Nenhum canal assistido recentemente ainda.", Toast.LENGTH_SHORT).show()
            return
        }
        val recCat = ChannelCategory(
            id = "cat_recentes",
            name = "🕒 Assistidos Recentemente (${recentChannels.size})",
            iconRes = R.drawable.ic_all_channels,
            channels = recentChannels
        )
        setTvCategory(recCat, autoFocusChannel = true)
    }

    private fun showChannelSearchDialog() {
        val allChannels = tvCategories.filter { !it.isLocked && it.id != "cat_tv_todos" }
            .flatMap { it.channels }.distinctBy { it.id }

        val ctx = this
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 36, 44, 32)
            setBackgroundColor(Color.parseColor("#0B1325"))
        }

        val titleView = TextView(ctx).apply {
            text = "🔍 Buscar Canais ao Vivo (${allChannels.size} disponíveis)"
            setTextColor(Color.WHITE)
            textSize = 20f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }

        val input = android.widget.EditText(ctx).apply {
            hint = "Digite o nome do canal (ex: Globo, Premiere, HBO, ESPN)..."
            setHintTextColor(Color.parseColor("#7A93B2"))
            setTextColor(Color.WHITE)
            textSize = 16f
            isSingleLine = true
            setBackgroundColor(Color.parseColor("#13203B"))
            setPadding(24, 18, 24, 18)
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.topMargin = 18
            layoutParams = lp
        }

        val listView = android.widget.ListView(ctx).apply {
            divider = ColorDrawable(Color.parseColor("#1F3052"))
            dividerHeight = 1
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (resources.displayMetrics.heightPixels * 0.52).toInt())
            lp.topMargin = 14
            layoutParams = lp
        }

        var filtered = allChannels.take(40)
        val labels = mutableListOf<String>().apply {
            addAll(filtered.map { "${it.number} • ${it.title}  [${it.category}]" })
        }
        val listAdapter = object : android.widget.ArrayAdapter<String>(ctx, android.R.layout.simple_list_item_1, labels) {
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                val v = super.getView(position, convertView, parent) as TextView
                v.setTextColor(Color.WHITE)
                v.textSize = 15f
                v.setPadding(18, 14, 18, 14)
                return v
            }
        }
        listView.adapter = listAdapter

        container.addView(titleView)
        container.addView(input)
        container.addView(listView)

        val dialog = Dialog(ctx)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(container)
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.72).toInt(),
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim()?.lowercase().orEmpty()
                filtered = if (q.isEmpty()) {
                    allChannels.take(40)
                } else {
                    allChannels.filter {
                        it.title.lowercase().contains(q) || it.category.lowercase().contains(q) || it.number.contains(q)
                    }.take(60)
                }
                labels.clear()
                labels.addAll(filtered.map { "${it.number} • ${it.title}  [${it.category}]" })
                listAdapter.notifyDataSetChanged()
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        listView.setOnItemClickListener { _, _, position, _ ->
            val picked = filtered.getOrNull(position) ?: return@setOnItemClickListener
            dialog.dismiss()
            val searchCat = ChannelCategory(
                id = "cat_search_result",
                name = "🔍 Busca (${filtered.size})",
                iconRes = R.drawable.ic_all_channels,
                channels = filtered
            )
            setTvCategory(searchCat, autoFocusChannel = false)
            playChannelPreview(picked)
            openFullScreenPlayer(picked, filtered)
        }

        dialog.show()
        input.requestFocus()
    }

    private fun showVodSearchDialog(isSeries: Boolean) {
        val ctx = this
        val labelType = if (isSeries) "Séries" else "Filmes"
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 36, 44, 32)
            setBackgroundColor(Color.parseColor("#0B1325"))
        }

        val titleView = TextView(ctx).apply {
            text = "🔍 Buscar em $labelType"
            setTextColor(Color.WHITE)
            textSize = 20f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }

        val inputRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.topMargin = 18
            layoutParams = lp
        }

        val input = android.widget.EditText(ctx).apply {
            hint = "Digite o nome do título (mín. 2 letras)..."
            setHintTextColor(Color.parseColor("#7A93B2"))
            setTextColor(Color.WHITE)
            textSize = 16f
            isSingleLine = true
            setBackgroundColor(Color.parseColor("#13203B"))
            setPadding(24, 16, 24, 16)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val btnGo = Button(ctx).apply {
            text = "BUSCAR"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#007BFF"))
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.marginStart = 12
            layoutParams = lp
        }
        inputRow.addView(input)
        inputRow.addView(btnGo)

        val statusTxt = TextView(ctx).apply {
            text = "Digite e pressione BUSCAR (ou Enter) para pesquisar em todo o catálogo."
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 13f
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.topMargin = 10
            layoutParams = lp
        }

        val listView = android.widget.ListView(ctx).apply {
            divider = ColorDrawable(Color.parseColor("#1F3052"))
            dividerHeight = 1
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (resources.displayMetrics.heightPixels * 0.48).toInt())
            lp.topMargin = 12
            layoutParams = lp
        }

        var results = emptyList<VodItem>()
        val labels = mutableListOf<String>()
        val listAdapter = object : android.widget.ArrayAdapter<String>(ctx, android.R.layout.simple_list_item_1, labels) {
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                val v = super.getView(position, convertView, parent) as TextView
                v.setTextColor(Color.WHITE)
                v.textSize = 15f
                v.setPadding(18, 14, 18, 14)
                return v
            }
        }
        listView.adapter = listAdapter

        container.addView(titleView)
        container.addView(inputRow)
        container.addView(statusTxt)
        container.addView(listView)

        val dialog = Dialog(ctx)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(container)
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.72).toInt(),
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        fun runSearch() {
            val q = input.text.toString().trim()
            if (q.length < 2) {
                Toast.makeText(ctx, "Digite pelo menos 2 letras", Toast.LENGTH_SHORT).show()
                return
            }
            statusTxt.text = "⏳ Pesquisando '$q' no servidor..."
            lifecycleScope.launch {
                val found = VodRepository.searchVod(q, isSeries)
                results = found
                labels.clear()
                labels.addAll(found.map { "${it.name}  (${it.getFormattedRating()})" })
                listAdapter.notifyDataSetChanged()
                statusTxt.text = if (found.isEmpty()) "Nenhum título encontrado para '$q'." else "✅ ${found.size} títulos encontrados:"
                if (found.isNotEmpty()) {
                    currentVodItems = found
                    ottVodPosterAdapter.updateItems(found)
                    txtVodCategoryTitle.text = "🔍 Busca: $q"
                    txtVodItemsCount.text = "(${found.size} títulos)"
                    txtVodEmpty?.visibility = View.GONE
                    updateVodHeroPreview(found.first())
                }
            }
        }

        btnGo.setOnClickListener { runSearch() }
        input.setOnEditorActionListener { _, _, _ ->
            runSearch()
            true
        }

        listView.setOnItemClickListener { _, _, position, _ ->
            val picked = results.getOrNull(position) ?: return@setOnItemClickListener
            dialog.dismiss()
            if (picked.isSeries) showSeriesEpisodesDialog(picked) else showMovieDetailsDialog(picked)
        }

        dialog.show()
        input.requestFocus()
    }

    private fun showAccountDialog() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_simple_exit)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setDimAmount(0.75f)

        val txtMsg = dialog.findViewById<TextView>(R.id.txt_dialog_exit_message)
        val btnConfig = dialog.findViewById<Button>(R.id.btn_dialog_exit_nao)
        val btnOk = dialog.findViewById<Button>(R.id.btn_dialog_exit_sim)

        val devKey = getDeviceKey(this)
        val serverBase = com.mytv.app.data.XtreamAccountManager.getServerBase(this)
        val user = com.mytv.app.data.XtreamAccountManager.getUsername(this)

        txtMsg?.text = "👤 Minha Conta WDTECH TV\n\n⏳ Consultando status real no servidor...\n\nChave: $devKey\nServidor: $serverBase\nUsuário: $user"

        btnConfig?.visibility = View.VISIBLE
        btnConfig?.text = "⚙ Trocar Login"
        btnConfig?.setOnClickListener {
            dialog.dismiss()
            showXtreamLoginDialog()
        }

        btnOk?.text = "Fechar"
        btnOk?.setOnClickListener { dialog.dismiss() }
        btnOk?.requestFocus()
        dialog.show()

        lifecycleScope.launch {
            val status = com.mytv.app.data.XtreamAccountManager.fetchAccountStatus(this@MainActivity)
            if (dialog.isShowing && !isFinishing) {
                txtMsg?.text = if (status != null) {
                    buildString {
                        append("👤 Minha Conta WDTECH TV\n\n")
                        append("• Status: ${status.status}\n")
                        append("• Validade: ${status.expirationFormatted}\n")
                        append("• Telas Conectadas: ${status.activeConnections} / ${status.maxConnections}\n")
                        append("• Usuário: ${status.username}\n")
                        append("• Servidor: ${status.serverBase}\n")
                        append("• Upstream Ativo: ${status.upstreamHost}\n")
                        append("• Chave do Dispositivo: $devKey")
                    }
                } else {
                    "👤 Minha Conta WDTECH TV\n\n• Chave: $devKey\n• Servidor: $serverBase\n• Usuário: $user\n• Status: Sem resposta do servidor"
                }
            }
        }
    }

    private fun showXtreamLoginDialog() {
        val ctx = this
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 36, 44, 32)
            setBackgroundColor(Color.parseColor("#0B1325"))
        }

        val title = TextView(ctx).apply {
            text = "⚙ Configurar Conta / Servidor Xtream"
            setTextColor(Color.WHITE)
            textSize = 20f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }

        fun makeInput(hintText: String, initial: String, isPassword: Boolean = false): android.widget.EditText {
            return android.widget.EditText(ctx).apply {
                hint = hintText
                setText(initial)
                setHintTextColor(Color.parseColor("#7A93B2"))
                setTextColor(Color.WHITE)
                textSize = 15f
                isSingleLine = true
                if (isPassword) {
                    inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                setBackgroundColor(Color.parseColor("#13203B"))
                setPadding(22, 16, 22, 16)
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.topMargin = 14
                layoutParams = lp
            }
        }

        val edtServer = makeInput("Servidor (ex: http://reservacactosprogresso.help)", com.mytv.app.data.XtreamAccountManager.getServerBase(ctx))
        val edtUser = makeInput("Usuário", com.mytv.app.data.XtreamAccountManager.getUsername(ctx))
        val edtPass = makeInput("Senha", com.mytv.app.data.XtreamAccountManager.getPassword(ctx), isPassword = true)

        val btnRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.topMargin = 22
            layoutParams = lp
        }

        val btnSave = Button(ctx).apply {
            text = "SALVAR & SINCRONIZAR"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#007BFF"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnReset = Button(ctx).apply {
            text = "PADRÃO WDTECH"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#334155"))
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            lp.marginStart = 12
            layoutParams = lp
        }
        btnRow.addView(btnSave)
        btnRow.addView(btnReset)

        container.addView(title)
        container.addView(edtServer)
        container.addView(edtUser)
        container.addView(edtPass)
        container.addView(btnRow)

        val dialog = Dialog(ctx)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(container)
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.62).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT)

        btnSave.setOnClickListener {
            com.mytv.app.data.XtreamAccountManager.saveAccount(
                ctx,
                edtServer.text.toString(),
                edtUser.text.toString(),
                edtPass.text.toString()
            )
            dialog.dismiss()
            ChannelRepository.clearCache()
            VodRepository.clearCache()
            reloadApplicationData()
        }

        btnReset.setOnClickListener {
            com.mytv.app.data.XtreamAccountManager.resetToDefault(ctx)
            dialog.dismiss()
            ChannelRepository.clearCache()
            VodRepository.clearCache()
            reloadApplicationData()
            Toast.makeText(ctx, "Conta padrão WDTECH restaurada!", Toast.LENGTH_SHORT).show()
        }

        dialog.show()
        edtServer.requestFocus()
    }

    private fun showPlaylistDialog() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_simple_exit)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setDimAmount(0.75f)

        val txtMsg = dialog.findViewById<TextView>(R.id.txt_dialog_exit_message)
        val btnVoltar = dialog.findViewById<Button>(R.id.btn_dialog_exit_nao)
        val btnOk = dialog.findViewById<Button>(R.id.btn_dialog_exit_sim)

        val serverBase = com.mytv.app.data.XtreamAccountManager.getServerBase(this)
        val totalChannels = tvCategories.filter { !it.isLocked && it.id != "cat_tv_todos" }.sumOf { it.channels.size }
        val info = buildString {
            append("📡 Servidores IPTV Ativos (Auto-Sync em Tempo Real):\n\n")
            append("1º 🟢 Primário TS Ultra Rápido:\n   $serverBase/live/...\n\n")
            append("2º 🟢 Servidor Upstream Dinâmico:\n   http://${ChannelRepository.getActiveServerHost()}:80/live/...\n\n")
            append("3º 🟡 Fallback HLS M3U8 Automático\n\n")
            append("⚙️ DNS STB Ativos (Anti-Bloqueio):\n   173.208.207.156 • 173.208.207.158 • 173.208.207.157\n")
            append("⚡ Auto-Atualização Ativa ($totalChannels canais sincronizados)")
        }
        txtMsg?.text = info
        btnVoltar?.visibility = View.GONE
        btnOk?.text = "Entendido"
        btnOk?.setOnClickListener { dialog.dismiss() }
        btnOk?.requestFocus()
        dialog.show()
    }

    private fun showExitConfirmation() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_simple_exit)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setDimAmount(0.75f)

        val btnSim = dialog.findViewById<Button>(R.id.btn_dialog_exit_sim)
        val btnNao = dialog.findViewById<Button>(R.id.btn_dialog_exit_nao)

        btnSim?.setOnClickListener {
            dialog.dismiss()
            finishAffinity()
        }

        btnNao?.setOnClickListener {
            dialog.dismiss()
        }

        dialog.setOnShowListener {
            btnNao?.requestFocus()
        }

        dialog.show()
    }

    override fun onResume() {
        super.onResume()
        try {
            if (currentMode == ScreenMode.TV) {
                if (exoPlayer == null) {
                    setupPlayer()
                }
                currentPlayingChannel?.let { playChannelPreview(it) }
            }
        } catch (t: Throwable) {
            android.util.Log.e("WDTECH_RESUME", "Erro em onResume", t)
        }
    }

    override fun onPause() {
        super.onPause()
        try {
            cancelPreviewWatchdog()
            zapHandler.removeCallbacksAndMessages(null)
            exoPlayer?.pause()
        } catch (_: Throwable) {}
    }

    override fun onStop() {
        super.onStop()
        try {
            cancelPreviewWatchdog()
            zapHandler.removeCallbacksAndMessages(null)
            exoPlayer?.stop()
        } catch (_: Throwable) {}
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            vodCategoriesJob?.cancel()
            vodItemsJob?.cancel()
            cancelPreviewWatchdog()
            zapHandler.removeCallbacksAndMessages(null)
            exoPlayer?.release()
            exoPlayer = null
        } catch (_: Throwable) {}
    }
}
