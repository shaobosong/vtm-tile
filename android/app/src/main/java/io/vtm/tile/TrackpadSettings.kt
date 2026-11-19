package io.vtm.tile

import org.json.JSONObject
import kotlin.math.roundToInt

enum class TrackpadScrollDirection(val label: String) {
    NATURAL("自然"), TRADITIONAL("传统");
    fun wheel(button: Int) = if (this == TRADITIONAL && button in 64..67) button xor 1 else button
}

enum class TrackpadCursorStyle(val label: String) {
    WHITE_ARROW("白箭头"), BLACK_ARROW("黑箭头"), OUTLINE_ARROW("空心箭头"), CROSSHAIR("十字"), CUSTOM("自定义图片")
}

enum class DragMarkerStyle(val label: String) {
    RING("圆环"), CROSSHAIR("十字"), CUSTOM("自定义图片")
}

data class DragMarkerSettings(
    val style: DragMarkerStyle = DragMarkerStyle.RING,
    val sizePercent: Int = 100,
    val image: String? = null,
    val anchorX: Float = .5f,
    val anchorY: Float = .5f
) {
    fun normalized() = copy(
        sizePercent = (sizePercent.coerceIn(10, 200) / 5f).roundToInt() * 5,
        image = image?.takeIf { TrackpadSettings.CURSOR_IMAGE_ID.matches(it) },
        anchorX = if (anchorX.isFinite()) anchorX.coerceIn(0f, 1f) else .5f,
        anchorY = if (anchorY.isFinite()) anchorY.coerceIn(0f, 1f) else .5f
    )
    internal fun json(): JSONObject = normalized().let { value -> JSONObject()
        .put("style", value.style.name).put("size", value.sizePercent).put("image", value.image)
        .put("anchorX", value.anchorX).put("anchorY", value.anchorY) }

    companion object {
        internal fun decode(data: JSONObject?): DragMarkerSettings = if (data == null) DragMarkerSettings() else DragMarkerSettings(
            DragMarkerStyle.entries.firstOrNull { it.name == data.optString("style") } ?: DragMarkerStyle.RING,
            data.optInt("size", 100), data.optString("image").takeIf { it.isNotEmpty() },
            data.optDouble("anchorX", .5).toFloat(), data.optDouble("anchorY", .5).toFloat()
        ).normalized()
    }
}

data class TrackpadSettings(
    val scrollDirection: TrackpadScrollDirection = TrackpadScrollDirection.NATURAL,
    val cursorStyle: TrackpadCursorStyle = TrackpadCursorStyle.WHITE_ARROW,
    val sizePercent: Int = 100,
    val image: String? = null,
    val hotspotX: Float = 0f,
    val hotspotY: Float = 0f,
    val dragMarker: DragMarkerSettings = DragMarkerSettings()
) {
    val retainedImages get() = setOfNotNull(image, dragMarker.image)
    fun normalized() = copy(
        sizePercent = ((sizePercent.coerceIn(10, 200) / 5f).roundToInt() * 5),
        image = image?.takeIf { CURSOR_IMAGE_ID.matches(it) },
        hotspotX = hotspotX.let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f },
        hotspotY = hotspotY.let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f },
        dragMarker = dragMarker.normalized()
    )
    fun encode(): String = normalized().let { value -> JSONObject()
        .put("direction", value.scrollDirection.name).put("style", value.cursorStyle.name)
        .put("size", value.sizePercent).put("image", value.image)
        .put("hotspotX", value.hotspotX).put("hotspotY", value.hotspotY).put("dragMarker", value.dragMarker.json()).toString() }

    companion object {
        internal val CURSOR_IMAGE_ID = Regex("[a-f0-9-]{36}\\.png")
        fun decode(raw: String?): TrackpadSettings = runCatching {
            val data = JSONObject(raw ?: return TrackpadSettings())
            TrackpadSettings(
                TrackpadScrollDirection.entries.firstOrNull { it.name == data.optString("direction") } ?: TrackpadScrollDirection.NATURAL,
                TrackpadCursorStyle.entries.firstOrNull { it.name == data.optString("style") } ?: TrackpadCursorStyle.WHITE_ARROW,
                data.optInt("size", 100), data.optString("image").takeIf { it.isNotEmpty() },
                data.optDouble("hotspotX", 0.0).toFloat(), data.optDouble("hotspotY", 0.0).toFloat(),
                DragMarkerSettings.decode(data.optJSONObject("dragMarker"))
            ).normalized()
        }.getOrDefault(TrackpadSettings())
    }
}

internal fun dragMarkerGeometry(settings: DragMarkerSettings, density: Float, bitmapWidth: Int = 0, bitmapHeight: Int = 0): CursorGeometry {
    val value = settings.normalized()
    val extent = 12f * density * value.sizePercent / 100f
    if (value.style == DragMarkerStyle.CUSTOM && bitmapWidth > 0 && bitmapHeight > 0) {
        val ratio = extent / maxOf(bitmapWidth, bitmapHeight)
        val width = bitmapWidth * ratio; val height = bitmapHeight * ratio
        return CursorGeometry(width, height, width * value.anchorX, height * value.anchorY)
    }
    return CursorGeometry(extent, extent, extent / 2, extent / 2)
}

/** Drawing bounds relative to the true pointer; bitmap transparency is never cropped. */
internal data class CursorGeometry(val width: Float, val height: Float, val hotspotX: Float, val hotspotY: Float)

internal fun cursorGeometry(settings: TrackpadSettings, density: Float, bitmapWidth: Int = 0, bitmapHeight: Int = 0): CursorGeometry {
    val value = settings.normalized()
    val extent = 21f * density * value.sizePercent / 100f
    if (value.cursorStyle == TrackpadCursorStyle.CUSTOM && bitmapWidth > 0 && bitmapHeight > 0) {
        val ratio = extent / maxOf(bitmapWidth, bitmapHeight)
        val width = bitmapWidth * ratio; val height = bitmapHeight * ratio
        return CursorGeometry(width, height, value.hotspotX * width, value.hotspotY * height)
    }
    return if (value.cursorStyle == TrackpadCursorStyle.CROSSHAIR)
        CursorGeometry(extent, extent, extent / 2, extent / 2)
    else CursorGeometry(extent * 14 / 21, extent, 0f, 0f)
}
