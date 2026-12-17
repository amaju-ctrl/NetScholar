package com.netscholar.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Worldwide list of universities and colleges (open data from the Hipo "university-domains-list", MIT licence).
 * Downloaded ONCE over HTTPS from GitHub and kept on the phone, so it costs nothing and works offline afterwards.
 * Coverage is not perfect, so students can always type their own institution.
 */
object Institutions {
    private const val SOURCE = "https://raw.githubusercontent.com/Hipo/university-domains-list/master/world_universities_and_domains.json"
    private const val MAX_AGE_MS = 60L * 24 * 60 * 60 * 1000

    data class Entry(val name: String, val country: String)

    @Volatile private var cache: List<Entry>? = null

    suspend fun load(ctx: Context): List<Entry> {
        cache?.let { return it }
        return withContext(Dispatchers.IO) {
            val file = File(ctx.filesDir, "institutions.json")
            val fresh = file.exists() && file.length() > 100_000 && System.currentTimeMillis() - file.lastModified() < MAX_AGE_MS
            if (!fresh) {
                try {
                    val conn = URL(SOURCE).openConnection() as HttpURLConnection
                    conn.connectTimeout = 20_000
                    conn.readTimeout = 60_000
                    if (conn.responseCode in 200..299) {
                        val tmp = File(ctx.filesDir, "institutions.tmp")
                        conn.inputStream.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                        if (tmp.length() > 100_000) { file.delete(); tmp.renameTo(file) } else tmp.delete()
                    }
                    conn.disconnect()
                } catch (e: Exception) {
                    if (!file.exists()) throw e // no old copy to fall back on
                }
            }
            val arr = JSONArray(file.readText())
            val list = ArrayList<Entry>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val name = o.optString("name").trim()
                val country = o.optString("country").trim()
                if (name.isNotEmpty() && country.isNotEmpty()) list += Entry(name, country)
            }
            val result = list.distinctBy { it.country + "|" + it.name }.sortedBy { it.name }
            cache = result
            result
        }
    }

    fun countries(all: List<Entry>): List<String> = all.map { it.country }.distinct().sorted()
    fun forCountry(all: List<Entry>, country: String): List<Entry> = all.filter { it.country.equals(country, ignoreCase = true) }

    fun guessType(name: String): String {
        val n = name.lowercase()
        return when {
            "polytechnic" in n || "technikon" in n -> "Polytechnic"
            "college" in n && "university" !in n -> "College"
            else -> "University"
        }
    }
}
