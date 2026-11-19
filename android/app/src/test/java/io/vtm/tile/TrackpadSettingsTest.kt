package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test

class TrackpadSettingsTest {
    private val image = "12345678-1234-1234-1234-123456789abc.png"
    private val markerImage = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee.png"

    @Test fun legacyMarkerDefaultsAndUnknownMarkerValuesDoNotResetCursor() {
        val old = TrackpadSettings.decode("""{"style":"BLACK_ARROW","size":150}""")
        assertEquals(TrackpadCursorStyle.BLACK_ARROW, old.cursorStyle)
        assertEquals(150, old.sizePercent); assertEquals(DragMarkerSettings(), old.dragMarker)
        val future = TrackpadSettings.decode("""{"style":"BLACK_ARROW","dragMarker":{"style":"FUTURE","size":103,"anchorX":-2,"anchorY":2}}""")
        assertEquals(TrackpadCursorStyle.BLACK_ARROW, future.cursorStyle)
        assertEquals(DragMarkerStyle.RING, future.dragMarker.style)
        assertEquals(105, future.dragMarker.sizePercent)
        assertEquals(0f, future.dragMarker.anchorX); assertEquals(1f, future.dragMarker.anchorY)
    }

    @Test fun allMarkerStylesRoundTripWithoutChangingCursorOrLosingEitherImage() {
        for (style in DragMarkerStyle.entries) {
            val value = TrackpadSettings(cursorStyle = TrackpadCursorStyle.CUSTOM, sizePercent = 155, image = image, hotspotX = .25f, hotspotY = .75f,
                dragMarker = DragMarkerSettings(style, 175, markerImage, .1f, .9f))
            assertEquals(value, TrackpadSettings.decode(value.encode()))
            assertEquals(setOf(image, markerImage), value.retainedImages)
            assertEquals(setOf(markerImage), value.copy(image = null).retainedImages)
            assertEquals(setOf(image), value.copy(dragMarker = value.dragMarker.copy(image = null)).retainedImages)
        }
    }

    @Test fun markerBoundsAndInvalidAnchorsUseSafeDefaults() {
        val invalid = DragMarkerSettings(sizePercent = Int.MIN_VALUE, image = "../cursor.png", anchorX = Float.NaN, anchorY = Float.POSITIVE_INFINITY).normalized()
        assertEquals(10, invalid.sizePercent); assertNull(invalid.image)
        assertEquals(.5f, invalid.anchorX); assertEquals(.5f, invalid.anchorY)
        assertEquals(200, invalid.copy(sizePercent = Int.MAX_VALUE).normalized().sizePercent)
    }

    @Test fun markerSizeAndImageAnchorAreIndependentOfCursorSize() {
        for (size in listOf(10, 15, 45, 50, 100, 200)) {
            val marker = DragMarkerSettings(DragMarkerStyle.CUSTOM, size, markerImage, .25f, .75f)
            val geometry = dragMarkerGeometry(marker, 2f, 200, 100)
            val extent = 24f * size / 100f
            assertEquals(extent, geometry.width, .001f); assertEquals(extent / 2, geometry.height, .001f)
            assertEquals(extent / 4, geometry.hotspotX, .001f)
            assertEquals(extent * .375f, geometry.hotspotY, .001f)
            val builtin = dragMarkerGeometry(marker.copy(style = DragMarkerStyle.RING), 2f)
            assertEquals(builtin.width / 2, builtin.hotspotX, .001f)
            assertEquals(dragMarkerGeometry(DragMarkerSettings(sizePercent = size), 2f), dragMarkerGeometry(marker, 2f))
        }
    }

