package com.sft.sf2toolbox

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Properties

class Outcome(val ok: Boolean, val message: String)

data class BackupInfo(
    val dir: File,
    val originalPath: String,
    val createdAt: Long,
    val reason: String,
    val size: Long,
    val sha256: String
) {
    fun describe(): String {
        val t = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(createdAt))
        return "$t  [$reason]\n${originalPath.substringAfterLast('/')}  ($size B)"
    }
}

/**
 * Backups live in this app's private storage (the game cannot touch them). Every backup gets
 * its own new, uniquely named folder, so an existing backup is never overwritten. The app has
 * no "delete backup" function at all.
 */
object BackupManager {

    @Volatile
    private var sessionBackupFor: String? = null

    private fun root(ctx: Context) = File(ctx.filesDir, "backups").also { it.mkdirs() }

    private fun sha256(b: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    fun create(ctx: Context, savePath: String, reason: String): Outcome {
        val backend = Storage.forRead(savePath)
            ?: return Outcome(false, "Cannot read the save file, so no backup was made.")
        val data = backend.read(savePath)
            ?: return Outcome(false, "Reading the save file failed, so no backup was made.")

        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val slug = reason.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        var dir = File(root(ctx), "$stamp-$slug")
        var n = 2
        while (dir.exists()) { // never reuse / overwrite an existing backup folder
            dir = File(root(ctx), "$stamp-$slug-$n")
            n++
        }
        if (!dir.mkdirs()) return Outcome(false, "Could not create the backup folder.")

        return try {
            val copy = File(dir, "save.bin")
            copy.writeBytes(data)
            val readBack = copy.readBytes()
            if (!readBack.contentEquals(data)) {
                dir.deleteRecursively()
                return Outcome(false, "Backup verification failed; nothing was changed.")
            }
            val props = Properties()
            props.setProperty("originalPath", savePath)
            props.setProperty("createdAt", System.currentTimeMillis().toString())
            props.setProperty("reason", reason)
            props.setProperty("size", data.size.toString())
            props.setProperty("sha256", sha256(data))
            File(dir, "meta.properties").outputStream().use { props.store(it, "SF2 Toolbox backup") }
            Outcome(true, "Backup created (${data.size} B).")
        } catch (e: Exception) {
            dir.deleteRecursively()
            Outcome(false, "Backup failed: ${e.message}")
        }
    }

    /** Called before any write: guarantees at least one fresh backup per save per app session. */
    fun ensureSessionBackup(ctx: Context, savePath: String): Outcome {
        if (sessionBackupFor == savePath) return Outcome(true, "Session backup already exists.")
        val r = create(ctx, savePath, "before-modification")
        if (r.ok) sessionBackupFor = savePath
        return r
    }

    fun list(ctx: Context): List<BackupInfo> {
        val dirs = root(ctx).listFiles { f -> f.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { d ->
            try {
                val p = Properties()
                File(d, "meta.properties").inputStream().use { p.load(it) }
                BackupInfo(
                    d,
                    p.getProperty("originalPath"),
                    p.getProperty("createdAt").toLong(),
                    p.getProperty("reason") ?: "",
                    p.getProperty("size").toLong(),
                    p.getProperty("sha256") ?: ""
                )
            } catch (e: Exception) {
                null
            }
        }.sortedByDescending { it.createdAt }
    }

    /**
     * Restores a backup over its original path. [confirmed] must be true (the UI asks the user
     * first). The current file is backed up before it is replaced.
     */
    fun restore(ctx: Context, info: BackupInfo, confirmed: Boolean): Outcome {
        if (!confirmed) return Outcome(false, "Restore needs confirmation.")
        val data = try {
            File(info.dir, "save.bin").readBytes()
        } catch (e: Exception) {
            return Outcome(false, "Backup file is unreadable.")
        }
        if (sha256(data) != info.sha256) return Outcome(false, "Backup is corrupted (checksum mismatch). Not restored.")

        val path = info.originalPath
        val writer = Storage.forWrite(path)
            ?: return Outcome(false, "No write access to the save location right now (see Access & permissions).")

        if (Storage.forRead(path)?.exists(path) == true) {
            val pre = create(ctx, path, "pre-restore")
            if (!pre.ok) return Outcome(false, "Could not back up the current save first: ${pre.message}")
        }
        if (!writer.writeAtomic(path, data)) return Outcome(false, "Writing the restored save failed. The current save was left as it was.")
        val check = writer.read(path)
        return if (check != null && sha256(check) == info.sha256) {
            Outcome(true, "Save restored. Restart the game so it reloads the file.")
        } else {
            Outcome(false, "Restore finished but verification failed. Use the \"pre-restore\" backup to undo.")
        }
    }
}
