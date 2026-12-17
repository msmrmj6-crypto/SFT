package com.sft.sf2toolbox

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

/**
 * Modular feature architecture. A feature that really works implements [FeatureModule] and is
 * registered in [FeatureRegistry.modules]. Ideas that are not built yet live in
 * [FeatureRegistry.planned] and are shown as plain text only - never as working-looking buttons.
 */
interface FeatureModule {
    val id: String
    val title: String
    fun isEnabled(): Boolean
    /** Returns an Outcome so the UI can explain why a feature could not be switched on. */
    fun setEnabled(ctx: Context, on: Boolean): Outcome
    fun statusText(): String
}

data class PlannedFeature(val title: String, val note: String)

object InfiniteMoneyModule : FeatureModule {
    override val id = "infinite_money"
    override val title = "Infinite Money"

    override fun isEnabled() = Prefs.moneyEnabled

    override fun setEnabled(ctx: Context, on: Boolean): Outcome {
        if (!on) {
            Prefs.moneyEnabled = false
            ctx.startService(Intent(ctx, MonitorService::class.java).setAction(MonitorService.ACTION_STOP))
            return Outcome(true, "Infinite Money is off.")
        }
        val path = Prefs.savePath ?: return Outcome(false, "Choose a save file first (main screen > Save).")
        if (Candidate.parse(Prefs.binding) == null) {
            return Outcome(false, "Calibrate the money field first (main screen > Infinite Money > Calibrate).")
        }
        if (Storage.forRead(path) == null) {
            return Outcome(false, "The save file is not readable with current access. See Access & permissions.")
        }
        Prefs.moneyEnabled = true
        ContextCompat.startForegroundService(
            ctx, Intent(ctx, MonitorService::class.java).setAction(MonitorService.ACTION_START)
        )
        return Outcome(true, "Infinite Money is monitoring.")
    }

    fun fix(ctx: Context) {
        ContextCompat.startForegroundService(
            ctx, Intent(ctx, MonitorService::class.java).setAction(MonitorService.ACTION_FIX)
        )
    }

    override fun statusText() = StatusBus.text()
}

object FeatureRegistry {
    val modules: List<FeatureModule> = listOf(InfiniteMoneyModule)

    val planned: List<PlannedFeature> = listOf(
        PlannedFeature("Player speed", "Not implemented. Needs a confirmed save/config field first."),
        PlannedFeature("Army speed", "Not implemented. Needs a confirmed save/config field first."),
        PlannedFeature("Army size", "Not implemented. Needs a confirmed save/config field first."),
        PlannedFeature("Game statistics", "Not implemented. Read-only stats view is the planned first step.")
    )
}
