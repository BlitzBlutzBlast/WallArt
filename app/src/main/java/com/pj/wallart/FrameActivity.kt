package com.pj.wallart

import android.app.Activity
import android.os.Bundle
import android.view.KeyEvent
import android.view.View

/** The art frame, opened from the Fire TV home screen. Back or Home leaves it. */
class FrameActivity : Activity() {

    private lateinit var frame: FrameView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ArtLibrary.init(applicationContext)
        frame = FrameView(this, interactive = true)  // keeps the screen on while open
        setContentView(frame)
        hideSystemUi()
    }

    override fun onStart() {
        super.onStart()
        frame.start()
    }

    override fun onStop() {
        frame.stop()
        super.onStop()
    }

    override fun onDestroy() {
        frame.release()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        frame.handleKey(event) || super.dispatchKeyEvent(event)

    @Suppress("DEPRECATION")
    private fun hideSystemUi() {
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            or View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
    }
}
