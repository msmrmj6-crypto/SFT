package com.sft.sf2toolbox

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SaveFile(
    val path: String,
    val size: Long,
    val modified: Long,
    val backend: String,
    val likely: Boolean
) {
    fun describe(): String {
        val t = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(modified))
        return "${path.substringAfterLast('/')}  ($size B, $t)\n$path"
    }
}

/**
 * Reports what is REALLY accessible instead of assuming. Android 11+ blocks other apps from
 * Android/data, and /data/data is private. A folder grant (SAF) can open some of these on some
 * Android versions; the report below shows exactly what worked on this phone.
 */
object SaveDiscovery {

    fun roots(pkg: String): List<String> = listOf(
        "/storage/emulated/0/Android/data/$pkg",
        "/storage/emulated/0/Android/media/$pkg",
        "/data/user/0/$pkg",
        "/data/data/$pkg"
    )

    fun report(pkg: String): String {
        val sb = StringBuilder()
        sb.appendLine("Game package: $pkg")
        sb.appendLine("Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})")
        val allFiles = if (android.os.Build.VERSION.SDK_INT >= 30) android.os.Environment.isExternalStorageManager() else null
        sb.appendLine("All files access: ${allFiles ?: "n/a (older Android)"}")
        sb.appendLine("Granted folder: ${Storage.saf.grantedPath() ?: "none"}")
        for (root in roots(pkg)) {
            sb.appendLine()
            sb.appendLine(root)
            for (b in Storage.all) {
                if (!b.isAvailable()) {
                    sb.appendLine("  [${b.name}] not available")
                    continue
                }
                val ex = b.exists(root)
                val rd = b.canRead(root)
                val wr = b.canWrite(root)
                val n = if (rd) b.list(root).size else 0
                sb.appendLine("  [${b.name}] exists=$ex read=$rd write=$wr entries=$n")
            }
        }
        sb.appendLine()
        val files = findFiles(pkg)
        if (files.isEmpty()) {
            sb.appendLine("Result: NO readable save files found. Modifications are not possible with the current access.")
        } else {
            sb.appendLine("Result: ${files.size} readable file(s) found (pick one under \"Choose save file\").")
        }
        return sb.toString()
    }

    private val skipExt = setOf(
        "obb", "apk", "so", "bundle", "unity3d", "png", "jpg", "jpeg", "ogg", "mp3", "wav",
        "mp4", "webm", "ttf", "otf", "sft_tmp"
    )
    private val likelyName = Regex("(?i)(save|slot|profile|player|progress|game|data|prefs|\\.sav|\\.json|\\.dat)")

    fun findFiles(pkg: String): List<SaveFile> {
        val out = ArrayList<SaveFile>()
        for (root in roots(pkg)) {
            val b = Storage.all.firstOrNull { it.isAvailable() && it.canRead(root) } ?: continue
            walk(b, root, 0, out)
        }
        return out.sortedWith(compareByDescending<SaveFile> { it.likely }.thenByDescending { it.modified })
    }

    private fun walk(b: StorageBackend, dir: String, depth: Int, out: MutableList<SaveFile>) {
        if (depth > 5 || out.size >= 400) return
        for (entry in b.list(dir)) {
            if (out.size >= 400) return
            if (entry.endsWith("/")) {
                val name = entry.trimEnd('/')
                if (name.equals("cache", true) || name.equals("code_cache", true)) continue
                walk(b, "$dir/$name", depth + 1, out)
            } else {
                val ext = entry.substringAfterLast('.', "").lowercase()
                if (ext in skipExt) continue
                val p = "$dir/$entry"
                val size = b.length(p)
                if (size <= 0 || size > 20L * 1024 * 1024) continue
                out.add(SaveFile(p, size, b.lastModified(p), b.name, likelyName.containsMatchIn(entry)))
            }
        }
    }
}
