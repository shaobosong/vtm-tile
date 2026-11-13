package io.vtm.tile

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import kotlin.math.roundToInt
import kotlin.math.ceil

private enum class TrackpadImageTarget { CURSOR, MARKER }

/** Remains composed in direct mode so images used by undo history survive until page dismissal. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun WorkspaceTrackpadSettings(history: SettingsDraftHistory, onLoading: (Boolean) -> Unit) {
    val context = LocalContext.current
    val images = remember { TrackpadCursorImages(context) }
    val scope = rememberCoroutineScope()
    val settings = history.current.trackpad
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var markerBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loading by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var readingMarker by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var editTarget by remember { mutableStateOf<TrackpadImageTarget?>(null) }
    var importTarget by remember { mutableStateOf(TrackpadImageTarget.CURSOR) }
    var previewDrag by remember { mutableStateOf(false) }
    LaunchedEffect(settings.image) {
        bitmap = null; reading = settings.image != null
        try { bitmap = withContext(Dispatchers.IO) { images.load(settings.image) } }
        finally { reading = false }
    }
    LaunchedEffect(settings.dragMarker.image) {
        markerBitmap = null; readingMarker = settings.dragMarker.image != null
        try { markerBitmap = withContext(Dispatchers.IO) { images.load(settings.dragMarker.image) } }
        finally { readingMarker = false }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !loading) scope.launch {
            val target = importTarget
            loading = true; onLoading(true); error = null
            val before = history.current
            val transaction = history.activeTransaction
            var imported: String? = null
            var accepted = false
            try {
                // Retain ownership of the ID even when cancellation happens during IO.
                withContext(Dispatchers.IO) { imported = images.import(uri) }
                if (history.current === before && history.activeTransaction == transaction) {
                    history.edit { if (target == TrackpadImageTarget.CURSOR)
                        it.copy(trackpad = it.trackpad.copy(cursorStyle = TrackpadCursorStyle.CUSTOM, image = imported, hotspotX = 0f, hotspotY = 0f))
                        else it.copy(trackpad = it.trackpad.copy(dragMarker = it.trackpad.dragMarker.copy(style = DragMarkerStyle.CUSTOM, image = imported, anchorX = .5f, anchorY = .5f))) }
                    accepted = true
                } else error = "设置已改变，未应用导入图片，请重新导入"
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { error = if (failure is IllegalArgumentException) failure.message else "图片读取失败，请重新选择" }
            finally {
                loading = false; onLoading(false)
                if (!accepted) withContext(NonCancellable + Dispatchers.IO) { images.delete(imported) }
            }
        }
    }
    DisposableEffect(images) {
        onDispose { images.prune(WorkspaceSettingsStore(context).load().trackpad.retainedImages) }
    }
    if (history.current.terminalInputMode != TerminalInputMode.TRACKPAD) return
    Column(Modifier.fillMaxWidth().testTag("trackpad-settings"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("双指滚动方向", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TrackpadScrollDirection.entries.forEach { direction ->
                FilterChip(settings.scrollDirection == direction, {
                    history.edit { it.copy(trackpad = it.trackpad.copy(scrollDirection = direction)) }
                }, label = { Text(direction.label) }, modifier = Modifier.testTag("trackpad-direction-${direction.name}"))
            }
        }
        Text(if (settings.scrollDirection == TrackpadScrollDirection.NATURAL) "手指上滑向下浏览，左滑向右浏览" else "手指上滑向上浏览，左滑向左浏览", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("光标样式", style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("trackpad-cursor-style-title"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TrackpadCursorStyle.entries.filter { it != TrackpadCursorStyle.CUSTOM || settings.image != null }.forEach { style ->
                FilterChip(settings.cursorStyle == style, {
                    history.edit { it.copy(trackpad = it.trackpad.copy(cursorStyle = style)) }
                }, enabled = !loading, label = { Text(style.label) }, modifier = Modifier.testTag("trackpad-style-${style.name}"))
            }
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { importTarget = TrackpadImageTarget.CURSOR; picker.launch(arrayOf("image/png", "image/webp", "image/jpeg")) }, enabled = !loading, modifier = Modifier.testTag("trackpad-cursor-import")) {
                Text(if (loading && importTarget == TrackpadImageTarget.CURSOR) "正在导入…" else "导入光标图标")
            }
            if (settings.image != null) {
                TextButton(onClick = { editTarget = TrackpadImageTarget.CURSOR }, enabled = !loading && bitmap != null, modifier = Modifier.testTag("trackpad-hotspot-edit")) { Text("设置热点") }
                TextButton(onClick = {
                    history.edit { it.copy(trackpad = it.trackpad.copy(image = null, hotspotX = 0f, hotspotY = 0f,
                        cursorStyle = if (it.trackpad.cursorStyle == TrackpadCursorStyle.CUSTOM) TrackpadCursorStyle.WHITE_ARROW else it.trackpad.cursorStyle)) }
                    error = null
                }, enabled = !loading, modifier = Modifier.testTag("trackpad-cursor-remove")) { Text("移除图片") }
            }
        }
        if (settings.cursorStyle == TrackpadCursorStyle.CUSTOM && (settings.image == null || reading || bitmap == null)) {
            Text(when { settings.image == null -> "请选择 PNG、WebP 或 JPEG 图片，最大 10 MiB"
                reading -> "正在读取光标图片…"
                else -> "图片不可用，当前使用白箭头，请重新导入" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("拖拽热点标记样式", style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("trackpad-marker-style-title"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DragMarkerStyle.entries.filter { it != DragMarkerStyle.CUSTOM || settings.dragMarker.image != null }.forEach { style ->
                FilterChip(settings.dragMarker.style == style, {
                    history.edit { it.copy(trackpad = it.trackpad.copy(dragMarker = it.trackpad.dragMarker.copy(style = style))) }
                }, enabled = !loading, label = { Text(style.label) }, modifier = Modifier.testTag("trackpad-marker-style-${style.name}"))
            }
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { importTarget = TrackpadImageTarget.MARKER; picker.launch(arrayOf("image/png", "image/webp", "image/jpeg")) }, enabled = !loading, modifier = Modifier.testTag("trackpad-marker-import")) {
                Text(if (loading && importTarget == TrackpadImageTarget.MARKER) "正在导入…" else "导入标记图片")
            }
            if (settings.dragMarker.image != null) {
                TextButton(onClick = { editTarget = TrackpadImageTarget.MARKER }, enabled = !loading && markerBitmap != null, modifier = Modifier.testTag("trackpad-marker-anchor-edit")) { Text("设置对齐点") }
                TextButton(onClick = {
                    history.edit { it.copy(trackpad = it.trackpad.copy(dragMarker = it.trackpad.dragMarker.copy(image = null, anchorX = .5f, anchorY = .5f,
                        style = if (it.trackpad.dragMarker.style == DragMarkerStyle.CUSTOM) DragMarkerStyle.RING else it.trackpad.dragMarker.style))) }
                    error = null
                }, enabled = !loading, modifier = Modifier.testTag("trackpad-marker-remove")) { Text("移除标记图片") }
            }
        }
        if (settings.dragMarker.style == DragMarkerStyle.CUSTOM && (settings.dragMarker.image == null || readingMarker || markerBitmap == null)) {
            Text(when { settings.dragMarker.image == null -> "请选择 PNG、WebP 或 JPEG 图片，最大 10 MiB"
                readingMarker -> "正在读取标记图片…"
                else -> "图片不可用，当前使用圆环，请重新导入" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TrackpadCursorPreview(settings, bitmap, previewDrag, markerBitmap)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("拖拽状态预览", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(previewDrag, { previewDrag = it }, Modifier.testTag("trackpad-drag-preview"))
        }
        SettingsSliderHeader("光标大小", "${settings.sizePercent}%", {
            history.edit { it.copy(trackpad = it.trackpad.copy(sizePercent = 100)) }
        }, Modifier.testTag("trackpad-size-row"))
        SettingsDraftSlider(history, settings.sizePercent.toFloat(), { draft, value ->
            draft.copy(trackpad = draft.trackpad.copy(sizePercent = (value / 5f).roundToInt() * 5))
        }, 50f..200f, 29, Modifier.fillMaxWidth().testTag("trackpad-size-slider"))
        SettingsSliderHeader("标记大小", "${settings.dragMarker.sizePercent}%", {
            history.edit { it.copy(trackpad = it.trackpad.copy(dragMarker = it.trackpad.dragMarker.copy(sizePercent = 100))) }
        }, Modifier.testTag("trackpad-marker-size-row"))
        SettingsDraftSlider(history, settings.dragMarker.sizePercent.toFloat(), { draft, value ->
            draft.copy(trackpad = draft.trackpad.copy(dragMarker = draft.trackpad.dragMarker.copy(sizePercent = (value / 5f).roundToInt() * 5)))
        }, 50f..200f, 29, Modifier.fillMaxWidth().testTag("trackpad-marker-size-slider"))
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
    val editingBitmap = if (editTarget == TrackpadImageTarget.MARKER) markerBitmap else bitmap
    if (editTarget != null && editingBitmap != null) TrackpadHotspotDialog(history, editingBitmap, editTarget!!) { editTarget = null }
}

@Composable internal fun TrackpadCursorPreview(settings: TrackpadSettings, bitmap: Bitmap?, dragging: Boolean, markerBitmap: Bitmap? = null) {
    val renderer = remember { TrackpadCursorRenderer() }
    Canvas(Modifier.fillMaxWidth().height(96.dp).clipToBounds().testTag("trackpad-cursor-preview").semantics { contentDescription = "光标预览" }) {
        checkerboard()
        drawIntoCanvas { renderer.draw(it.nativeCanvas, size.width / 2, size.height / 2, density, settings, bitmap, dragging, markerBitmap) }
    }
}

/** Opaque and bounded, including partial tiles at the right and bottom edges. */
internal fun DrawScope.checkerboard() {
    val unit = 12.dp.toPx()
    drawRect(Color(0xFFE0E0E0))
    val rows = ceil(size.height / unit).toInt()
    val columns = ceil(size.width / unit).toInt()
    for (row in 0 until rows) for (column in 0 until columns) {
        if ((row + column) % 2 == 0) {
            val left = column * unit; val top = row * unit
            drawRect(Color(0xFFAAAAAA), Offset(left, top),
                androidx.compose.ui.geometry.Size(minOf(unit, size.width - left), minOf(unit, size.height - top)))
        }
    }
}