    @Test fun markerGesturesUndoTogetherAndResetSizeKeepsItsStyleAndImage() {
        val cursor = TrackpadSettings(cursorStyle = TrackpadCursorStyle.BLACK_ARROW, sizePercent = 150, image = image)
        val history = SettingsDraftHistory(WorkspaceSettingsValue(trackpad = cursor))
        val custom = DragMarkerSettings(DragMarkerStyle.CUSTOM, 100, markerImage)
        history.edit { it.copy(trackpad = it.trackpad.copy(dragMarker = custom)) }
        val token = history.begin()
        history.preview(token) { it.copy(trackpad = it.trackpad.copy(dragMarker = custom.copy(sizePercent = 150))) }
        history.preview(token) { it.copy(trackpad = it.trackpad.copy(dragMarker = custom.copy(sizePercent = 200, anchorX = .25f))) }
        history.commit(token); history.undo(); assertEquals(custom, history.current.trackpad.dragMarker)
        history.redo(); assertEquals(200, history.current.trackpad.dragMarker.sizePercent)
        history.edit { it.copy(trackpad = it.trackpad.copy(dragMarker = it.trackpad.dragMarker.copy(sizePercent = 100))) }
        assertEquals(custom.copy(anchorX = .25f), history.current.trackpad.dragMarker)
        assertEquals(cursor, history.finish().trackpad.copy(dragMarker = DragMarkerSettings()))
        history.undo(); history.undo(); history.undo(); assertEquals(cursor, history.finish().trackpad)
    }

    @Test fun oldInvalidAndFutureSettingsKeepExistingBehavior() {
        assertEquals(DragMarkerStyle.RING, DragMarkerSettings().style)
        assertEquals(listOf(DragMarkerStyle.RING, DragMarkerStyle.CROSSHAIR, DragMarkerStyle.CUSTOM), DragMarkerStyle.entries.toList())
        for (raw in listOf(null, "", "broken", "{}", "{\"direction\":\"future\",\"style\":\"future\"}")) {
            assertEquals(TrackpadSettings(), TrackpadSettings.decode(raw))
        }
    }

    @Test fun everyStyleAndDirectionRoundTripsWithRetainedCustomImage() {
        for (style in TrackpadCursorStyle.entries) for (direction in TrackpadScrollDirection.entries) {
            val value = TrackpadSettings(direction, style, 155, image, .25f, .75f)
            assertEquals(value, TrackpadSettings.decode(value.encode()))
        }
    }

    @Test fun valuesAreBoundedAndImagesCannotAddressOtherFiles() {
        assertEquals(10, TrackpadSettings(sizePercent = Int.MIN_VALUE).normalized().sizePercent)
        assertEquals(200, TrackpadSettings(sizePercent = Int.MAX_VALUE).normalized().sizePercent)
        assertEquals(105, TrackpadSettings(sizePercent = 103).normalized().sizePercent)
        val value = TrackpadSettings(image = "../other.png", hotspotX = Float.NaN, hotspotY = Float.POSITIVE_INFINITY).normalized()
        assertNull(value.image); assertEquals(0f, value.hotspotX); assertEquals(0f, value.hotspotY)
        assertEquals(0f, value.copy(hotspotX = -2f).normalized().hotspotX)
        assertEquals(1f, value.copy(hotspotY = 2f).normalized().hotspotY)
    }

    @Test fun smallSizesRoundTripIndependentlyAndInvalidInputsStayBounded() {
        val cases = listOf(Int.MIN_VALUE to 10, -1 to 10, 0 to 10, 9 to 10, 10 to 10,
            12 to 10, 13 to 15, 15 to 15, 45 to 45, 48 to 50, 50 to 50,
            100 to 100, 200 to 200, 201 to 200, Int.MAX_VALUE to 200)
        for ((raw, expected) in cases) {
            val decoded = TrackpadSettings.decode("""{"size":$raw,"dragMarker":{"size":$raw}}""")
            assertEquals(expected, decoded.sizePercent); assertEquals(expected, decoded.dragMarker.sizePercent)
            val cursor = TrackpadSettings(cursorStyle = TrackpadCursorStyle.CUSTOM, sizePercent = raw,
                image = image, hotspotX = .25f, hotspotY = .75f,
                dragMarker = DragMarkerSettings(DragMarkerStyle.CUSTOM, 150, markerImage, .1f, .9f))
            assertEquals(cursor.copy(sizePercent = expected), TrackpadSettings.decode(cursor.encode()))
            val marker = cursor.copy(sizePercent = 150, dragMarker = cursor.dragMarker.copy(sizePercent = raw))
            assertEquals(marker.copy(dragMarker = marker.dragMarker.copy(sizePercent = expected)),
                TrackpadSettings.decode(marker.encode()))
        }
    }

