package io.vtm.tile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.*
import androidx.compose.material3.MaterialTheme
import kotlin.math.ceil
import kotlin.math.roundToInt

internal data class KeyboardDeckMetrics(val minimumWidth:Dp,val height:Dp)

@Composable internal fun rememberKeyboardDeckMetrics():KeyboardDeckMetrics {
    val density=LocalDensity.current
    val measurer=rememberTextMeasurer()
    val style=MaterialTheme.typography.labelMedium.copy(fontSize=12.sp)
    return remember(density,measurer,style){
        with(density){
            val sizes=ShortcutKeys.all.filter{it.vk!=0 || it.isTextInput || it.id in listOf("ctrl","alt","shift")}
                .map{measurer.measure(AnnotatedString(it.label),style).size}
            KeyboardDeckMetrics(
                maxOf(40.dp,(sizes.maxOf{it.width}+8.dp.roundToPx()).toDp()),
                maxOf(32.dp,(sizes.maxOf{it.height}+8.dp.roundToPx()).toDp())
            )
        }
    }
}

internal fun keyboardDeckColumns(width:Float,minimumWidth:Float):Int =
    ((width-16f+4f)/(minimumWidth+4f)).toInt().coerceIn(1,6)

/** The workspace resolves its own geometry. A picker supplies the workspace geometry unchanged. */
@Composable internal fun KeyboardDeck(
    metrics:KeyboardDeckMetrics,
    modifier:Modifier=Modifier,
    contentTag:String="vtm-key-grid",
    geometry:KeyboardDeckGeometry?=null,
    keyContent:@Composable (Shortcut,Modifier)->Unit
) {
    val platform=LocalViewConfiguration.current
    val compact=remember(platform){object:ViewConfiguration by platform {
        override val minimumTouchTargetSize=DpSize.Zero
    }}
    BoxWithConstraints(modifier){
        val resolved=geometry?:remember(maxWidth,metrics){keyboardDeckGeometry(maxWidth,metrics)}
        CompositionLocalProvider(LocalViewConfiguration provides compact){
            Layout(
                content={KeyboardDeckCanvas(resolved,contentTag,keyContent)},
                modifier=Modifier.fillMaxSize().clipToBounds()
            ){measurables,constraints->
                val canvasWidth=resolved.canvasWidth.roundToPx().coerceAtLeast(1)
                val width=if(constraints.hasBoundedWidth)constraints.maxWidth else canvasWidth
                val scale=keyboardDeckScale(width,canvasWidth)
                val height=if(constraints.hasBoundedHeight)constraints.maxHeight
                    else constraints.constrainHeight((resolved.contentHeight.toPx()*scale).roundToInt())
                if(scale<=0f || height<=0){
                    layout(width,height){}
                } else {
                    // Scroll in source coordinates, then transform drawing, semantics and pointer input together.
                    val sourceHeight=ceil(height/scale.toDouble()).toInt().coerceAtLeast(1)
                    val canvas=measurables.single().measure(Constraints.fixed(canvasWidth,sourceHeight))
                    val scaledWidth=(canvas.width*scale).roundToInt()
                    layout(width,height){
                        canvas.placeWithLayer((width-scaledWidth)/2,0){
                            transformOrigin=TransformOrigin(0f,0f)
                            scaleX=scale
                            scaleY=scale
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun KeyboardDeckCanvas(
    geometry:KeyboardDeckGeometry,contentTag:String,
    keyContent:@Composable (Shortcut,Modifier)->Unit
) {
    LazyColumn(Modifier.fillMaxSize().testTag(contentTag),
        contentPadding=PaddingValues(geometry.padding)){
        itemsIndexed(geometry.rows){index,row->
            Column{
                if(index>0)Spacer(Modifier.height(geometry.gapBefore(index)))
                Row(horizontalArrangement=Arrangement.spacedBy(geometry.columnGap)){
                    row.cells.forEach{id->
                        val cell=Modifier.width(geometry.keyWidth).height(geometry.keyHeight)
                        if(id==null)Spacer(cell) else keyContent(ShortcutKeys.byId.getValue(id),cell)
                    }
                }
            }
        }
    }
}
