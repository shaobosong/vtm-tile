package io.vtm.tile

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.toPixelMap
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*

/** Editor-only tests: never start or terminate a workspace process. */
class LocalProfileUiTest {
    @get:Rule val compose=createComposeRule()
    @Test fun profileMenusUseEditToRenameAndPersistCardName() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val root=File(context.cacheDir,"profile-menu-"+UUID.randomUUID())
        try {
            val store=LocalProfileStore(root)
            val profile=LocalProfile(name="我的服务器",host="example.test",user="test")
            store.save(profile)
            val names=store.load().items.map{it.name}
            compose.setContent {MaterialTheme {
                Column {LocalProfilesPanel(store,true,null,{error("UI test must not launch a process")})}
            }}
            names.forEach{name->
                compose.onNodeWithContentDescription("管理配置集 $name").performClick()
                compose.onNodeWithText("重命名").assertDoesNotExist()
                compose.onNodeWithText("复制").assertIsDisplayed()
                compose.onNodeWithText("删除").assertIsDisplayed()
                compose.onNodeWithText("编辑").performClick()
                compose.onNodeWithTag("local-profile-name").assertTextEquals(name)
                compose.onNodeWithText("取消").performClick()
            }
            compose.onNodeWithContentDescription("管理配置集 ${profile.name}").performClick()
            compose.onNodeWithText("编辑").performClick()
            compose.onNodeWithTag("local-profile-name").performTextReplacement("生产工作区")
            compose.onNodeWithTag("local-profile-save").performClick()
            compose.onNodeWithText("生产工作区").assertIsDisplayed()
            compose.runOnIdle{assertEquals("生产工作区",store.load().items.single{it.id==profile.id}.name)}
        } finally {
            File(root,"profiles.json").delete();File(root,"profiles.tmp").delete();root.delete()
        }
    }
    @Test fun cancelDoesNotSaveDraft() {
        var saved:LocalProfile?=null;var dismissed=false
        compose.setContent {MaterialTheme{LocalProfileEditor(LocalProfile.default().copy(host="example.test",user="test",remoteVtmPath="/opt/saved/vtm-tile"),{dismissed=true},{saved=it;null})}}
        compose.onNodeWithText("返回").assertDoesNotExist()
        compose.onNodeWithTag("local-profile-name").performTextReplacement("新名称")
        compose.onNodeWithTag("local-profile-advanced").performScrollTo().performClick()
        compose.onNodeWithTag("local-profile-remote-vtm-path").performScrollTo().performTextReplacement("/opt/unsaved/vtm-tile")
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("放弃修改").performClick()
        compose.runOnIdle{assertTrue(dismissed);assertNull(saved)}
    }
    @Test fun remoteExecutablePathSavesReopensAndClearsBackToTheDefault() = remotePathRoundTrip("/opt/中文 VTM/O'Reilly/vtm-tile")
    @Test fun windowsDrivePathSavesReopensAndClears() = remotePathRoundTrip("C:\\Program Files\\中文 O'Reilly\\vtm-tile.exe")
    @Test fun windowsUncPathSavesReopensAndClears() = remotePathRoundTrip("\\\\server\\share name\\中文\\vtm-tile.exe")
    private fun remotePathRoundTrip(executable:String) {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val root=File(context.cacheDir,"profile-path-"+UUID.randomUUID())
        try {
            val store=LocalProfileStore(root)
            var initial by mutableStateOf(LocalProfile(host="target.test",user="target",remotePin="codex-test-ui-only"))
            var open by mutableStateOf(true)
            store.save(initial)
            compose.setContent {MaterialTheme{
                if(open)LocalProfileEditor(initial,{open=false},{store.save(it);open=false;null},store=store)
            }}
            compose.onNodeWithTag("local-profile-remote-vtm-path").assertDoesNotExist()
            compose.onNodeWithTag("local-profile-advanced").performScrollTo().performClick()
            compose.onNodeWithTag("local-profile-remote-vtm-path").performScrollTo().performTextReplacement(executable)
            compose.onNodeWithTag("local-profile-advanced").performScrollTo().performClick()
            compose.onNodeWithTag("local-profile-remote-vtm-path").assertDoesNotExist()
            compose.onNodeWithTag("local-profile-advanced").performClick()
            compose.onNodeWithTag("local-profile-remote-vtm-path").performScrollTo().assertTextContains(executable)
            compose.onNodeWithTag("local-profile-save").performClick()
            compose.onNodeWithTag("local-profile-save").assertDoesNotExist()
            compose.runOnIdle {
                assertEquals(executable,store.load().selected.remoteVtmPath)
                assertEquals("codex-test-ui-only",store.load().selected.remotePin)
                initial=store.load().selected;open=true
            }
            compose.onNodeWithTag("local-profile-advanced").performScrollTo().performClick()
            compose.onNodeWithTag("local-profile-remote-vtm-path").performScrollTo().assertTextContains(executable)
            compose.onNodeWithTag("local-profile-remote-vtm-path").performTextReplacement("")
            compose.onNodeWithTag("local-profile-save").performClick()
            compose.runOnIdle {
                assertEquals("",store.load().selected.remoteVtmPath)
                assertEquals("vtm-tile -p codex-test-ui-only",SshLaunch.remoteCommand(store.load().selected))
            }
        } finally {
            File(root,"profiles.json").delete();File(root,"profiles.tmp").delete();root.delete()
        }
    }
    @Test fun invalidRemoteExecutablePathAutomaticallyRevealsItsErrorAndCanBeCorrected() {
        var saved:LocalProfile?=null
        compose.setContent {MaterialTheme{LocalProfileEditor(
            LocalProfile(host="target.test",user="target",remoteVtmPath="~/bin/vtm-tile"),{},{saved=it;null})}}
        compose.onNodeWithTag("local-profile-remote-vtm-path").assertDoesNotExist()
        compose.onNodeWithTag("local-profile-save").performClick()
        compose.runOnIdle{assertNull(saved)}
        compose.onNodeWithTag("local-profile-remote-vtm-path").assertIsDisplayed()
        compose.onNodeWithText("请填写可执行文件的绝对路径，或留空").assertIsDisplayed()
        compose.onNodeWithTag("local-profile-remote-vtm-path").performTextReplacement("/usr/local/bin/vtm-tile")
        compose.onNodeWithText("请填写可执行文件的绝对路径，或留空").assertDoesNotExist()
        compose.onNodeWithTag("local-profile-advanced").performScrollTo().performClick()
        compose.onNodeWithTag("local-profile-save").performClick()
        compose.runOnIdle{assertEquals("/usr/local/bin/vtm-tile",saved?.remoteVtmPath)}
    }

    @Test fun rejectsEmptyNameAndSavesCorrectedDraft() {
        var saved:LocalProfile?=null
        compose.setContent {MaterialTheme{LocalProfileEditor(LocalProfile.default().copy(host="example.test",user="test"),{},{saved=it;null})}}
        compose.onNodeWithTag("local-profile-name").performTextReplacement("")
        compose.onNodeWithTag("local-profile-save").performClick()
        compose.runOnIdle{assertNull(saved)}
        compose.onNodeWithText("配置名称不能为空").assertExists()
        compose.onNodeWithTag("local-profile-name").performTextReplacement("我的配置")
        compose.onNodeWithTag("local-profile-save").performClick()
        compose.runOnIdle{assertEquals("我的配置",saved?.name)}
    }
    @Test fun jumpFieldsValidateAndSurviveDisableAndReenable() {
        var saved:LocalProfile?=null
        compose.setContent {MaterialTheme{LocalProfileEditor(LocalProfile(host="target.test",user="target"),{},{saved=it;null})}}
        compose.onNodeWithTag("jump-host").assertDoesNotExist()
        compose.onNodeWithTag("jump-enabled").performScrollTo().performClick()
        compose.onNodeWithTag("local-profile-save").performClick()
        compose.runOnIdle{assertNull(saved)}
        compose.onNodeWithTag("jump-host").performScrollTo().performTextInput("jump.test")
        compose.onNodeWithTag("jump-user").performScrollTo().performTextInput("jump")
        compose.onNodeWithTag("jump-port").performScrollTo().performTextReplacement("2222")
        compose.onNodeWithTag("jump-enabled").performScrollTo().performClick()
        compose.onNodeWithTag("jump-host").assertDoesNotExist()
        compose.onNodeWithTag("jump-enabled").performClick()
        compose.onNodeWithTag("jump-host").assertTextContains("jump.test")
        compose.onNodeWithTag("local-profile-save").performClick()
        compose.runOnIdle {
            assertTrue(saved!!.jumpEnabled)
            assertEquals(SshJumpHost("jump.test","jump",2222),saved!!.jumpHost)
        }
    }

    @Test fun cancellingJumpDraftDoesNotSave() {
        var saved:LocalProfile?=null;var dismissed=false
        compose.setContent {MaterialTheme{LocalProfileEditor(LocalProfile(host="target.test",user="target"),{dismissed=true},{saved=it;null})}}
        compose.onNodeWithTag("jump-enabled").performScrollTo().performClick()
        compose.onNodeWithTag("jump-host").performScrollTo().performTextInput("unsaved.test")
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("放弃修改").performClick()
        compose.runOnIdle{assertTrue(dismissed);assertNull(saved)}
    }
    private fun narrowCards(dark:Boolean) {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val root=File(context.cacheDir,"profile-ui-"+UUID.randomUUID())
        try {
            val store=LocalProfileStore(root)
            val profile=LocalProfile(name="很长的工作区配置名称用于验证窄屏省略和按钮边界",directory="很长的目录/包含空格和中文")
            store.save(profile)
            compose.setContent {MaterialTheme(colorScheme=workspaceColors(dark)) {
                Column(Modifier.width(320.dp).padding(16.dp)) {LocalProfilesPanel(store,true,null,{error("UI layout test must not launch a process")})}
            }}
            compose.onNodeWithTag("local-profile-launch").assertIsDisplayed()
            val card=compose.onNodeWithTag("local-profile-card-${profile.id}").fetchSemanticsNode().boundsInRoot
            val button=compose.onNodeWithTag("local-profile-launch").fetchSemanticsNode().boundsInRoot
            val pixels=compose.onNodeWithTag("local-profile-card-${profile.id}").captureToImage().toPixelMap()
            assertEquals(workspaceColors(dark).secondaryContainer,pixels[pixels.width/2,8])
            assertEquals(card.left,button.left,1f);assertEquals(card.right,button.right,1f)
            assertTrue(button.top>=card.bottom)
        } finally {
            File(root,"profiles.json").delete();File(root,"profiles.tmp").delete();root.delete()
        }
    }
    @Test fun lightCardsFitNarrowScreen()=narrowCards(false)
    @Test fun darkCardsFitNarrowScreen()=narrowCards(true)

    @Test fun freshInstallOffersOneSetupActionWithoutConnecting() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val root=File(context.cacheDir,"profile-empty-"+UUID.randomUUID())
        try {
            compose.setContent {MaterialTheme {
                Column {LocalProfilesPanel(LocalProfileStore(root),true,null,{error("Must not connect")})}
            }}
            compose.onNodeWithText("添加 SSH 连接").assertIsDisplayed().performClick()
            compose.onNodeWithText("新建连接").assertIsDisplayed()
            compose.onNodeWithTag("local-profile-name").assertIsDisplayed()
        } finally {
            File(root,"profiles.json").delete();File(root,"profiles.tmp").delete();root.delete()
        }
    }
    @Test fun longListKeepsTheMainActionVisibleAndSelectionDoesNotConnect() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val root=File(context.cacheDir,"profile-list-"+UUID.randomUUID())
        try {
            val store=LocalProfileStore(root)
            repeat(20){store.save(LocalProfile(id="server-$it",name="服务器 $it",host="example.test",user="test"))}
            compose.setContent {MaterialTheme {
                Column {LocalProfilesPanel(store,true,null,{error("Selection must not connect")})}
            }}
            compose.onNodeWithTag("local-profile-launch").assertIsDisplayed()
            compose.onNodeWithTag("local-profile-card-server-0").performClick()
            compose.onNodeWithTag("local-profile-launch").assertIsDisplayed()
            compose.runOnIdle{assertEquals("server-0",store.load().selectedId)}
        } finally {
            File(root,"profiles.json").delete();File(root,"profiles.tmp").delete();root.delete()
        }
    }

}
