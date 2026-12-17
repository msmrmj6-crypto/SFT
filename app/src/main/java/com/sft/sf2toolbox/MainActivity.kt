package com.sft.sf2toolbox

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat

class MainActivity : Activity() {

    private lateinit var gameTv: TextView
    private lateinit var launchBtn: Button
    private lateinit var overlayPermTv: TextView
    private lateinit var notifPermTv: TextView
    private lateinit var filesPermTv: TextView
    private lateinit var folderTv: TextView
    private lateinit var savePathTv: TextView
    private lateinit var diagTv: TextView
    private lateinit var bindingTv: TextView
    private lateinit var moneyStatusTv: TextView
    private lateinit var moneySwitch: Switch
    private lateinit var targetEt: EditText
    private var ignoreSwitch = false

    private val statusListener: (MonStatus) -> Unit = {
        moneyStatusTv.text = StatusBus.text(it)
        syncSwitch()
    }

    // ------------------------------------------------------------------ UI helpers

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun text(t: String, size: Float = 14f, color: Int = 0xFFE6E8EC.toInt(), bold: Boolean = false) =
        TextView(this).apply {
            text = t
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun muted(t: String) = text(t, 12f, 0xFF9AA1AD.toInt())

    private fun button(t: String, onClick: () -> Unit) = Button(this).apply {
        text = t
        isAllCaps = false
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            setColor(0xFF2B303A.toInt())
            cornerRadius = dp(10).toFloat()
        }
        setOnClickListener { onClick() }
    }

