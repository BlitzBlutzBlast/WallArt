package com.pj.wallart

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

/** One image, stored on the TV. [name] is the file name in the repo's art folder. */
data class Artwork(
    val name: String,
    val file: File,
    val title: String,
    val artist: String,
    val year: String,
)

/** Settings read from art/wallart.json in the repo. Every field is optional. */
data class Settings(
    val intervalMs: Long = 10 * 60_000L,
    val shuffle: Boolean = true,
    val showCaptions: Boolean = false,
    /** "auto": fill the screen when the image is close to 16:9, otherwise show it whole. */
    val fit: String = "auto",
    val syncMs: Long = 3 * 3_600_000L,
)

sealed class SyncResult {
    data object Unchanged : SyncResult()
    data class Updated(val added: Int, val removed: Int) : SyncResult()
    data class Failed(val reason: String) : SyncResult()
}

/**
 * Mirrors the images in github.com/[OWNER]/[REPO]/[FOLDER] into the app's private storage.
 *
 * - The folder listing uses GitHub's contents API with an ETag, so a check that finds
 *   nothing new costs one tiny request and does not count against GitHub's rate limit.
 * - Images are stored by their git SHA, so a file is downloaded once and re-downloaded
 *   only if it changes in the repo. Files deleted from the repo are deleted from the TV.
 * - Everything already downloaded stays available offline.
 */
object ArtLibrary {
    const val OWNER = "BlitzBlutzBlast"
    const val REPO = "WallArt"
    const val FOLDER = "art"
    private const val SETTINGS_NAME = "wallart.json"
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
    private const val TAG = "WallArt"

    class Snapshot(
        val artworks: List<Artwork>,
        val settings: Settings,
        /** False until the first successful check of GitHub (used for the empty-screen message). */
        val everSynced: Boolean,
    )

    private class Entry(val name: String, val sha: String, val file: String)

    private lateinit var dir: File
    private lateinit var indexFile: File
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<(Snapshot) -> Unit>()

    // Index state; only touched on the io thread after init.
    private var entries: List<Entry> = emptyList()
    private var settingsJson: JSONObject? = null
    private var settingsSha: String? = null
    private var etag: String? = null
    private var syncedAt = 0L

    @Volatile
    var snapshot = Snapshot(emptyList(), Settings(), false)
        private set

    @Volatile
    var syncing = false
        private set

    fun init(context: Context) {
        if (::dir.isInitialized) return
        dir = File(context.filesDir, "art").apply { mkdirs() }
        indexFile = File(context.filesDir, "library.json")
        loadIndex()
        snapshot = buildSnapshot()
    }

    fun addListener(l: (Snapshot) -> Unit) = listeners.add(l)
    fun removeListener(l: (Snapshot) -> Unit) = listeners.remove(l)

    /** True when the last successful check is older than [maxAgeMs]. */
    fun isStale(maxAgeMs: Long) = System.currentTimeMillis() - syncedAt >= maxAgeMs

    /** Checks GitHub in the background; [done] runs on the main thread. */
    fun sync(done: ((SyncResult) -> Unit)? = null) {
        io.execute {
            syncing = true
            val result = try {
                doSync()
            } catch (e: java.io.IOException) {
                Log.w(TAG, "Sync failed", e)
                SyncResult.Failed("Check the TV's internet connection")
            } catch (e: Exception) {
                Log.w(TAG, "Sync failed", e)
                SyncResult.Failed(e.message ?: e.javaClass.simpleName)
            } finally {
                syncing = false
            }
            Log.i(TAG, "Sync: $result")
            main.post { done?.invoke(result) }
        }
    }

    // ── Sync ────────────────────────────────────────────────────────────────

    private fun doSync(): SyncResult {
        // If a stored file went missing, ignore the ETag so the listing is fetched again.
        val allPresent = entries.all { File(dir, it.file).exists() }
        val conn = open("https://api.github.com/repos/$OWNER/$REPO/contents/$FOLDER")
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        if (allPresent) etag?.let { conn.setRequestProperty("If-None-Match", it) }

        val code = conn.responseCode
        if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
            conn.disconnect()
            syncedAt = System.currentTimeMillis()
            saveIndex()
            if (!snapshot.everSynced) publish()
            return SyncResult.Unchanged
        }
        if (code != HttpURLConnection.HTTP_OK) {
            conn.disconnect()
            return SyncResult.Failed(
                when (code) {
                    404 -> "There is no \"$FOLDER\" folder in the repo yet"
                    403, 429 -> "GitHub rate limit reached; will try again later"
                    else -> "GitHub answered $code"
                }
            )
        }
        val newEtag = conn.getHeaderField("ETag")
        val listing = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
        conn.disconnect()

