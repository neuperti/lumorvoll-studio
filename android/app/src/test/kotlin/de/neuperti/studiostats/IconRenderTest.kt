package de.neuperti.studiostats

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the launcher icon (adaptive, as built) to build/shots/v2.4/icon_render.png for a visual check. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class IconRenderTest {
    @Test fun render() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val d = ctx.getDrawable(R.mipmap.ic_launcher)!!
        val bmp = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, 432, 432); d.draw(Canvas(bmp))
        val out = File(System.getProperty("shots.dir") ?: "build/shots/v2.4"); out.mkdirs()
        File(out, "icon_render.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
