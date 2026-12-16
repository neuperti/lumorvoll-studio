package de.neuperti.studiostats.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import java.net.URI

const val YOUTUBE_PACKAGE = "com.google.android.youtube"

/** Where a link goes. */
enum class LinkRoute { None, CustomTab, YoutubeApp, External }

private fun scheme(url: String) = runCatching { URI(url.trim()).scheme?.lowercase() }.getOrNull()

fun isYoutubeUrl(url: String): Boolean {
    val host = runCatching { URI(url.trim()).host?.lowercase() }.getOrNull() ?: return false
    return host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com")
}

/**
 * Decides how a link opens. http(s) links open in an in-app Custom Tab (the close button returns to the app, Chrome's cookies keep the
 * studios signed in); with [preferYoutubeApp] (the "open to like" action) a YouTube link goes to the YouTube app when it is installed;
 * without a Custom Tabs provider, and for other schemes, the external app handles it. Blank links go nowhere.
 */
fun linkRoute(url: String?, preferYoutubeApp: Boolean = false, youtubeAppInstalled: Boolean = false, customTabsAvailable: Boolean = true): LinkRoute {
    val u = url?.trim().orEmpty()
    if (u.isEmpty()) return LinkRoute.None
    val sch = scheme(u) ?: return LinkRoute.None
    if (sch != "http" && sch != "https") return LinkRoute.External
    if (preferYoutubeApp && youtubeAppInstalled && isYoutubeUrl(u)) return LinkRoute.YoutubeApp
    return if (customTabsAvailable) LinkRoute.CustomTab else LinkRoute.External
}

private fun Context.asActivityContext(): Boolean { var c: Context = this; while (c is ContextWrapper) { if (c is android.app.Activity) return true; c = c.baseContext }; return false }

private fun youtubeIntent(url: String) = Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())).setPackage(YOUTUBE_PACKAGE)

private fun youtubeInstalled(ctx: Context) = youtubeIntent("https://www.youtube.com/").resolveActivity(ctx.packageManager) != null

/**
 * The one place that opens links. [toolbarColor] (ARGB) and [dark] style the Custom Tab like the app. Never throws: when nothing can
 * handle the link it does nothing.
 */
fun openLink(context: Context, url: String?, preferYoutubeApp: Boolean = false, toolbarColor: Int? = null, dark: Boolean = false) {
    val route = linkRoute(url, preferYoutubeApp, youtubeAppInstalled = preferYoutubeApp && youtubeInstalled(context),
        customTabsAvailable = runCatching { CustomTabsClient.getPackageName(context, null) != null }.getOrDefault(false))
    val u = url?.trim().orEmpty()
    val newTask = if (context.asActivityContext()) 0 else Intent.FLAG_ACTIVITY_NEW_TASK
    try {
        when (route) {
            LinkRoute.None -> Unit
            LinkRoute.YoutubeApp -> context.startActivity(youtubeIntent(u).addFlags(newTask))
            LinkRoute.CustomTab -> {
                val b = CustomTabsIntent.Builder()
                    .setShareState(CustomTabsIntent.SHARE_STATE_ON)
                    .setShowTitle(true)
                    .setColorScheme(if (dark) CustomTabsIntent.COLOR_SCHEME_DARK else CustomTabsIntent.COLOR_SCHEME_LIGHT)
                if (toolbarColor != null) b.setDefaultColorSchemeParams(CustomTabColorSchemeParams.Builder().setToolbarColor(toolbarColor).build())
                val tab = b.build()
                tab.intent.addFlags(newTask)
                tab.launchUrl(context, Uri.parse(u))
            }
            LinkRoute.External -> context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(newTask))
        }
    } catch (e: ActivityNotFoundException) {
        // no app can show it
    } catch (e: SecurityException) {
    }
}

/** A link opener for composables, styled with the current theme. Use [preferYoutubeApp] for "open to like". */
@Composable
internal fun openUrl(preferYoutubeApp: Boolean = false): (String?) -> Unit {
    val ctx = LocalContext.current
    val bar = MaterialTheme.colorScheme.surface.toArgb()
    val dark = LocalDarkTheme.current
    return { u -> openLink(ctx, u, preferYoutubeApp, bar, dark) }
}
