@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package de.neuperti.studiostats.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp

/** Material "visibility off", "visibility" and "select all" (Apache 2.0): the core icon set has none of them. */
object SelectionIcons {
    private fun icon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(addPathNodes(path), fill = SolidColor(Color.Black)).build()

    val EyeOff: ImageVector by lazy {
        icon("eye_off", "M12,7c2.76,0 5,2.24 5,5 0,0.65 -0.13,1.26 -0.36,1.83l2.92,2.92c1.51,-1.26 2.7,-2.89 3.43,-4.75 -1.73,-4.39 -6,-7.5 -11,-7.5 -1.4,0 -2.74,0.25 -3.98,0.7l2.16,2.16C10.74,7.13 11.35,7 12,7zM2,4.27l2.28,2.28 0.46,0.46C3.08,8.3 1.78,10.02 1,12c1.73,4.39 6,7.5 11,7.5 1.55,0 3.03,-0.3 4.38,-0.84l0.42,0.42L19.73,22 21,20.73 3.27,3 2,4.27zM7.53,9.8l1.55,1.55c-0.05,0.21 -0.08,0.43 -0.08,0.65 0,1.66 1.34,3 3,3 0.22,0 0.44,-0.03 0.65,-0.08l1.55,1.55c-0.67,0.33 -1.41,0.53 -2.2,0.53 -2.76,0 -5,-2.24 -5,-5 0,-0.79 0.2,-1.53 0.53,-2.2zM11.84,9.02l3.15,3.15 0.02,-0.16c0,-1.66 -1.34,-3 -3,-3l-0.17,0.01z")
    }
    val Eye: ImageVector by lazy {
        icon("eye", "M12,4.5C7,4.5 2.73,7.61 1,12c1.73,4.39 6,7.5 11,7.5s9.27,-3.11 11,-7.5c-1.73,-4.39 -6,-7.5 -11,-7.5zM12,17c-2.76,0 -5,-2.24 -5,-5s2.24,-5 5,-5 5,2.24 5,5 -2.24,5 -5,5zM12,9c-1.66,0 -3,1.34 -3,3s1.34,3 3,3 3,-1.34 3,-3 -1.34,-3 -3,-3z")
    }
    val SelectAll: ImageVector by lazy {
        icon("select_all", "M3,5h2L5,3c-1.1,0 -2,0.9 -2,2zM3,13h2v-2L3,11v2zM7,21h2v-2L7,19v2zM3,9h2L5,7L3,7v2zM13,3h-2v2h2L13,3zM19,3v2h2c0,-1.1 -0.9,-2 -2,-2zM5,21v-2L3,19c0,1.1 0.9,2 2,2zM3,17h2v-2L3,15v2zM9,3L7,3v2h2L9,3zM11,21h2v-2h-2v2zM19,13h2v-2h-2v2zM19,21c1.1,0 2,-0.9 2,-2h-2v2zM19,9h2L21,7h-2v2zM19,17h2v-2h-2v2zM15,21h2v-2h-2v2zM15,5h2L17,3h-2v2zM7,17h10L17,7L7,7v10zM9,9h6v6L9,15L9,9z")
    }
}

/** What the selection bar needs: how many are selected and what its actions do. [restore] shows "unhide" instead of "hide". */
class SelectionBar(val count: Int, val onClose: () -> Unit, val onSelectAll: () -> Unit, val onAction: () -> Unit = {}, val restore: Boolean = false,
                   val actions: List<SelAction>? = null)

/** A labelled action of the selection bar; [actions] replace the default Hide/Unhide. */
class SelAction(val icon: ImageVector, val label: String, val onClick: () -> Unit, val enabled: Boolean = true)

/**
 * Replaces the bottom navigation while rows are selected, like Signal's chat selection on Android:
 * "N selected" above labelled actions Hide (or Unhide), Select all and Cancel. The top bar stays as it is.
 */
@Composable
fun SelectionBottomBar(bar: SelectionBar) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(top = 6.dp, bottom = 4.dp)) {
            Text("${bar.count} selected", Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Row(Modifier.fillMaxWidth().height(64.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                if (bar.actions != null) bar.actions.forEach { BarAction(it.icon, it.label, it.enabled && bar.count > 0, it.onClick) }
                else BarAction(if (bar.restore) SelectionIcons.Eye else SelectionIcons.EyeOff, if (bar.restore) "Unhide" else "Hide", bar.count > 0, bar.onAction)
                BarAction(SelectionIcons.SelectAll, "Select all", true, bar.onSelectAll)
                BarAction(Icons.Default.Close, "Cancel", true, bar.onClose)
            }
        }
    }
}

@Composable
private fun RowScope.BarAction(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).clickable(enabled = enabled, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(icon, null, Modifier.size(24.dp), tint = tint)
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1)
    }
}

/**
 * Tap and long-press of a selectable row. While [selecting], a tap toggles; otherwise it does [onOpen]. A long press toggles too
 * and gives a tick of haptic feedback when it starts the selection. A null [onOpen] makes the row inert outside selection mode.
 */
@Composable
fun Modifier.selectableRow(selecting: Boolean, onOpen: (() -> Unit)?, onToggle: () -> Unit): Modifier {
    val haptic = LocalHapticFeedback.current
    return combinedClickable(
        onClick = { if (selecting) onToggle() else onOpen?.invoke() },
        onLongClick = { if (!selecting) haptic.performHapticFeedback(HapticFeedbackType.LongPress); onToggle() },
    )
}

@Composable
fun selectableCardColors(selected: Boolean): CardColors =
    if (selected) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer) else CardDefaults.cardColors()

/** The check that slides in at the start of a selected row. */
@Composable
fun SelectedCheck(selected: Boolean) {
    AnimatedVisibility(selected, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
        Icon(Icons.Default.CheckCircle, "Selected", Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
    }
}
