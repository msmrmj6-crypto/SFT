package com.sft.sf2toolbox

import android.content.Context
import android.content.SharedPreferences

/** Small settings store. Nothing here ever touches the game's files. */
object Prefs {
    private lateinit var sp: SharedPreferences

    fun init(ctx: Context) {
        if (!::sp.isInitialized) {
            sp = ctx.applicationContext.getSharedPreferences("sft", Context.MODE_PRIVATE)
        }
    }

    /** Manual package override, used if auto-detection by app name fails. */
    var gamePackage: String?
        get() = sp.getString("gamePackage", null)
        set(v) = sp.edit().putString("gamePackage", v).apply()

    var savePath: String?
        get() = sp.getString("savePath", null)
        set(v) = sp.edit().putString("savePath", v).apply()

    /** Folder the user granted through Android's folder picker (persisted SAF tree URI). */
    var safTree: String?
        get() = sp.getString("safTree", null)
        set(v) = sp.edit().putString("safTree", v).apply()

    /** Serialized [Candidate] that points at the money value inside the save. */
    var binding: String?
        get() = sp.getString("binding", null)
        set(v) = sp.edit().putString("binding", v).apply()

    var targetMoney: Long
        get() = sp.getLong("targetMoney", 999_999L)
        set(v) = sp.edit().putLong("targetMoney", v).apply()

    var moneyEnabled: Boolean
        get() = sp.getBoolean("moneyEnabled", false)
        set(v) = sp.edit().putBoolean("moneyEnabled", v).apply()

    /** 0..100 */
    var overlayAlphaPct: Int
        get() = sp.getInt("overlayAlpha", 90)
        set(v) = sp.edit().putInt("overlayAlpha", v).apply()

    var overlayWidthDp: Int
        get() = sp.getInt("overlayWidth", 260)
        set(v) = sp.edit().putInt("overlayWidth", v).apply()

    var overlayX: Int
        get() = sp.getInt("overlayX", 40)
        set(v) = sp.edit().putInt("overlayX", v).apply()

    var overlayY: Int
        get() = sp.getInt("overlayY", 200)
        set(v) = sp.edit().putInt("overlayY", v).apply()
}
