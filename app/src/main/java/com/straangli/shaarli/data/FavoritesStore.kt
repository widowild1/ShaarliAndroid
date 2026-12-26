package com.straangli.shaarli.data

import android.content.Context

class FavoriteLinkStore(context: Context, private val instanceUrl: String = "") {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val instancePrefix = "instance:${instanceUrl.trim().trimEnd('/').lowercase()}|"

    fun loadFavorites(): Set<String> = prefs.getStringSet(KEY_FAVORITES, emptySet()).orEmpty()
        .filter { it.startsWith(instancePrefix) }
        .toSet()

    fun setFavorite(link: ShaarliLink, favorite: Boolean) {
        val current = prefs.getStringSet(KEY_FAVORITES, emptySet()).orEmpty().toMutableSet()
        val keys = linkFavoriteKeys(link, instanceUrl)
        if (favorite) {
            current.addAll(keys)
        } else {
            current.removeAll(keys)
        }
        prefs.edit().putStringSet(KEY_FAVORITES, current).apply()
    }

    companion object {
        private const val PREFS_NAME = "shaarli_favorite_links"
        private const val KEY_FAVORITES = "favorite_keys"
    }
}
