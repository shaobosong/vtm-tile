package io.vtm.tile

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/** Stop animation on down without claiming the gesture; dragging starts only after slop. */
@Composable internal fun ClickableScrollRow(state:ScrollState,modifier:Modifier=Modifier,content:@Composable RowScope.()->Unit) {
    val scope=rememberCoroutineScope()
    val sign=if(LocalLayoutDirection.current==LayoutDirection.Ltr)-1f else 1f
    val fling=ScrollableDefaults.flingBehavior()
    val drag=rememberDraggableState{state.dispatchRawDelta(sign*it)}
    Row(modifier
        .pointerInput(state){awaitEachGesture {
            awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
            scope.launch(start=CoroutineStart.UNDISPATCHED){state.stopScroll(MutatePriority.UserInput)}
        }}
        .draggable(drag,Orientation.Horizontal,startDragImmediately=false,
            onDragStarted={state.stopScroll(MutatePriority.UserInput)},
            onDragStopped={velocity->state.scroll(MutatePriority.UserInput){with(fling){performFling(sign*velocity)}}})
        .semantics {
            horizontalScrollAxisRange=ScrollAxisRange({state.value.toFloat()},{state.maxValue.toFloat()},reverseScrolling=sign>0)
            scrollBy{x,_->scope.launch{state.scrollBy(x)};true}
        }
        .horizontalScroll(state,enabled=false),content=content)
}
