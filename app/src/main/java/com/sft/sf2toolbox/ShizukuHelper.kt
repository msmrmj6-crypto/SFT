package com.sft.sf2toolbox

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import rikka.shizuku.Shizuku
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Thin, OPTIONAL wrapper around the official Shizuku API
 * (https://github.com/RikkaApps/Shizuku-API). Follows the API's documented flow:
 *  - binder listeners to learn when the Shizuku server is running,
 *  - Shizuku.requestPermission for the runtime grant,
 *  - bindUserService to start [FileService] in the Shizuku process.
 *
 * IMPORTANT: Shizuku only lends us the privileges of its own uid (adb shell = 2000, or root).
 * That does not automatically open a game's private data directory; see [SaveDiscovery].
 */
object ShizukuHelper {

    enum class State {
        NOT_INSTALLED, NOT_RUNNING, UNSUPPORTED, NEEDS_PERMISSION, PERMISSION_DENIED, READY
    }

    const val MANAGER_PACKAGE = "moe.shizuku.privileged.api"
    private const val REQUEST_CODE = 4242

    @Volatile
    var fileService: IFileService? = null
        private set

    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(BuildConfig.APPLICATION_ID, FileService::class.java.name))
            .daemon(false)
            .processNameSuffix("files")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder?) {
            fileService = if (binder != null && binder.pingBinder()) IFileService.Stub.asInterface(binder) else null
            notifyChanged()
        }

        override fun onServiceDisconnected(name: ComponentName) {
            fileService = null
            notifyChanged()
        }
    }

    private val binderReceived = Shizuku.OnBinderReceivedListener {
        if (hasPermission()) bind()
        notifyChanged()
    }

    private val binderDead = Shizuku.OnBinderDeadListener {
        fileService = null
        notifyChanged()
    }

    private val permissionResult = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == REQUEST_CODE && grantResult == PackageManager.PERMISSION_GRANTED) bind()
        notifyChanged()
    }

    fun init(ctx: Context) {
        Shizuku.addBinderReceivedListenerSticky(binderReceived)
        Shizuku.addBinderDeadListener(binderDead)
        Shizuku.addRequestPermissionResultListener(permissionResult)
    }

    fun addListener(l: () -> Unit) {
        listeners.add(l)
    }

    fun removeListener(l: () -> Unit) {
        listeners.remove(l)
    }

    private fun notifyChanged() {
        main.post { listeners.forEach { it() } }
    }

    private fun hasPermission(): Boolean = try {
        Shizuku.pingBinder() && !Shizuku.isPreV11() &&
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (t: Throwable) {
        false
    }

    fun state(ctx: Context): State {
        val installed = try {
            ctx.packageManager.getPackageInfo(MANAGER_PACKAGE, 0)
            true
        } catch (e: Exception) {
            false
        }
        return try {
            when {
                !Shizuku.pingBinder() -> if (installed) State.NOT_RUNNING else State.NOT_INSTALLED
                Shizuku.isPreV11() -> State.UNSUPPORTED
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> State.READY
                Shizuku.shouldShowRequestPermissionRationale() -> State.PERMISSION_DENIED
                else -> State.NEEDS_PERMISSION
            }
        } catch (t: Throwable) {
            if (installed) State.NOT_RUNNING else State.NOT_INSTALLED
        }
    }

    /** "adb shell", "root" or "unknown" - what Shizuku can actually do for us. */
    fun uidLabel(): String = try {
        when (Shizuku.getUid()) {
            0 -> "root"
            2000 -> "adb shell"
            else -> "uid ${Shizuku.getUid()}"
        }
    } catch (t: Throwable) {
        "not running"
    }

    fun requestPermission() {
        try {
            Shizuku.requestPermission(REQUEST_CODE)
        } catch (t: Throwable) {
            // Shizuku not running; the UI explains this.
        }
    }

    fun bind() {
        if (fileService != null) return
        try {
            Shizuku.bindUserService(userServiceArgs, connection)
        } catch (t: Throwable) {
        }
    }

    /** Used by the FIX button: drop the old connection and bind again. */
    fun rebind() {
        try {
            Shizuku.unbindUserService(userServiceArgs, connection, true)
        } catch (t: Throwable) {
        }
        fileService = null
        if (hasPermission()) bind()
    }
}
