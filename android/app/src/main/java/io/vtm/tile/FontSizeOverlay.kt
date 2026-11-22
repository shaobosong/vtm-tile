package io.vtm.tile

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

/** A passive, workspace-local HUD. Only gesture input renews its idle timeout. */
internal class FontSizeOverlay(context:Context):LinearLayout(context) {
    private val label=TextView(context).apply {
        text=context.getString(R.string.font_size_overlay_label)
        setTextSize(TypedValue.COMPLEX_UNIT_SP,11f)
        typeface=Typeface.create("sans-serif",Typeface.NORMAL)
        includeFontPadding=false
        gravity=Gravity.CENTER
        setSingleLine()
    }
    private val number=TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP,32f)
        typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
        fontFeatureSettings="tnum"
        includeFontPadding=false
        gravity=Gravity.CENTER
        setSingleLine()
        // Reserve the widest formatted value, including at larger system font scales.
        minimumWidth=ceil(paint.measureText("24.0")).toInt()
    }
    private var colors:ColorScheme?=null
    private var targetAlpha=0f
    private val fadeOut=Runnable {
        targetAlpha=0f
        animate().cancel()
        if(ValueAnimator.areAnimatorsEnabled()) {
            animate().alpha(0f).setDuration(200).setInterpolator(AccelerateInterpolator())
                .withEndAction { visibility=INVISIBLE }.start()
        } else {
            alpha=0f
            visibility=INVISIBLE
        }
    }

    init {
        tag="font-size-overlay"
        orientation=VERTICAL
        gravity=Gravity.CENTER
        minimumWidth=dp(104f)
        minimumHeight=dp(88f)
        setPadding(dp(16f),dp(12f),dp(16f),dp(12f))
        elevation=dp(4f).toFloat()
        isClickable=false
        isLongClickable=false
        isFocusable=false
        descendantFocusability=FOCUS_BLOCK_DESCENDANTS
        importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(label,LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.WRAP_CONTENT))
        addView(number,LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.WRAP_CONTENT).apply { topMargin=dp(4f) })
        setColors(workspaceColors(resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK==Configuration.UI_MODE_NIGHT_YES))
        visibility=INVISIBLE
        alpha=0f
    }

    fun setColors(value:ColorScheme) {
        if(colors===value)return
        colors=value
        background=GradientDrawable().apply {
            cornerRadius=dp(20f).toFloat()
            setColor(value.surfaceContainer.copy(alpha=.92f).toArgb())
            setStroke(dp(1f).coerceAtLeast(1),value.onSurface.copy(alpha=.08f).toArgb())
        }
        label.setTextColor(value.onSurfaceVariant.toArgb())
        number.setTextColor(value.onSurface.toArgb())
    }

    fun showSize(size:Float) {
        val text=String.format(Locale.ROOT,"%.1f",size).removeSuffix(".0")
        if(number.text!=text)number.text=text
        removeCallbacks(fadeOut)
        if(targetAlpha!=1f || visibility!=VISIBLE) {
            animate().cancel()
            animate().withEndAction(null)
            targetAlpha=1f
            visibility=VISIBLE
            if(ValueAnimator.areAnimatorsEnabled()) {
                animate().alpha(1f).setDuration(120).setInterpolator(DecelerateInterpolator()).start()
            } else alpha=1f
        }
        postDelayed(fadeOut,1800)
    }

    fun clear() {
        removeCallbacks(fadeOut)
        animate().cancel()
        animate().withEndAction(null)
        targetAlpha=0f
        alpha=0f
        visibility=INVISIBLE
    }

    override fun onDetachedFromWindow() {
        clear()
        super.onDetachedFromWindow()
    }

    private fun dp(value:Float)=(value*resources.displayMetrics.density).roundToInt()
}
