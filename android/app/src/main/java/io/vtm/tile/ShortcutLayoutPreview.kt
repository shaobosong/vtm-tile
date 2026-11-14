package io.vtm.tile

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.constrainHeight
import kotlin.math.roundToInt

internal fun shortcutPreviewScale(availableWidth:Int,targetWidth:Int):Float =
    (availableWidth.toFloat()/targetWidth.coerceAtLeast(1)).coerceAtMost(1f)

/** Measure with the workspace width, then scale the whole bar without changing its wrapping. */
@Composable internal fun ShortcutLayoutPreview(layout:KeyLayout,repeatHz:Int,previewWidth:Dp?=null,modifier:Modifier=Modifier,enabled:Boolean=true,trackpadEnabled:Boolean=false) {
    var previewTrackpad by remember(trackpadEnabled){mutableStateOf(trackpadEnabled)}
    val previewKeyboard=remember{WorkspaceKeyboardState()}
    Layout(
        content={ShortcutBar(layout,remember{Modifiers()},onKey={when(it.id){"trackpad"->previewTrackpad=!previewTrackpad;"keyboard"->previewKeyboard.toggle()}},repeatHz=repeatHz,enabled=enabled,trackpadEnabled=previewTrackpad,keyboardMode=previewKeyboard.mode)},
        modifier=modifier.fillMaxWidth()
    ) { measurables,constraints->
        val targetWidth=(previewWidth?.roundToPx() ?: constraints.maxWidth).coerceAtLeast(1)
        val scale=if(constraints.hasBoundedWidth)shortcutPreviewScale(constraints.maxWidth,targetWidth)else 1f
        val bar=measurables.single().measure(Constraints.fixedWidth(targetWidth))
        val width=constraints.constrainWidth((bar.width*scale).roundToInt())
        val height=constraints.constrainHeight((bar.height*scale).roundToInt())
        layout(width,height) {
            bar.placeWithLayer(0,0) {
                transformOrigin=TransformOrigin(0f,0f)
                scaleX=scale
                scaleY=scale
            }
        }
    }
}
