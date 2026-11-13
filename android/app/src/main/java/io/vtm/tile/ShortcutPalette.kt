package io.vtm.tile

import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.math.roundToInt
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*

/** One key behavior for live rows, previews and the complete palette. */
@Composable internal fun ShortcutKey(key:Shortcut,modifiers:Modifiers,onKey:(Shortcut)->Unit,modifier:Modifier=Modifier,hz:Int=DEFAULT_REPEAT_HZ,enabled:Boolean=true,onKeyboardHold:()->Unit={},height:Dp=40.dp,trackpadEnabled:Boolean=false) {
    val isModifier=key.id in listOf("ctrl","alt","shift")
    ShortcutButton(key,modifier,modifiers.state(key.id),click={
        if(isModifier)modifiers.set(key.id,if(modifiers.state(key.id)==0)1 else 0)else onKey(key)
    },hold=when{isModifier->{{modifiers.set(key.id,2)}};key.id=="keyboard"->onKeyboardHold;else->null},
        repeatHz=hz,repeatable=key.repeats(),enabled=enabled,height=height,active=key.id=="trackpad" && trackpadEnabled)
}

internal data class PaletteLayout(val position:IntOffset,val width:Int,val rows:Int,val columns:Int,val cell:Int,val padding:Int) {
    val height get()=rows*cell+2*padding
}

internal fun paletteLayout(visible:IntRect,anchor:IntRect,cell:Int,margin:Int,padding:Int,gap:Int,maxWidth:Int):PaletteLayout {
    val left=visible.left+margin;val right=visible.right-margin
    val top=visible.top+margin;val bottom=visible.bottom-margin
    val width=minOf(maxWidth,(right-left).coerceAtLeast(1))
    val columns=((width-2*padding)/cell).coerceAtLeast(1)
    val above=(anchor.top-gap-top).coerceAtLeast(0)
    val below=(bottom-anchor.bottom-gap).coerceAtLeast(0)
    val rows=((maxOf(above,below)-2*padding)/cell).coerceIn(1,4)
    val height=rows*cell+2*padding
    val y=when{above>=height->anchor.top-gap-height;below>=height->anchor.bottom+gap;else->top}
    val x=(anchor.center.x-width/2).coerceIn(left,maxOf(left,right-width))
    return PaletteLayout(IntOffset(x,y),width,rows,columns,cell,padding)
}

