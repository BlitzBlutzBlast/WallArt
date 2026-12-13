package com.pj.wallart

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.random.Random

/**
 * The art frame: shows the library's images one at a time with a slow crossfade.
 * Shown by [FrameActivity], the app opened from the Fire TV home screen.
 *
 * Nothing animates between changes: the screen is static apart from the crossfade and a
 * small position shift every few minutes (against burn-in), so the TV's GPU sits idle.
 */
class FrameView(context: Context, private val interactive: Boolean) : FrameLayout(context) {

    /** One full-screen layer: a blurred backdrop with the image on top. */
    private inner class Slide : FrameLayout(context) {
        val backdrop = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        val image = ImageView(context).apply { outlineProvider = ViewOutlineProvider.BOUNDS }
        var artwork: Artwork? = null

        init {
            setBackgroundColor(Color.BLACK)
            addView(backdrop, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addView(image, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }

        fun set(a: Artwork, d: Decoded, screenW: Int, screenH: Int) {
            artwork = a
            if (d.crop) {
                image.scaleType = ImageView.ScaleType.CENTER_CROP
                image.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
                image.elevation = 0f
            } else {
                // Size the view to the picture itself, so it can cast a soft shadow onto the glow.
                val s = minOf(screenW.toFloat() / d.image.width, screenH.toFloat() / d.image.height)
                image.scaleType = ImageView.ScaleType.FIT_XY
                image.layoutParams = LayoutParams(
                    (d.image.width * s).toInt(), (d.image.height * s).toInt(), Gravity.CENTER
                )
                image.elevation = dp(20f).toFloat()
            }
            image.setImageBitmap(d.image)
            backdrop.setImageBitmap(d.backdrop)
        }

        fun clear() {
            artwork = null
            image.setImageDrawable(null)
            backdrop.setImageDrawable(null)
        }
    }

    private val ui = Handler(Looper.getMainLooper())
    private var decoder: ExecutorService = Executors.newSingleThreadExecutor()

    private val stage = FrameLayout(context)
    private val slides = arrayOf(Slide(), Slide())
    private var front = 0
    private var fading = false

    private val caption = TextView(context)
    private val notice = TextView(context)
    private val emptyMessage = TextView(context)

    private var snapshot = ArtLibrary.snapshot
    private val queue = ArrayDeque<String>()
    private val history = ArrayList<String>()
    private var loadToken = 0
    private var running = false
    private var paused = false
    private var captionsOn = false
    private var captionsToggled = false
    private var lastFailure: String? = null

    private val advance = Runnable { showNext() }
    private val periodicSync = object : Runnable {
        override fun run() {
            ArtLibrary.sync { onSyncResult(it, announce = false) }
            ui.postDelayed(this, snapshot.settings.syncMs)
        }
    }
    private val pixelShift = object : Runnable {
        override fun run() {
            val m = dp(10f)
            val x = Random.nextInt(-m, m + 1).toFloat()
            val y = Random.nextInt(-m / 2, m / 2 + 1).toFloat()
            stage.translationX = x; stage.translationY = y
            caption.translationX = x; caption.translationY = y
            ui.postDelayed(this, PIXEL_SHIFT_MS)
        }
    }
    private val hideNotice = Runnable { notice.animate().alpha(0f).setDuration(400).start() }
    private val libraryListener: (ArtLibrary.Snapshot) -> Unit = { onLibraryChanged(it) }

    init {
        setBackgroundColor(Color.BLACK)
        slides.forEach { stage.addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) }
        addView(stage, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        caption.apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setShadowLayer(dp(4f).toFloat(), 0f, 0f, 0xCC000000.toInt())
            setPadding(dp(56f), dp(64f), dp(56f), dp(36f))
            background = GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(0xB3000000.toInt(), 0x00000000)
            )
            alpha = 0f
        }
        addView(caption, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        notice.apply {
            setTextColor(0xE6FFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(dp(18f), dp(10f), dp(18f), dp(10f))
            background = GradientDrawable().apply {
                setColor(0x99000000.toInt()); cornerRadius = dp(8f).toFloat()
            }
            alpha = 0f
        }
        addView(notice, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
            setMargins(0, dp(32f), dp(40f), 0)
        })

        emptyMessage.apply {
            setTextColor(0x99FFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.3f)
            visibility = View.GONE
        }
        addView(emptyMessage, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    // ── Lifecycle ───────────────────────────────────────────────────────────

    fun start() {
        if (running) return
        running = true
        if (decoder.isShutdown) decoder = Executors.newSingleThreadExecutor()
        snapshot = ArtLibrary.snapshot
        if (!captionsToggled) captionsOn = snapshot.settings.showCaptions
        ArtLibrary.addListener(libraryListener)

        if (currentArtwork() == null) showNext() else scheduleAdvance()
        updateEmptyMessage()

        // Check GitHub now if the last check is older than 15 minutes, then every few hours.
        if (ArtLibrary.isStale(15 * 60_000L)) ArtLibrary.sync { onSyncResult(it, announce = false) }
        ui.postDelayed(periodicSync, snapshot.settings.syncMs)
        ui.postDelayed(pixelShift, PIXEL_SHIFT_MS)
    }

    fun stop() {
        if (!running) return
        running = false
        loadToken++
        ArtLibrary.removeListener(libraryListener)
        ui.removeCallbacksAndMessages(null)
    }

    /** Frees the images; call when the screen goes away for good. */
    fun release() {
        stop()
        decoder.shutdownNow()
        slides.forEach { it.animate().cancel(); it.clear() }
    }

    // ── Remote ──────────────────────────────────────────────────────────────

    fun handleKey(event: KeyEvent): Boolean {
        if (!interactive) return false
        val handled = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND,
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> true
            else -> false
        }
        if (!handled || event.action != KeyEvent.ACTION_UP) return handled
        Log.i(TAG, "key ${KeyEvent.keyCodeToString(event.keyCode)} captionsOn=$captionsOn")
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_UP -> toggleCaptions()
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> showNext()
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> showPrevious()
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> togglePause()
            KeyEvent.KEYCODE_MENU -> {
                showNotice("Checking GitHub…", sticky = true)
                ArtLibrary.sync { onSyncResult(it, announce = true) }
            }
        }
        return true
    }

    private fun toggleCaptions() {
        captionsOn = !captionsOn
        captionsToggled = true
        updateCaption()
    }

    private fun togglePause() {
        paused = !paused
        ui.removeCallbacks(advance)
        if (paused) showNotice("Paused") else { showNotice("Playing"); scheduleAdvance() }
    }

    // ── Library ─────────────────────────────────────────────────────────────

    private fun onLibraryChanged(s: ArtLibrary.Snapshot) {
        val oldNames = snapshot.artworks.map { it.name }.toSet()
        val wasPopulated = snapshot.everSynced  // not the very first download
        val intervalChanged = s.settings.intervalMs != snapshot.settings.intervalMs
        if (!captionsToggled && s.settings.showCaptions != snapshot.settings.showCaptions) {
            captionsOn = s.settings.showCaptions
        }
        snapshot = s

        // Newly added images go to the front of the line, so a fresh push shows up soon.
        val fresh = s.artworks.map { it.name }.filter { it !in oldNames }
        if (wasPopulated) fresh.asReversed().forEach { queue.addFirst(it) }

        val current = currentArtwork()
        when {
            current == null -> showNext()
            s.artworks.none { it.name == current.name } -> showNext()  // deleted from the repo
            else -> {
                // Pick up caption edits for the image on screen.
                s.artworks.firstOrNull { it.name == current.name }?.let { slides[front].artwork = it }
                updateCaption()
                if (intervalChanged) scheduleAdvance()
            }
        }
        updateEmptyMessage()
    }

    private fun onSyncResult(r: SyncResult, announce: Boolean) {
        lastFailure = (r as? SyncResult.Failed)?.reason
        updateEmptyMessage()
        if (!announce) return
        showNotice(
            when (r) {
                is SyncResult.Unchanged -> "Up to date"
                is SyncResult.Updated -> listOfNotNull(
                    if (r.added > 0) "${r.added} new" else null,
                    if (r.removed > 0) "${r.removed} removed" else null,
                ).joinToString(", ").ifEmpty { "Settings updated" }
                is SyncResult.Failed -> "Couldn't update: ${r.reason}"
            }
        )
    }

    // ── Showing images ──────────────────────────────────────────────────────

    private fun currentArtwork(): Artwork? = slides[front].artwork

    private fun showNext() {
        val name = nextName() ?: return
        val a = snapshot.artworks.firstOrNull { it.name == name } ?: return
        show(a, addToHistory = true)
    }

    private fun showPrevious() {
        if (history.size < 2) { showNotice("No earlier image"); return }
        val current = history.removeAt(history.size - 1)
        queue.addFirst(current)
        val prevName = history.last()
        val a = snapshot.artworks.firstOrNull { it.name == prevName }
        if (a == null) { history.removeAt(history.size - 1); showPrevious(); return }
        show(a, addToHistory = false)
    }

    private fun nextName(): String? {
        val names = snapshot.artworks.map { it.name }
        if (names.isEmpty()) return null
        val valid = names.toSet()
        while (queue.isNotEmpty()) {
            val n = queue.removeFirst()
            if (n in valid && (n != currentArtwork()?.name || names.size == 1)) return n
        }
        val current = currentArtwork()?.name
        val order = if (snapshot.settings.shuffle) {
            names.shuffled().toMutableList().also {
                // Never show the same image twice in a row across a reshuffle.
                if (it.size > 1 && it.first() == current) { it.add(it.removeAt(0)) }
            }
        } else {
            val i = names.indexOf(current)
            names.drop(i + 1) + names.take(i + 1)
        }
        queue.addAll(order)
        return queue.removeFirst()
    }

    private fun show(a: Artwork, addToHistory: Boolean) {
        if (addToHistory) {
            history += a.name
            if (history.size > 50) history.removeAt(0)
        }
        scheduleAdvance()
        val token = ++loadToken
        val w = width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val h = height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        val fit = snapshot.settings.fit
        decoder.execute {
            val decoded = try { ArtDecoder.decode(a.file, w, h, fit) } catch (e: Throwable) { null }
            ui.post {
                if (token != loadToken || !running) return@post
                if (decoded == null) {
                    // Unreadable file: skip it.
                    if (snapshot.artworks.size > 1) showNext()
                    return@post
                }
                crossfadeTo(a, decoded)
            }
        }
    }

    private fun crossfadeTo(a: Artwork, d: Decoded) {
        if (fading) finishFade()
        val back = 1 - front
        val incoming = slides[back]
        incoming.set(a, d, width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels, height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels)
        incoming.alpha = 0f
        incoming.bringToFront()
        fading = true
        front = back
        updateCaption()
        incoming.animate().alpha(1f).setDuration(FADE_MS).withLayer().withEndAction { finishFade() }.start()
    }

    private fun finishFade() {
        if (!fading) return
        fading = false
        slides[front].animate().cancel()
        slides[front].alpha = 1f
        slides[1 - front].clear()  // free the old image's memory
    }

    private fun scheduleAdvance() {
        ui.removeCallbacks(advance)
        if (running && !paused && snapshot.artworks.size > 1) {
            ui.postDelayed(advance, snapshot.settings.intervalMs)
        }
    }

    // ── Text ────────────────────────────────────────────────────────────────

    private fun updateCaption() {
        val a = currentArtwork()
        Log.i(TAG, "caption ${if (a != null && captionsOn) "show" else "hide"} for ${a?.name}")
        if (a == null || !captionsOn) {
            caption.animate().alpha(0f).setDuration(400).start()
            return
        }
        val text = SpannableStringBuilder()
        text.append(a.title)
        text.setSpan(StyleSpan(Typeface.BOLD), 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val detail = listOf(a.artist, a.year).filter { it.isNotBlank() }.joinToString(" · ")
        if (detail.isNotEmpty()) {
            val start = text.length
            text.append("\n").append(detail)
            text.setSpan(RelativeSizeSpan(0.8f), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.setSpan(ForegroundColorSpan(0xCCFFFFFF.toInt()), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        caption.text = text
        caption.animate().alpha(1f).setDuration(400).start()
    }

    private fun updateEmptyMessage() {
        if (snapshot.artworks.isNotEmpty()) {
            emptyMessage.visibility = View.GONE
            return
        }
        emptyMessage.visibility = View.VISIBLE
        val where = "github.com/${ArtLibrary.OWNER}/${ArtLibrary.REPO}"
        emptyMessage.text = when {
            lastFailure != null -> "Couldn't load art from $where\n$lastFailure"
            !snapshot.everSynced || ArtLibrary.syncing -> "Loading art…"
            else -> "No images yet.\nAdd JPG, PNG or WebP files to the \"${ArtLibrary.FOLDER}\" folder of\n$where"
        }
    }

    private fun showNotice(text: String, sticky: Boolean = false) {
        if (!interactive) return
        Log.i(TAG, "notice \"$text\" sticky=$sticky")
        ui.removeCallbacks(hideNotice)
        notice.text = text
        notice.animate().alpha(1f).setDuration(200).start()
        if (!sticky) ui.postDelayed(hideNotice, 3_000)
    }

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

    companion object {
        private const val TAG = "WallArt"
        private const val FADE_MS = 1_500L
        private const val PIXEL_SHIFT_MS = 3 * 60_000L
    }
}
