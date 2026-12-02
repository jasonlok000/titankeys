package com.titankeys.keyboard

import android.app.Activity
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.os.IBinder

/**
 * Asks Android for permission to record the screen, every time, as only an activity can. Yes starts [ScreenRecordService]; no
 * starts nothing, and Record a bug's page stays as it was.
 */
class ScreenRecordActivity : Activity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(FixedScale.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        startActivityForResult(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent(), ASK)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == ASK && resultCode == RESULT_OK && data != null) {
            // Record a bug starts here, so its page shows it running as soon as it's back in front; the video follows in the service.
            BugRecording.start(this)
            Haptics(this).play(Haptic.bugRecording(started = true))
            startForegroundService(Intent(this, ScreenRecordService::class.java).putExtra(RESULT, resultCode).putExtra(DATA, data))
        }
        finish()
    }

    companion object {
        private const val ASK = 1
        internal const val RESULT = "result"
        internal const val DATA = "data"

        fun start(activity: Activity) {
            activity.startActivity(Intent(activity, ScreenRecordActivity::class.java))
        }
    }
}

/** Holds the screen capture while it records, as Android requires: a foreground service of the media projection type. */
class ScreenRecordService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val data = intent?.getParcelableExtra(ScreenRecordActivity.DATA, Intent::class.java)
        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        ScreenRecording.start(this, intent.getIntExtra(ScreenRecordActivity.RESULT, 0), data)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        ScreenRecording.stopVideo()
        super.onDestroy()
    }
}