private fun imageRect(width: Float, height: Float, bitmap: Bitmap): RectF {
    val ratio = minOf(width / bitmap.width, height / bitmap.height)
    val w = bitmap.width * ratio; val h = bitmap.height * ratio
    return RectF((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2)
}

private fun imageAlignment(draft: SettingsDraftSnapshot, target: TrackpadImageTarget, x: Float, y: Float): SettingsDraftSnapshot =
    if (target == TrackpadImageTarget.MARKER) draft.copy(trackpad = draft.trackpad.copy(dragMarker = draft.trackpad.dragMarker.copy(anchorX = x, anchorY = y)))
    else draft.copy(trackpad = draft.trackpad.copy(hotspotX = x, hotspotY = y))

@Composable private fun TrackpadHotspotDialog(history: SettingsDraftHistory, bitmap: Bitmap, target: TrackpadImageTarget, onDismiss: () -> Unit) {
    val current = history.current.trackpad
    val marker = target == TrackpadImageTarget.MARKER
    val prefix = if (marker) "trackpad-marker-anchor" else "trackpad-hotspot"
    val anchorX = if (marker) current.dragMarker.anchorX else current.hotspotX
    val anchorY = if (marker) current.dragMarker.anchorY else current.hotspotY
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (marker) "设置标记对齐点" else "设置光标热点") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (marker) "点选或拖动标记，设置图片上与真实鼠标热点对齐的位置" else "点选或拖动标记，设置图片上真正对应点击的位置", style = MaterialTheme.typography.bodySmall)
            Canvas(Modifier.fillMaxWidth().height(240.dp).clipToBounds().testTag("$prefix-canvas")
                .pointerInput(bitmap, history, target) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val rect = imageRect(size.width.toFloat(), size.height.toFloat(), bitmap)
                        if (!rect.contains(down.position.x, down.position.y)) return@awaitEachGesture
                        val token = history.begin()
                        fun update(position: Offset) {
                            history.preview(token) { imageAlignment(it, target,
                                ((position.x - rect.left) / rect.width()).coerceIn(0f, 1f),
                                ((position.y - rect.top) / rect.height()).coerceIn(0f, 1f)) }
                        }
                        var released = false
                        try {
                            down.consume(); update(down.position)
                            while (history.isActive(token)) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (event.changes.count { it.pressed } > 1) break
                                if (!change.pressed) { released = true; break }
                                change.consume(); update(change.position)
                            }
                        } finally { if (released) history.commit(token) else history.cancel(token) }
                    }
                }) {
                checkerboard()
                val rect = imageRect(size.width, size.height, bitmap)
                drawIntoCanvas { it.nativeCanvas.drawBitmap(bitmap, null, rect, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }
                val point = Offset(rect.left + anchorX * rect.width(), rect.top + anchorY * rect.height())
                drawCircle(Color.Black, 7.dp.toPx(), point, style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
                drawCircle(Color.White, 7.dp.toPx(), point, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                drawLine(Color.Black, point - Offset(10.dp.toPx(), 0f), point + Offset(10.dp.toPx(), 0f), 3.dp.toPx())
                drawLine(Color.White, point - Offset(10.dp.toPx(), 0f), point + Offset(10.dp.toPx(), 0f), 1.dp.toPx())
                drawLine(Color.Black, point - Offset(0f, 10.dp.toPx()), point + Offset(0f, 10.dp.toPx()), 3.dp.toPx())
                drawLine(Color.White, point - Offset(0f, 10.dp.toPx()), point + Offset(0f, 10.dp.toPx()), 1.dp.toPx())
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { history.edit { imageAlignment(it, target, 0f, 0f) } }, modifier = Modifier.testTag("$prefix-top-left")) { Text("左上角") }
                TextButton(onClick = { history.edit { imageAlignment(it, target, .5f, .5f) } }, modifier = Modifier.testTag("$prefix-center")) { Text("中心") }
            }
            Text("水平 ${(anchorX * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
            SettingsDraftSlider(history, anchorX, { draft, x -> imageAlignment(draft, target, x, if (marker) draft.trackpad.dragMarker.anchorY else draft.trackpad.hotspotY) }, 0f..1f, 0, Modifier.testTag("$prefix-x"))
            Text("垂直 ${(anchorY * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
            SettingsDraftSlider(history, anchorY, { draft, y -> imageAlignment(draft, target, if (marker) draft.trackpad.dragMarker.anchorX else draft.trackpad.hotspotX, y) }, 0f..1f, 0, Modifier.testTag("$prefix-y"))
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } })
}
