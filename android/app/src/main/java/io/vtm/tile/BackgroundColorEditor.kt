package io.vtm.tile

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlin.math.*

@Composable internal fun BackgroundColorEditor(history:SettingsDraftHistory) {
    SettingsColorEditor(history,"background","背景色",backgroundPresets,{it.background.color},
        {state,color->state.copy(background=state.background.copy(color=color))})
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun SettingsColorEditor(history:SettingsDraftHistory,tagPrefix:String,colorDescription:String,
    presets:List<Pair<String,Int>>,readColor:(SettingsDraftSnapshot)->Int,
    writeColor:(SettingsDraftSnapshot,Int)->SettingsDraftSnapshot) {
    val color=readColor(history.current)
    val currentReadColor by rememberUpdatedState(readColor)
    val currentWriteColor by rememberUpdatedState(writeColor)
    var hsv by remember{mutableStateOf(BackgroundHsv().withColor(color))}
    LaunchedEffect(color){hsv=hsv.withColor(color)}
    val currentHsv by rememberUpdatedState(hsv)
    var hex by remember{mutableStateOf("%06X".format(color and 0xFFFFFF))}
    var focused by remember{mutableStateOf(false)}
    var showError by remember{mutableStateOf(false)}
    var hexToken by remember{mutableStateOf<Long?>(null)}
    val focus=LocalFocusManager.current
    fun finishHex() {
        history.commit(hexToken);hexToken=null
        showError=parseBackgroundColor("#"+hex)==null
        if(!showError)hex="%06X".format(currentReadColor(history.current) and 0xFFFFFF)
    }
    LaunchedEffect(color) {
        if(!focused || !history.isActive(hexToken)) {
            hex="%06X".format(color and 0xFFFFFF);showError=false
        }
    }
    DisposableEffect(history,tagPrefix){onDispose{history.commit(hexToken)}}
    fun choose(value:Int) {
        focus.clearFocus()
        history.edit{currentWriteColor(it,value)}
    }
    fun chooseHsv(next:BackgroundHsv) { choose(next.color());hsv=next }
    Column(verticalArrangement=Arrangement.spacedBy(16.dp)) {
        val scroll=rememberScrollState()
        val selectedPreset=presets.indexOfFirst{it.second==color}
        val density=androidx.compose.ui.platform.LocalDensity.current
        LaunchedEffect(selectedPreset){if(selectedPreset>=0)scroll.animateScrollTo(with(density){(selectedPreset*54).dp.roundToPx()})}
        Row(Modifier.fillMaxWidth().horizontalScroll(scroll),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            presets.forEachIndexed{index,(name,value)->
                TooltipBox(TooltipDefaults.rememberPlainTooltipPositionProvider(),tooltip={PlainTooltip{Text("$name · #%06X".format(value and 0xFFFFFF))}},state=rememberTooltipState()) {
                    Box(Modifier.size(48.dp).testTag("$tagPrefix-swatch-$index")
                        .semantics{contentDescription="$name $colorDescription";selected=color==value}
                        .clickable{choose(value)},contentAlignment=Alignment.Center) {
                        Box(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(4.dp)).background(Color(value)),contentAlignment=Alignment.Center) {
                            if(color==value)Text("✓",color=if(Color(value).luminance()>.45f)Color.Black else Color.White)
                        }
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wheelSize=(maxWidth*.47f).coerceIn(120.dp,152.dp)
            Row(horizontalArrangement=Arrangement.spacedBy(16.dp),verticalAlignment=Alignment.CenterVertically) {
                Canvas(Modifier.size(wheelSize).testTag("$tagPrefix-color-wheel")
                    .semantics {
                        contentDescription="色相与饱和度"
                        stateDescription="色相 ${hsv.hue.roundToInt()} 度，饱和度 ${(hsv.saturation*100).roundToInt()}%"
                        customActions=listOf(
                            CustomAccessibilityAction("增加色相"){chooseHsv(currentHsv.copy(hue=(currentHsv.hue+10)%360));true},
                            CustomAccessibilityAction("减少色相"){chooseHsv(currentHsv.copy(hue=(currentHsv.hue+350)%360));true},
                            CustomAccessibilityAction("增加饱和度"){chooseHsv(currentHsv.copy(saturation=(currentHsv.saturation+.1f).coerceAtMost(1f)));true},
                            CustomAccessibilityAction("减少饱和度"){chooseHsv(currentHsv.copy(saturation=(currentHsv.saturation-.1f).coerceAtLeast(0f)));true})
                    }.pointerInput(history,tagPrefix) {
                        awaitEachGesture {
                            val down=awaitFirstDown()
                            val radius=minOf(size.width,size.height)/2f-8.dp.toPx()
                            val center=Offset(size.width/2f,size.height/2f)
                            if((down.position-center).getDistance()>radius)return@awaitEachGesture
                            focus.clearFocus()
                            val token=history.begin()
                            fun update(point:Offset) {
                                if(!history.isActive(token))return
                                val offset=(point-center)/radius
                                val next=currentHsv.at(offset.x,offset.y)
                                hsv=next
                                history.preview(token){currentWriteColor(it,next.color())}
                            }
                            down.consume();update(down.position)
                            var released=false
                            try {
                                while(history.isActive(token)) {
                                    val change=awaitPointerEvent().changes.firstOrNull{it.id==down.id}?:break
                                    if(!change.pressed){released=true;break}
                                    update(change.position);change.consume()
                                }
                            } finally {if(released)history.commit(token) else history.cancel(token)}
                        }
                    }) {
                    val radius=size.minDimension/2-8.dp.toPx()
                    val hues=(0..6).map{Color(BackgroundHsv(it*60f,1f,1f).color())}
                    drawCircle(Brush.sweepGradient(hues,center),radius)
                    drawCircle(Brush.radialGradient(listOf(Color.White,Color.Transparent),center,radius),radius)
                    val angle=hsv.hue*PI/180
                    val handle=center+Offset(cos(angle).toFloat(),sin(angle).toFloat())*(radius*hsv.saturation)
                    drawCircle(Color.Black.copy(alpha=.7f),7.dp.toPx(),handle,style=Stroke(4.dp.toPx()))
                    drawCircle(Color.White,7.dp.toPx(),handle,style=Stroke(2.dp.toPx()))
                }
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)).background(Color(color)))
                        Text("当前颜色",style=MaterialTheme.typography.labelMedium)
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                        Text("明度",style=MaterialTheme.typography.labelSmall)
                        Text("${(hsv.value*100).roundToInt()}%",style=MaterialTheme.typography.labelSmall)
                    }
                    Box {
                        Box(Modifier.fillMaxWidth().height(6.dp).align(Alignment.Center).clip(RoundedCornerShape(3.dp))
                            .background(Brush.horizontalGradient(listOf(Color.Black,Color(hsv.copy(value=1f).color())))))
                        SettingsDraftSlider(history,hsv.value,{state,v->
                            val next=currentHsv.copy(value=v);hsv=next
                            currentWriteColor(state,next.color())
                        },0f..1f,0,Modifier.fillMaxWidth().testTag("$tagPrefix-brightness"),
                            SliderDefaults.colors(activeTrackColor=Color.Transparent,inactiveTrackColor=Color.Transparent))
                    }
                    OutlinedTextField(hex,{text->
                        hex=text.removePrefix("#").take(6);showError=false
                        if(!history.isActive(hexToken))hexToken=history.begin()
                        parseBackgroundColor("#"+hex)?.let{value->
                            hexToken?.let{token->history.preview(token){currentWriteColor(it,value)}}
                        }
                    },prefix={Text("#")},label={Text("HEX")},singleLine=true,isError=showError,
                        textStyle=MaterialTheme.typography.bodyMedium.copy(fontFamily=FontFamily.Monospace),
                        keyboardOptions=KeyboardOptions(imeAction=ImeAction.Done),
                        keyboardActions=KeyboardActions(onDone={finishHex();focus.clearFocus()}),
                        modifier=Modifier.fillMaxWidth().testTag("$tagPrefix-color").onFocusChanged {
                            if(focused && !it.isFocused)finishHex()
                            focused=it.isFocused
                        })
                }
            }
        }
        if(showError)Text("请输入六位十六进制颜色",color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
    }
}
