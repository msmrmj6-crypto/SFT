package com.sft.sf2toolbox

import android.os.ParcelFileDescriptor
import java.io.File

/**
 * File access abstraction. The app tries the plain Android file API first and
 * only uses Shizuku when the plain API cannot read/write the path. We never
 * assume access: every call reports what is really possible.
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
    /** Writes to a temp file next to [path], verifies its size, then renames over [path]. */
    fun writeAtomic(path: String, data: ByteArray): Boolean
}

class DirectBackend : StorageBackend {
    override val name = "Direct (app permissions)"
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

class ShizukuBackend : StorageBackend {
    override val name: String
        get() = "Shizuku (${ShizukuHelper.uidLabel()})"

    private fun <T> call(default: T, f: (IFileService) -> T): T {
        val s = ShizukuHelper.fileService ?: return default
        return try {
            f(s)
        } catch (e: Exception) {
            default
        }
    }

    override fun isAvailable() = ShizukuHelper.fileService != null
    override fun exists(path: String) = call(false) { it.exists(path) }
    override fun canRead(path: String) = call(false) { it.canRead(path) }
    override fun canWrite(path: String) = call(false) { it.canWrite(path) }
    override fun list(dir: String): List<String> = call(emptyList()) { it.list(dir) ?: emptyList() }
    override fun length(path: String) = call(-1L) { it.length(path) }
    override fun lastModified(path: String) = call(-1L) { it.lastModified(path) }

    override fun read(path: String): ByteArray? = call<ByteArray?>(null) { s ->
        val pfd = s.openRead(path) ?: return@call null
        ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
    }

    override fun writeAtomic(path: String, data: ByteArray): Boolean = call(false) { s ->
        val tmp = "$path.sft_tmp"
        val pfd = s.openWrite(tmp) ?: return@call false
        ParcelFileDescriptor.AutoCloseOutputStream(pfd).use { it.write(data) }
        if (s.length(tmp) != data.size.toLong()) {
            s.delete(tmp)
            return@call false
        }
        if (s.commit(tmp, path)) true else {
            s.delete(tmp)
            false
        }
    }
}

object Storage {
    val direct = DirectBackend()
    val shizuku = ShizukuBackend()
    val all: List<StorageBackend> = listOf(direct, shizuku)

    fun forRead(path: String): StorageBackend? =
        all.firstOrNull { it.isAvailable() && it.canRead(path) }

    fun forWrite(path: String): StorageBackend? =
        all.firstOrNull { it.isAvailable() && it.canRead(path) && it.canWrite(path) }
}
