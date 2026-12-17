package com.sft.sf2toolbox

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArrayList

enum class MonState { OFF, NOT_CONFIGURED, NO_ACCESS, CONNECTING, MONITORING, ERROR }

data class MonStatus(
    val state: MonState,
    val message: String,
    val money: Long? = null,
    val restores: Int = 0
)

/** Single place where the monitor publishes its status; UI and overlay subscribe. */
object StatusBus {
    @Volatile
    var current: MonStatus = MonStatus(MonState.OFF, "Off")
        private set

    private val listeners = CopyOnWriteArrayList<(MonStatus) -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    fun post(s: MonStatus) {
        current = s
        main.post { listeners.forEach { it(s) } }
    }

    fun add(l: (MonStatus) -> Unit) {
        listeners.add(l)
    }

    fun remove(l: (MonStatus) -> Unit) {
        listeners.remove(l)
    }

    fun text(s: MonStatus = current): String {
        val m = s.money?.let { " · money ${"%,d".format(it)}" } ?: ""
        val r = if (s.restores > 0) " · restored ${s.restores}×" else ""
        return "${s.state.name.replace('_', ' ')}: ${s.message}$m$r"
    }
}