        // Settings file.
        var settingsChanged = false
        var settingsSeen = false
        for (i in 0 until listing.length()) {
            val o = listing.getJSONObject(i)
            if (o.optString("type") != "file" || o.optString("name") != SETTINGS_NAME) continue
            settingsSeen = true
            val sha = o.optString("sha")
            if (sha != settingsSha) {
                try {
                    settingsJson = JSONObject(downloadText(o.getString("download_url")))
                    settingsSha = sha
                    settingsChanged = true
                } catch (e: Exception) {
                    Log.w(TAG, "Could not read $SETTINGS_NAME; keeping the previous settings", e)
                }
            }
        }
        if (!settingsSeen && settingsJson != null) {
            settingsJson = null; settingsSha = null; settingsChanged = true
        }

        // Images.
        val remote = (0 until listing.length())
            .map { listing.getJSONObject(it) }
            .filter { it.optString("type") == "file" && extensionOf(it.optString("name")) in IMAGE_EXTENSIONS }
            .sortedBy { it.optString("name").lowercase() }

        val oldNames = entries.map { it.name }.toSet()
        val kept = ArrayList<Entry>()
        var failedDownloads = 0
        for (o in remote) {
            val name = o.getString("name")
            val sha = o.getString("sha")
            val fileName = "$sha.${extensionOf(name)}"
            val target = File(dir, fileName)
            if (!target.exists()) {
                try {
                    download(o.getString("download_url"), target)
                } catch (e: Exception) {
                    Log.w(TAG, "Download failed: $name", e)
                    failedDownloads++
                    continue
                }
                // Show each new image as soon as it lands.
                entries = mergedForProgress(entries, kept, Entry(name, sha, fileName))
                publish()
            }
            kept += Entry(name, sha, fileName)
        }

        val newNames = kept.map { it.name }.toSet()
        val added = (newNames - oldNames).size
        val removed = (oldNames - newNames).size

        entries = kept
        // Delete files the repo no longer has (and leftovers from interrupted downloads).
        val wanted = kept.map { it.file }.toSet()
        dir.listFiles()?.forEach { if (it.name !in wanted) it.delete() }

        // Keep the old ETag if something failed, so the next check retries the downloads.
        if (failedDownloads == 0) etag = newEtag else etag = null
        syncedAt = System.currentTimeMillis()
        saveIndex()
        publish()

