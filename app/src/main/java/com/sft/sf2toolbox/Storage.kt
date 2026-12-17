package com.sft.sf2toolbox

import android.net.Uri
import android.provider.DocumentsContract
import java.io.File

/**
 * File access abstraction. Two ways in, both using ordinary Android permissions (no extra apps):
 *  1. Direct  - plain java.io.File, works where Android lets this app see the path
 *               (needs "All files access" for shared storage).
 *  2. Folder  - a folder the user explicitly granted through Android's folder picker (SAF).
 * We never assume access: every call reports what is really possible.
 */
interface StorageBackend {
    val name: String
    fun isAvailable(): Boolean
    fun exists(path: String): Boolean
    fun canRead(path: String): Boolean
    fun canWrite(path: String): Boolean
    /** Names in dir; sub-directories carry a trailing "/". */
    fun list(dir: String): List<String>
    fun length(path: String): Long
    fun lastModified(path: String): Long
    fun read(path: String): ByteArray?
    /** Writes [data] to [path] and verifies it. See each backend for how safely it can do that. */
    fun writeAtomic(path: String, data: ByteArray): Boolean
}

class DirectBackend : StorageBackend {
    override val name = "Direct (All files access)"
    override fun isAvailable() = true
    override fun exists(path: String) = File(path).exists()
    override fun canRead(path: String) = File(path).canRead()
    override fun canWrite(path: String) = File(path).canWrite()

    override fun list(dir: String): List<String> =
        File(dir).listFiles()?.map { if (it.isDirectory) it.name + "/" else it.name } ?: emptyList()

    override fun length(path: String) = File(path).length()
    override fun lastModified(path: String) = File(path).lastModified()

    override fun read(path: String): ByteArray? = try {
        File(path).readBytes()
    } catch (e: Exception) {
        null
    }

    /** Temp file + rename, so a crash can never leave a half-written save. */
    override fun writeAtomic(path: String, data: ByteArray): Boolean {
        val tmp = File("$path.sft_tmp")
        return try {
            tmp.writeBytes(data)
            if (tmp.length() != data.size.toLong()) {
                tmp.delete()
                false
            } else if (tmp.renameTo(File(path))) {
                true
            } else {
                tmp.delete()
                false
            }
        } catch (e: Exception) {
            tmp.delete()
            false
        }
    }
}

/**
 * Access through a folder the user picked in Android's folder picker. The granted folder is
 * stored (persisted permission) and file paths below it are translated to document ids.
 * Only the primary storage volume is supported.
 */
class SafBackend : StorageBackend {
    override val name = "Granted folder (SAF)"

    private fun resolver() = SftApp.instance.contentResolver
    private fun tree(): Uri? = Prefs.safTree?.let { Uri.parse(it) }

    override fun isAvailable(): Boolean {
        val t = tree() ?: return false
        return resolver().persistedUriPermissions.any { it.uri == t && it.isReadPermission && it.isWritePermission }
    }

    /** Filesystem path of the granted folder, e.g. /storage/emulated/0/Android/data/<pkg>. */
    fun grantedPath(): String? {
        val t = tree() ?: return null
        val id = try {
            DocumentsContract.getTreeDocumentId(t)
        } catch (e: Exception) {
            return null
        }
        if (!id.startsWith("primary:")) return null
        return ("/storage/emulated/0/" + id.removePrefix("primary:")).trimEnd('/')
    }

    private fun docId(path: String): String? {
        val t = tree() ?: return null
        val root = grantedPath() ?: return null
        val p = path.trimEnd('/')
        val rel = when {
            p == root -> ""
            p.startsWith("$root/") -> p.removePrefix(root)
            else -> return null
        }
        val base = DocumentsContract.getTreeDocumentId(t)
        return if (base.endsWith(":")) base + rel.trimStart('/') else base + rel
    }

    private fun docUri(path: String): Uri? {
        val t = tree() ?: return null
        val id = docId(path) ?: return null
        return DocumentsContract.buildDocumentUriUsingTree(t, id)
    }

    private class Doc(val mime: String, val size: Long, val modified: Long, val flags: Int)

    private fun stat(path: String): Doc? {
        val uri = docUri(path) ?: return null
        return try {
            resolver().query(
                uri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                    DocumentsContract.Document.COLUMN_FLAGS
                ), null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    Doc(
                        c.getString(0) ?: "",
                        if (c.isNull(1)) -1L else c.getLong(1),
                        if (c.isNull(2)) -1L else c.getLong(2),
                        c.getInt(3)
                    )
                } else null
            }
        } catch (e: Exception) {
            null
        }
    }

    override fun exists(path: String) = stat(path) != null
    override fun canRead(path: String) = isAvailable() && stat(path) != null
    override fun canWrite(path: String): Boolean {
        val d = stat(path) ?: return false
        return isAvailable() && (d.flags and DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0
    }

    override fun length(path: String) = stat(path)?.size ?: -1L
    override fun lastModified(path: String) = stat(path)?.modified ?: -1L

    override fun list(dir: String): List<String> {
        val t = tree() ?: return emptyList()
        val id = docId(dir) ?: return emptyList()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(t, id)
        val out = ArrayList<String>()
        try {
            resolver().query(
                children,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
                ), null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0) ?: continue
                    val isDir = c.getString(1) == DocumentsContract.Document.MIME_TYPE_DIR
                    out.add(if (isDir) "$name/" else name)
                }
            }
        } catch (e: Exception) {
        }
        return out
    }

    override fun read(path: String): ByteArray? {
        val uri = docUri(path) ?: return null
        return try {
            resolver().openInputStream(uri)?.use { it.readBytes() }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * SAF cannot rename over an existing file, so this overwrites in place, then reads the file
     * back. If the read-back differs, the original bytes are written back (rollback).
     * The backup made before any write is the safety net for the rest.
     */
    override fun writeAtomic(path: String, data: ByteArray): Boolean {
        val uri = docUri(path) ?: return false
        val original = read(path) ?: return false
        return try {
            val os = resolver().openOutputStream(uri, "wt") ?: return false
            os.use {
                it.write(data)
                it.flush()
            }
            val back = read(path)
            if (back != null && back.contentEquals(data)) {
                true
            } else {
                rollback(uri, original)
                false
            }
        } catch (e: Exception) {
            rollback(uri, original)
            false
        }
    }

    private fun rollback(uri: Uri, original: ByteArray) {
        try {
            resolver().openOutputStream(uri, "wt")?.use { it.write(original) }
        } catch (e: Exception) {
        }
    }
}

object Storage {
    val direct = DirectBackend()
    val saf = SafBackend()
    val all: List<StorageBackend> = listOf(direct, saf)

    fun forRead(path: String): StorageBackend? =
        all.firstOrNull { it.isAvailable() && it.canRead(path) }

    fun forWrite(path: String): StorageBackend? =
        all.firstOrNull { it.isAvailable() && it.canRead(path) && it.canWrite(path) }
}
