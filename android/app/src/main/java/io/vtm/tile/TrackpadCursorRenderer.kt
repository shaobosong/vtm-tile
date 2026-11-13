package io.vtm.tile

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.graphics.withSave

/** Shared by the workspace and settings; all drawing is anchored at the true hotspot. */
internal class TrackpadCursorRenderer {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val arrow = Path().apply {
        moveTo(0f, 0f); lineTo(0f, 18f); lineTo(4.5f, 13.5f)
        lineTo(8f, 21f); lineTo(11f, 19.5f); lineTo(7.5f, 12f); lineTo(14f, 12f); close()
    }

    fun draw(canvas: Canvas, x: Float, y: Float, density: Float, settings: TrackpadSettings, bitmap: Bitmap?, dragging: Boolean, markerBitmap: Bitmap? = null) {
        if (dragging) drawDragMarker(canvas, x, y, density, settings.dragMarker, markerBitmap)
        val geometry = cursorGeometry(settings, density, bitmap?.width ?: 0, bitmap?.height ?: 0)
        canvas.withSave {
            translate(x - geometry.hotspotX, y - geometry.hotspotY)
            if (settings.cursorStyle == TrackpadCursorStyle.CUSTOM && bitmap != null) {
                paint.color = Color.WHITE; paint.style = Paint.Style.FILL
                drawBitmap(bitmap, null, RectF(0f, 0f, geometry.width, geometry.height), paint)
            } else if (settings.cursorStyle == TrackpadCursorStyle.CROSSHAIR) {
                paint.style = Paint.Style.STROKE
                for ((color, width) in listOf(Color.BLACK to 3f, Color.WHITE to 1.2f)) {
                    paint.color = color; paint.strokeWidth = width * density
                    drawLine(geometry.width / 2, 0f, geometry.width / 2, geometry.height, paint)
                    drawLine(0f, geometry.height / 2, geometry.width, geometry.height / 2, paint)
                }
            } else {
                scale(geometry.height / 21f, geometry.height / 21f)
                val black = settings.cursorStyle == TrackpadCursorStyle.BLACK_ARROW
                paint.color = if (black) Color.WHITE else Color.BLACK
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f; paint.strokeJoin = Paint.Join.ROUND
                drawPath(arrow, paint)
                paint.color = if (black) Color.BLACK else Color.WHITE
                if (settings.cursorStyle == TrackpadCursorStyle.OUTLINE_ARROW) {
                    paint.style = Paint.Style.STROKE; paint.strokeWidth = .8f
                } else paint.style = Paint.Style.FILL
                drawPath(arrow, paint)
            }
        }
    }

    private fun drawDragMarker(canvas: Canvas, x: Float, y: Float, density: Float, settings: DragMarkerSettings, bitmap: Bitmap?) {
        val value = settings.normalized()
        val geometry = dragMarkerGeometry(value, density, bitmap?.width ?: 0, bitmap?.height ?: 0)
        canvas.withSave {
            if (value.style == DragMarkerStyle.CUSTOM && bitmap != null) {
                paint.style = Paint.Style.FILL; paint.color = Color.WHITE
                drawBitmap(bitmap, null, RectF(x - geometry.hotspotX, y - geometry.hotspotY,
                    x - geometry.hotspotX + geometry.width, y - geometry.hotspotY + geometry.height), paint)
                return@withSave
            }
            translate(x, y)
            val scale = density * value.sizePercent / 100f
            scale(scale, scale)
            val style = if (value.style == DragMarkerStyle.CUSTOM) DragMarkerStyle.RING else value.style
            if (style == DragMarkerStyle.RING) {
                paint.style = Paint.Style.STROKE; paint.color = Color.BLACK; paint.strokeWidth = 3f
                drawCircle(0f, 0f, 6f, paint)
                paint.color = Color.WHITE; paint.strokeWidth = 1.2f
                drawCircle(0f, 0f, 6f, paint)
            }
            if (style == DragMarkerStyle.CROSSHAIR) {
                paint.style = Paint.Style.STROKE
                for ((color, width) in listOf(Color.BLACK to 3f, Color.WHITE to 1.2f)) {
                    paint.color = color; paint.strokeWidth = width
                    drawLine(-6f, 0f, 6f, 0f, paint); drawLine(0f, -6f, 0f, 6f, paint)
                }
            }
        }
    }
}
