package io.vtm.tile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.termux.view.TapRegion
import com.termux.view.TerminalGridGeometry
import com.termux.view.TerminalRenderer
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Uses the terminal's requested grid and integer fitted edges without resizing a session. */
internal fun multiTapPreviewCell(fontWidth:Float,spacing:Int,padding:Int,fit:Boolean,viewport:IntSize?):TapRegion {
    val measured=if(fit && viewport!=null && viewport.width>0 && viewport.height>0) {
        val columns=TerminalGridGeometry.columns(viewport.width,fontWidth)
        val rows=TerminalGridGeometry.rows(viewport.height,true,padding,spacing)
        TerminalGridGeometry.cell(columns/2,rows/2,columns,rows,viewport.width,viewport.height,true,fontWidth,spacing,padding)
    } else TapRegion(0f,0f,fontWidth,spacing.toFloat())
    val width=measured.width().coerceAtLeast(1f);val height=measured.height().coerceAtLeast(1f)
    return TapRegion(-width/2,-height/2,width/2,height/2)
}

internal data class MultiTapPreviewLayout(val width:Float,val height:Float,val density:Float,val scale:Float) {
    fun screen(pointDp:Offset)=Offset(width/2,height/2)+pointDp*density*scale
    fun point(position:Offset):Offset {
        val clipped=Offset(position.x.coerceIn(0f,width),position.y.coerceIn(0f,height))
        return (clipped-Offset(width/2,height/2))/(density*scale)
    }
}

