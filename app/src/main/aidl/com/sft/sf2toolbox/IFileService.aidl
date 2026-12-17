package com.sft.sf2toolbox;

import android.os.ParcelFileDescriptor;

// Runs inside the Shizuku "user service" process (shell/root uid). Only generic
// file primitives live here; all decisions (what to read/write) stay in the app.
interface IFileService {
    // Transaction code required by Shizuku for the destroy() method.
    void destroy() = 16777114;

    boolean exists(String path) = 1;
    boolean canRead(String path) = 2;
    boolean canWrite(String path) = 3;
    // Names inside dir. Sub-directories are suffixed with "/".
    List<String> list(String dir) = 4;
    long length(String path) = 5;
    long lastModified(String path) = 6;
    // Streams are passed as file descriptors so large saves do not hit the Binder size limit.
    ParcelFileDescriptor openRead(String path) = 7;
    ParcelFileDescriptor openWrite(String path) = 8;
    // Atomically moves tmpPath over finalPath (same directory).
    boolean commit(String tmpPath, String finalPath) = 9;
    boolean delete(String path) = 10;
}
