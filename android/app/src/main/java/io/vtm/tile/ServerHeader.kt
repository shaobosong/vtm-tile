package io.vtm.tile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable fun ServerHeader(profile:Profile?,onDetails:()->Unit,menu:@Composable ()->Unit) {
    Surface(Modifier.fillMaxWidth().height(48.dp).testTag("server-header"),
        color=MaterialTheme.colorScheme.surfaceContainer,contentColor=MaterialTheme.colorScheme.onSurface) {
        Row(verticalAlignment=Alignment.CenterVertically){
            Row(Modifier.weight(1f).fillMaxHeight().clickable(onClick=onDetails).padding(horizontal=12.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Box(Modifier.size(6.dp).background(MaterialTheme.colorScheme.primary,CircleShape))
                Text(profile?.name ?: "已连接",
                    modifier=Modifier.testTag("server-address"),color=MaterialTheme.colorScheme.onSurface,
                    style=MaterialTheme.typography.labelLarge,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            Box{menu()}
        }
    }
}
