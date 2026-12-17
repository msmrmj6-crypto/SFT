package com.sft.sf2toolbox

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

data class GameInfo(
    val packageName: String,
    val label: String,
    val versionName: String?,
    val versionCode: Long
)

/**
 * Finds the already-installed Steel and Flesh 2. This app never bundles, installs,
 * replaces or deletes the game; it only reads package metadata and launches it.
 */
object GameDetector {

    fun find(ctx: Context): GameInfo? {
        val pm = ctx.packageManager

        // 1) Manual override (set by the user if the name match below fails).
        Prefs.gamePackage?.let { pkg ->
            info(pm, pkg)?.let { return it }
        }

        // 2) Match launcher apps by label / package name.
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val matches = pm.queryIntentActivities(launcher, 0)
        for (ri in matches) {
            val pkg = ri.activityInfo.packageName
            if (pkg == ctx.packageName) continue
            val label = ri.loadLabel(pm).toString()
            val l = label.lowercase()
            val p = pkg.lowercase()
            val byLabel = l.contains("steel") && l.contains("flesh")
            val byPkg = p.contains("steelandflesh") || (p.contains("steel") && p.contains("flesh"))
            if (byLabel || byPkg) {
                info(pm, pkg)?.let { return it }
            }
        }
        return null
    }

    private fun info(pm: PackageManager, pkg: String): GameInfo? = try {
        val pi = pm.getPackageInfo(pkg, 0)
        val label = pi.applicationInfo?.loadLabel(pm)?.toString() ?: pkg
        GameInfo(pkg, label, pi.versionName, pi.longVersionCode)
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

    /** Starts the existing installation. Nothing is installed or replaced. */
    fun launch(ctx: Context): Boolean {
        val game = find(ctx) ?: return false
        val intent = ctx.packageManager.getLaunchIntentForPackage(game.packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }
}
