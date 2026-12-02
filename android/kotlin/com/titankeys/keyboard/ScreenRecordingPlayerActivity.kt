package com.titankeys.keyboard

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.MediaController
import android.widget.VideoView

/**
 * Plays the screen recording inside TitanKeys, before it's sent (#139): no other app gets the file. Back closes it.
 */
class ScreenRecordingPlayerActivity : Activity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(FixedScale.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val video = ScreenRecording.video(this) ?: return finish()
        val view = VideoView(this)
        setContentView(view)
        view.setMediaController(MediaController(this).also { it.setAnchorView(view) })
        view.setVideoPath(video.path)
        view.start()
    }

    companion object {
        fun start(activity: Activity) {
            activity.startActivity(Intent(activity, ScreenRecordingPlayerActivity::class.java))
        }
    }
}
