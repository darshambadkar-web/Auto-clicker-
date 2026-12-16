package app.autoclicker.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Point
import android.os.Build
import android.util.LruCache
import android.view.WindowManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlin.math.roundToLong

data class AppInfo(val packageName: String, val label: String)

object Apps {
    private val iconCache = LruCache<String, ImageBitmap>(64)

    /** All apps that have a launcher icon, sorted by name. */
    fun launchable(context: Context): List<AppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { AppInfo(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    fun label(context: Context, pkg: String): String = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        pkg
    }

    fun isInstalled(context: Context, pkg: String): Boolean =
        context.packageManager.getLaunchIntentForPackage(pkg) != null

    /** App icon as a bitmap, or null if the app is not installed. Call off the main thread. */
    fun icon(context: Context, pkg: String): ImageBitmap? {
        iconCache.get(pkg)?.let { return it }
        return try {
            context.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap()
                .also { iconCache.put(pkg, it) }
        } catch (e: Exception) {
            null
        }
    }
}

/** Full physical screen size in pixels, in the current orientation. */
fun Context.screenSize(): Point {
    val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val b = wm.maximumWindowMetrics.bounds
        Point(b.width(), b.height())
    } else {
        @Suppress("DEPRECATION")
        Point().also { wm.defaultDisplay.getRealSize(it) }
    }
}

/** 450 -> "450 ms", 1500 -> "1.5 s", 65000 -> "1 min 5 s". */
fun formatMs(ms: Long): String = when {
    ms < 1000 -> "$ms\u00A0ms"
    ms < 60_000 -> {
        val tenths = (ms / 100.0).roundToLong()
        if (tenths % 10 == 0L) "${tenths / 10}\u00A0s" else "${tenths / 10}.${tenths % 10}\u00A0s"
    }
    else -> {
        val totalSec = (ms / 1000.0).roundToLong()
        val min = totalSec / 60
        val sec = totalSec % 60
        if (sec == 0L) "$min\u00A0min" else "$min\u00A0min $sec\u00A0s"
    }
}
