package com.pj.wallart

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager

/**
 * The art frame, opened from the Fire TV home screen. Back or Home leaves it.
 *
 * While it is open it stands in for the screensaver: it keeps the screen on, so the TV's own
 * screensaver does not start over the art. Once the TV has had no remote input for its own
 * sleep time (Settings > Display & Sounds > Screensaver > Sleep Time), it stops holding the
 * screen on and the TV goes to sleep as it normally would. Any button press starts the wait again.
 * The TV's chosen screensaver is never changed.
 */
class FrameActivity : Activity() {

    private lateinit var frame: FrameView
    private val ui = Handler(Looper.getMainLooper())
    private val letTvSleep = Runnable {
        Log.i(TAG, "No input for the TV's sleep time; letting the TV sleep")
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ArtLibrary.init(applicationContext)
        frame = FrameView(this, interactive = true)
        setContentView(frame)
        hideSystemUi()
    }

    override fun onStart() {
        super.onStart()
        frame.start()
        stayAwake()
    }

    override fun onStop() {
        ui.removeCallbacks(letTvSleep)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        frame.stop()
        super.onStop()
    }

    override fun onDestroy() {
        frame.release()
        super.onDestroy()
    }

    /** Any remote button counts as activity, as it does for the TV itself. */
    override fun onUserInteraction() {
        super.onUserInteraction()
        stayAwake()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        frame.handleKey(event) || super.dispatchKeyEvent(event)

    /** Holds the screen on, and schedules letting go after the TV's sleep time. */
    private fun stayAwake() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ui.removeCallbacks(letTvSleep)
        val timeout = tvSleepTimeoutMs()
        if (timeout > 0) ui.postDelayed(letTvSleep, timeout)
    }

    /**
     * The TV's "Sleep Time" in ms, or -1 when it is set to never sleep (then the art stays up
     * until you leave the app). Falls back to the screensaver start time, then to 15 minutes.
     */
    private fun tvSleepTimeoutMs(): Long {
        val cr = contentResolver
        val sleep = try {
            Settings.Secure.getLong(cr, "sleep_timeout", Long.MIN_VALUE)
        } catch (e: Exception) {
            Long.MIN_VALUE  // not readable on this Android version
        }
        if (sleep > 0) return sleep
        if (sleep != Long.MIN_VALUE) return -1  // 0 or -1: "Never"
        val screenOff = try {
            Settings.System.getLong(cr, Settings.System.SCREEN_OFF_TIMEOUT, 15 * 60_000L)
        } catch (e: Exception) {
            15 * 60_000L
        }
        return if (screenOff > 0) screenOff else 15 * 60_000L
    }

    @Suppress("DEPRECATION")
    private fun hideSystemUi() {
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            or View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
    }

    private companion object {
        const val TAG = "WallArt"
    }
}