@Composable internal fun WorkspaceMultiTapSettings(history:SettingsDraftHistory,viewport:IntSize?) {
    val value=history.current.value
    val context=LocalContext.current
    val fonts=remember(context){WorkspaceFonts(context)}
    val styles=remember(value.fontIds){fonts.styles(value.fontIds)}
    val cell=remember(value.fontIds,value.font,value.cellWidth,value.lineHeight,value.terminalFit,viewport) {
        val pixels=(value.font*context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
        val renderer=TerminalRenderer(pixels,styles.faces[0],value.cellWidth,value.lineHeight)
        multiTapPreviewCell(renderer.fontWidth,renderer.fontLineSpacing,renderer.topPadding,value.terminalFit,viewport)
    }
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        SettingsSliderHeader("连击吸附范围","${value.terminalMultiTapExpansionDp} dp",
            {history.edit{it.copy(terminalMultiTapExpansionDp=0)}},Modifier.testTag("multi-tap-expansion-row"))
        SettingsDraftSlider(history,value.terminalMultiTapExpansionDp.toFloat(),
            {state,v->state.copy(terminalMultiTapExpansionDp=v.roundToInt())},0f..48f,47,
            Modifier.testTag("multi-tap-expansion-slider"))
        Text("从首次格边缘向外等距扩展；0 dp 仅吸附本格，拖动时从首次格相对跟随",
            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        MultiTapRangePreview(cell,value.terminalMultiTapExpansionDp)
    }
}

@Composable internal fun MultiTapRangePreview(cell:TapRegion,expansionDp:Int) {
    val density=LocalDensity.current.density
    var testPoint by remember{mutableStateOf(Offset(cell.width()/density/2+8f,0f))}
    var dragging by remember{mutableStateOf(false)}
    val currentPoint by rememberUpdatedState(testPoint)
    val inside=cell.contains(testPoint.x*density,testPoint.y*density,expansionDp*density)
    val primary=MaterialTheme.colorScheme.primary
    val error=MaterialTheme.colorScheme.error
    val grid=MaterialTheme.colorScheme.onSurface.copy(alpha=.12f)
    val background=MaterialTheme.colorScheme.surfaceVariant
    Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Text("轻点测试落点；长按测试点后拖动，上下滑动仍可滚页",style=MaterialTheme.typography.bodySmall,
            color=MaterialTheme.colorScheme.onSurfaceVariant)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val availableWidth=with(LocalDensity.current){maxWidth.toPx()}.coerceAtLeast(1f)
            // Reserve maximum expansion: changing the slider does not move the preview's center.
            val neededWidth=cell.width()+(2*TapRegion.MAX_EXPANSION_DP+32)*density
            val neededHeight=cell.height()+(2*TapRegion.MAX_EXPANSION_DP+32)*density
            val scale=min(1f,availableWidth/neededWidth)
            val height=max(160f*density,neededHeight*scale)
            val layout=MultiTapPreviewLayout(availableWidth,height,density,scale)
            fun updatePoint(position:Offset){testPoint=layout.point(position)}
            Box(Modifier.fillMaxWidth().height((height/density).dp).clip(RoundedCornerShape(12.dp))
                .background(background).testTag("multi-tap-preview")
                .semantics { contentDescription="连击吸附范围预览";stateDescription=if(inside)"范围内" else "范围外" }
                .pointerInput(layout){detectTapGestures{updatePoint(it)}}) {
                Canvas(Modifier.fillMaxSize()) {
                    val origin=Offset(size.width/2,size.height/2)
                    val stepX=max(1f,cell.width()*scale);val stepY=max(1f,cell.height()*scale)
                    var x=origin.x+cell.left*scale
                    x-=floor(x/stepX)*stepX
                    while(x<size.width){drawLine(grid,Offset(x,0f),Offset(x,size.height),1f);x+=stepX}
                    var y=origin.y+cell.top*scale
                    y-=floor(y/stepY)*stepY
                    while(y<size.height){drawLine(grid,Offset(0f,y),Offset(size.width,y),1f);y+=stepY}
                    val radius=expansionDp*density
                    val topLeft=origin+Offset(cell.left-radius,cell.top-radius)*scale
                    val expanded=Size((cell.width()+2*radius)*scale,(cell.height()+2*radius)*scale)
                    val corner=CornerRadius(radius*scale,radius*scale)
                    drawRoundRect(primary.copy(alpha=.12f),topLeft,expanded,corner)
                    drawRoundRect(primary,topLeft,expanded,corner,style=Stroke(1.dp.toPx()))
                    drawRect(primary.copy(alpha=.25f),origin+Offset(cell.left,cell.top)*scale,
                        Size(cell.width()*scale,cell.height()*scale))
                    drawRect(primary,origin+Offset(cell.left,cell.top)*scale,
                        Size(cell.width()*scale,cell.height()*scale),style=Stroke(2.dp.toPx()))
                    val test=layout.screen(testPoint)
                    if(inside)drawLine(primary,test,origin,1.dp.toPx())
                    drawCircle(Color.Black,1.5.dp.toPx(),origin)
                    drawCircle(Color.White,1.dp.toPx(),origin)
                    drawCircle(Color.Black,(if(dragging)6 else 5).dp.toPx(),test)
                    drawCircle(if(inside)primary else error,4.dp.toPx(),test)
                }
                // Only this point-sized hit target owns long-press drag. Ordinary swipes bubble to the page.
                Box(Modifier.offset {
                    val point=layout.screen(testPoint)
                    IntOffset((point.x-24*density).roundToInt(),(point.y-24*density).roundToInt())
                }.size(48.dp).testTag("multi-tap-test-point")
                    .semantics{contentDescription="测试落点"}
                    .pointerInput(layout){
                        detectDragGesturesAfterLongPress(
                            onDragStart={dragging=true},onDragEnd={dragging=false},onDragCancel={dragging=false}
                        ){change,amount->
                            change.consume()
                            updatePoint(layout.screen(currentPoint)+amount)
                        }
                    })
            }
            if(scale<.999f)Text("预览比例 ${(scale*100).roundToInt()}%",Modifier.padding(6.dp),
                style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(if(inside)"范围内：连击将吸附到首次格" else "范围外：开始新的点击",
            style=MaterialTheme.typography.bodySmall,color=if(inside)primary else error,
            modifier=Modifier.testTag("multi-tap-preview-result"))
        Text("预览只演示空间范围，实际连击仍需满足时间限制",
            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
