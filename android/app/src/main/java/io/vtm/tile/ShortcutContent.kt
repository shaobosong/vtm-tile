package io.vtm.tile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Shortcut.accessibleLabel:String get()=when(id){"space"->"空格";"backspace"->"回退";"insert"->"Insert";"delete"->"Delete";"trackpad"->"切换触摸板模式";else->label}
val Shortcut.isTextInput:Boolean get()=vk==0 && text.isNotEmpty()

/** Shared by the picker, previews, editor and live bar; no font-dependent action emoji. */
@Composable fun ShortcutContent(key:Shortcut,modifier:Modifier=Modifier,color:Color=LocalContentColor.current,style:TextStyle=MaterialTheme.typography.labelMedium.copy(fontSize=12.sp),decorative:Boolean=false,keyboardMode:WorkspaceInputMode=WorkspaceInputMode.HIDDEN) {
    val tagged=modifier.testTag("shortcut-content-${key.id}")
    val labeled=if(decorative)tagged else tagged.semantics{contentDescription=key.accessibleLabel}
    val bottom=if(key.id=="keyboard"){
        val progress by animateFloatAsState(if(keyboardMode==WorkspaceInputMode.IME)1f else 0f,
            animationSpec=spring(dampingRatio=.75f,stiffness=900f),label="keyboard bottom row")
        progress
    }else 0f
    if(key.id in listOf("keyboard","paste","disconnect","trackpad"))Canvas(labeled.size(22.dp,18.dp)) {
        val ink=color
        fun line(x:Float,y:Float,x2:Float,y2:Float)=drawLine(ink,Offset(x.dp.toPx(),y.dp.toPx()),Offset(x2.dp.toPx(),y2.dp.toPx()),1.5.dp.toPx())
        when(key.id) {
            "trackpad"->{
                drawRoundRect(ink,Offset(1.dp.toPx(),4.dp.toPx()),Size(17.dp.toPx(),13.dp.toPx()),androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),style=Stroke(1.5.dp.toPx()))
                line(2f,13f,17f,13f);line(9.5f,13f,9.5f,16f)
                val arrow=androidx.compose.ui.graphics.Path().apply {
                    moveTo(14.dp.toPx(),1.dp.toPx());lineTo(14.dp.toPx(),10.dp.toPx())
                    lineTo(16.5.dp.toPx(),7.5.dp.toPx());lineTo(19.dp.toPx(),12.dp.toPx())
                    lineTo(21.dp.toPx(),11.dp.toPx());lineTo(18.5.dp.toPx(),6.5.dp.toPx())
                    lineTo(22.dp.toPx(),6.5.dp.toPx());close()
                }
                drawPath(arrow,ink)
            }
            "keyboard"->{
                drawRoundRect(ink,topLeft=Offset(1.dp.toPx(),1.dp.toPx()),size=Size(size.width-2.dp.toPx(),size.height-2.dp.toPx()),cornerRadius=androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),style=Stroke(1.5.dp.toPx()))
                for(y in 0..1)for(x in 0..3)drawRect(ink,Offset((4+x*4).dp.toPx(),(4+y*4).dp.toPx()),Size(2.dp.toPx(),2.dp.toPx()))
                // Keep the original stroke at rest, avoiding seams at fractional densities.
                if(bottom==0f)line(7f,13f,15f,13f)
                else for(x in 0..3)drawRect(ink,
                    Offset((7+x*2+(x*2-3)*bottom).dp.toPx(),(12.25f-.25f*bottom).dp.toPx()),
                    Size(2.dp.toPx(),(1.5f+.5f*bottom).dp.toPx()))
            }
            "paste"->{
                drawRoundRect(ink,Offset(5.dp.toPx(),3.dp.toPx()),Size(12.dp.toPx(),14.dp.toPx()),androidx.compose.ui.geometry.CornerRadius(1.dp.toPx()),style=Stroke(1.5.dp.toPx()))
                drawRect(ink,Offset(8.dp.toPx(),1.dp.toPx()),Size(6.dp.toPx(),4.dp.toPx()),style=Stroke(1.5.dp.toPx()))
                line(8f,8f,14f,8f);line(8f,12f,14f,12f)
            }
            else->{
                drawArc(ink,90f,180f,false,Offset(2.dp.toPx(),5.dp.toPx()),Size(11.dp.toPx(),8.dp.toPx()),style=Stroke(1.5.dp.toPx()))
                drawArc(ink,-90f,180f,false,Offset(9.dp.toPx(),5.dp.toPx()),Size(11.dp.toPx(),8.dp.toPx()),style=Stroke(1.5.dp.toPx()))
                line(8f,9f,10f,9f);line(12f,9f,14f,9f);line(7f,2f,16f,17f)
            }
        }
    } else Text(key.label,labeled,color=color,style=style,maxLines=1)
}
