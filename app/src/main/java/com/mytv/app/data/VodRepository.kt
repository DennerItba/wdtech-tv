package com.mytv.app.data

import android.util.Log
import com.mytv.app.App
import com.mytv.app.model.VodCategory
import com.mytv.app.model.VodEpisode
import com.mytv.app.model.VodItem
import com.mytv.app.model.VodSeason
import com.mytv.app.network.TurboNetworkFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class VodMovieDetails(
    val plot: String,
    val cast: String,
    val director: String,
    val duration: String,
    val genre: String,
    val year: String,
    val backdropUrl: String?,
    val rating: String
)

data class VodSeriesDetails(
    val plot: String,
    val cast: String,
    val genre: String,
    val year: String,
    val backdropUrl: String?,
    val rating: String,
    val seasons: List<VodSeason>
)

/**
 * Repositório VOD 100% real e dinâmico conectado à API Xtream Codes via TurboNetworkFactory.
 * Suporta dezenas de milhares de filmes e séries sem IDs fixos expirados e sem fallbacks falsos repetidos.
 */
object VodRepository {

    private const val TAG = "VodRepository"
    private const val DISK_CACHE_DIR = "wdtech_vod_cache_v1"
    private const val DISK_CACHE_TTL_MS = 6L * 60L * 60L * 1000L // 6 horas

    private val SERVER_BASE get() = XtreamAccountManager.getServerBase()
    private val USERNAME get() = XtreamAccountManager.getUsername()
    private val PASSWORD get() = XtreamAccountManager.getPassword()

    private val movieCategoriesCache = mutableListOf<VodCategory>()
    private val seriesCategoriesCache = mutableListOf<VodCategory>()
    private val categoryMoviesCache = ConcurrentHashMap<String, List<VodItem>>()
    private val categorySeriesCache = ConcurrentHashMap<String, List<VodItem>>()
    private val movieDetailsCache = ConcurrentHashMap<String, VodMovieDetails>()
    private val seriesDetailsCache = ConcurrentHashMap<String, VodSeriesDetails>()

    private val yearRegex = Regex("""\(((?:19|20)\d{2})\)""")

