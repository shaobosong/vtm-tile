package io.vtm.tile

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Resolved once at workspace width; selectors only transform this same canvas. */
internal data class KeyboardDeckGeometry(
    val columns:Int,val keyWidth:Dp,val keyHeight:Dp,val rows:List<KeyboardDeckRow>,
    val columnGap:Dp=4.dp,val rowGap:Dp=2.dp,val sectionGap:Dp=8.dp,val padding:Dp=8.dp
) {
    val canvasWidth get()=keyWidth*columns+columnGap*(columns-1)+padding*2
    fun gapBefore(index:Int)=when {index==0->0.dp;rows[index].sectionStart->sectionGap;else->rowGap}
    fun rowTop(index:Int)=padding+keyHeight*index+(0..index).fold(0.dp){gap,i->gap+gapBefore(i)}
    val contentHeight get()=rowTop(rows.lastIndex)+keyHeight+padding
}

internal fun keyboardDeckGeometry(sourceWidth:Dp,metrics:KeyboardDeckMetrics):KeyboardDeckGeometry {
    val columns=keyboardDeckColumns(sourceWidth.value,metrics.minimumWidth.value)
    val width=((sourceWidth-16.dp-4.dp*(columns-1))/columns).coerceAtLeast(1.dp)
        .coerceAtMost(maxOf(56.dp,metrics.minimumWidth))
    return KeyboardDeckGeometry(columns,width,metrics.height,KeyboardDeckLayout.rows(columns))
}

internal fun keyboardDeckScale(availableWidth:Int,canvasWidth:Int):Float =
    (availableWidth.toFloat()/canvasWidth.coerceAtLeast(1)).coerceIn(0f,1f)
