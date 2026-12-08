package com.vandam.ink

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import com.titankeys.connected.Announcements
import com.titankeys.connected.Connected
import com.titankeys.connected.Contributions
import com.titankeys.connected.Counts
import com.titankeys.connected.ReportUpload
import com.titankeys.connected.Reports
import com.titankeys.keyboard.AppBuild
import com.titankeys.keyboard.BugRecording
import com.titankeys.keyboard.CrashReport
import com.titankeys.keyboard.Haptic
import com.titankeys.keyboard.Haptics
import com.titankeys.keyboard.Mail
import com.titankeys.keyboard.ScreenRecordActivity
import com.titankeys.keyboard.ScreenRecording
import com.titankeys.keyboard.ScreenRecordingPlayerActivity
import org.json.JSONArray
import org.json.JSONObject

/** The Settings pages for News and for data contributions. */
internal class ConnectedAdapter(private val activity: MainActivity) : NativeAdapter {
    private val haptics by lazy { Haptics(activity) }

    init {
        // The app may open before the keyboard has ever started, so it sets the jobs too.
        Thread { runCatching { Connected.schedule(activity.applicationContext) } }.start()
        Counts.start(activity)
    }

    override fun execute(requestId: Long, operation: String, payload: String, complete: NativeResultHandler) {
        try {
            val data = JSONObject(payload)
            val result = when (operation) {
                "state" -> state().toString()
                // Settings > Sharing > What's shared (#96): today's totals as they would go, and the days waiting.
                "shared" -> JSONObject().put("today", Counts.today(activity)).put("waitingDays", Counts.waitingDays(activity)).toString()
                "announcements" -> {
                    Announcements.enabled(activity, data.getBoolean("on"))
                    "null"
                }
                "allowNotifications" -> {
                    allowNotifications()
                    "null"
                }
                "openStore" -> {
                    openStore(data.getString("url"))
                    "null"
                }
                "contribute" -> {
                    Contributions.enabled(activity, data.getBoolean("on"))
                    "null"
                }
                "declineContributions" -> {
                    Contributions.declined(activity)
                    "null"
                }
                "deleteQueued" -> {
                    Contributions.deleteQueued(activity)
                    "null"
                }
                "deleteContributions" -> {
                    Contributions.deleteAll(activity)
                    "null"
                }
                "copyContributorId" -> {
                    val id = Contributions.contributorId(activity) ?: throw IllegalStateException("No contributor ID")
                    activity.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("TitanKeys contributor ID", id))
                    "null"
                }
                "bugState" -> bugState().toString()
                "bugStart" -> {
                    if (data.optBoolean("screen")) {
                        // With the screen (#139), Android asks first, and Record a bug starts only on yes (ScreenRecording.kt).
                        ScreenRecordActivity.start(activity)
                    } else {
                        BugRecording.start(activity)
                        // A lock as it starts and a release as it stops, since a button on the screen has no click of its own.
                        haptics.play(Haptic.bugRecording(started = true))
                    }
                    "null"
                }
                "bugStop" -> {
                    BugRecording.stop(activity)
                    haptics.play(Haptic.bugRecording(started = false))
                    "null"
                }
                "bugDelete" -> {
                    BugRecording.delete(activity)
                    "null"
                }
                // The screen recording, played inside TitanKeys before it's sent (#139).
                "bugWatch" -> {
                    ScreenRecordingPlayerActivity.start(activity)
                    "null"
                }
                // The report form (#97): what it can attach, then Send, and email if Send couldn't go.
                "reportState" -> reportState().toString()
                "reportSend" -> {
                    Thread {
                        val outcome = try {
                            sendReport(data)
                        } catch (error: Exception) {
                            android.util.Log.w("TitanKeysReport", "Could not make the report", error)
                            "kept"
                        }
                        activity.runOnUiThread { complete(NativeResult.Success(JSONObject.quote(outcome))) }
                    }.start()
                    return
                }
                "reportEmail" -> {
                    val kept = Reports.kept(activity.noBackupFilesDir) ?: throw IllegalStateException("No report is waiting")
                    val (uri, name) = CrashReport.lend(activity, kept)
                    // The subjects follow F's mail lines for #74 (docs/words-m1.md).
                    val version = activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: ""
                    val subject = when (data.optString("kind")) {
                        "idea" -> "TitanKeys idea"
                        "crash" -> "TitanKeys crash, $version"
                        else -> "TitanKeys bug, $version"
                    }
                    val sent = Mail.attach(activity, subject, "Your report from TitanKeys is attached. Anything to add? Write it here.", uri, name, "application/zip")
                    if (sent) Reports.forget(activity.noBackupFilesDir)
                    sent.toString()
                }
                "reportForget" -> {
                    Reports.forget(activity.noBackupFilesDir)
                    "null"
                }
                "dismissEntry" -> {
                    Announcements.dismiss(activity, data.getString("id"))
                    "null"
                }
                else -> throw IllegalArgumentException("Unknown connected operation: $operation")
            }
            complete(NativeResult.Success(result))
        } catch (error: Exception) {
            complete(NativeResult.Failure(NativeErrorKind.UNEXPECTED, error.message ?: "TitanKeys request failed", false))
        }
    }

    override fun cancel(requestId: Long) = Unit

    private fun state(): JSONObject {
        val dismissed = Announcements.dismissed(activity)
        val entries = JSONArray()
        for (entry in Announcements.entries(activity)) {
            val action = entry.action?.let { JSONObject().put("label", it.label).put("url", it.url ?: "").put("page", it.page ?: "") }
            entries.put(JSONObject().put("id", entry.id).put("title", entry.title).put("text", entry.text)
                .put("action", action ?: JSONObject.NULL).put("dismissed", entry.id in dismissed))
        }
        return JSONObject()
            .put("announcements", Announcements.enabled(activity))
            .put("notificationsAllowed", Announcements.notificationsAllowed(activity))
            .put("entries", entries)
            .put("contribute", Contributions.enabled(activity))
            .put("offerDue", Contributions.offerDue(activity))
            .put("queued", Contributions.queued(activity))
            .put("queuedBytes", Contributions.queuedBytes(activity))
            .put("sent", Contributions.sent(activity))
            .put("sentAt", Contributions.sentAt(activity))
            .put("deletionPending", Contributions.deletionPending(activity))
            .put("contributorId", Contributions.contributorId(activity) ?: "")
            .put("serverReady", Connected.CONTRIBUTIONS_URL.isNotEmpty())
            .put("privacyUrl", Connected.PRIVACY_URL)
    }

    /** What the report form can attach, and what it shows is sent with it. */
    private fun reportState(): JSONObject = JSONObject()
        .put("recording", !BugRecording.recording && BugRecording.size(activity) > 0)
        .put("video", !BugRecording.recording && ScreenRecording.video(activity) != null)
        .put("crash", CrashReport.held(activity) != null)
        .put("froze", CrashReport.held(activity)?.let(CrashReport::froze) ?: false)
        .put("kept", Reports.kept(activity.noBackupFilesDir) != null)
        .put("version", activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "")
        .put("phone", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
        .put("android", android.os.Build.VERSION.RELEASE)
        // A newer version is out (#137): the form says so, as updating may already fix it, and still lets you send.
        .put("latest", Announcements.latest(activity)?.version ?: "")

    /**
     * Packs, seals and sends the form's report. "sent"; "kept" if it couldn't go and waits in the outbox for email; "large"
     * if it's too big to send, kept the same way. Off the main thread.
     */
    private fun sendReport(data: JSONObject): String {
        val kind = data.getString("kind").takeIf { it in Reports.KINDS } ?: "other"
        val state = reportState()
        val fields = linkedMapOf(
            "kind" to kind,
            "what" to data.optString("what"),
            "expected" to data.optString("expected"),
            "email" to data.optString("email").trim(),
            "version" to state.getString("version"),
            "build" to AppBuild.kind(activity),
            "phone" to state.getString("phone"),
            "android" to state.getString("android"),
            "sent" to java.time.Instant.now().toString(),
        )
        val attachments = ArrayList<Pair<String, ByteArray>>()
        val recording = data.optBoolean("recording")
        if (recording) BugRecording.attachment(activity)?.let { attachments += "recording.jsonl" to it }
        // The screen recording (#139), only if the user left it on after the form showed it. It was compressed as it was made.
        val video = if (data.optBoolean("video")) ScreenRecording.video(activity) else null
        video?.let { attachments += "screen.mp4" to it.readBytes() }
        val crash = if (data.optBoolean("crash")) CrashReport.held(activity) else null
        crash?.let { attachments += "crash.txt" to it.toByteArray() }
        val zip = Reports.pack(Reports.json(fields), attachments)
        val name = "titankeys-report.zip"
        val sent = try {
            ReportUpload.upload(Reports.newId(), zip)
        } catch (_: Reports.TooLarge) {
            Reports.keep(activity.noBackupFilesDir, name, zip)
            return "large"
        }
        if (!sent) {
            Reports.keep(activity.noBackupFilesDir, name, zip)
            return "kept"
        }
        Reports.forget(activity.noBackupFilesDir)
        if (crash != null) CrashReport.clear(activity)
        // Sent: Record a bug starts fresh, rather than showing what was just sent (owner, #139).
        if (recording || video != null) BugRecording.delete(activity)
        return "sent"
    }

    /** Record a bug: whether it runs and for how long, or what the finished file holds. */
    private fun bugState(): JSONObject {
        val state = JSONObject()
            .put("recording", BugRecording.recording)
            .put("elapsed", BugRecording.elapsed())
            .put("maxMillis", BugRecording.MAX_MILLIS)
            .put("notificationsAllowed", Announcements.notificationsAllowed(activity))
        val summary = if (BugRecording.recording) null else BugRecording.summary(activity)
        if (summary != null) state.put("summary", JSONObject()
            .put("millis", summary.millis).put("fields", summary.fields).put("touches", summary.touches)
            .put("swipes", summary.swipes).put("keys", summary.keys).put("words", JSONArray(summary.words))
            .put("bytes", BugRecording.size(activity)))
        // The screen recording beside it (#139), if the screen was recorded too.
        if (summary != null) ScreenRecording.video(activity)?.let { video ->
            state.put("video", JSONObject().put("millis", ScreenRecording.millis(video)).put("bytes", video.length()))
        }
        return state
    }

    /**
     * Asks Android for the notification permission. Once the user has said no, Android shows no more prompts, so the app's
     * notification settings open instead.
     */
    /**
     * A Play Store page opens in the Play Store app, which has the Update and Open buttons; a Chrome tab shows Play's web page
     * without them (#206). With no Play Store, the link opens as any other.
     */
    private fun openStore(url: String) {
        val id = android.net.Uri.parse(url).getQueryParameter("id") ?: throw IllegalArgumentException("No app in $url")
        val store = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=$id"))
            .setPackage("com.android.vending").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            activity.startActivity(store)
        } catch (_: android.content.ActivityNotFoundException) {
            activity.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun allowNotifications() {
        val preferences = activity.getSharedPreferences("connected", Context.MODE_PRIVATE)
        val granted = activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val asked = preferences.getBoolean(ASKED, false)
        if (!granted && (!asked || activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            preferences.edit().putBoolean(ASKED, true).apply()
            activity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST)
        } else {
            activity.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName))
        }
    }

    private companion object {
        const val ASKED = "notifications_asked"
        const val REQUEST = 4_201
    }
}
