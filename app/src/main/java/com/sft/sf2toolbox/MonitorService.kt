package com.sft.sf2toolbox

import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import androidx.core.app.ServiceCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Polls the selected save file once per second. If the money value (found through the
 * calibrated [Candidate]) is below the target, it backs up the save (once per session), then
 * patches ONLY that value and writes the file atomically.
 *
 * Honest limits: if the game keeps money in memory and rewrites the file itself, the restore
 * only takes effect when the game next reloads the save. Nothing here touches game memory.
 */
class MonitorService : Service() {

    companion object {
        const val ACTION_START = "com.sft.sf2toolbox.MONITOR_START"
        const val ACTION_STOP = "com.sft.sf2toolbox.MONITOR_STOP"
        const val ACTION_FIX = "com.sft.sf2toolbox.MONITOR_FIX"
        private const val NOTIF_ID = 2
        private const val SETTLE_MS = 700L
    }

    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler
    private var running = false
    private var restores = 0
    private var lastNotifText = ""

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (!running) return
            try {
                tick()
            } catch (t: Throwable) {
                post(MonState.ERROR, "Unexpected error: ${t.message}")
            }
            if (running) handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        thread = HandlerThread("sft-monitor").also { it.start() }
        handler = Handler(thread.looper)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        enterForeground("Starting…")
        when (intent?.action) {
            ACTION_STOP -> {
                stopMonitoring()
                StatusBus.post(MonStatus(MonState.OFF, "Off"))
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            ACTION_FIX -> handler.post { fix() }
            else -> startMonitoring()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        thread.quitSafely()
        super.onDestroy()
    }

    private fun enterForeground(text: String) {
        val stop = Notif.serviceIntent(this, MonitorService::class.java, ACTION_STOP, 11)
        val n = Notif.build(this, text, listOf("Stop" to stop))
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIF_ID, n, type)
    }

    private fun startMonitoring() {
        if (!Prefs.moneyEnabled) {
            StatusBus.post(MonStatus(MonState.OFF, "Off"))
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        running = true
        handler.removeCallbacks(tickRunnable)
        post(MonState.CONNECTING, "Connecting…")
        handler.post(tickRunnable)
    }

    private fun stopMonitoring() {
        running = false
        handler.removeCallbacks(tickRunnable)
    }

    private fun post(state: MonState, msg: String, money: Long? = null) {
        val s = MonStatus(state, msg, money, restores)
        StatusBus.post(s)
        val text = StatusBus.text(s)
        if (text != lastNotifText) {
            lastNotifText = text
            val stop = Notif.serviceIntent(this, MonitorService::class.java, ACTION_STOP, 11)
            getSystemService(NotificationManager::class.java)
                .notify(NOTIF_ID, Notif.build(this, text, listOf("Stop" to stop)))
        }
    }

    private fun tick() {
        if (!Prefs.moneyEnabled) {
            stopMonitoring()
            StatusBus.post(MonStatus(MonState.OFF, "Off"))
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        val path = Prefs.savePath
        val binding = Candidate.parse(Prefs.binding)
        if (path == null || binding == null) {
            post(MonState.NOT_CONFIGURED, "Pick a save file and calibrate first.")
            return
        }
        val reader = Storage.forRead(path)
        if (reader == null) {
            post(MonState.NO_ACCESS, "Cannot read the save file. Check Access & permissions, then press FIX.")
            return
        }
        val before = reader.lastModified(path)
        val bytes = reader.read(path)
        if (bytes == null) {
            post(MonState.ERROR, "Reading the save failed.")
            return
        }
        val money = binding.read(bytes)
        if (money == null) {
            post(MonState.ERROR, "Money field not found in the save any more. Re-calibrate. (No changes made.)")
            return
        }
        val target = Prefs.targetMoney
        if (money >= target) {
            post(MonState.MONITORING, "Watching (target ${"%,d".format(target)})", money)
            return
        }

        // Money is below target -> restore, with safety checks.
        if (System.currentTimeMillis() - before < SETTLE_MS) {
            post(MonState.MONITORING, "Save is being written, waiting…", money)
            return
        }
        val writer = Storage.forWrite(path)
        if (writer == null) {
            post(MonState.NO_ACCESS, "Save is readable but NOT writable with current access.", money)
            return
        }
        val backup = BackupManager.ensureSessionBackup(this, path)
        if (!backup.ok) {
            post(MonState.ERROR, "No backup, so no write: ${backup.message}", money)
            return
        }
        val patched = binding.patch(bytes, target)
        if (patched == null) {
            post(MonState.ERROR, "Target value does not fit the field. No changes made.", money)
            return
        }
        // The game must not have touched the file between our read and our write.
        if (writer.lastModified(path) != before || writer.length(path) != bytes.size.toLong()) {
            post(MonState.MONITORING, "Save changed while reading, will retry.", money)
            return
        }
        if (!writer.writeAtomic(path, patched)) {
            post(MonState.ERROR, "Write failed. Save left unchanged.", money)
            return
        }
        val verify = writer.read(path)?.let { binding.read(it) }
        if (verify == target) {
            restores++
            val t = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            post(MonState.MONITORING, "Restored at $t", verify)
        } else {
            post(MonState.ERROR, "Wrote the save but verification failed. Restore the backup if the game misbehaves.", verify)
        }
    }

    /** FIX: restart the connection, re-check access, and resume monitoring if it is switched on. */
    private fun fix() {
        stopMonitoring()
        post(MonState.CONNECTING, "FIX: reconnecting…")
        ShizukuHelper.rebind()
        var waited = 0
        while (ShizukuHelper.state(this) == ShizukuHelper.State.READY &&
            ShizukuHelper.fileService == null && waited < 3000
        ) {
            Thread.sleep(200)
            waited += 200
        }
        val report = quickCheck()
        if (Prefs.moneyEnabled) {
            running = true
            post(if (report.ok) MonState.CONNECTING else MonState.ERROR, report.message)
            handler.post(tickRunnable)
        } else {
            StatusBus.post(MonStatus(MonState.OFF, "FIX result: ${report.message}"))
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun quickCheck(): Outcome {
        val path = Prefs.savePath ?: return Outcome(false, "No save file selected.")
        val r = Storage.forRead(path) ?: return Outcome(false, "Cannot read the save file with current access.")
        val bytes = r.read(path) ?: return Outcome(false, "Reading the save failed.")
        val binding = Candidate.parse(Prefs.binding) ?: return Outcome(false, "Not calibrated yet.")
        val money = binding.read(bytes) ?: return Outcome(false, "Money field not found. Re-calibrate.")
        val w = Storage.forWrite(path)
        return Outcome(
            true,
            "Connection OK via ${r.name}. Money reads ${"%,d".format(money)}. " +
                if (w != null) "Writing is possible." else "Writing is NOT possible (read-only access)."
        )
    }
}
