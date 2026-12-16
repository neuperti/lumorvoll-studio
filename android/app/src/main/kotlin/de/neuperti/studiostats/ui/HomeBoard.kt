@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package de.neuperti.studiostats.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import de.neuperti.studiostats.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/** The Home board's settings, kept on this phone (keys as on the Mac). */
data class BoardSettings(
    val items: List<BoardItem> = DEFAULT_BOARD,
    val glass: Boolean = false,
    val background: BoardBackground = BoardBackground.Ambient,
    val blur: Float = 0f,
    val dim: Float = 0.25f,
    /** "YYYY-MM-DD|n": which Apply-next pick is shown today. */
    val apply: String? = null,
    /** Bumped when a new background image is chosen (reloads it). */
    val imageStamp: Long = 0,
)

object BoardPrefs {
    private var flow: MutableStateFlow<BoardSettings>? = null
    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("ui_prefs", Context.MODE_PRIVATE)

    fun state(ctx: Context): StateFlow<BoardSettings> = flow ?: MutableStateFlow(prefs(ctx).let { p ->
        BoardSettings(
            items = parseBoard(p.getString("home.widgets.v1", null)) ?: DEFAULT_BOARD,
            glass = p.getBoolean("home.widgets.glass", false),
            background = BoardBackground.of(p.getString("home.background", null)),
            blur = p.getFloat("home.background.blur", 0f), dim = p.getFloat("home.background.dim", 0.25f),
            apply = p.getString("home.applyNext", null), imageStamp = p.getLong("home.background.stamp", 0),
        )
    }).also { flow = it }

    fun update(ctx: Context, f: (BoardSettings) -> BoardSettings) {
        val next = f(state(ctx).value)
        (state(ctx) as MutableStateFlow).value = next
        prefs(ctx).edit()
            .putString("home.widgets.v1", next.items.toBoardJson()).putBoolean("home.widgets.glass", next.glass)
            .putString("home.background", next.background.key).putFloat("home.background.blur", next.blur).putFloat("home.background.dim", next.dim)
            .putString("home.applyNext", next.apply).putLong("home.background.stamp", next.imageStamp).apply()
    }

    /** Tests start from a clean state. */
    fun reset() { flow = null }

    fun imageFile(ctx: Context) = File(ctx.filesDir, "backgrounds/home.jpg")
}

/** The widget board of the Home tab: an iPad-style grid of widgets in four sizes, with an edit mode. */
@Composable
fun HomeBoard(data: HomeData, nav: BoardNav, loading: Boolean, onRefresh: () -> Unit, editing: Boolean, onEditing: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val settings by remember { BoardPrefs.state(ctx) }.collectAsState()
    var gallery by rememberSaveable { mutableStateOf(false) }
    var backgroundSheet by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        BoardBackdrop(settings)
        PullToRefreshBox(loading, onRefresh, Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val width = maxWidth - 32.dp
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .pointerInput(editing) { if (editing) detectTapGestures { onEditing(false) } }
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp + LocalBottomInset.current)) {
                    if (editing) EditBar(settings, onAdd = { gallery = true }, onBackground = { backgroundSheet = true }, onDone = { onEditing(false) })
                    else Hero(data, onEdit = { onEditing(true) })
                    Spacer(Modifier.height(14.dp))
                    BoardGridView(settings.items, data, settings.glass, width, editing, onEditing, nav,
                        onChange = { items -> BoardPrefs.update(ctx) { it.copy(items = items) } })
                }
            }
        }
    }
    if (gallery) ModalBottomSheet({ gallery = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        WidgetGallery(data, settings.glass) { k, s ->
            BoardPrefs.update(ctx) { it.copy(items = it.items + BoardItem(kind = k.id, size = s.key)) }
            gallery = false
        }
    }
    if (backgroundSheet) ModalBottomSheet({ backgroundSheet = false }) { BackgroundPicker(settings) }
}

@Composable
private fun Hero(d: HomeData, onEdit: () -> Unit) {
    val hour = d.now.atZone(d.zone).hour
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(greeting(hour), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(8.dp))
                Text(fmtDate(d.today), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Text("Long-press a widget to rearrange your Home", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onEdit) { Icon(Icons.Outlined.Edit, "Edit Home") }
    }
}

