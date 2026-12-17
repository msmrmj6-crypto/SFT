package com.sft.sf2toolbox

import android.os.ParcelFileDescriptor
import java.io.File
import kotlin.system.exitProcess

/**
 * Started by Shizuku (via bindUserService) in a separate process running as the
 * Shizuku server's uid (adb shell = 2000, or root). It only exposes plain file
 * primitives. It does NOT grant access to anything the Shizuku uid itself cannot
 * read, e.g. /data/data/<pkg> of a non-debuggable app is still off limits in ADB mode.
 */
class FileService : IFileService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun exists(path: String): Boolean = File(path).exists()

    override fun canRead(path: String): Boolean = File(path).canRead()

    override fun canWrite(path: String): Boolean = File(path).canWrite()

    override fun list(dir: String): MutableList<String> {
        val files = File(dir).listFiles() ?: return mutableListOf()
        return files.map { if (it.isDirectory) it.name + "/" else it.name }.toMutableList()
    }

    override fun length(path: String): Long = File(path).length()

    override fun lastModified(path: String): Long = File(path).lastModified()

    override fun openRead(path: String): ParcelFileDescriptor? = try {
        ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
    } catch (e: Exception) {
        null
    }

    override fun openWrite(path: String): ParcelFileDescriptor? = try {
        ParcelFileDescriptor.open(
            File(path),
            ParcelFileDescriptor.MODE_WRITE_ONLY or
                ParcelFileDescriptor.MODE_CREATE or
                ParcelFileDescriptor.MODE_TRUNCATE
        )
    } catch (e: Exception) {
        null
    }

    override fun commit(tmpPath: String, finalPath: String): Boolean = try {
        File(tmpPath).renameTo(File(finalPath))
    } catch (e: Exception) {
        false
    }

    override fun delete(path: String): Boolean = try {
        File(path).delete()
    } catch (e: Exception) {
        false
    }
}