    @Test fun customHotspotScalesWithFullImageIncludingTransparentMargins() {
        for (percent in listOf(10, 15, 45, 50, 100, 200)) {
            val value = TrackpadSettings(cursorStyle = TrackpadCursorStyle.CUSTOM, sizePercent = percent, image = image, hotspotX = .25f, hotspotY = .75f)
            val geometry = cursorGeometry(value, 2f, 200, 100)
            val expected = 42f * percent / 100
            assertEquals(expected, geometry.width, .001f)
            assertEquals(expected / 2, geometry.height, .001f)
            assertEquals(geometry.width * .25f, geometry.hotspotX, .001f)
            assertEquals(geometry.height * .75f, geometry.hotspotY, .001f)
        }
    }

    @Test fun crosshairUsesCenterAndMissingCustomImageFallsBackToArrowGeometry() {
        for (percent in listOf(10, 15, 45, 50, 100, 200)) {
            val value = TrackpadSettings(sizePercent = percent)
            val cross = cursorGeometry(value.copy(cursorStyle = TrackpadCursorStyle.CROSSHAIR), 1f)
            val extent = 21f * percent / 100f
            assertEquals(extent, cross.width, .001f); assertEquals(extent, cross.height, .001f)
            assertEquals(extent / 2, cross.hotspotX, .001f); assertEquals(extent / 2, cross.hotspotY, .001f)
            val arrow = cursorGeometry(value, 1f)
            assertEquals(extent * 14 / 21, arrow.width, .001f); assertEquals(extent, arrow.height, .001f)
            assertEquals(0f, arrow.hotspotX); assertEquals(0f, arrow.hotspotY)
            assertEquals(arrow, cursorGeometry(value.copy(cursorStyle = TrackpadCursorStyle.CUSTOM), 1f))
        }
    }

    @Test fun draftHistoryRetainsImagesAndGroupsSizeAndHotspotGestures() {
        val initial = WorkspaceSettingsValue(trackpad = TrackpadSettings(image = image))
        val history = SettingsDraftHistory(initial)
        history.edit { it.copy(trackpad = it.trackpad.copy(cursorStyle = TrackpadCursorStyle.CUSTOM, scrollDirection = TrackpadScrollDirection.TRADITIONAL)) }
        val token = history.begin()
        history.preview(token) { it.copy(trackpad = it.trackpad.copy(sizePercent = 150)) }
        history.preview(token) { it.copy(trackpad = it.trackpad.copy(sizePercent = 200, hotspotX = .5f, hotspotY = .5f)) }
        history.commit(token); history.undo()
        assertEquals(100, history.current.trackpad.sizePercent)
        assertEquals(image, history.current.trackpad.image)
        history.undo(); assertEquals(initial, history.finish())
        history.redo(); history.redo()
        assertEquals(200, history.finish().trackpad.sizePercent)
        assertEquals(.5f, history.finish().trackpad.hotspotX)
        history.edit { it.copy(trackpad = it.trackpad.copy(image = null, cursorStyle = TrackpadCursorStyle.WHITE_ARROW)) }
        history.undo(); assertEquals(image, history.current.trackpad.image)
        val cancelled = history.begin()
        history.preview(cancelled) { it.copy(trackpad = it.trackpad.copy(hotspotX = 1f)) }
        history.cancel(cancelled); assertEquals(.5f, history.current.trackpad.hotspotX)
    }
}
