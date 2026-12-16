package de.neuperti.studiostats

import androidx.test.core.app.ActivityScenario
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Starts the real MainActivity (onCreate, view models, providers) like a phone does. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h900dp-xxhdpi")
class LaunchTest {
    @Test fun appStarts() {
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            repeat(20) { ShadowLooper.idleMainLooper(); Thread.sleep(50) }
            s.onActivity { a -> check(!a.isFinishing) }
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CrashLogTest {
    @Test fun lastCrashIsShownWithShare() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        java.io.File(ctx.filesDir, "crash.txt").writeText("Lumorvoll Studio 3.0\njava.lang.IllegalStateException: boom")
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            s.onActivity { a ->
                val root = a.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0)
                check(root is android.widget.ScrollView) { "expected the crash report, got $root" }
                check(!java.io.File(ctx.filesDir, "crash.txt").exists())
            }
        }
    }
}