@Composable internal fun ShortcutPalette(modifiers:Modifiers,hz:Int,onKey:(Shortcut)->Unit,onDismiss:()->Unit,anchorBounds:Rect,trackpadEnabled:Boolean=false) {
    val density=LocalDensity.current
    val window=LocalWindowInfo.current.containerSize
    // Observe IME animation insets so the visible frame is refreshed as the keyboard moves.
    WindowInsets.ime.getBottom(density)
    val view=LocalView.current
    val frame=android.graphics.Rect().also{view.getWindowVisibleDisplayFrame(it)}
    val screen=IntArray(2).also{view.getLocationOnScreen(it)}
    val local=IntArray(2).also{view.getLocationInWindow(it)}
    val dx=screen[0]-local[0];val dy=screen[1]-local[1]
    val visible=if(frame.isEmpty)IntRect(0,0,window.width,window.height)else IntRect(
        maxOf(0,frame.left-dx),maxOf(0,frame.top-dy),minOf(window.width,frame.right-dx),minOf(window.height,frame.bottom-dy))
    val measurer=rememberTextMeasurer()
    val style=MaterialTheme.typography.labelMedium.copy(fontSize=12.sp)
    val cell=remember(density,style,measurer){with(density){
        val base=32.dp.roundToPx()
        if(fontScale<=1f)base else {
            val sizes=ShortcutKeys.all.filter{it.id !in listOf("keyboard","paste","disconnect","trackpad")}.map{measurer.measure(AnnotatedString(it.label),style).size}
            maxOf(base,sizes.maxOf{maxOf(it.width,it.height)}+4.dp.roundToPx())
        }
    }}
    val layout=with(density){paletteLayout(visible,IntRect(anchorBounds.left.roundToInt(),anchorBounds.top.roundToInt(),anchorBounds.right.roundToInt(),anchorBounds.bottom.roundToInt()),cell,8.dp.roundToPx(),4.dp.roundToPx(),4.dp.roundToPx(),360.dp.roundToPx())}
    var offset by remember{mutableFloatStateOf(0f)}
    var exitProgress by remember{mutableFloatStateOf(0f)}
    var dragging by remember{mutableStateOf(false)}
    var closing by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    var motion by remember{mutableStateOf<Job?>(null)}
    val dismiss by rememberUpdatedState(onDismiss)
    val flingSpeed=with(density){1000.dp.toPx()}
    fun settle(velocity:Float=0f,cancelled:Boolean=false) {
        dragging=false
        val exit=!cancelled && (abs(offset)>=layout.width*.3f || abs(velocity)>=flingSpeed && offset*velocity>0)
        closing=exit
        motion=scope.launch {
            if(exit) {
                val target=if(offset>0) (visible.right-layout.position.x).toFloat() else (visible.left-layout.position.x-layout.width).toFloat()
                launch{animate(0f,1f,animationSpec=tween(180)){value,_->exitProgress=value}}
                animate(offset,target,animationSpec=tween(180,easing=FastOutSlowInEasing)){value,_->offset=value}
                dismiss()
            } else animate(offset,0f,animationSpec=spring(dampingRatio=Spring.DampingRatioNoBouncy,stiffness=Spring.StiffnessMediumLow)){value,_->offset=value}
        }
    }
    val position=remember(layout,visible){object:PopupPositionProvider {
        override fun calculatePosition(anchorBounds:IntRect,windowSize:IntSize,layoutDirection:LayoutDirection,popupContentSize:IntSize)=IntOffset(visible.left,layout.position.y)
    }}
    Popup(popupPositionProvider=position,onDismissRequest={if(!closing)dismiss()},properties=PopupProperties(focusable=false)) {
        // Give the moving surface room inside the popup window instead of clipping it at its original edges.
        Box(Modifier.width(with(density){visible.width.toDp()})) {
        Box(Modifier.matchParentSize().pointerInput(closing){detectTapGestures{if(!closing)dismiss()}})
        Surface(Modifier.offset{IntOffset(layout.position.x-visible.left,0)}.width(with(density){layout.width.toDp()})
            .pointerInput(layout.width,flingSpeed,visible,layout.position){
                awaitEachGesture {
                    val down=awaitFirstDown(requireUnconsumed=false)
                    if(closing)return@awaitEachGesture
                    val tracker=VelocityTracker()
                    tracker.addPosition(down.uptimeMillis,down.position)
                    var distance=Offset.Zero
                    var claimed=false
                    try { while(true) {
                        val event=awaitPointerEvent()
                        val change=event.changes.firstOrNull{it.id==down.id}
                        if(change==null || change.isConsumed) {if(claimed)settle(cancelled=true);break}
                        tracker.addPosition(change.uptimeMillis,change.position)
                        if(!change.pressed) {if(claimed){change.consume();settle(tracker.calculateVelocity().x)};break}
                        val delta=change.positionChange()
                        distance+=delta
                        if(!claimed) {
                            if(abs(distance.y)>viewConfiguration.touchSlop && abs(distance.y)>=abs(distance.x))break
                            if(abs(distance.x)<=viewConfiguration.touchSlop || abs(distance.x)<=abs(distance.y))continue
                            motion?.cancel()
                            dragging=true
                            claimed=true
                            offset+=distance.x-sign(distance.x)*viewConfiguration.touchSlop
                        } else offset+=delta.x
                        change.consume()
                    } } finally {if(claimed && dragging)settle(cancelled=true)}
                }
            }.graphicsLayer {
                val progress=(abs(offset)/layout.width).coerceIn(0f,1f)
                translationX=offset
                scaleX=1f-.04f*progress;scaleY=scaleX
                alpha=(1f-.65f*progress)*(1f-exitProgress)
            }.testTag("shortcut-palette"),shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.surfaceContainerLow,shadowElevation=4.dp) {
            LazyVerticalGrid(GridCells.Fixed(layout.columns),modifier=Modifier.height(with(density){layout.height.toDp()}).padding(4.dp).testTag("palette-grid")) {
                items(ShortcutKeys.all,key={it.id}){key->
                    ShortcutKey(key,modifiers,onKey={
                        if(it.id=="keyboard")onDismiss()
                        onKey(it)
                    },modifier=Modifier.fillMaxWidth(),hz=hz,enabled=!dragging && !closing,height=with(density){layout.cell.toDp()},trackpadEnabled=trackpadEnabled)
                }
            }
        }
        }
    }
}
