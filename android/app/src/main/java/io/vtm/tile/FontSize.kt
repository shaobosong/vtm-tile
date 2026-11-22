package io.vtm.tile

import kotlin.math.ln
import kotlin.math.roundToInt

/** Retain the legacy Float preference type while exposing only whole-number sizes. */
internal fun normalizedFontSize(value:Float?):Float =
    value?.takeIf { it.isFinite() }?.coerceIn(8f,24f)?.roundToInt()?.toFloat() ?: 12f

/** Frame-rate independent pinch steps with a small hysteresis around each integer size. */
internal class PinchFontScale {
    private val step=ln(1.08)
    private var position=12.0
    private var size=12
    private var active=false

    fun begin(font:Float) {
        size=normalizedFontSize(font).toInt()
        position=size.toDouble()
        active=true
    }

    fun end() {
        active=false
        position=size.toDouble()
    }

    /** Null means no effective scale input; an unchanged integer still renews the HUD. */
    fun scale(factor:Float):Int? {
        if(!active || !factor.isFinite() || factor<=0f || factor==1f)return null
        position=(position+ln(factor.toDouble())/step).coerceIn(8.0,24.0)
        while(size<24 && position>=size+.65)size++
        while(size>8 && position<=size-.65)size--
        return size
    }
}