    private fun card(title: String, vararg views: View): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(0xFF181B22.toInt())
                cornerRadius = dp(14).toFloat()
            }
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }
        c.addView(text(title, 17f, Color.WHITE, true))
        for (v in views) {
            c.addView(v, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) })
        }
        return c
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()

    // ------------------------------------------------------------------ lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        gameTv = text("", 15f)
        launchBtn = button("Launch Game") {
            if (!GameDetector.launch(this)) toast("Could not launch the game.")
        }
        overlayPermTv = text("")
        notifPermTv = text("")
        filesPermTv = text("")
        folderTv = text("")
        savePathTv = text("")
        diagTv = text("", 11f, 0xFFB8BEC9.toInt()).apply { typeface = Typeface.MONOSPACE }
        bindingTv = text("")
        moneyStatusTv = text(StatusBus.text(), 13f, 0xFF9FD6A8.toInt())
        moneySwitch = Switch(this).apply {
            text = "Infinite Money"
            setTextColor(Color.WHITE)
            setOnCheckedChangeListener { _, on ->
                if (!ignoreSwitch) {
                    val r = InfiniteMoneyModule.setEnabled(this@MainActivity, on)
                    if (!r.ok) {
                        toast(r.message)
                        syncSwitch()
                    }
                }
            }
        }
        targetEt = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setTextColor(Color.WHITE)
            setText(Prefs.targetMoney.toString())
        }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(18), dp(14), dp(30))
        }
        fun add(v: View) = col.addView(v, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        add(text("SF2 Toolbox", 24f, Color.WHITE, true))
        add(muted("Companion tool for Steel and Flesh 2. It does not contain, install or replace the game."))

        // 1. Game
        add(card("1 · Game",
            gameTv, launchBtn,
            button("Set package name manually") { askPackage() }
        ))

        // 2. Access
        add(card("2 · Access & permissions",
            overlayPermTv,
            button("Grant overlay permission") {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            },
            notifPermTv,
            button("Allow notifications") {
                if (Build.VERSION.SDK_INT >= 33) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
                }
            },
            filesPermTv,
            button("Grant All files access") { requestAllFiles() },
            folderTv,
            button("Grant game folder access") { pickFolder() },
            button("Remove folder access") { clearFolder() },
            muted(PERMISSION_EXPLANATION)
        ))

        // 3. Save
        add(card("3 · Save file & backups",
            savePathTv,
            button("Run save diagnostics") { runDiagnostics() },
            diagTv,
            button("Choose save file") { chooseSave() },
            button("Back up now") { backupNow() },
            button("Backups / Restore…") { showBackups() },
            muted("Backups are stored in this app's private storage. A new folder is made for every backup, so an existing backup is never overwritten, and a backup is always made before any write.")
        ))

        // 4. Infinite money
        add(card("4 · Infinite Money",
            moneySwitch,
            muted("Target money amount"),
            targetEt,
            button("Apply target") { applyTarget() },
            bindingTv,
            button("Calibrate money field") { calibrate() },
            moneyStatusTv,
            button("FIX (reconnect & restart monitoring)") { InfiniteMoneyModule.fix(this) },
            muted("Edits the save file only. If the game keeps money in memory and rewrites the file itself, the change only shows after the game reloads the save. Close the game before restoring a backup.")
        ))

        // 5. Overlay
        add(card("5 · Floating toolbox",
            button("Show floating toolbox") { startOverlay(OverlayService.ACTION_SHOW) },
            button("Hide") { startOverlay(OverlayService.ACTION_HIDE) },
            button("Close toolbox (game keeps running)") {
                stopService(Intent(this, OverlayService::class.java))
            },
            muted("Drag it by its title, minimize it to a bubble, and adjust transparency and size with the sliders.")
        ))

        // 6. Roadmap (plain text only - no fake buttons)
        val roadmap = FeatureRegistry.planned.joinToString("\n") { "• ${it.title} — ${it.note}" }
        add(card("Planned (not available yet)", muted(roadmap)))

        setContentView(ScrollView(this).apply {
            setBackgroundColor(0xFF0F1115.toInt())
            addView(col)
        })
    }

    override fun onResume() {
        super.onResume()
        StatusBus.add(statusListener)
        refresh()
    }

    override fun onPause() {
        StatusBus.remove(statusListener)
        super.onPause()
    }

    // ------------------------------------------------------------------ file access

    private fun allFilesGranted(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun requestAllFiles() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))
                )
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            requestPermissions(
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE), 2
            )
        }
    }

    /** Opens Android's folder picker, pre-pointed at the game's data folder. */
    private fun pickFolder() {
        val g = requireGame() ?: return
        val initial = DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents", "primary:Android/data/${g.packageName}"
        )
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            putExtra(DocumentsContract.EXTRA_INITIAL_URI, initial)
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            )
        }
        try {
            startActivityForResult(i, REQ_TREE)
        } catch (e: Exception) {
            toast("This phone has no folder picker available.")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_TREE) return
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) {
            toast("No folder was granted. On some Android versions the picker refuses the game's data folder.")
            return
        }
        try {
            contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            Prefs.safTree = uri.toString()
            toast("Folder access granted.")
        } catch (e: Exception) {
            toast("Android would not keep access to this folder: ${e.message}")
        }
        refresh()
    }

    private fun clearFolder() {
        Prefs.safTree?.let {
            try {
                contentResolver.releasePersistableUriPermission(
                    Uri.parse(it), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (e: Exception) {
            }
        }
        Prefs.safTree = null
        refresh()
    }

    // ------------------------------------------------------------------ state

    private fun syncSwitch() {
        ignoreSwitch = true
        moneySwitch.isChecked = Prefs.moneyEnabled
        ignoreSwitch = false
    }

    private fun refresh() {
        val game = GameDetector.find(this)
        if (game == null) {
            gameTv.text = "Game Not Installed"
            launchBtn.visibility = View.GONE
        } else {
            gameTv.text = "${game.label}\nVersion ${game.versionName ?: "?"} (code ${game.versionCode})\n${game.packageName}"
            launchBtn.visibility = View.VISIBLE
        }

        val overlayOk = Settings.canDrawOverlays(this)
        overlayPermTv.text = "Overlay (draw over other apps): " + if (overlayOk) "granted ✓" else "NOT granted"

        val notifOk = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        notifPermTv.text = "Notifications: " + if (notifOk) "allowed ✓" else "NOT allowed"

        filesPermTv.text = "All files access: " + if (allFilesGranted()) "granted ✓" else "NOT granted"
        folderTv.text = "Game folder access: " +
            (if (Storage.saf.isAvailable()) "granted ✓ (${Storage.saf.grantedPath() ?: "unsupported volume"})" else "not granted")

        savePathTv.text = "Selected save: ${Prefs.savePath ?: "none"}"
        bindingTv.text = "Money field: " + (Candidate.parse(Prefs.binding)?.describe() ?: "not calibrated")
        moneyStatusTv.text = StatusBus.text()
        syncSwitch()
    }

    // ------------------------------------------------------------------ actions

    private fun requireGame(): GameInfo? {
        val g = GameDetector.find(this)
        if (g == null) toast("Game Not Installed")
        return g
    }

    private fun askPackage() {
        val et = EditText(this).apply { setText(Prefs.gamePackage ?: "") }
        AlertDialog.Builder(this)
            .setTitle("Game package name")
            .setMessage("Only needed if the game is not detected automatically. The game must have a launcher icon.")
            .setView(et)
            .setPositiveButton("Save") { _, _ ->
                Prefs.gamePackage = et.text.toString().trim().ifEmpty { null }
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun startOverlay(action: String) {
        if (!Settings.canDrawOverlays(this)) {
            toast("Grant the overlay permission first.")
            return
        }
        ContextCompat.startForegroundService(this, Intent(this, OverlayService::class.java).setAction(action))
    }

    private fun runDiagnostics() {
        val g = requireGame() ?: return
        diagTv.text = "Checking…"
        Thread {
            val r = SaveDiscovery.report(g.packageName)
            runOnUiThread { diagTv.text = r }
        }.start()
    }

    private fun chooseSave() {
        val g = requireGame() ?: return
        toast("Searching for save files…")
        Thread {
            val files = SaveDiscovery.findFiles(g.packageName)
            runOnUiThread {
                if (files.isEmpty()) {
                    AlertDialog.Builder(this)
                        .setTitle("No readable save files")
                        .setMessage("Android does not give this app access to the game's files yet. Grant \"All files access\" and \"Game folder access\" above, then run diagnostics to see what is reachable on this phone.")
                        .setPositiveButton("OK", null).show()
                } else {
                    val shown = files.take(60)
                    AlertDialog.Builder(this)
                        .setTitle("Choose save file")
                        .setItems(shown.map { it.describe() }.toTypedArray()) { _, i ->
                            Prefs.savePath = shown[i].path
                            Prefs.binding = null // a new file needs a new calibration
                            CalibrationSession.reset()
                            refresh()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            }
        }.start()
    }

    private fun backupNow() {
        val p = Prefs.savePath ?: return toast("Choose a save file first.")
        Thread {
            val r = BackupManager.create(this, p, "manual")
            runOnUiThread { toast(r.message) }
        }.start()
    }

    private fun showBackups() {
        val list = BackupManager.list(this)
        if (list.isEmpty()) return toast("No backups yet.")
        AlertDialog.Builder(this)
            .setTitle("Restore which backup?")
            .setItems(list.map { it.describe() }.toTypedArray()) { _, i -> confirmRestore(list[i]) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmRestore(b: BackupInfo) {
        AlertDialog.Builder(this)
            .setTitle("Restore this backup?")
            .setMessage(
                "This replaces the current save file:\n${b.originalPath}\n\n" +
                    "The current file is backed up first (reason \"pre-restore\"). " +
                    "Infinite Money will be switched off. Close the game before restoring."
            )
            .setPositiveButton("Restore") { _, _ ->
                InfiniteMoneyModule.setEnabled(this, false)
                Thread {
                    val r = BackupManager.restore(this, b, confirmed = true)
                    runOnUiThread {
                        toast(r.message)
                        refresh()
                    }
                }.start()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun applyTarget() {
        val v = targetEt.text.toString().toLongOrNull()
        if (v == null || v < 1 || v > 2_000_000_000L) return toast("Enter a number between 1 and 2,000,000,000.")
        Prefs.targetMoney = v
        toast("Target set to ${"%,d".format(v)}")
    }

    // ------------------------------------------------------------------ calibration

    private fun calibrate() {
        val path = Prefs.savePath ?: return toast("Choose a save file first.")
        CalibrationSession.reset()

        val info = muted(
            "1) In the game, note your EXACT money and let the game save.\n" +
                "2) Enter it and tap Scan.\n" +
                "3) If several matches remain, change your money in-game, save, enter the new exact value and tap Narrow.\n" +
                "4) Tap Lock when one match is left (or pick from the short list)."
        )
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "Current money in game"
        }
        val result = text("", 12f, 0xFFB8BEC9.toInt())
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), 0)
            addView(info); addView(input); addView(result)
        }

        val dlg = AlertDialog.Builder(this)
            .setTitle("Calibrate money field")
            .setView(box)
            .setPositiveButton("Scan", null)
            .setNeutralButton("Lock", null)
            .setNegativeButton("Close", null)
            .create()
        dlg.show()

        val scanBtn = dlg.getButton(AlertDialog.BUTTON_POSITIVE)
        scanBtn.setOnClickListener {
            val value = input.text.toString().toLongOrNull() ?: return@setOnClickListener toast("Enter a number.")
            result.text = "Reading save…"
            Thread {
                val bytes = Storage.forRead(path)?.read(path)
                val prior = CalibrationSession.candidates
                val found = when {
                    bytes == null -> null
                    prior.isEmpty() -> MoneyLocator.scan(bytes, value)
                    else -> MoneyLocator.narrow(prior, bytes, value)
                }
                runOnUiThread {
                    if (found == null) {
                        result.text = "Cannot read the save file with current access."
                        return@runOnUiThread
                    }
                    CalibrationSession.candidates = found
                    scanBtn.text = "Narrow"
                    result.text = when {
                        found.isEmpty() -> "No match. The save may not have been written yet, may be encrypted/compressed, or stores money differently. Nothing was changed."
                        found.size == 1 -> "1 match: ${found[0].describe()}. Tap Lock."
                        else -> "${found.size} matches. Change your money in-game, save, enter the new value, tap Narrow."
                    }
                }
            }.start()
        }

        dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            val c = CalibrationSession.candidates
            when {
                c.isEmpty() -> toast("Scan first.")
                c.size == 1 -> lockCandidate(c[0], dlg)
                c.size <= 12 -> AlertDialog.Builder(this)
                    .setTitle("Pick the money field")
                    .setItems(c.map { it.describe() }.toTypedArray()) { _, i -> lockCandidate(c[i], dlg) }
                    .show()
                else -> toast("Too many matches (${c.size}). Narrow further first.")
            }
        }
    }

    private fun lockCandidate(c: Candidate, dlg: AlertDialog) {
        Prefs.binding = c.serialize()
        dlg.dismiss()
        refresh()
        toast("Locked: ${c.describe()}")
    }

    companion object {
        private const val PERMISSION_EXPLANATION =
            "Why each permission is used:\n" +
                "• Overlay (SYSTEM_ALERT_WINDOW): draws the floating toolbox over the game.\n" +
                "• Notifications / foreground service: keeps the toolbox and save monitor alive and lets you stop them.\n" +
                "• All files access: lets the app read/write the save and make backups where Android allows it.\n" +
                "• Game folder access: you pick the game's data folder in Android's own folder picker; Android remembers that single grant. " +
                "Some Android versions (13+) refuse to let apps pick other apps' data folders, and a game's private storage is never reachable this way. " +
                "Use \"Run save diagnostics\" to see what actually works on this phone.\n" +
                "• No internet permission, no install/uninstall permission, no extra apps required."

        private const val REQ_TREE = 1001
    }
}
