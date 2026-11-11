package io.vtm.tile

import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Preview compositing only; no terminal session or native process is started. */
class BackgroundDimPreviewTest {
    @get:Rule val compose=createComposeRule()
    @Test fun blackMaskChangesImageStrengthAndRetainsDraftHistory() {
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val root=File(base.cacheDir,"dim-test-${UUID.randomUUID()}").apply{mkdirs()}
        val context=object:ContextWrapper(base){override fun getFilesDir()=root}
        try {
            val source=File(root,"source.png")
            Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888).let{bitmap->
                bitmap.eraseColor(android.graphics.Color.BLUE)
                source.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
                bitmap.recycle()
            }
            val id=WorkspaceBackgroundImages(context).import(Uri.fromFile(source))
            val history=SettingsDraftHistory(WorkspaceSettingsValue(background=WorkspaceBackground("image",image=id,dim=0f)))
            compose.setContent {
                CompositionLocalProvider(LocalContext provides context){MaterialTheme{Column(Modifier.verticalScroll(rememberScrollState())){WorkspaceTerminalAppearanceSettings(history,{})}}}
            }
            compose.waitUntil(5000){compose.onAllNodesWithTag("background-dim").fetchSemanticsNodes().isNotEmpty()}
            fun pixel()=compose.onNodeWithTag("terminal-preview").performScrollTo().captureToImage().toPixelMap()[4,70].toArgb()
            assertEquals(android.graphics.Color.BLUE,pixel())
            compose.runOnIdle{history.edit{it.copy(background=it.background.copy(dim=.4f))}}
            val middle=pixel() and 255
            assertTrue(middle in 150..156)
            compose.runOnIdle{history.edit{it.copy(background=it.background.copy(dim=1f))}}
            assertEquals(android.graphics.Color.BLACK,pixel())
            compose.runOnIdle{history.undo();assertEquals(.4f,history.current.background.dim)}
            compose.onNode(hasText("恢复默认") and hasAnyAncestor(hasTestTag("background-dim-row"))).performScrollTo().performClick()
            compose.runOnIdle{assertEquals(.4f,history.finish().background.dim)}
        } finally {root.deleteRecursively()}
    }
}
