package de.neuperti.studiostats

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

/** Installs the crash log as early as possible (before content providers such as WorkManager start). */
class StudioApplication : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        CrashLog.install(base)
    }
}

/**
 * Keeps the last crash in filesDir/crash.txt so the next start can show it (plain views, no Compose) with a Share button.
 * Nothing is sent anywhere unless the user shares it.
 */
object CrashLog {
    private const val FILE = "crash.txt"
    private const val FRESH_MS = 30 * 60 * 1000L

    fun install(ctx: Context) {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        val dir = ctx.filesDir
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val v = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull()
                File(dir, FILE).writeText("Lumorvoll Studio $v, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}\n" +
                    "thread ${t.name}\n\n" + e.stackTraceToString())
            }
            prev?.uncaughtException(t, e)
        }
    }

    /** Shows the last crash (if fresh) instead of the app; returns true when it did. */
    fun showIfAny(a: Activity, onContinue: () -> Unit): Boolean {
        val f = File(a.filesDir, FILE)
        if (!f.exists()) return false
        if (System.currentTimeMillis() - f.lastModified() > FRESH_MS) { f.delete(); return false }
        val text = runCatching { f.readText() }.getOrDefault("")
        f.delete()
        val pad = (16 * a.resources.displayMetrics.density).toInt()
        val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad * 3, pad, pad) }
        col.addView(TextView(a).apply { this.text = "The app crashed last time. Please share this report with Claude."; textSize = 18f })
        col.addView(Button(a).apply {
            this.text = "Share report"
            setOnClickListener {
                a.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share crash report"))
            }
        })
        col.addView(Button(a).apply { this.text = "Open the app anyway"; setOnClickListener { onContinue() } })
        col.addView(TextView(a).apply { this.text = text; textSize = 11f; setTextIsSelectable(true) })
        a.setContentView(ScrollView(a).apply { addView(col) })
        return true
    }
}
