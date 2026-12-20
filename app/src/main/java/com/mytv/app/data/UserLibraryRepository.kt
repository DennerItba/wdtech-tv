package com.mytv.app.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mytv.app.model.VodItem

/**
 * Repositório persistente para Favoritos (TV + Filmes + Séries) e Histórico de Canais Recentes.
 */
object UserLibraryRepository {

    private const val PREFS_FAV_TV = "wd_favorites"
    private const val KEY_FAV_CHANNELS = "fav_channel_ids"

    private const val PREFS_LIBRARY = "wdtech_user_library"
    private const val KEY_RECENT_CHANNELS = "recent_channel_ids_ordered"
    private const val KEY_FAV_MOVIES = "fav_movies_json"
    private const val KEY_FAV_SERIES = "fav_series_json"
    private const val MAX_RECENTS = 25

    private val gson = Gson()

    // =========================================================================
    // TV FAVORITOS
    // =========================================================================
    fun getFavoriteChannelIds(context: Context): Set<String> {
        val prefs = context.getSharedPreferences(PREFS_FAV_TV, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_FAV_CHANNELS, emptySet())?.toSet() ?: emptySet()
    }

    fun isFavoriteChannel(context: Context, channelId: String): Boolean {
        return getFavoriteChannelIds(context).contains(channelId)
    }

    fun toggleFavoriteChannel(context: Context, channelId: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS_FAV_TV, Context.MODE_PRIVATE)
        val set = prefs.getStringSet(KEY_FAV_CHANNELS, emptySet())?.toMutableSet() ?: mutableSetOf()
        val added = if (set.contains(channelId)) {
            set.remove(channelId)
            false
        } else {
            set.add(channelId)
            true
        }
        prefs.edit().putStringSet(KEY_FAV_CHANNELS, set).apply()
        return added
    }

    // =========================================================================
    // TV RECENTES (ORDENADOS DO MAIS RECENTE PARA O MAIS ANTIGO)
    // =========================================================================
    fun addRecentChannel(context: Context, channelId: String) {
        if (channelId.isEmpty() || channelId.startsWith("vod_")) return
        val prefs = context.getSharedPreferences(PREFS_LIBRARY, Context.MODE_PRIVATE)
        val current = getRecentChannelIds(context).toMutableList()
        current.remove(channelId)
        current.add(0, channelId)
        val trimmed = current.take(MAX_RECENTS)
        prefs.edit().putString(KEY_RECENT_CHANNELS, trimmed.joinToString(",")).apply()
    }

    fun getRecentChannelIds(context: Context): List<String> {
        val prefs = context.getSharedPreferences(PREFS_LIBRARY, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_RECENT_CHANNELS, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    }

    // =========================================================================
    // FILMES & SÉRIES FAVORITOS
    // =========================================================================
    fun getFavoriteVods(context: Context, isSeries: Boolean): List<VodItem> {
        return try {
            val prefs = context.getSharedPreferences(PREFS_LIBRARY, Context.MODE_PRIVATE)
            val key = if (isSeries) KEY_FAV_SERIES else KEY_FAV_MOVIES
            val json = prefs.getString(key, null) ?: return emptyList()
            val type = object : TypeToken<List<VodItem>>() {}.type
            gson.fromJson(json, type) ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun isFavoriteVod(context: Context, itemId: String, isSeries: Boolean): Boolean {
        return getFavoriteVods(context, isSeries).any { it.id == itemId }
    }

    fun toggleFavoriteVod(context: Context, item: VodItem): Boolean {
        val list = getFavoriteVods(context, item.isSeries).toMutableList()
        val existingIdx = list.indexOfFirst { it.id == item.id }
        val added = if (existingIdx >= 0) {
            list.removeAt(existingIdx)
            false
        } else {
            list.add(0, item)
            true
        }
        val prefs = context.getSharedPreferences(PREFS_LIBRARY, Context.MODE_PRIVATE)
        val key = if (item.isSeries) KEY_FAV_SERIES else KEY_FAV_MOVIES
        prefs.edit().putString(key, gson.toJson(list)).apply()
        return added
    }
}
