package com.pj.wallart

import android.service.dreams.DreamService

/** The art frame as the Fire TV screensaver. Any remote button ends it. */
class FrameDreamService : DreamService() {

    private var frame: FrameView? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = true
        ArtLibrary.init(applicationContext)
        frame = FrameView(this, interactive = false).also { setContentView(it) }
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        frame?.start()
    }

    override fun onDreamingStopped() {
        frame?.stop()
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        frame?.release()
        frame = null
        super.onDetachedFromWindow()
    }
}
