package io.vtm.tile

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Simulated page state only; never creates a service, SSH socket or VTM process. */
class ConnectionFlowTest {
    @get:Rule val compose=createComposeRule()
    private val profile=LocalProfile(name="开发工作区",host="example.test",user="alice")
    private val attempt=ConnectionAttempt().start(profile)
    private var cancelled=0
    private var retries=0
    private var answer:List<String>?=null
    private fun mount(finished:Boolean=false,ready:Boolean=true,auth:AuthenticationRequest?=null,reason:String="无法连接服务器\n诊断详情") {
        compose.setContent {MaterialTheme {
            ConnectionFlowScreen(if(finished)attempt.finish(attempt.generation,reason) else attempt,
                ConnectionStage.CONNECTING,ready,auth,null,{cancelled++},{retries++},
                {_,values->answer=values},{_,_->error("No trust request expected")})
        }}
    }
    @Test fun waitingPageShowsTargetAndCanCancel() {
        mount()
        compose.onNodeWithText("开发工作区").assertIsDisplayed()
        compose.onNode(isDialog()).assertExists()
        compose.onNodeWithText("正在建立 SSH 连接").assertIsDisplayed()
        compose.onNodeWithText("取消连接").performClick()
        compose.runOnIdle{assertEquals(1,cancelled);assertEquals(0,retries)}
    }
    @Test fun finishedPageWaitsForExplicitRetry() {
        compose.mainClock.autoAdvance=false
        mount(finished=true)
        compose.mainClock.advanceTimeBy(10000)
        compose.onNodeWithText("重新连接").assertIsEnabled()
        compose.runOnIdle{assertEquals(0,retries)}
        compose.onNodeWithText("更多").assertDoesNotExist()
        compose.onNodeWithText("编辑连接").assertDoesNotExist()
    }
    @Test fun releasingConnectionDisablesRetryButAllowsExit() {
        mount(finished=true,ready=false)
        compose.onNodeWithText("重新连接").assertIsNotEnabled()
        compose.onNodeWithText("返回首页").assertIsEnabled()
    }
    @Test fun authenticationIsInlineAndPreservesPromptOrder() {
        val request=AuthenticationRequest("服务器认证","一次性验证码",listOf("账号","验证码"),listOf(true,false))
        mount(auth=request)
        compose.onNodeWithText("账号").performTextInput("alice")
        compose.onNodeWithText("验证码").performTextInput("123456")
        compose.onNodeWithText("继续").performClick()
        compose.runOnIdle{assertEquals(listOf("alice","123456"),answer)}
    }
    @Test fun jumpAuthenticationShowsEndpointAndNeverLabelsItAsTheTarget() {
        mount(auth=AuthenticationRequest("SSH 密码","",listOf("密码"),listOf(false),SshEndpointRole.JUMP,"jump@jump.test:2222"))
        compose.onNodeWithText("跳板机：jump@jump.test:2222").assertIsDisplayed()
        compose.onNodeWithText("目标服务器：",substring=true).assertDoesNotExist()
    }
    @Test fun jumpFingerprintShowsActualJumpAddress() {
        val request=HostKeyRequest(HostKeyInfo("jump.test",2222,"ED25519","SHA256:jump",SshEndpointRole.JUMP))
        compose.setContent {MaterialTheme {
            ConnectionFlowScreen(attempt,ConnectionStage.HOST_KEY,true,null,request,{},{},{_,_->},{_,_->})
        }}
        compose.onNodeWithText("跳板机：jump.test:2222").assertIsDisplayed()
        compose.onNodeWithText("SHA256:jump",substring=true).assertIsDisplayed()
        compose.onNodeWithText("alice@example.test").assertDoesNotExist()
    }
    @Test fun detailsAreVisibleImmediatelyInsideOneDialog() {
        mount(finished=true)
        compose.onAllNodes(isDialog()).assertCountEquals(1)
        compose.onNodeWithText("技术详情").assertDoesNotExist()
        compose.onNodeWithText("无法连接服务器\n诊断详情").assertIsDisplayed()
        compose.onNodeWithText("复制").assertIsDisplayed()
        compose.onNodeWithText("更多").assertDoesNotExist()
        compose.onNodeWithText("编辑连接").assertDoesNotExist()
    }
    @Test fun emptyDiagnosticsDisableCopy() {
        mount(finished=true,reason="  ")
        compose.onNodeWithText("未提供技术详情").assertIsDisplayed()
        compose.onNodeWithText("复制").assertIsNotEnabled()
    }
    @Test fun longDiagnosticsScrollWithoutMovingControlsAndCopyInFull() {
        val reason=(1..180).joinToString("\n"){"诊断第 $it 行："+"long-path/".repeat(12)}
        mount(finished=true,reason=reason)
        val before=compose.onNodeWithText("重新连接").fetchSemanticsNode().boundsInRoot
        val copy=compose.onNodeWithText("复制").fetchSemanticsNode().boundsInRoot
        val content=compose.onNodeWithTag("connection-dialog-content").fetchSemanticsNode().boundsInRoot
        assertTrue(content.bottom<=copy.top)
        assertTrue(copy.bottom<=before.top)
        assertTrue(copy.center.x>content.center.x)
        compose.onNodeWithTag("connection-dialog-content").performTouchInput {swipeUp()}
        val scroll=compose.onNodeWithTag("connection-dialog-content").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange]
        assertTrue(scroll.value()>0f)
        assertEquals(before,compose.onNodeWithText("重新连接").fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithText("连接已结束").assertIsDisplayed()
        compose.onNodeWithText("复制").assertIsDisplayed().performClick()
        compose.onNodeWithText("返回首页").assertIsDisplayed()
        compose.runOnIdle {
            val context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
            val clipboard=context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            assertEquals(reason,clipboard.primaryClip!!.getItemAt(0).text.toString())
        }
    }

    @Test fun titleAndButtonsRemainOutsideScrollableContent() {
        mount()
        compose.onNodeWithText("正在连接").assertIsDisplayed()
        compose.onNodeWithText("取消连接").assertIsDisplayed()
        compose.onAllNodes(isDialog()).assertCountEquals(1)
    }

}
