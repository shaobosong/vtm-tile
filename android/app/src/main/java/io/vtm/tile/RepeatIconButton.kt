package io.vtm.tile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

/** Standard 40dp icon surface and 48dp interactive target, with the shared repeat behavior. */
@Composable internal fun RepeatIconButton(label:String,enabled:Boolean,hz:Int,onClick:()->Unit,allowed:()->Boolean,content:@Composable ()->Unit) {
    val ink=LocalContentColor.current.let{if(enabled)it else it.copy(alpha=.38f)}
    Box(Modifier.minimumInteractiveComponentSize().size(40.dp).clip(CircleShape)
        .semantics{contentDescription=label;role=Role.Button}
        .shortcutPress(enabled,hz,true,onClick,null,allowed),contentAlignment=Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides ink,content=content)
    }
}
