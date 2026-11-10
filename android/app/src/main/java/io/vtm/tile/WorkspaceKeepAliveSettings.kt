package io.vtm.tile

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable internal fun WorkspaceKeepAliveSettings(history:SettingsDraftHistory) {
    val context=LocalContext.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val power=remember(context){context.getSystemService(PowerManager::class.java)}
    var exempt by remember{mutableStateOf(power.isIgnoringBatteryOptimizations(context.packageName))}
    DisposableEffect(lifecycle,context) {
        val observer=LifecycleEventObserver{_,event->
            if(event==Lifecycle.Event.ON_RESUME)exempt=power.isIgnoringBatteryOptimizations(context.packageName)
        }
        lifecycle.addObserver(observer)
        onDispose{lifecycle.removeObserver(observer)}
    }
    Column {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("保持 CPU 唤醒",style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary)
                Text("连接期间保持 CPU 运行，可能增加耗电。保存后生效。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(history.current.keepAlive,{enabled->history.edit{it.copy(keepAlive=enabled)}},modifier=Modifier.testTag("keep-alive-switch"))
        }
        if(history.current.keepAlive) {
            Text("此开关不能保证后台连接。系统仍可能限制应用执行或网络访问。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Text(if(exempt)"系统电池优化：已豁免" else "系统电池优化：未豁免",style=MaterialTheme.typography.bodySmall,modifier=Modifier.testTag("battery-optimization-status"))
            Text("如切后台后断连，请检查系统的后台活动或应用启动管理设置。长时间关屏使用时，也可检查电池优化设置；不同设备可能需要分别配置。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick={
                try {
                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                } catch(_:ActivityNotFoundException) {
                    try {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:${context.packageName}")))
                    } catch(_:ActivityNotFoundException) {
                        Toast.makeText(context,"无法打开系统设置，请手动进入应用电池设置",Toast.LENGTH_LONG).show()
                    }
                }
            }){Text("系统电池优化设置")}
        }
    }
}
