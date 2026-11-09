package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test

class BackgroundColorTest {
    @Test fun hsvRoundTripsPresetAndRepresentativeColors() {
        val colors=backgroundPresets.map{it.second}+listOf(0xFFFF0000.toInt(),0xFF00FF00.toInt(),0xFF0000FF.toInt(),0xFFA82C91.toInt())
        colors.forEach{assertEquals(it,BackgroundHsv().withColor(it).color())}
        assertEquals(0xFFFF0000.toInt(),BackgroundHsv(360f,1f,1f).color())
    }
    @Test fun grayscaleAndBlackPreserveLastHueAndBlackPreservesSaturation() {
        val base=BackgroundHsv(240f,.7f,.5f)
        val black=base.withColor(0xFF000000.toInt())
        assertEquals(240f,black.hue);assertEquals(.7f,black.saturation)
        val gray=base.withColor(0xFF808080.toInt())
        assertEquals(240f,gray.hue);assertEquals(0f,gray.saturation)
        val edge=base.at(2f,0f)
        assertEquals(1f,edge.saturation);assertEquals(0f,edge.hue)
    }
    @Test fun dimDefaultsClampingAndGestureUndoAreStable() {
        assertEquals(.4f,WorkspaceBackground().dim)
        assertEquals(0f,WorkspaceBackground(dim=-1f).normalized().dim)
        assertEquals(1f,WorkspaceBackground(dim=2f).normalized().dim)
        assertEquals(.4f,WorkspaceBackground(dim=Float.NaN).normalized().dim)
        val h=SettingsDraftHistory(WorkspaceSettingsValue(background=WorkspaceBackground("image",image="test")))
        val token=h.begin()
        listOf(.1f,.3f,.7f).forEach{v->h.preview(token){it.copy(background=it.background.copy(dim=v))}}
        h.commit(token);h.undo();assertEquals(.4f,h.current.background.dim);assertFalse(h.canUndo)
        h.redo();assertEquals(.7f,h.finish().background.dim)
    }
}