    private fun cacheDir(): File {
        val dir = File(App.instance.cacheDir, DISK_CACHE_DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun readDiskCache(key: String): String? {
        return try {
            val file = File(cacheDir(), "$key.json")
            if (!file.exists()) return null
            if (System.currentTimeMillis() - file.lastModified() > DISK_CACHE_TTL_MS) return null
            file.readText(Charsets.UTF_8).takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }

    private fun writeDiskCache(key: String, content: String) {
        try {
            if (content.isBlank()) return
            File(cacheDir(), "$key.json").writeText(content, Charsets.UTF_8)
        } catch (_: Throwable) {}
    }

    fun clearCache() {
        movieCategoriesCache.clear()
        seriesCategoriesCache.clear()
        categoryMoviesCache.clear()
        categorySeriesCache.clear()
        movieDetailsCache.clear()
        seriesDetailsCache.clear()
        try {
            cacheDir().listFiles()?.forEach { it.delete() }
        } catch (_: Throwable) {}
    }

    fun getCachedMovieCategories(): List<VodCategory> {
        if (movieCategoriesCache.isNotEmpty()) return movieCategoriesCache.toList()
        val raw = readDiskCache("movie_cats") ?: return emptyList()
        val parsed = parseMovieCategoriesJson(raw)
        if (parsed.isNotEmpty()) {
            movieCategoriesCache.clear()
            movieCategoriesCache.addAll(parsed)
        }
        return parsed
    }

    fun getCachedSeriesCategories(): List<VodCategory> {
        if (seriesCategoriesCache.isNotEmpty()) return seriesCategoriesCache.toList()
        val raw = readDiskCache("series_cats") ?: return emptyList()
        val parsed = parseSeriesCategoriesJson(raw)
        if (parsed.isNotEmpty()) {
            seriesCategoriesCache.clear()
            seriesCategoriesCache.addAll(parsed)
        }
        return parsed
    }

    fun getCachedMovies(categoryId: String, categoryName: String = ""): List<VodItem>? {
        val cleanId = categoryId.removePrefix("vod_cat_")
        categoryMoviesCache[cleanId]?.let { return it }
        val raw = readDiskCache("movies_$cleanId") ?: return null
        val parsed = parseMoviesJson(raw, cleanId, categoryName)
        if (parsed.isNotEmpty()) {
            categoryMoviesCache[cleanId] = parsed
            return parsed
        }
        return null
    }

    fun getCachedSeries(categoryId: String, categoryName: String = ""): List<VodItem>? {
        val cleanId = categoryId.removePrefix("vod_series_cat_")
        categorySeriesCache[cleanId]?.let { return it }
        val raw = readDiskCache("series_$cleanId") ?: return null
        val parsed = parseSeriesJson(raw, cleanId, categoryName)
        if (parsed.isNotEmpty()) {
            categorySeriesCache[cleanId] = parsed
            return parsed
        }
        return null
    }

    /**
     * Pré-aquecimento silencioso em segundo plano logo após abrir o Home Hub:
     * carrega categorias e a 1ª prateleira de Filmes e Séries para abertura em 0ms (estilo Netflix).
     */
    suspend fun prewarmCatalog() = withContext(Dispatchers.IO) {
        try {
            val movieCats = getMovieCategories()
            val firstMovie = movieCats.firstOrNull { !it.isAdult }
            if (firstMovie != null && categoryMoviesCache[firstMovie.id] == null) {
                getMoviesByCategory(firstMovie.id, firstMovie.name)
            }
            val seriesCats = getSeriesCategories()
            val firstSeries = seriesCats.firstOrNull { !it.isAdult }
            if (firstSeries != null && categorySeriesCache[firstSeries.id] == null) {
                getSeriesByCategory(firstSeries.id, firstSeries.name)
            }
            Log.i(TAG, "Pré-aquecimento VOD concluído: ${movieCats.size} cats filmes, ${seriesCats.size} cats séries.")
        } catch (t: Throwable) {
            Log.w(TAG, "Pré-aquecimento VOD ignorado: ${t.message}")
        }
    }

    private fun formatMovieCategoryName(rawName: String): String {
        val clean = rawName.trim()
        val n = clean.lowercase()
        val emoji = when {
            n.contains("2026") || n.contains("2025") || n.contains("lançamento") || n.contains("lancamento") -> "🔥"
            n.contains("4k") || n.contains("uhd") -> "💎"
            n.contains("cinema") -> "🍿"
            n.contains("ação") || n.contains("acao") -> "💥"
            n.contains("aventura") -> "🤠"
            n.contains("comédia") || n.contains("comedia") -> "😂"
            n.contains("animação") || n.contains("animacao") || n.contains("infantil") -> "🧸"
            n.contains("terror") -> "😱"
            n.contains("suspense") -> "🔍"
            n.contains("ficção") || n.contains("ficcao") || n.contains("sci") -> "🚀"
            n.contains("drama") -> "🎭"
            n.contains("romance") -> "💖"
            n.contains("fantasia") -> "🧙"
            n.contains("crime") -> "🕵️"
            n.contains("faroeste") -> "🐎"
            n.contains("guerra") -> "⚔️"
            n.contains("família") || n.contains("familia") -> "👨‍👩‍👧‍👦"
            n.contains("naciona") -> "🇧🇷"
            n.contains("document") -> "📜"
            n.contains("esporte") -> "⚽"
            n.contains("música") || n.contains("musica") || n.contains("show") -> "🎸"
            n.contains("legendad") -> "💬"
            n.contains("religio") -> "🙏"
            n.contains("natal") -> "🎄"
            else -> "🎬"
        }
        return "$emoji $clean"
    }

    private fun formatSeriesCategoryName(rawName: String): String {
        val clean = rawName.trim().replace("SCrunchyroll", "Crunchyroll", ignoreCase = true)
        val n = clean.lowercase()
        val emoji = when {
            n.contains("netflix") -> "🔴"
            n.contains("prime") -> "📦"
            n.contains("hbo") || n.contains("max") -> "💜"
            n.contains("disney") -> "🏰"
            n.contains("globoplay") -> "🇧🇷"
            n.contains("apple") -> "🍎"
            n.contains("paramount") -> "⛰️"
            n.contains("star") -> "⭐"
            n.contains("discovery") -> "🧭"
            n.contains("novela") && n.contains("turca") -> "🇹🇷"
            n.contains("novela") -> "📺"
            n.contains("dorama") -> "🥢"
            n.contains("crunchyroll") || n.contains("anime") -> "🍜"
            n.contains("sbt") -> "🟡"
            n.contains("claro") -> "🔴"
            n.contains("directv") -> "📡"
            n.contains("lionsgate") -> "🦁"
            n.contains("brasil paralelo") -> "🇧🇷"
            n.contains("univer") -> "🙏"
            n.contains("legendad") -> "💬"
            else -> "🎬"
        }
        return "$emoji $clean"
    }

    private fun extractYear(title: String, fallbackDate: String = ""): String {
        val fromDate = fallbackDate.trim().take(4)
        if (fromDate.length == 4 && fromDate.all { it.isDigit() }) return fromDate
        return yearRegex.find(title)?.groupValues?.getOrNull(1) ?: ""
    }

    private fun parseMovieCategoriesJson(jsonText: String): List<VodCategory> {
        return try {
            val array = JSONArray(jsonText)
            val list = mutableListOf<VodCategory>()
            val adultList = mutableListOf<VodCategory>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val id = obj.optString("category_id", "").trim()
                val name = obj.optString("category_name", "").trim()
                if (id.isEmpty() || name.isEmpty()) continue

                val isAdult = name.contains("XXX", ignoreCase = true) ||
                    name.contains("Adulto", ignoreCase = true) ||
                    name.contains("+18", ignoreCase = true)

                if (isAdult) {
                    val cleanAdult = name.replace("❌", "").replace("[+18]", "").trim()
                    adultList.add(VodCategory(id = id, name = "🔞 $cleanAdult [+18]", isAdult = true, isSeries = false))
                } else {
                    list.add(VodCategory(id = id, name = formatMovieCategoryName(name), isAdult = false, isSeries = false))
                }
            }
            list.addAll(adultList)
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun parseMoviesJson(jsonText: String, cleanId: String, categoryName: String): List<VodItem> {
        return try {
            val array = JSONArray(jsonText)
            val total = array.length()
            val maxItems = 600
            val list = ArrayList<VodItem>(minOf(total, maxItems))

            // Percorre do final para o início: o servidor Xtream anexa os lançamentos mais novos no final!
            for (i in (total - 1) downTo 0) {
                if (list.size >= maxItems) break
                val obj = array.getJSONObject(i)
                val streamId = obj.optString("stream_id", "").trim()
                val name = obj.optString("name", "").trim()
                if (streamId.isEmpty() || name.isEmpty()) continue

                val poster = obj.optString("stream_icon", "").trim().takeIf { it.startsWith("http") }
                val ext = obj.optString("container_extension", "mp4").trim().ifEmpty { "mp4" }
                val ratingRaw = obj.optString("rating", "").trim()
                val rating = if (ratingRaw == "0" || ratingRaw == "0.0") "" else ratingRaw
                val ratingScore = obj.optDouble("rating_5based", 0.0).toFloat()
                val plot = obj.optString("plot", "").trim().takeIf { it.isNotEmpty() }
                val jsonYear = obj.optString("year", "").trim()
                val year = extractYear(name, jsonYear)

                list.add(
                    VodItem(
                        id = streamId,
                        name = name,
                        posterUrl = poster,
                        streamUrl = "$SERVER_BASE/movie/$USERNAME/$PASSWORD/$streamId.$ext",
                        rating = rating,
                        ratingScore = ratingScore,
                        categoryId = cleanId,
                        categoryName = categoryName,
                        containerExtension = ext,
                        plot = plot,
                        genre = categoryName.ifEmpty { "Filme" },
                        year = year,
                        isSeries = false
                    )
                )
            }
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /**
     * Carrega 100% das categorias reais de FILMES diretamente do servidor Xtream (com cache em disco).
     */
    suspend fun getMovieCategories(): List<VodCategory> = withContext(Dispatchers.IO) {
        if (movieCategoriesCache.isNotEmpty()) {
            return@withContext movieCategoriesCache.toList()
        }
        val fromDisk = getCachedMovieCategories()
        if (fromDisk.isNotEmpty()) {
            return@withContext fromDisk
        }

        try {
            val urlStr = "$SERVER_BASE/player_api.php?username=$USERNAME&password=$PASSWORD&action=get_vod_categories"
            val jsonText = httpGet(urlStr)
            if (!jsonText.isNullOrEmpty()) {
                val list = parseMovieCategoriesJson(jsonText)
                if (list.isNotEmpty()) {
                    writeDiskCache("movie_cats", jsonText)
                    movieCategoriesCache.clear()
                    movieCategoriesCache.addAll(list)
                    Log.i(TAG, "Carregadas ${list.size} categorias REAIS de Filmes.")
                    return@withContext list
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Erro ao buscar categorias de filmes: ${t.message}")
        }

        emptyList()
    }

    /**
     * Carrega filmes reais de uma categoria específica do servidor Xtream (mais recentes primeiro + cache em disco).
     */
    suspend fun getMoviesByCategory(categoryId: String, categoryName: String = ""): List<VodItem> = withContext(Dispatchers.IO) {
        val cleanId = categoryId.removePrefix("vod_cat_")
        getCachedMovies(cleanId, categoryName)?.let { return@withContext it }

        try {
            val urlStr = "$SERVER_BASE/player_api.php?username=$USERNAME&password=$PASSWORD&action=get_vod_streams&category_id=$cleanId"
            val jsonText = httpGet(urlStr, readTimeoutSec = 25)
            if (!jsonText.isNullOrEmpty()) {
                val list = parseMoviesJson(jsonText, cleanId, categoryName)
                if (list.isNotEmpty()) {
                    if (jsonText.length < 3_500_000) {
                        writeDiskCache("movies_$cleanId", jsonText)
                    }
                    categoryMoviesCache[cleanId] = list
                    Log.i(TAG, "Categoria Filme [$cleanId] $categoryName: ${list.size} títulos reais carregados.")
                    return@withContext list
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Erro ao buscar filmes da categoria $cleanId: ${t.message}")
        }

        emptyList()
    }

    /**
     * Busca detalhes completos de um filme (sinopse real, elenco, diretor, duração, backdrop HD).
     */
    suspend fun getMovieDetails(movie: VodItem): VodMovieDetails? = withContext(Dispatchers.IO) {
        movieDetailsCache[movie.id]?.let { return@withContext it }

        try {
            val urlStr = "$SERVER_BASE/player_api.php?username=$USERNAME&password=$PASSWORD&action=get_vod_info&vod_id=${movie.id}"
            val jsonText = httpGet(urlStr, readTimeoutSec = 10)
            if (!jsonText.isNullOrEmpty()) {
                val root = JSONObject(jsonText)
                val info = root.optJSONObject("info")
                if (info != null) {
                    val plot = info.optString("plot", "")
                        .ifEmpty { info.optString("description", "") }
                        .trim()
                        .ifEmpty { movie.plot ?: "Filme em alta definição disponível sob demanda no WDTECH TV." }
                    val cast = info.optString("cast", "").ifEmpty { info.optString("actors", "") }.trim()
                    val director = info.optString("director", "").trim()
                    val duration = info.optString("duration", "").trim()
                    val genre = info.optString("genre", "").trim().ifEmpty { movie.genre ?: movie.categoryName }
                    val releaseDate = info.optString("releasedate", "").ifEmpty { info.optString("releaseDate", "") }
                    val year = extractYear(movie.name, releaseDate)
                    val rating = info.optString("rating", "").trim().ifEmpty { movie.rating ?: "" }

                    var backdrop: String? = null
                    val backdrops = info.optJSONArray("backdrop_path")
                    if (backdrops != null && backdrops.length() > 0) {
                        val candidate = backdrops.optString(0, "").trim()
                        if (candidate.startsWith("http")) backdrop = candidate
                    }
                    if (backdrop == null) {
                        val bStr = info.optString("backdrop_path", "").trim()
                        if (bStr.startsWith("http")) backdrop = bStr
                    }

                    val details = VodMovieDetails(
                        plot = plot,
                        cast = cast,
                        director = director,
                        duration = duration,
                        genre = genre,
                        year = year,
                        backdropUrl = backdrop ?: movie.posterUrl,
                        rating = rating
                    )
                    movieDetailsCache[movie.id] = details
                    return@withContext details
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Falha getMovieDetails(${movie.id}): ${t.message}")
        }
        null
    }

    private fun parseSeriesCategoriesJson(jsonText: String): List<VodCategory> {
        return try {
            val array = JSONArray(jsonText)
            val list = mutableListOf<VodCategory>()
            val adultList = mutableListOf<VodCategory>()

            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val id = obj.optString("category_id", "").trim()
                val name = obj.optString("category_name", "").trim()
                if (id.isEmpty() || name.isEmpty()) continue

                val isAdult = name.contains("XXX", ignoreCase = true) ||
                    name.contains("Adulto", ignoreCase = true) ||
                    name.contains("+18", ignoreCase = true)

                if (isAdult) {
                    adultList.add(VodCategory(id = id, name = "🔞 $name [+18]", isAdult = true, isSeries = true))
                } else {
                    list.add(VodCategory(id = id, name = formatSeriesCategoryName(name), isAdult = false, isSeries = true))
                }
            }
            list.addAll(adultList)
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun parseSeriesJson(jsonText: String, cleanId: String, categoryName: String): List<VodItem> {
        return try {
            val array = JSONArray(jsonText)
            val total = array.length()
            val maxItems = 600
            val list = ArrayList<VodItem>(minOf(total, maxItems))

            // Mais recentes primeiro (estilo Netflix)
            for (i in (total - 1) downTo 0) {
                if (list.size >= maxItems) break
                val obj = array.getJSONObject(i)
                val seriesId = obj.optString("series_id", "").trim()
                val name = obj.optString("name", "").trim()
                if (seriesId.isEmpty() || name.isEmpty()) continue

                val cover = obj.optString("cover", "").trim().takeIf { it.startsWith("http") }
                val ratingRaw = obj.optString("rating", "").trim()
                val rating = if (ratingRaw == "0" || ratingRaw == "0.0") "" else ratingRaw
                val ratingScore = obj.optDouble("rating_5based", 0.0).toFloat()
                val plot = obj.optString("plot", "").trim().takeIf { it.isNotEmpty() }
                val genre = obj.optString("genre", "").trim().takeIf { it.isNotEmpty() }
                val releaseDate = obj.optString("releaseDate", "")

                list.add(
                    VodItem(
                        id = seriesId,
                        name = name,
                        posterUrl = cover,
                        rating = rating,
                        ratingScore = ratingScore,
                        categoryId = cleanId,
                        categoryName = categoryName,
                        plot = plot,
                        genre = genre ?: categoryName.ifEmpty { "Série" },
                        year = extractYear(name, releaseDate),
                        isSeries = true,
                        streamUrl = ""
                    )
                )
            }
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /**
     * Carrega 100% das categorias reais de SÉRIES diretamente do servidor Xtream (com cache em disco).
     */
    suspend fun getSeriesCategories(): List<VodCategory> = withContext(Dispatchers.IO) {
        if (seriesCategoriesCache.isNotEmpty()) {
            return@withContext seriesCategoriesCache.toList()
        }
        val fromDisk = getCachedSeriesCategories()
        if (fromDisk.isNotEmpty()) {
            return@withContext fromDisk
        }

        try {
            val urlStr = "$SERVER_BASE/player_api.php?username=$USERNAME&password=$PASSWORD&action=get_series_categories"
            val jsonText = httpGet(urlStr)
            if (!jsonText.isNullOrEmpty()) {
                val list = parseSeriesCategoriesJson(jsonText)
                if (list.isNotEmpty()) {
                    writeDiskCache("series_cats", jsonText)
                    seriesCategoriesCache.clear()
                    seriesCategoriesCache.addAll(list)
                    Log.i(TAG, "Carregadas ${list.size} categorias REAIS de Séries.")
                    return@withContext list
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Erro ao buscar categorias de séries: ${t.message}")
        }

        emptyList()
    }

    /**
     * Carrega séries reais de uma categoria específica (mais recentes primeiro + cache em disco).
     */
    suspend fun getSeriesByCategory(categoryId: String, categoryName: String = ""): List<VodItem> = withContext(Dispatchers.IO) {
        val cleanId = categoryId.removePrefix("vod_series_cat_")
        getCachedSeries(cleanId, categoryName)?.let { return@withContext it }

        try {
            val urlStr = "$SERVER_BASE/player_api.php?username=$USERNAME&password=$PASSWORD&action=get_series&category_id=$cleanId"
            val jsonText = httpGet(urlStr, readTimeoutSec = 25)
            if (!jsonText.isNullOrEmpty()) {
                val list = parseSeriesJson(jsonText, cleanId, categoryName)
                if (list.isNotEmpty()) {
                    if (jsonText.length < 3_500_000) {
                        writeDiskCache("series_$cleanId", jsonText)
                    }
                    categorySeriesCache[cleanId] = list
                    Log.i(TAG, "Categoria Série [$cleanId] $categoryName: ${list.size} títulos reais carregados.")
                    return@withContext list
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Erro ao buscar séries da categoria $cleanId: ${t.message}")
        }

        emptyList()
    }

    /**
     * Busca detalhes completos, temporadas e episódios REAIS de uma série no servidor Xtream.
     */
    suspend fun getSeriesDetails(series: VodItem): VodSeriesDetails? = withContext(Dispatchers.IO) {
        seriesDetailsCache[series.id]?.let { return@withContext it }

        try {
            val urlStr = "$SERVER_BASE/player_api.php?username=$USERNAME&password=$PASSWORD&action=get_series_info&series_id=${series.id}"
            val jsonText = httpGet(urlStr, readTimeoutSec = 15)
            if (!jsonText.isNullOrEmpty()) {
                val root = JSONObject(jsonText)
                val info = root.optJSONObject("info")
                val episodesObj = root.optJSONObject("episodes")
                val seasonList = mutableListOf<VodSeason>()

                if (episodesObj != null) {
                    val keys = episodesObj.keys()
                    while (keys.hasNext()) {
                        val seasonKey = keys.next()
                        val epArray = episodesObj.optJSONArray(seasonKey) ?: continue
                        val seasonNum = seasonKey.toIntOrNull() ?: 1
                        val epList = mutableListOf<VodEpisode>()

                        for (i in 0 until epArray.length()) {
                            val epJson = epArray.getJSONObject(i)
                            val epId = epJson.optString("id", "").trim()
                            if (epId.isEmpty()) continue
                            val epTitle = epJson.optString("title", "Episódio ${i + 1}").trim()
                            val epNum = epJson.optInt("episode_num", i + 1)
                            val ext = epJson.optString("container_extension", "mp4").trim().ifEmpty { "mp4" }
                            val epInfo = epJson.optJSONObject("info")
                            val plot = epInfo?.optString("plot", "")?.trim()?.takeIf { it.isNotEmpty() }
                                ?: epJson.optString("plot", "").trim().takeIf { it.isNotEmpty() }
                            val duration = epInfo?.optString("duration", "")?.trim()?.takeIf { it.isNotEmpty() }
                                ?: epJson.optString("duration", "").trim().takeIf { it.isNotEmpty() }

                            epList.add(
                                VodEpisode(
                                    id = epId,
                                    title = epTitle,
                                    episodeNum = epNum,
                                    seasonNum = seasonNum,
                                    streamUrl = "$SERVER_BASE/series/$USERNAME/$PASSWORD/$epId.$ext",
                                    plot = plot,
                                    duration = duration,
                                    containerExtension = ext
                                )
                            )
                        }

                        epList.sortBy { it.episodeNum }
                        if (epList.isNotEmpty()) {
                            seasonList.add(
                                VodSeason(
                                    seasonNum = seasonNum,
                                    title = "Temporada $seasonNum (${epList.size})",
                                    episodes = epList
                                )
                            )
                        }
                    }
                    seasonList.sortBy { it.seasonNum }
                }

                val plot = info?.optString("plot", "")?.trim()?.ifEmpty { null }
                    ?: series.plot
                    ?: "Série completa em alta definição disponível no WDTECH TV."
                val cast = info?.optString("cast", "")?.trim().orEmpty()
                val genre = info?.optString("genre", "")?.trim()?.ifEmpty { null } ?: series.genre ?: series.categoryName
                val releaseDate = info?.optString("releaseDate", "")?.trim().orEmpty()
                val year = extractYear(series.name, releaseDate).ifEmpty { series.year ?: "" }
                val rating = info?.optString("rating", "")?.trim()?.ifEmpty { null } ?: series.rating ?: ""

                var backdrop: String? = null
                val backdrops = info?.optJSONArray("backdrop_path")
                if (backdrops != null && backdrops.length() > 0) {
                    val c = backdrops.optString(0, "").trim()
                    if (c.startsWith("http")) backdrop = c
                }

                val details = VodSeriesDetails(
                    plot = plot,
                    cast = cast,
                    genre = genre,
                    year = year,
                    backdropUrl = backdrop ?: series.posterUrl,
                    rating = rating,
                    seasons = seasonList
                )
                if (seasonList.isNotEmpty()) {
                    seriesDetailsCache[series.id] = details
                }
                return@withContext details
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Erro ao buscar detalhes da série ${series.id}: ${t.message}")
        }

        null
    }

    suspend fun getSeriesInfo(seriesId: String): List<VodSeason> {
        val dummy = VodItem(id = seriesId, name = "", categoryId = "", isSeries = true)
        return getSeriesDetails(dummy)?.seasons ?: emptyList()
    }

    /**
     * Pesquisa inteligente nos 32.930 filmes ou 10.656 séries reais do servidor.
     */
    suspend fun searchVod(query: String, isSeries: Boolean): List<VodItem> = withContext(Dispatchers.IO) {
        val q = query.trim().lowercase()
        if (q.length < 2) return@withContext emptyList()

        val cachedPool = if (isSeries) categorySeriesCache.values.flatten() else categoryMoviesCache.values.flatten()
        val cachedHits = cachedPool.filter { it.name.lowercase().contains(q) }.distinctBy { it.id }

        try {
            val action = if (isSeries) "get_series" else "get_vod_streams"
            val urlStr = "$SERVER_BASE/player_api.php?username=$USERNAME&password=$PASSWORD&action=$action"
            val jsonText = httpGet(urlStr, readTimeoutSec = 30)
            if (!jsonText.isNullOrEmpty()) {
                val array = JSONArray(jsonText)
                val results = mutableListOf<VodItem>()
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val name = obj.optString("name", "").trim()
                    if (!name.lowercase().contains(q)) continue
                    if (isSeries) {
                        val sid = obj.optString("series_id", "").trim()
                        if (sid.isNotEmpty()) {
                            results.add(
                                VodItem(
                                    id = sid,
                                    name = name,
                                    posterUrl = obj.optString("cover", "").trim().takeIf { it.startsWith("http") },
                                    rating = obj.optString("rating", "").trim().takeIf { it != "0" },
                                    ratingScore = obj.optDouble("rating_5based", 0.0).toFloat(),
                                    categoryId = obj.optString("category_id", ""),
                                    categoryName = "Séries",
                                    plot = obj.optString("plot", "").trim().takeIf { it.isNotEmpty() },
                                    genre = obj.optString("genre", "").trim().ifEmpty { "Série" },
                                    year = extractYear(name, obj.optString("releaseDate", "")),
                                    isSeries = true,
                                    streamUrl = ""
                                )
                            )
                        }
                    } else {
                        val sid = obj.optString("stream_id", "").trim()
                        val ext = obj.optString("container_extension", "mp4").trim().ifEmpty { "mp4" }
                        if (sid.isNotEmpty()) {
                            results.add(
                                VodItem(
                                    id = sid,
                                    name = name,
                                    posterUrl = obj.optString("stream_icon", "").trim().takeIf { it.startsWith("http") },
                                    rating = obj.optString("rating", "").trim().takeIf { it != "0" },
                                    ratingScore = obj.optDouble("rating_5based", 0.0).toFloat(),
                                    categoryId = obj.optString("category_id", ""),
                                    categoryName = "Filmes",
                                    streamUrl = "$SERVER_BASE/movie/$USERNAME/$PASSWORD/$sid.$ext",
                                    year = extractYear(name),
                                    isSeries = false,
                                    containerExtension = ext
                                )
                            )
                        }
                    }
                    if (results.size >= 80) break
                }
                if (results.isNotEmpty()) return@withContext results
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Erro na busca VOD: ${t.message}")
        }

        cachedHits.take(80)
    }

    private fun httpGet(urlStr: String, readTimeoutSec: Long = 15): String? {
        val baseClient = TurboNetworkFactory.getOkHttpClient(App.instance)
        val client = if (readTimeoutSec > 8) {
            baseClient.newBuilder()
                .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
                .build()
        } else {
            baseClient
        }
        val primaryBase = SERVER_BASE
        val candidates = if (urlStr.startsWith(primaryBase)) {
            val suffix = urlStr.removePrefix(primaryBase)
            XtreamAccountManager.getFallbackServers().map { it.trimEnd('/') + suffix }
        } else {
            listOf(urlStr)
        }
        for (candidate in candidates) {
            try {
                val request = Request.Builder()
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
}
