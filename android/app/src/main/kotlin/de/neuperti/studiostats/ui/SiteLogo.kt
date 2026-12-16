package de.neuperti.studiostats.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import de.neuperti.studiostats.data.siteHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private val memory = object : LruCache<String, Bitmap>(80) {}
private val missing = java.util.Collections.synchronizedSet(HashSet<String>())

private fun isRobolectric() = android.os.Build.FINGERPRINT == "robolectric"

/** Favicon of [host]: memory, then disk (cacheDir/favicons/<host>.png), then Google's favicon service. Null on any failure. */
private fun loadFavicon(cacheDir: File, host: String): Bitmap? {
    memory.get(host)?.let { return it }
    if (host in missing) return null
    val file = File(File(cacheDir, "favicons"), "$host.png")
    val onDisk = runCatching { if (file.isFile) BitmapFactory.decodeFile(file.path) else null }.getOrNull()
    if (onDisk != null) { memory.put(host, onDisk); return onDisk }
    val bytes = runCatching {
        val c = URL("https://www.google.com/s2/favicons?domain=$host&sz=128").openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        try { if (c.responseCode == 200) c.inputStream.use { it.readBytes() } else null } finally { c.disconnect() }
    }.getOrNull()
    val bmp = bytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() }
    if (bmp == null) { missing.add(host); return null }
    runCatching { file.parentFile?.mkdirs(); file.writeBytes(bytes) }
    memory.put(host, bmp)
    return bmp
}

/** A steady colour for a text (kategorie or name), not too bright so white letters read in both themes. */
private fun fallbackColor(key: String): Color = Color.hsv((key.lowercase().hashCode().mod(360)).toFloat(), 0.45f, 0.55f)

/**
 * The favicon of [url]'s site in a circle. While it loads, on failure, without a url and in screenshot tests it shows
 * the first letter of [fallbackText] on a colour from [colorKey] (default: the text).
 */
@Composable
fun SiteLogo(url: String?, fallbackText: String, size: Dp, colorKey: String? = null, modifier: Modifier = Modifier) {
    val host = remember(url) { siteHost(url) }
    val cacheDir = LocalContext.current.applicationContext.cacheDir
    val bmp by produceState<Bitmap?>(host?.let { memory.get(it) }, host) {
        if (host != null && value == null && !isRobolectric()) value = withContext(Dispatchers.IO) { loadFavicon(cacheDir, host) }
    }
    val b = bmp
    if (b != null) Image(b.asImageBitmap(), null, modifier.size(size).clip(CircleShape).background(Color.White).padding(size / 6), contentScale = ContentScale.Fit)
    else Box(modifier.size(size).clip(CircleShape).background(fallbackColor(colorKey ?: fallbackText)), contentAlignment = Alignment.Center) {
        Text(fallbackText.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.42f).sp)
    }
}
