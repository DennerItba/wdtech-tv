package com.mytv.app.data

import android.util.Log
import com.mytv.app.App
import com.mytv.app.R
import com.mytv.app.model.Channel
import com.mytv.app.model.ChannelCategory
import com.mytv.app.model.MainSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

object ChannelRepository {

    private const val TAG = "ChannelRepository"
    private val SERVER_BASE get() = XtreamAccountManager.getServerBase()
    private val USERNAME get() = XtreamAccountManager.getUsername()
    private val PASSWORD get() = XtreamAccountManager.getPassword()
    private const val LIVE_CACHE_FILE = "live_channels_cache.json"

    @Volatile
    private var activeServerHost: String = XtreamAccountManager.DEFAULT_UPSTREAM

    @Volatile
    private var cachedCategories: List<ChannelCategory>? = null
    private val lock = Any()

    fun getActiveServerHost(): String = activeServerHost

    fun clearCache() {
        synchronized(lock) {
            cachedCategories = null
            try {
                File(App.instance.filesDir, LIVE_CACHE_FILE).delete()
            } catch (_: Exception) {}
        }
    }

    fun getCategories(): List<ChannelCategory> {
        cachedCategories?.let { return it }
        synchronized(lock) {
            cachedCategories?.let { return it }
            val loaded = loadFromLocalCache() ?: loadFromAssets()
            cachedCategories = loaded
            return loaded
        }
    }

    private fun loadFromLocalCache(): List<ChannelCategory>? {
        return try {
            val file = File(App.instance.filesDir, LIVE_CACHE_FILE)
            if (!file.exists() || file.length() < 1024) return null
            val jsonText = file.readText(Charsets.UTF_8)
            val parsed = parseCategoriesJson(jsonText)
            if (parsed.size >= 5) {
                Log.i(TAG, "Carregadas ${parsed.size} categorias do cache sincronizado ao vivo.")
                parsed
            } else null
        } catch (t: Throwable) {
            Log.w(TAG, "Cache local ignorado: ${t.message}")
            null
        }
    }

