package org.gobovr.classicdroid

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/** Loads catalog.json from the bundled asset, the cached copy, or the repo URL. */
class Repo(private val context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    var repoUrl: String
        get() = prefs.getString(KEY_URL, DEFAULT_URL) ?: DEFAULT_URL
        set(v) { prefs.edit().putString(KEY_URL, v.trim()).apply() }

    var shizukuEnabled: Boolean
        get() = prefs.getBoolean(KEY_SHIZUKU, true)
        set(v) { prefs.edit().putBoolean(KEY_SHIZUKU, v).apply() }

    /** Theme: "system" (follow Android), "light" or "dark". */
    var theme: String
        get() = prefs.getString(KEY_THEME, "system") ?: "system"
        set(v) { prefs.edit().putString(KEY_THEME, v).apply() }

    private val cacheFile: File get() = File(context.filesDir, "catalog-cache.json")

    fun loadBundled(): Catalog {
        val text = context.assets.open("catalog.json").bufferedReader().use { it.readText() }
        return json.decodeFromString(Catalog.serializer(), text)
    }

    suspend fun loadCachedOrBundled(): Catalog = withContext(Dispatchers.IO) {
        try {
            if (cacheFile.isFile) {
                json.decodeFromString(Catalog.serializer(), cacheFile.readText())
            } else loadBundled()
        } catch (t: Throwable) {
            loadBundled()
        }
    }

    /** Fetch catalog.json from the repo URL. Saves it as the cache on success. */
    suspend fun refresh(): Catalog = withContext(Dispatchers.IO) {
        val url = repoUrl.ifBlank { DEFAULT_URL }
        val req = Request.Builder().url(url).header("Accept", "application/json").build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Catalog download failed: HTTP ${resp.code}")
            val text = resp.body?.string() ?: error("Empty catalog response")
            val cat = json.decodeFromString(Catalog.serializer(), text)
            cacheFile.writeText(text)
            cat
        }
    }

    companion object {
        const val DEFAULT_URL = "https://raw.githubusercontent.com/GoboVR/classicdroid/main/catalog.json"
        private const val KEY_URL = "repo_url"
        private const val KEY_SHIZUKU = "shizuku_enabled"
        private const val KEY_THEME = "theme"
        val http: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }
    }
}
