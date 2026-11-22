package io.vtm.tile

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class SettingsStoreTest {
    @Test fun legacyFloatFontSizesNormalizeOnReadAndSaveWithoutChangingPreferenceType() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val prefix="codex-font-size-${java.util.UUID.randomUUID()}-"
        val isolated=object:ContextWrapper(context) {
            override fun getSharedPreferences(name:String,mode:Int)=super.getSharedPreferences(prefix+name,mode)
        }
        try {
            val store=WorkspaceSettingsStore(isolated)
            for((value,expected) in listOf(12.49f to 12f,13.56f to 14f,-1f to 8f,100f to 24f,
                Float.NaN to 12f,Float.POSITIVE_INFINITY to 12f,Float.NEGATIVE_INFINITY to 12f)) {
                store.preferences.edit().putFloat("font",value).commit()
                assertEquals(expected,store.load().font,0f)
                store.save(store.load().copy(font=value))
                assertEquals(expected,store.preferences.getFloat("font",0f),0f)
                assertEquals(expected,WorkspaceSettingsStore(isolated).load().font,0f)
            }
        } finally {
            context.deleteSharedPreferences(prefix+"appearance")
            context.deleteSharedPreferences(prefix+"shortcuts")
        }
    }

    @Test fun migratesLegacyLayoutAndCommitsTheWholePageInOnePreferenceEdit() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val prefix="codex-settings-${java.util.UUID.randomUUID()}-"
        val isolated=object:ContextWrapper(context) {
            override fun getSharedPreferences(name:String,mode:Int)=super.getSharedPreferences(prefix+name,mode)
        }
        try {
            val old=KeyLayout(rows=listOf(listOf("tab","enter")))
            isolated.getSharedPreferences("shortcuts",Context.MODE_PRIVATE).edit().putString("layout",old.encode()).commit()
            val store=WorkspaceSettingsStore(isolated)
            assertEquals(com.termux.view.AnchorMaskStyle.DEFAULT_COLOR,store.load().terminalAnchorMaskColor)
            assertEquals(75,store.load().terminalAnchorMaskTransparencyPercent)
            store.save(store.load().copy(terminalAnchorMaskColor=0x00112233,terminalAnchorMaskTransparencyPercent=-5))
            assertEquals(0xff112233.toInt(),WorkspaceSettingsStore(isolated).load().terminalAnchorMaskColor)
            assertEquals(0,WorkspaceSettingsStore(isolated).load().terminalAnchorMaskTransparencyPercent)
            store.preferences.edit().putInt("terminalAnchorMaskTransparencyPercent",110).putInt("terminalAnchorMaskColor",0x77123456).commit()
            assertEquals(100,store.load().terminalAnchorMaskTransparencyPercent)
            assertEquals(0xff123456.toInt(),store.load().terminalAnchorMaskColor)
            store.preferences.edit().remove("terminalAnchorMaskColor").remove("terminalAnchorMaskTransparencyPercent").commit()
            assertEquals(75,store.load().terminalAnchorMaskTransparencyPercent)
            assertEquals(com.termux.view.AnchorMaskStyle.DEFAULT_COLOR,store.load().terminalAnchorMaskColor)
            assertEquals(TerminalLongPressMode.DIRECT,store.load().terminalLongPressMode)
            store.save(store.load().copy(terminalLongPressMode=TerminalLongPressMode.ANCHORED))
            assertEquals(TerminalLongPressMode.ANCHORED,WorkspaceSettingsStore(isolated).load().terminalLongPressMode)
            store.preferences.edit().putString("terminalLongPressMode","invalid").commit()
            assertEquals(TerminalLongPressMode.DIRECT,store.load().terminalLongPressMode)
            store.preferences.edit().remove("terminalLongPressMode").commit()
            assertEquals(TerminalLongPressMode.DIRECT,store.load().terminalLongPressMode)
            assertEquals("",store.load().terminalSelectionExtraDelimiters)
            store.save(store.load().copy(terminalSelectionExtraDelimiters="/:😀\u3000"))
            assertEquals("/:😀\u3000",WorkspaceSettingsStore(isolated).load().terminalSelectionExtraDelimiters)
            store.preferences.edit().remove("terminalSelectionExtraDelimiters").commit()
            assertEquals("",store.load().terminalSelectionExtraDelimiters)
            store.preferences.edit().putInt("terminalMultiTapToleranceCells",5).commit()
            assertEquals(0,store.load().terminalMultiTapExpansionDp)
            store.save(store.load().copy(terminalMultiTapExpansionDp=3))
            assertEquals(3,WorkspaceSettingsStore(isolated).load().terminalMultiTapExpansionDp)
            store.preferences.edit().putInt("terminalMultiTapExpansionDp",99).commit()
            assertEquals(48,store.load().terminalMultiTapExpansionDp)
            store.save(store.load().copy(terminalMultiTapExpansionDp=-1))
            assertEquals(0,WorkspaceSettingsStore(isolated).load().terminalMultiTapExpansionDp)
            assertEquals(DEFAULT_LINE_HEIGHT,store.load().lineHeight)
            for(height in listOf(.1f,1.2f,1.8f,10f)) {
                store.save(store.load().copy(lineHeight=height))
                assertEquals(height,WorkspaceSettingsStore(isolated).load().lineHeight)
            }
            for(invalid in listOf(Float.NaN,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY)) {
                store.preferences.edit().putFloat("lineHeight",invalid).commit()
                assertEquals(DEFAULT_LINE_HEIGHT,store.load().lineHeight)
                store.save(store.load().copy(lineHeight=invalid))
                assertEquals(DEFAULT_LINE_HEIGHT,store.preferences.getFloat("lineHeight",0f))
            }
            for((invalid,expected) in listOf(-2f to .1f,11f to 10f)) {
                store.preferences.edit().putFloat("lineHeight",invalid).commit()
                assertEquals(expected,store.load().lineHeight)
                store.save(store.load().copy(lineHeight=invalid))
                assertEquals(expected,store.preferences.getFloat("lineHeight",0f))
            }
            store.save(store.load().copy(lineHeight=DEFAULT_LINE_HEIGHT))
            assertEquals(DEFAULT_LINE_HEIGHT,store.load().lineHeight)
            assertEquals(DEFAULT_LINE_HEIGHT,store.preferences.getFloat("lineHeight",0f))
            assertEquals(TrackpadSettings(),store.load().trackpad)
            val cursor=TrackpadSettings(TrackpadScrollDirection.TRADITIONAL,TrackpadCursorStyle.CUSTOM,10,"12345678-1234-1234-1234-123456789abc.png",.25f,.75f,
                DragMarkerSettings(DragMarkerStyle.CUSTOM,15,"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee.png",.1f,.9f))
            store.save(store.load().copy(trackpad=cursor))
            assertEquals(cursor,WorkspaceSettingsStore(isolated).load().trackpad)
            store.preferences.edit().putString("trackpad","broken").commit()
            assertEquals(TrackpadSettings(),store.load().trackpad)
            assertEquals(TerminalInputMode.DIRECT,store.load().terminalInputMode)
            store.save(store.load().copy(terminalInputMode=TerminalInputMode.TRACKPAD))
            assertEquals(TerminalInputMode.TRACKPAD,WorkspaceSettingsStore(isolated).load().terminalInputMode)
            store.preferences.edit().putString("terminalInputMode","future").commit()
            assertEquals(TerminalInputMode.DIRECT,store.load().terminalInputMode)
            assertFalse(store.load().keepScreenOn)
            store.save(store.load().copy(keepScreenOn=true))
            assertTrue(WorkspaceSettingsStore(isolated).load().keepScreenOn)
            store.save(store.load().copy(keepScreenOn=false))
            assertFalse(WorkspaceSettingsStore(isolated).load().keepScreenOn)
            assertFalse(store.load().keepAlive)
            store.save(store.load().copy(keepAlive=true))
            assertTrue(WorkspaceSettingsStore(isolated).load().keepAlive)
            store.save(store.load().copy(keepAlive=false))
            assertFalse(WorkspaceSettingsStore(isolated).load().keepAlive)
            assertFalse(store.load().terminalGestureDrag)
            store.save(store.load().copy(terminalGestureDrag=true))
            assertTrue(WorkspaceSettingsStore(isolated).load().terminalGestureDrag)
            store.save(store.load().copy(terminalGestureDrag=false))
            assertFalse(store.load().terminalFit)
            store.save(store.load().copy(terminalFit=true))
            assertTrue(WorkspaceSettingsStore(isolated).load().terminalFit)
            store.save(store.load().copy(terminalFit=false))
            assertFalse(WorkspaceSettingsStore(isolated).load().terminalFit)
            assertEquals(WorkspaceBackground(),store.load().background)
            store.preferences.edit().putString("backgroundImage","legacy.png").remove("backgroundDim").commit()
            assertEquals(0f,store.load().background.dim)
            store.save(store.load().copy(background=store.load().background.copy(dim=.65f)))
            assertEquals(.65f,WorkspaceSettingsStore(isolated).load().background.dim)
            store.preferences.edit().remove("backgroundImage").remove("backgroundDim").commit()
            assertEquals(.4f,store.load().background.dim)
            listOf(WorkspaceBackground(),WorkspaceBackground("color",0xFF123456.toInt()),WorkspaceBackground("image",image="test.png")).forEach{background->
                val value=WorkspaceSettingsValue(background=background)
                store.save(value)
                assertEquals(value,WorkspaceSettingsStore(isolated).load())
            }
            store.preferences.edit().remove("layout").commit()
            assertEquals(old,store.load().layout)
            val saved=WorkspaceSettingsValue("dark",20f,KeyLayout(rows=listOf(listOf("f12"))),18)
            val observed=mutableListOf<WorkspaceSettingsValue>()
            val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener{_,_->observed.add(store.load())}
            val instrumentation=InstrumentationRegistry.getInstrumentation()
            instrumentation.runOnMainSync {
                store.preferences.registerOnSharedPreferenceChangeListener(listener)
                store.save(saved)
                store.preferences.unregisterOnSharedPreferenceChangeListener(listener)
            }
            assertEquals(saved,store.load());assertTrue(observed.isNotEmpty());assertTrue(observed.all{it==saved})
            isolated.getSharedPreferences("shortcuts",0).edit().putString("layout",KeyLayout().encode()).commit()
            assertEquals(saved,store.load())
        } finally {
            context.deleteSharedPreferences(prefix+"appearance")
            context.deleteSharedPreferences(prefix+"shortcuts")
        }
    }
}