    private fun loadFromAssets(): List<ChannelCategory> {
        return try {
            val app = App.instance
            val inputStream = app.assets.open("channels.json")
            val reader = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8))
            val jsonText = reader.use { it.readText() }
            val list = parseCategoriesJson(jsonText)
            Log.i(TAG, "Carregadas ${list.size} categorias com sucesso dos assets.")
            if (list.isNotEmpty()) list else getFallbackCategories()
        } catch (t: Throwable) {
            Log.e(TAG, "Erro ao carregar canais dos assets: ${t.message}", t)
            getFallbackCategories()
        }
    }

    private fun parseCategoriesJson(jsonText: String): List<ChannelCategory> {
        val list = mutableListOf<ChannelCategory>()
        val jsonArray = JSONArray(jsonText)
        for (i in 0 until jsonArray.length()) {
            val catObj = jsonArray.getJSONObject(i)
            val catId = catObj.optString("id")
            val catName = catObj.optString("name")
            val iconName = catObj.optString("icon", "ic_all_channels")
            val isLocked = catObj.optBoolean("isLocked", false)
            val iconRes = resolveIconRes(iconName)

            val channelsArray = catObj.optJSONArray("channels") ?: JSONArray()
            val channelsList = mutableListOf<Channel>()

            for (j in 0 until channelsArray.length()) {
                val chObj = channelsArray.getJSONObject(j)
                val id = chObj.optString("id")
                val number = chObj.optString("number")
                val title = chObj.optString("title")
                val category = chObj.optString("category")
                val rawStreamUrl = chObj.optString("streamUrl")
                val streamUrl = if (!XtreamAccountManager.isCustomAccount() && rawStreamUrl.contains("cdn9.my")) {
                    rawStreamUrl
                        .replace("http://cdn9.my:80/", "$SERVER_BASE/")
                        .replace("http://cdn9.my/", "$SERVER_BASE/")
                        .replace(".ts", ".m3u8")
                } else {
                    rawStreamUrl
                }
                val logoUrl = chObj.optString("logoUrl").takeIf { it.isNotEmpty() }
                val quality = chObj.optString("quality", "HD")

                val backupsArray = chObj.optJSONArray("backupUrls")
                val backups = mutableListOf<String>()
                if (backupsArray != null) {
                    for (k in 0 until backupsArray.length()) {
                        backups.add(backupsArray.getString(k))
                    }
                }
                if (rawStreamUrl.isNotEmpty() && rawStreamUrl != streamUrl && !backups.contains(rawStreamUrl)) {
                    backups.add(rawStreamUrl)
                }

                channelsList.add(
                    Channel(
                        id = id,
                        number = number,
                        title = title,
                        category = category,
                        streamUrl = streamUrl,
                        logoUrl = logoUrl,
                        quality = quality,
                        backupUrls = backups
                    )
                )
            }

            if (channelsList.isNotEmpty()) {
                list.add(
                    ChannelCategory(
                        id = catId,
                        name = catName,
                        iconRes = iconRes,
                        isLocked = isLocked,
                        channels = channelsList
                    )
                )
            }
        }
        return list
    }

    /**
     * Sincroniza automaticamente o domínio ativo do servidor e todos os canais ao vivo (IDs atualizados),
     * impedindo que canais parem de abrir quando o provedor rotacionar stream_ids ou domínios.
     */
    suspend fun syncLiveCatalogFromServer(): Boolean = withContext(Dispatchers.IO) {
        try {
            // 1. Descobre o domínio upstream mais atual (server_info.url)
            val infoRaw = httpGet("$SERVER_BASE/player_api.php?username=$USERNAME&password=$PASSWORD")
            if (!infoRaw.isNullOrEmpty()) {
                val infoObj = JSONObject(infoRaw)
                val host = infoObj.optJSONObject("server_info")?.optString("url", "")?.trim().orEmpty()
                if (host.isNotEmpty() && !host.contains(" ")) {
                    activeServerHost = host
                    Log.i(TAG, "Servidor upstream ativo atualizado: $activeServerHost")
                }
            }

            // 2. Baixa categorias e streams ativos em tempo real
            val catsRaw = httpGet("$SERVER_BASE/player_api.php?username=$USERNAME&password=$PASSWORD&action=get_live_categories")
                ?: return@withContext false
            val streamsRaw = httpGet("$SERVER_BASE/player_api.php?username=$USERNAME&password=$PASSWORD&action=get_live_streams")
                ?: return@withContext false

            val srvCats = JSONArray(catsRaw)
            val srvStreams = JSONArray(streamsRaw)
            if (srvStreams.length() < 100) return@withContext false

            data class CatMeta(val id: String, val name: String, val icon: String, val locked: Boolean, val order: Int)
            val catIdMap = HashMap<String, CatMeta>()
            for (i in 0 until srvCats.length()) {
                val c = srvCats.getJSONObject(i)
                val cid = c.optString("category_id")
                val cname = c.optString("category_name", "Outros").trim()
                val n = cname.uppercase()
                val meta = when {
                    n.contains("ADULTO") || n.contains("+18") || n.contains("ONLYFAN") || n.contains("XXX") ->
                        CatMeta("cat_adultos", "🔞 Adultos +18", "ic_all_channels", true, 999)
                    n.contains("ABERTOS") -> CatMeta("cat_abertos", "📺 Canais Abertos", "ic_all_channels", false, 1)
                    n.contains("GLOBO SUDESTE") -> CatMeta("cat_globo_sudeste", "🔵 Globo Sudeste", "ic_all_channels", false, 2)
                    n.contains("GLOBO NORDESTE") -> CatMeta("cat_globo_nordeste", "🔵 Globo Nordeste", "ic_all_channels", false, 3)
                    n.contains("GLOBO SUL") -> CatMeta("cat_globo_sul", "🔵 Globo Sul", "ic_all_channels", false, 4)
                    n.contains("GLOBO CENTRO") -> CatMeta("cat_globo_centro_oeste", "🔵 Globo Centro-Oeste", "ic_all_channels", false, 5)
                    n.contains("GLOBO NORTE") -> CatMeta("cat_globo_norte", "🔵 Globo Norte", "ic_all_channels", false, 6)
                    n.contains("RECORD") -> CatMeta("cat_record", "🔴 Rede Record", "ic_all_channels", false, 7)
                    n.contains("SBT") -> CatMeta("cat_sbt", "🟡 Rede SBT", "ic_all_channels", false, 8)
                    n.contains("BAND") -> CatMeta("cat_band", "🟢 Rede Band", "ic_all_channels", false, 9)
                    n.contains("JOGOS DO DIA") -> CatMeta("cat_jogos_dia", "🏆 Jogos do Dia (Ao Vivo)", "ic_sports_tv", false, 10)
                    n.contains("PREMIERE") -> CatMeta("cat_premiere", "⚽ Premiere FC", "ic_premiere", false, 11)
                    n.contains("SPORTV") -> CatMeta("cat_sportv", "📺 SporTV", "ic_sports_tv", false, 12)
                    n.contains("ESPN") -> CatMeta("cat_espn", "🌐 Rede ESPN", "ic_sports_tv", false, 13)
                    n.contains("LUTA") || n.contains("UFC") || n.contains("COMBATE") -> CatMeta("cat_lutas", "🥊 Combate & UFC", "ic_sports_tv", false, 14)
                    n.contains("TELECINE") -> CatMeta("cat_telecine", "🎬 Rede Telecine", "ic_movie_vod", false, 15)
                    n.contains("HBO MAX") -> CatMeta("cat_hbomax", "💜 HBO Max Canais", "ic_movie_vod", false, 36)
                    n.contains("HBO") -> CatMeta("cat_hbo", "🍿 Rede HBO", "ic_movie_vod", false, 16)
                    n.contains("FILMES") -> CatMeta("cat_filmes", "🎥 Filmes & Séries", "ic_movie_vod", false, 17)
                    n.contains("CINE SKY") || n.contains("CINESKY") -> CatMeta("cat_cinesky", "📡 Cine Sky PPV", "ic_movie_vod", false, 18)
                    n.contains("INFANTI") -> CatMeta("cat_kids", "👶 Canais Infantis", "ic_star_kids", false, 19)
                    n.contains("NOTÍCIA") || n.contains("NOTICIA") -> CatMeta("cat_noticias", "📰 Notícias & Jornalismo", "ic_all_channels", false, 20)
                    n.contains("DOCUMENT") -> CatMeta("cat_docs", "🌍 Documentários", "ic_all_channels", false, 21)
                    n.contains("VARIEDADE") -> CatMeta("cat_variedades", "🎭 Variedades", "ic_all_channels", false, 22)
                    n.contains("DESENHO") || n.contains("ANIME") -> CatMeta("cat_24h_desenhos", "🎈 24H - Desenhos & Animes", "ic_star_kids", false, 24)
                    n.contains("24H") && (n.contains("SERIE") || n.contains("DORAMA")) -> CatMeta("cat_24h_series", "⏳ 24H - Séries & Doramas", "ic_series_vod", false, 25)
                    n.contains("24H") && (n.contains("SHOW") || n.contains("RELAX") || n.contains("PEGADINHA")) -> CatMeta("cat_24h_shows", "🎸 24H - Shows & Entretenimento", "ic_all_channels", false, 26)
                    n.contains("4K") -> CatMeta("cat_4k", "💎 Canais 4K UHD", "ic_all_channels", false, 28)
                    n.contains("NBA") -> CatMeta("cat_nba", "🏀 PPV NBA League Pass", "ic_sports_tv", false, 31)
                    n.contains("NFL") -> CatMeta("cat_nfl", "🏈 PPV NFL Game Pass", "ic_sports_tv", false, 32)
                    n.contains("PAY-PER-VIEW") || n.contains("PPV") -> CatMeta("cat_ppv", "🎟️ Pay-Per-View & Eventos", "ic_sports_tv", false, 30)
                    n.contains("DISNEY") -> CatMeta("cat_disney", "🏰 Disney+ Canais", "ic_star_kids", false, 33)
                    n.contains("PRIME") -> CatMeta("cat_prime", "📦 Prime Vídeo Canais", "ic_movie_vod", false, 34)
                    n.contains("PARAMOUNT") -> CatMeta("cat_paramount", "⛰️ Paramount+ Canais", "ic_movie_vod", false, 35)
                    n.contains("RELIGIO") -> CatMeta("cat_religiosos", "🙏 Canais Religiosos", "ic_all_channels", false, 37)
                    n.contains("RÁDIO") || n.contains("RADIO") -> CatMeta("cat_radios", "📻 Rádios Ao Vivo", "ic_all_channels", false, 38)
                    n.contains("YOUTUBE") -> CatMeta("cat_youtube", "▶️ Canais YouTube", "ic_all_channels", false, 39)
                    n.contains("PORTUGAL") -> CatMeta("cat_portugal", "🇵🇹 Canais de Portugal", "ic_all_channels", false, 40)
                    n.contains("ESPANHA") -> CatMeta("cat_espanha", "🇪🇸 Canais da Espanha", "ic_all_channels", false, 41)
                    n.contains("ESTADOS UNIDOS") -> CatMeta("cat_usa", "🇺🇸 Estados Unidos", "ic_all_channels", false, 42)
                    n.contains("ITALIA") -> CatMeta("cat_italia", "🇮🇹 Itália", "ic_all_channels", false, 43)
                    n.contains("PARAGUAY") -> CatMeta("cat_paraguay", "🇵🇾 Canais do Paraguay", "ic_all_channels", false, 44)
                    n.contains("BOLIVIA") -> CatMeta("cat_bolivia", "🇧🇴 Bolívia", "ic_all_channels", false, 45)
                    n.contains("AFRICA") -> CatMeta("cat_africa", "🌍 África", "ic_all_channels", false, 46)
                    else -> CatMeta("cat_${cid}", "📺 $cname", "ic_all_channels", false, 50)
                }
                catIdMap[cid] = meta
            }

            val groupedMeta = LinkedHashMap<String, CatMeta>()
            val groupedChannels = LinkedHashMap<String, MutableList<Channel>>()
            val seenIds = HashSet<String>()
            val upstream = activeServerHost

            for (i in 0 until srvStreams.length()) {
                val s = srvStreams.getJSONObject(i)
                val sid = s.optString("stream_id", "").trim()
                if (sid.isEmpty() || !seenIds.add(sid)) continue

                val srvCid = s.optString("category_id", "")
                val meta = catIdMap[srvCid] ?: CatMeta("cat_variedades", "🎭 Variedades", "ic_all_channels", false, 22)
                groupedMeta.putIfAbsent(meta.id, meta)
                val chList = groupedChannels.getOrPut(meta.id) { mutableListOf() }

                val title = s.optString("name", "").trim()
                val logo = s.optString("stream_icon", "").trim().takeIf { it.isNotEmpty() }
                val tu = title.uppercase()
                val quality = when {
                    tu.contains("4K") || tu.contains("UHD") -> "4K"
                    tu.contains("FHD") || tu.contains("1080") -> "FHD"
                    tu.contains("SD") -> "SD"
                    else -> "HD"
                }
                val num = String.format("%02d", chList.size + 1)
                val chId = if (meta.id == "cat_jogos_dia") "ch_jogos_$sid" else "ch_$sid"

                val streamUrl = "$SERVER_BASE/live/$USERNAME/$PASSWORD/$sid.m3u8"
                val backups = mutableListOf(
                    "http://$upstream/$USERNAME/$PASSWORD/$sid.m3u8",
                    "$SERVER_BASE/live/$USERNAME/$PASSWORD/$sid.ts",
                    "http://$upstream/$USERNAME/$PASSWORD/$sid.ts",
                    "http://cdn9.my/live/$USERNAME/$PASSWORD/$sid.m3u8",
                    "http://cdn9.my/live/$USERNAME/$PASSWORD/$sid.ts"
                ).distinct()

                chList.add(
                    Channel(
                        id = chId,
                        number = num,
                        title = title,
                        category = meta.name,
                        streamUrl = streamUrl,
                        logoUrl = logo,
                        quality = quality,
                        backupUrls = backups
                    )
                )
            }

            val sortedMetas = groupedMeta.values.sortedWith(compareBy({ it.order }, { it.id }))
            val finalCats = mutableListOf<ChannelCategory>()
            val cacheJson = JSONArray()

            for (m in sortedMetas) {
                val chs = groupedChannels[m.id] ?: continue
                if (chs.isEmpty()) continue
                finalCats.add(
                    ChannelCategory(
                        id = m.id,
                        name = m.name,
                        iconRes = resolveIconRes(m.icon),
                        isLocked = m.locked,
                        channels = chs
                    )
                )
                val cObj = JSONObject().apply {
                    put("id", m.id)
                    put("name", m.name)
                    put("icon", m.icon)
                    put("isLocked", m.locked)
                    val arr = JSONArray()
                    for (ch in chs) {
                        val o = JSONObject().apply {
                            put("id", ch.id)
                            put("number", ch.number)
                            put("title", ch.title)
                            put("category", ch.category)
                            put("streamUrl", ch.streamUrl)
                            put("logoUrl", ch.logoUrl ?: "")
                            put("quality", ch.quality)
                            val bArr = JSONArray()
                            ch.backupUrls.forEach { bArr.put(it) }
                            put("backupUrls", bArr)
                        }
                        arr.put(o)
                    }
                    put("channels", arr)
                }
                cacheJson.put(cObj)
            }

            if (finalCats.isNotEmpty()) {
                synchronized(lock) {
                    cachedCategories = finalCats
                }
                try {
                    File(App.instance.filesDir, LIVE_CACHE_FILE).writeText(cacheJson.toString(), Charsets.UTF_8)
                } catch (e: Exception) {
                    Log.w(TAG, "Falha ao salvar cache local: ${e.message}")
                }
                Log.i(TAG, "Sincronizacao ao vivo concluida: ${finalCats.size} categorias, ${seenIds.size} canais ativos!")
                return@withContext true
            }
            false
        } catch (t: Throwable) {
            Log.e(TAG, "Erro na sincronizacao ao vivo: ${t.message}")
            false
        }
    }

    private fun resolveIconRes(iconName: String): Int {
        return when (iconName) {
            "ic_sports_tv" -> R.drawable.ic_sports_tv
            "ic_premiere" -> R.drawable.ic_premiere
            "ic_movie_vod" -> R.drawable.ic_movie_vod
            "ic_series_vod" -> R.drawable.ic_series_vod
            "ic_star_kids" -> R.drawable.ic_star_kids
            else -> R.drawable.ic_all_channels
        }
    }

    fun getCategoriesForSection(section: MainSection): List<ChannelCategory> {
        val allCats = getCategories()

        return when (section) {
            MainSection.TV -> {
                val tvCats = mutableListOf<ChannelCategory>()
                tvCats.addAll(allCats)

                // Categoria Todos os Canais adicionada no final da lista
                val allChannels = allCats.filter { !it.isLocked }.flatMap { it.channels }.distinctBy { it.id }
                if (allChannels.isNotEmpty()) {
                    tvCats.add(
                        ChannelCategory(
                            id = "cat_tv_todos",
                            name = "⭐ Todos os Canais (${allChannels.size})",
                            iconRes = R.drawable.ic_all_channels,
                            channels = allChannels
                        )
                    )
                }
                tvCats
            }

            MainSection.FILMES -> {
                val movieCats = mutableListOf<ChannelCategory>()
                val telecine = allCats.find { it.id == "cat_telecine" }
                val hbo = allCats.find { it.id == "cat_hbo" }
                val filmes = allCats.find { it.id == "cat_filmes" }
                val cinesky = allCats.find { it.id == "cat_cinesky" }
                val prime = allCats.find { it.id == "cat_prime" }
                val hbomax = allCats.find { it.id == "cat_hbomax" }
                val paramount = allCats.find { it.id == "cat_paramount" }

                telecine?.let { movieCats.add(it) }
                hbo?.let { movieCats.add(it) }
                filmes?.let { movieCats.add(it) }
                cinesky?.let { movieCats.add(it) }
                prime?.let { movieCats.add(it) }
                hbomax?.let { movieCats.add(it) }
                paramount?.let { movieCats.add(it) }

                val allFilmes = movieCats.flatMap { it.channels }.distinctBy { it.id }
                movieCats.add(
                    0,
                    ChannelCategory(
                        id = "cat_filmes_todos",
                        name = "⭐ Todos os Filmes (${allFilmes.size})",
                        iconRes = R.drawable.ic_all_channels,
                        channels = allFilmes
                    )
                )
                movieCats
            }

            MainSection.SERIES -> {
                val seriesCats = mutableListOf<ChannelCategory>()
                val series24h = allCats.find { it.id == "cat_24h_series" }
                val filmesSeries = allCats.find { it.id == "cat_filmes" }
                val h265 = allCats.find { it.id == "cat_h265" }

                val seriesFromCanais = filmesSeries?.channels?.filter { ch ->
                    val t = ch.title.lowercase()
                    t.contains("warner") || t.contains("sony") || t.contains("universal") ||
                            t.contains("axn") || t.contains("novela")
                } ?: emptyList()

                if (seriesFromCanais.isNotEmpty()) {
                    seriesCats.add(
                        ChannelCategory(
                            id = "cat_series_canais",
                            name = "📺 Canais de Séries",
                            iconRes = R.drawable.ic_series_vod,
                            channels = seriesFromCanais
                        )
                    )
                }

                series24h?.let { seriesCats.add(it) }

                val allSeries = (seriesFromCanais + (series24h?.channels ?: emptyList())).distinctBy { it.id }
                seriesCats.add(
                    0,
                    ChannelCategory(
                        id = "cat_series_todos",
                        name = "⭐ Todas as Séries (${allSeries.size})",
                        iconRes = R.drawable.ic_all_channels,
                        channels = allSeries
                    )
                )
                seriesCats
            }

            MainSection.INFANTIL -> {
                val kidsCats = mutableListOf<ChannelCategory>()
                val kids = allCats.find { it.id == "cat_kids" }
                val desenhos24h = allCats.find { it.id == "cat_24h_desenhos" }
                val disney = allCats.find { it.id == "cat_disney" }

                kids?.let { kidsCats.add(it) }
                desenhos24h?.let { kidsCats.add(it) }
                disney?.let { kidsCats.add(it) }

                val allKids = (kidsCats.flatMap { it.channels }).distinctBy { it.id }
                kidsCats.add(
                    0,
                    ChannelCategory(
                        id = "cat_kids_todos",
                        name = "⭐ Todos os Infantis (${allKids.size})",
                        iconRes = R.drawable.ic_all_channels,
                        channels = allKids
                    )
                )
                kidsCats
            }

            MainSection.FUTEBOL -> {
                val futCats = mutableListOf<ChannelCategory>()
                val jogosDia = allCats.find { it.id == "cat_jogos_dia" }
                val premiere = allCats.find { it.id == "cat_premiere" }
                val sportv = allCats.find { it.id == "cat_sportv" }
                val espn = allCats.find { it.id == "cat_espn" }
                val lutas = allCats.find { it.id == "cat_lutas" }
                val nba = allCats.find { it.id == "cat_nba" }
                val nfl = allCats.find { it.id == "cat_nfl" }

                jogosDia?.let { futCats.add(it) }
                premiere?.let { futCats.add(it) }
                sportv?.let { futCats.add(it) }
                espn?.let { futCats.add(it) }
                lutas?.let { futCats.add(it) }
                nba?.let { futCats.add(it) }
                nfl?.let { futCats.add(it) }

                val allFut = (futCats.flatMap { it.channels }).distinctBy { it.id }
                futCats.add(
                    ChannelCategory(
                        id = "cat_futebol_todos",
                        name = "⭐ Todos do Futebol (${allFut.size})",
                        iconRes = R.drawable.ic_all_channels,
                        channels = allFut
                    )
                )
                futCats
            }
        }
    }

    suspend fun fetchJogosDoDia(): List<Channel> = withContext(Dispatchers.IO) {
        val list = mutableListOf<Channel>()
        try {
            val urlStr = "$SERVER_BASE/player_api.php?username=$USERNAME&password=$PASSWORD&action=get_live_streams&category_id=16630"
            val json = httpGet(urlStr) ?: return@withContext emptyList()
            val array = JSONArray(json)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val sid = obj.optInt("stream_id")
                val name = obj.optString("name")
                val icon = obj.optString("stream_icon")
                list.add(
                    Channel(
                        id = "ch_jogos_$sid",
                        number = "${i + 1}",
                        title = name,
                        category = "🏆 Jogos do Dia (Ao Vivo)",
                        streamUrl = "$SERVER_BASE/live/$USERNAME/$PASSWORD/$sid.m3u8",
                        logoUrl = icon.takeIf { it.isNotEmpty() },
                        quality = "FHD",
                        backupUrls = listOf(
                            "http://$activeServerHost/$USERNAME/$PASSWORD/$sid.m3u8",
                            "$SERVER_BASE/live/$USERNAME/$PASSWORD/$sid.ts",
                            "http://$activeServerHost/$USERNAME/$PASSWORD/$sid.ts",
                            "http://cdn9.my/live/$USERNAME/$PASSWORD/$sid.m3u8",
                            "http://cdn9.my/live/$USERNAME/$PASSWORD/$sid.ts"
                        )
                    )
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao buscar Jogos do Dia: ${e.message}")
        }
        list
    }

    private fun httpGet(urlStr: String): String? {
        val client = com.mytv.app.network.TurboNetworkFactory.getVodOkHttpClient(App.instance)
        val primaryBase = SERVER_BASE
        val candidates = if (urlStr.startsWith(primaryBase)) {
            val suffix = urlStr.removePrefix(primaryBase)
            XtreamAccountManager.getFallbackServers().map { it.trimEnd('/') + suffix }
        } else {
            listOf(urlStr)
        }
        for (candidate in candidates) {
            try {
                val request = okhttp3.Request.Builder()
                    .url(candidate)
                    .header("User-Agent", "IPTVSmartersPro/3.1.5 VLC/3.0.18")
                    .build()
                client.newCall(request).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string()
                        if (!body.isNullOrEmpty()) return body
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "httpGet falhou ($candidate): ${e.message}")
            }
        }
        return null
    }

    private fun getFallbackCategories(): List<ChannelCategory> {
        return listOf(
            ChannelCategory(
                id = "cat_abertos",
                name = "📺 Canais Abertos",
                iconRes = R.drawable.ic_all_channels,
                channels = listOf(
                    Channel(
                        id = "ch_24351656",
                        number = "01",
                        title = "AGRO BRASIL HD",
                        category = "📺 Canais Abertos",
                        streamUrl = "$SERVER_BASE/live/$USERNAME/$PASSWORD/24351656.m3u8",
                        quality = "HD",
                        backupUrls = listOf(
                            "http://$activeServerHost/$USERNAME/$PASSWORD/24351656.m3u8",
                            "$SERVER_BASE/live/$USERNAME/$PASSWORD/24351656.ts",
                            "http://cdn9.my/live/$USERNAME/$PASSWORD/24351656.m3u8"
                        )
                    )
                )
            )
        )
    }
}
