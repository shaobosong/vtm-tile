package io.vtm.tile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ServerHeaderTest {
    @get:Rule val compose=createComposeRule()
    @Test fun longChineseProfileNameFitsAndStillOpensDetails() {
        val name="生产工作区配置名称用于验证窄屏下长标题仍然可以点击查看连接详情"
        var profile by mutableStateOf<Profile?>(Profile(name,"2001:db8::1",2222,"alice",remotePin="dev-session"))
        var details=0
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(240.dp)) {
                    ServerHeader(profile,{details++}){TextButton(onClick={}){Text("更多")}}
                }
            }
        }
        compose.onNodeWithText(name).assertIsDisplayed().performClick()
        compose.onNodeWithText("更多").assertIsDisplayed()
        compose.onNodeWithTag("server-header").assertHeightIsEqualTo(48.dp)
        val layouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithTag("server-address",useUnmergedTree=true)
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult){it(layouts)}
        assertEquals(1,layouts.single().lineCount)
        assertTrue(layouts.single().isLineEllipsized(0))
        compose.runOnIdle {assertEquals(1,details);profile=null}
        compose.onNodeWithText("已连接").assertIsDisplayed()
    }
    @Test fun headerHasVisibleTextAndOpaqueThemeBackgroundAboveAndroidView() {
        var dark by mutableStateOf(false)
        var height by mutableStateOf(400.dp)
        var details=0
        compose.setContent {
            MaterialTheme(colorScheme=if(dark)darkColorScheme()else lightColorScheme()){
                Column(Modifier.width(320.dp).height(height)){
                    ServerHeader(Profile("test","server.example",2222,"alice",remotePin="dev-session"),{details++}){
                        IconButton(onClick={}){Text("⋮",color=MaterialTheme.colorScheme.onSurface)}
                    }
                    AndroidView(factory={TerminalView(it)},modifier=Modifier.weight(1f).fillMaxWidth().clipToBounds().testTag("remote-view"))
                    ShortcutBar(KeyLayout(),Modifiers(),{})
                }
            }
        }
        for(isDark in listOf(false,true))for(h in listOf(240,400)){
            compose.runOnIdle{dark=isDark;height=h.dp}
            compose.onNodeWithTag("server-header").assertHeightIsEqualTo(48.dp)
            compose.onNodeWithText("test").assertIsDisplayed().performClick()
            compose.onNodeWithText("alice@server.example:2222").assertDoesNotExist()
            val header=compose.onNodeWithTag("server-header").getUnclippedBoundsInRoot()
            assertTrue(compose.onNodeWithTag("remote-view").getUnclippedBoundsInRoot().top>=header.bottom)
            val pixels=compose.onNodeWithTag("server-header").captureToImage().toPixelMap()
            val background=pixels[0,0]
            assertEquals(1f,background.alpha)
            assertEquals((if(isDark)darkColorScheme()else lightColorScheme()).surfaceContainer,background)
            val text=compose.onNodeWithTag("server-address",useUnmergedTree=true).captureToImage().toPixelMap()
            assertTrue((0 until text.width).any{x->(0 until text.height).any{y->text[x,y]!=background}})
        }
        compose.runOnIdle{assertEquals(4,details)}
    }
}