        if (failedDownloads > 0 && kept.isEmpty()) {
            return SyncResult.Failed("Could not download the images")
        }
        return if (added == 0 && removed == 0 && !settingsChanged) SyncResult.Unchanged
        else SyncResult.Updated(added, removed)
    }

    /** The entries to show mid-sync: everything known so far plus the image just downloaded. */
    private fun mergedForProgress(current: List<Entry>, kept: List<Entry>, new: Entry): List<Entry> {
        val byName = LinkedHashMap<String, Entry>()
        current.filter { File(dir, it.file).exists() }.forEach { byName[it.name] = it }
        kept.forEach { byName[it.name] = it }
        byName[new.name] = new
        return byName.values.sortedBy { it.name.lowercase() }
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "WallArt-FireTV")
        }

    private fun downloadText(url: String): String {
        val conn = open(url)
        try {
            if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun download(url: String, target: File) {
        val tmp = File(dir, target.name + ".part")
        val conn = open(url)
        try {
            if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
            conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it, 64 * 1024) } }
            if (!tmp.renameTo(target)) throw IOException("Could not save ${target.name}")
        } finally {
            conn.disconnect()
            tmp.delete()
        }
    }

    private fun extensionOf(name: String) = name.substringAfterLast('.', "").lowercase()

    // ── Snapshot ────────────────────────────────────────────────────────────

    private fun publish() {
        val s = buildSnapshot()
        snapshot = s
        main.post { listeners.forEach { it(s) } }
    }

    private fun buildSnapshot(): Snapshot {
        val json = settingsJson
        val captions = json?.optJSONObject("captions")
        val artworks = entries.mapNotNull { e ->
            val file = File(dir, e.file)
            if (!file.exists()) return@mapNotNull null
            val c = captions?.optJSONObject(e.name)
            val (fileArtist, fileTitle) = captionFromFileName(e.name)
            Artwork(
                name = e.name,
                file = file,
                title = c?.optString("title").orEmpty().ifBlank { fileTitle },
                artist = c?.optString("artist").orEmpty().ifBlank { fileArtist },
                year = c?.optString("year").orEmpty(),
            )
        }
        return Snapshot(artworks, parseSettings(json), syncedAt > 0)
    }

    private fun parseSettings(o: JSONObject?): Settings {
        if (o == null) return Settings()
        val d = Settings()
        val minutes = o.optDouble("intervalMinutes", Double.NaN)
        val hours = o.optDouble("syncHours", Double.NaN)
        return Settings(
            intervalMs = if (minutes.isNaN()) d.intervalMs
                else (minutes.coerceIn(0.1, 24 * 60.0) * 60_000).toLong(),
            shuffle = o.optBoolean("shuffle", d.shuffle),
            showCaptions = o.optBoolean("showCaptions", d.showCaptions),
            fit = o.optString("fit", d.fit).lowercase().takeIf { it in setOf("auto", "contain", "cover") } ?: d.fit,
            syncMs = if (hours.isNaN()) d.syncMs
                else (hours.coerceIn(0.25, 24.0 * 7) * 3_600_000).toLong(),
        )
    }

    /**
     * Artist and title from a file name, for files without a caption in wallart.json:
     *   "001 Katsushika Hokusai - South Wind, Clear Weather.jpg" -> ("Katsushika Hokusai", "South Wind, Clear Weather")
     *   "2026-11-20 Quiet Piano - Long Evenings-003 Santiago Rusiñol - Romantic Novel.jpg"
     *       -> ("Santiago Rusiñol", "Romantic Novel")
     *   "the_starry_night.jpg" -> ("", "The starry night")
     * A collection prefix ending in "-NNN " (three or four digits) is dropped, as is a plain
     * leading number used to order files; then " - " separates artist from title.
     */
    internal fun captionFromFileName(name: String): Pair<String, String> {
        val base = name.substringBeforeLast('.').replace('_', ' ')
            .replace(Regex("\\s+"), " ").trim()
            .replaceFirst(Regex("^.*?-\\d{3,4}\\s+(?=\\S)"), "")
            .replace(Regex("^\\d+\\s*[.)-]?\\s+"), "")
        val i = base.indexOf(" - ")
        val (artist, title) = if (i > 0) base.substring(0, i).trim() to base.substring(i + 3).trim() else "" to base
        return artist to title.ifEmpty { base }.replaceFirstChar { it.uppercase() }
    }

    // ── Index on disk ───────────────────────────────────────────────────────

    private fun loadIndex() {
        try {
            if (!indexFile.exists()) return
            val o = JSONObject(indexFile.readText())
            val arr = o.optJSONArray("images") ?: JSONArray()
            entries = (0 until arr.length()).map {
                val e = arr.getJSONObject(it)
                Entry(e.getString("name"), e.getString("sha"), e.getString("file"))
            }
            settingsJson = o.optJSONObject("settings")
            settingsSha = o.optString("settingsSha").ifEmpty { null }
            etag = o.optString("etag").ifEmpty { null }
            syncedAt = o.optLong("syncedAt", 0L)
        } catch (e: Exception) {
            Log.w(TAG, "Index unreadable; starting fresh", e)
            entries = emptyList()
        }
    }

    private fun saveIndex() {
        val o = JSONObject()
        o.put("images", JSONArray().apply {
            entries.forEach { put(JSONObject().put("name", it.name).put("sha", it.sha).put("file", it.file)) }
        })
        settingsJson?.let { o.put("settings", it) }
        settingsSha?.let { o.put("settingsSha", it) }
        etag?.let { o.put("etag", it) }
        o.put("syncedAt", syncedAt)
        val tmp = File(indexFile.path + ".tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(indexFile)
    }
}
