package com.example.presentmate

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray

/**
 * Fix #20 — persists search history to SharedPreferences as an ordered list
 * (most recent first, capped at 30 entries) so history survives app kills.
 */
class SearchHistoryRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("search_history", Context.MODE_PRIVATE)

    private val KEY = "history_ordered"
    private val MAX_ENTRIES = 30

    /** Returns history in most-recent-first order. */
    fun getSearchHistory(): List<String> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return try {
            val jsonArray = JSONArray(raw)
            buildList(jsonArray.length()) {
                for (i in 0 until jsonArray.length()) {
                    val item = jsonArray.optString(i).trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
        } catch (_: Exception) {
            // Legacy migration fallback for previously null-delimited values
            raw.split("\u0000")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(MAX_ENTRIES)
                .also { migrated -> saveList(migrated) }
        }
    }

    /** Adds a query to the top of the history list. Deduplicates automatically. */
    fun addToSearchHistory(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val current = getSearchHistory().toMutableList()
        current.removeAll { it.equals(trimmed, ignoreCase = true) }
        current.add(0, trimmed)
        saveList(current.take(MAX_ENTRIES))
    }

    fun removeFromSearchHistory(query: String) {
        val current = getSearchHistory().toMutableList()
        current.removeAll { it == query || it.equals(query.trim(), ignoreCase = true) }
        saveList(current)
    }

    fun clearHistory() {
        prefs.edit { remove(KEY) }
    }

    private fun saveList(items: List<String>) {
        val jsonArray = JSONArray()
        items.forEach { jsonArray.put(it) }
        prefs.edit { putString(KEY, jsonArray.toString()) }
    }
}