@Composable
private fun EditBar(s: BoardSettings, onAdd: () -> Unit, onBackground: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)).padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        TextButton(onAdd) { Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Add widget") }
        IconToggleButton(s.glass, { g -> BoardPrefs.update(ctx) { it.copy(glass = g) } }) {
            Icon(if (s.glass) Icons.Default.WaterDrop else Icons.Default.InvertColorsOff, if (s.glass) "Glass widgets on" else "Glass widgets off",
                tint = if (s.glass) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onBackground) { Icon(Icons.Default.Wallpaper, "Background") }
        Spacer(Modifier.weight(1f))
        Button(onDone, contentPadding = PaddingValues(horizontal = 18.dp)) { Text("Done") }
    }
}

private fun reduceMotion(ctx: Context) = runCatching { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)

@Composable
private fun BoardGridView(
    items: List<BoardItem>, data: HomeData, glass: Boolean, width: Dp, editing: Boolean, onEditing: (Boolean) -> Unit, nav: BoardNav, onChange: (List<BoardItem>) -> Unit,
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    // While dragging, the order lives here and is saved on drop.
    var live by remember { mutableStateOf<List<BoardItem>?>(null) }
    val order = live ?: items
    val g = boardGrid(width.value)
    val placed = packBoard(order, g.cols)
    val rows = placed.rows()
    val stepX = g.cellW + BOARD_GAP; val stepY = g.cellH + BOARD_GAP
    var dragId by remember { mutableStateOf<String?>(null) }
    var dragPos by remember { mutableStateOf(Offset.Zero) } // top-left of the dragged widget, in px

    // Time for the wiggle, read only inside graphicsLayer (no recomposition per frame).
    val clock = remember { mutableLongStateOf(0L) }
    val wiggle = editing && !reduceMotion(ctx)
    if (wiggle) LaunchedEffect(Unit) {
        val start = withInfiniteAnimationFrameNanos { it }
        while (true) withInfiniteAnimationFrameNanos { clock.longValue = it - start }
    }

    if (order.isEmpty()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Your Home is empty", style = MaterialTheme.typography.titleMedium)
            Text("Tap the pencil, then Add widget.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    Box(Modifier.width(width).height((rows * stepY - BOARD_GAP).coerceAtLeast(0f).dp)) {
        placed.filter { it.item.wkind != null }.forEach { p ->
            key(p.item.id) {
                val kind = p.item.wkind!!
                val w = p.w * g.cellW + (p.w - 1) * BOARD_GAP
                val h = p.h * g.cellH + (p.h - 1) * BOARD_GAP
                val spec = spring<Dp>(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
                val x by animateDpAsState((p.col * stepX).dp, spec, label = "x")
                val y by animateDpAsState((p.row * stepY).dp, spec, label = "y")
                val dragging = dragId == p.item.id
                val off = if (dragging) IntOffset(dragPos.x.roundToInt(), dragPos.y.roundToInt()) else with(density) { IntOffset(x.roundToPx(), y.roundToPx()) }
                Box(Modifier.offset { off }.size(w.dp, h.dp).zIndex(if (dragging) 1f else 0f)
                    .graphicsLayer {
                        rotationZ = if (wiggle && !dragging) wiggleAngle(p.item.id, clock.longValue / 1e9, w, h) else 0f
                        if (dragging) { scaleX = 1.03f; scaleY = 1.03f; alpha = 0.9f }
                    }
                    .pointerInput(p.item.id) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                onEditing(true); live = order; dragId = p.item.id
                                dragPos = with(density) { Offset((p.col * stepX).dp.toPx(), (p.row * stepY).dp.toPx()) }
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                dragPos += amount
                                val cur = live ?: order
                                val cx = with(density) { dragPos.x.toDp().value } + w / 2; val cy = with(density) { dragPos.y.toDp().value } + h / 2
                                val now = packBoard(cur, g.cols)
                                val over = now.firstOrNull { o -> o.item.id != p.item.id &&
                                    cx >= o.col * stepX && cx <= o.col * stepX + o.w * stepX && cy >= o.row * stepY && cy <= o.row * stepY + o.h * stepY }
                                if (over != null) {
                                    val from = cur.indexOfFirst { it.id == p.item.id }; val to = cur.indexOfFirst { it.id == over.item.id }
                                    if (from >= 0 && to >= 0 && from != to) live = cur.moved(from, to)
                                } else if (cy > now.rows() * stepY) {
                                    val from = cur.indexOfFirst { it.id == p.item.id }
                                    if (from >= 0 && from != cur.lastIndex) live = cur.moved(from, cur.lastIndex)
                                }
                            },
                            onDragEnd = { live?.let(onChange); live = null; dragId = null },
                            onDragCancel = { live?.let(onChange); live = null; dragId = null },
                        )
                    }
                    .testTag("widget:${kind.id}")) {
                    WidgetCard(kind, p.item.wsize.let { if (it == WSize.ExtraLarge && g.cols < 4) WSize.Large else it }, data, glass, g.low, nav, editing)
                    if (editing) {
                        // Swallow taps on the widget itself while editing.
                        Box(Modifier.matchParentSize().clickable(remember { MutableInteractionSource() }, null) {})
                        RemoveBadge(Modifier.align(Alignment.TopStart).offset((-6).dp, (-6).dp)) { onChange(order.filter { it.id != p.item.id }) }
                        if (kind.sizes.size > 1) SizeBadge(p.item.wsize, Modifier.align(Alignment.TopEnd).offset(6.dp, (-6).dp)) {
                            onChange(order.map { if (it.id == p.item.id) it.copy(size = kind.nextSize(it.wsize).key) else it })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoveBadge(modifier: Modifier, onClick: () -> Unit) =
    Box(modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
        .clickable(onClick = onClick).semantics { contentDescription = "Remove widget" }, contentAlignment = Alignment.Center) {
        Icon(Icons.Default.Remove, null, Modifier.size(16.dp))
    }

@Composable
private fun SizeBadge(size: WSize, modifier: Modifier, onClick: () -> Unit) =
    Box(modifier.height(26.dp).widthIn(min = 26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable(onClick = onClick)
        .semantics { contentDescription = "Size ${size.label}, tap to change" }.padding(horizontal = 7.dp), contentAlignment = Alignment.Center) {
        Text(size.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
    }

/** One widget: rounded card with a header (tinted icon circle, title, optional trailing text) and its content. */
@Composable
internal fun WidgetCard(kind: WKind, size: WSize, data: HomeData, glass: Boolean, low: Boolean, nav: BoardNav, editing: Boolean = false) {
    val shape = RoundedCornerShape(22.dp)
    val tint = boardTint(kind.tint)
    val alert = kind.alert(data)
    val dark = LocalDarkTheme.current
    val cs = MaterialTheme.colorScheme
    val bg = when {
        glass -> Modifier.background(Brush.verticalGradient(listOf(cs.surface.copy(alpha = if (dark) 0.42f else 0.55f), cs.surface.copy(alpha = if (dark) 0.28f else 0.38f))), shape)
            .border(BorderStroke(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.28f else 0.75f), Color.White.copy(alpha = 0.08f)))), shape)
        else -> Modifier.background(cs.surfaceContainerLow, shape).border(0.5.dp, cs.outlineVariant, shape)
    }
    val pad = if (size == WSize.Small) 14.dp else 16.dp
    Column(Modifier.fillMaxSize().clip(shape).then(bg)
        .then(if (alert) Modifier.background(cs.error.copy(alpha = 0.08f), shape).border(1.5.dp, cs.error, shape) else Modifier)
        .padding(pad)) {
        Row(Modifier.fillMaxWidth().clickable(enabled = !editing) { nav.section(kind.section) }, verticalAlignment = Alignment.CenterVertically) {
            val circle = if (size == WSize.Small) 22.dp else 28.dp
            Box(Modifier.size(circle).clip(CircleShape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(kind.icon(), null, Modifier.size(circle * 0.58f), tint = tint)
            }
            Spacer(Modifier.width(8.dp))
            Text(kind.title(size), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            kind.trailing(size, data)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = boardTint(BoardTint.Teal), maxLines = 1) }
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(4.dp))) { Column(Modifier.fillMaxSize()) { WidgetBody(kind, size, data, low, nav) } }
    }
}

// ---------- gallery ----------

/** "Add widget": every widget per group, with a live preview of each size and an Add button. */
@Composable
fun WidgetGallery(data: HomeData, glass: Boolean, onAdd: (WKind, WSize) -> Unit) {
    var group by rememberSaveable { mutableStateOf(BoardGroup.Stats) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Text("Add widget", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            BoardGroup.entries.forEachIndexed { i, gr ->
                SegmentedButton(group == gr, { group = gr }, SegmentedButtonDefaults.itemShape(i, BoardGroup.entries.size)) { Text(gr.title) }
            }
        }
        val scale = 0.5f
        WKind.entries.filter { it.group == group }.forEach { k ->
            Spacer(Modifier.height(18.dp))
            Text(k.title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                k.sizes.forEach { s ->
                    val w = 170.dp * s.w + 16.dp * (s.w - 1); val h = 170.dp * s.h + 16.dp * (s.h - 1)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(w * scale, h * scale)) {
                            Box(Modifier.requiredSize(w, h).graphicsLayer { scaleX = scale; scaleY = scale }) {
                                WidgetCard(k, s, data, glass, false, BoardNav(), editing = true)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        FilledTonalButton({ onAdd(k, s) }, contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.height(32.dp)) {
                            Text("Add ${s.label}", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

// ---------- background ----------

private fun hex(v: Long) = Color(0xFF000000 or v)

/** Mesh colours, row by row (Mac presets), dark then light. */
private val MESH: Map<BoardBackground, Pair<List<Long>, List<Long>>> = mapOf(
    BoardBackground.Teal to (listOf(0x0E4B4A, 0x123B3F, 0x5B2E56, 0x0D2F33, 0x0F5C57, 0x1A2E3A, 0x123B3F, 0x0B3A3C, 0x2A4F55).map { it.toLong() } to
        listOf(0xBFEDE8, 0xE8F3F1, 0xF6D2F0, 0xD7F2EE, 0x9FE3DC, 0xF1E6F0, 0xE8F3F1, 0xC9EEE9, 0xDDEFF5).map { it.toLong() }),
    BoardBackground.Night to (listOf(0x0B1026, 0x141B3D, 0x1D1240, 0x0E1530, 0x1B2550, 0x101330, 0x070A1A, 0x121A3A, 0x1A1036).map { it.toLong() } to
        listOf(0xD6DDF5, 0xE4E8F8, 0xE2DAF5, 0xDCE2F7, 0xC9D3F2, 0xE6E1F7, 0xD0D7F0, 0xDDE3F6, 0xD9D2F2).map { it.toLong() }),
    BoardBackground.Warm to (listOf(0x3A1F14, 0x2E1A1F, 0x4A2233, 0x33201A, 0x5A3218, 0x2C1A24, 0x241512, 0x3D2416, 0x3A1C2A).map { it.toLong() } to
        listOf(0xFFE3C7, 0xFFF1E3, 0xFFD9E4, 0xFFEBD6, 0xFFD3A8, 0xFFE6EC, 0xFFF4E8, 0xFFE0C2, 0xFFE9EF).map { it.toLong() }),
    BoardBackground.Soft to (listOf(0x23272E, 0x262A33, 0x2A2730, 0x22262B, 0x2B3036, 0x26252C, 0x1F2227, 0x272B31, 0x2A2830).map { it.toLong() } to
        listOf(0xF5F3FA, 0xFBFAFD, 0xF3F7FB, 0xF8F6FB, 0xEEF2F9, 0xFAF6F8, 0xF4F6FA, 0xFBF9F6, 0xF2F5F9).map { it.toLong() }),
)

/** A 3×3 mesh gradient, approximated with soft radial blobs at the nine points (middle point at 0.55, 0.45). */
@Composable
private fun Mesh(colors: List<Color>, modifier: Modifier) = Canvas(modifier) {
    drawRect(colors[4])
    val xs = listOf(0f, 0.55f, 1f); val ys = listOf(0f, 0.45f, 1f)
    val r = maxOf(size.width, size.height) * 0.62f
    for (i in listOf(0, 2, 6, 8, 1, 3, 5, 7, 4)) {
        val c = Offset(size.width * xs[i % 3], size.height * ys[i / 3])
        drawCircle(Brush.radialGradient(listOf(colors[i], colors[i].copy(alpha = 0f)), c, r), r, c)
    }
}

@Composable
private fun BoardBackdrop(s: BoardSettings) {
    val dark = LocalDarkTheme.current
    val cs = MaterialTheme.colorScheme
    when (s.background) {
        BoardBackground.Plain -> Box(Modifier.fillMaxSize().background(cs.surface))
        BoardBackground.Ambient -> Box(Modifier.fillMaxSize().background(cs.surface).background(Brush.radialGradient(
            listOf(boardTint(BoardTint.Teal).copy(alpha = if (dark) 0.10f else 0.07f), Color.Transparent), Offset(0f, 0f), 1400f)))
        BoardBackground.Image -> {
            val ctx = LocalContext.current
            val img by produceState<ImageBitmap?>(null, s.imageStamp) { value = withContext(Dispatchers.IO) { loadScaled(BoardPrefs.imageFile(ctx), 2400) } }
            Box(Modifier.fillMaxSize().background(cs.surface)) {
                img?.let { Image(it, null, Modifier.fillMaxSize().then(if (s.blur > 0 && Build.VERSION.SDK_INT >= 31) Modifier.blur(s.blur.dp) else Modifier), contentScale = ContentScale.Crop) }
                    ?: Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(boardTint(BoardTint.Teal).copy(alpha = 0.08f), Color.Transparent), Offset.Zero, 1400f)))
                Box(Modifier.fillMaxSize().background((if (dark) Color.Black else Color.White).copy(alpha = s.dim)))
                Box(Modifier.fillMaxWidth().fillMaxHeight(0.3f).heightIn(max = 220.dp).background(Brush.verticalGradient(listOf(cs.surface.copy(alpha = 0.45f), Color.Transparent))))
            }
        }
        else -> MESH[s.background]?.let { (d, l) -> Mesh((if (dark) d else l).map(::hex), Modifier.fillMaxSize()) }
    }
}

private fun loadScaled(f: File, max: Int): ImageBitmap? = runCatching {
    if (!f.exists()) return null
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(f.path, o)
    var sample = 1
    while (maxOf(o.outWidth, o.outHeight) / sample > max) sample *= 2
    BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}.getOrNull()

private fun copyImage(ctx: Context, uri: Uri): Boolean = runCatching {
    val f = BoardPrefs.imageFile(ctx); f.parentFile?.mkdirs()
    val tmp = File(f.parentFile, "home.tmp")
    ctx.contentResolver.openInputStream(uri)?.use { inp -> tmp.outputStream().use { inp.copyTo(it) } } ?: return false
    f.delete(); tmp.renameTo(f)
}.getOrDefault(false)

/** Background chooser: swatches, your own image, blur and dim for photos. */
@Composable
fun BackgroundPicker(s: BoardSettings) {
    val ctx = LocalContext.current
    val dark = LocalDarkTheme.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && copyImage(ctx, uri)) BoardPrefs.update(ctx) { it.copy(background = BoardBackground.Image, imageStamp = System.currentTimeMillis()) }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Text("Background", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), maxItemsInEachRow = 4) {
            BoardBackground.entries.filter { it != BoardBackground.Image || BoardPrefs.imageFile(ctx).exists() }.forEach { b ->
                val sel = s.background == b
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { BoardPrefs.update(ctx) { it.copy(background = b) } }) {
                    Box(Modifier.size(64.dp, 42.dp).clip(RoundedCornerShape(10.dp))
                        .border(if (sel) 2.dp else 0.5.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))) {
                        when (b) {
                            BoardBackground.Plain -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
                            BoardBackground.Ambient -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)
                                .background(Brush.radialGradient(listOf(boardTint(BoardTint.Teal).copy(alpha = 0.25f), Color.Transparent), Offset.Zero, 200f)))
                            BoardBackground.Image -> Icon(Icons.Default.Image, null, Modifier.align(Alignment.Center))
                            else -> MESH[b]?.let { (d, l) -> Mesh((if (dark) d else l).map(::hex), Modifier.fillMaxSize()) }
                        }
                    }
                    Text(b.label, style = MaterialTheme.typography.labelSmall, color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
            Icon(Icons.Default.AddPhotoAlternate, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Choose image…")
        }
        if (s.background == BoardBackground.Image) {
            Spacer(Modifier.height(12.dp))
            Text("Blur", style = MaterialTheme.typography.labelLarge)
            Slider(s.blur, { v -> BoardPrefs.update(ctx) { it.copy(blur = v) } }, valueRange = 0f..40f)
            Text("Dim", style = MaterialTheme.typography.labelLarge)
            Slider(s.dim, { v -> BoardPrefs.update(ctx) { it.copy(dim = v) } }, valueRange = 0f..0.7f)
            if (Build.VERSION.SDK_INT < 31) Text("Blur needs Android 12 or newer.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Glass widgets", style = MaterialTheme.typography.titleSmall)
                Text("See-through widgets, best over a photo or colour", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(s.glass, { g -> BoardPrefs.update(ctx) { it.copy(glass = g) } })
        }
    }
}
