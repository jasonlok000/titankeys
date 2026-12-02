package com.titankeys.keyboard

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.WindowManager
import java.io.File

/**
 * Record a bug with the screen (#139): Android's screen capture (MediaProjection) records the screen to a video while Record a
 * bug runs, so a bug can be seen rather than described. Android asks for permission every time ([ScreenRecordActivity]), and
 * the Record a bug notification, with its Stop, shows the whole time, as the foreground service's own notification.
 *
 * The video is compressed as it's made: H.264 at a lower size and bit rate ([size], [BIT_RATE]), so even the longest recording
 * fits a report ([MAX_BYTES], under Reports.PART_BYTES * MAX_PARTS with room for the rest). At [MAX_BYTES] Android stops the
 * video by itself, and the recording of keys goes on to Stop. Nothing is sent by itself: only the report form sends it, after
 * the user has seen it and left it on.
 */
object ScreenRecording {
    /** Bits a second: plenty for a phone screen, where most frames barely change; 3 minutes is about 9 MB. */
    const val BIT_RATE = 400_000
    const val FRAME_RATE = 24
    /** The longer side of the video, in pixels: the Titan 2 Elite's screen at about half size, still readable. */
    const val MAX_SIDE = 720
    /** Android stops the video here, so it always fits a report with the recording of keys beside it. */
    const val MAX_BYTES = 9L * 1024 * 1024
    private const val DIRECTORY = "screen-recording"
    private const val NAME = "screen.mp4"

    @Volatile private var projection: MediaProjection? = null
    @Volatile private var recorder: MediaRecorder? = null
    @Volatile private var display: VirtualDisplay? = null
    @Volatile private var service: Service? = null

    val recording get() = recorder != null

    fun file(context: Context) = File(File(context.applicationContext.filesDir, DIRECTORY), NAME)

    /** The finished video, or null while it records or if there's none. */
    fun video(context: Context): File? = if (recording) null else file(context).takeIf { it.isFile && it.length() > 0 }

    /** The video's length in milliseconds, or 0 if Android can't read it. */
    fun millis(file: File): Long = try {
        MediaMetadataRetriever().use { it.setDataSource(file.path); it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L }
    } catch (_: Exception) {
        0L
    }

    /** The video's size: the screen's, scaled so the longer side is at most [MAX_SIDE], in steps of 16 as encoders like. */
    fun size(width: Int, height: Int): Pair<Int, Int> {
        val scale = minOf(1.0, MAX_SIDE.toDouble() / maxOf(width, height))
        fun even(side: Int) = maxOf(16, (side * scale).toInt() / 16 * 16)
        return even(width) to even(height)
    }

    /**
     * Starts the video from the service, once Android has said yes. [ScreenRecordActivity] has already started Record a bug, so
     * its page shows it running as soon as the app is back in front.
     */
    @Synchronized
    internal fun start(service: Service, resultCode: Int, data: Intent) {
        val context = service.applicationContext
        // The foreground service shows Record a bug's notification, with its Stop, for as long as the screen is recorded. Android
        // wants it first, whatever happens next.
        service.startForeground(BugRecording.NOTIFICATION, BugRecording.notification(context), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        this.service = service
        // Stopped already, before the service came up: no video.
        if (!BugRecording.recording) return stopVideo()
        val target = file(context).apply { parentFile?.mkdirs(); delete() }
        val manager = context.getSystemService(MediaProjectionManager::class.java)
        val projection = manager.getMediaProjection(resultCode, data) ?: return stopVideo()
        this.projection = projection
        val main = Handler(Looper.getMainLooper())
        // Android's own Stop (the status bar's chip, or the screen turning off) ends the video; the keys go on until Stop.
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() = stopVideo()
        }, main)
        val metrics = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        val (width, height) = size(metrics.width(), metrics.height())
        val recorder = MediaRecorder(context).apply {
            setVideoSource(MediaRecorder.VideoSource.SURFACE)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            setVideoSize(width, height)
            setVideoFrameRate(FRAME_RATE)
            setVideoEncodingBitRate(BIT_RATE)
            setMaxDuration(BugRecording.MAX_MILLIS.toInt())
            setMaxFileSize(MAX_BYTES)
            setOutputFile(target)
            setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED || what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED)
                    main.post { stopVideo() }
            }
        }
        try {
            recorder.prepare()
            display = projection.createVirtualDisplay("TitanKeys bug recording", width, height,
                context.resources.displayMetrics.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, recorder.surface, null, null)
            recorder.start()
            this.recorder = recorder
        } catch (error: Exception) {
            Log.w("TitanKeysScreen", "Could not record the screen", error)
            recorder.release()
            target.delete()
            stopVideo()
        }
    }

    /** Stops the video and the service. The recording of keys goes on: [BugRecording.stop] ends it, and calls this. */
    @Synchronized
    fun stopVideo() {
        recorder?.let { recorder ->
            try {
                recorder.stop()
            } catch (_: RuntimeException) {
                // Stopped before any frame: there's no video to keep.
                service?.let { file(it).delete() }
            }
            recorder.release()
        }
        recorder = null
        display?.release()
        display = null
        projection?.stop()
        projection = null
        service?.let { it.stopForeground(Service.STOP_FOREGROUND_DETACH); it.stopSelf() }
        service = null
    }

    fun delete(context: Context) {
        stopVideo()
        File(context.applicationContext.filesDir, DIRECTORY).deleteRecursively()
    }
}
