package io.vtm.tile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.termux.terminal.GlyphFootprint
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import com.termux.terminal.WcWidth
import com.termux.view.TerminalRenderer
import com.termux.view.TerminalGridGeometry
import com.termux.view.TapRegion
import com.termux.view.AnchorCellMarker
import com.termux.view.AnchorMaskStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil

/** One decoded draft image can be shared by the appearance and anchor previews. */
@Composable internal fun rememberTerminalPreviewBackground(background:WorkspaceBackground):Bitmap? {
    val context=LocalContext.current
    val images=remember(context){WorkspaceBackgroundImages(context)}
    return key(background.mode,background.image) {
        val image by produceState<Bitmap?>(null) {
            if(background.mode=="image")value=withContext(Dispatchers.IO){images.load(background.image)}
        }
        image
    }
}

@Composable internal fun WorkspaceTerminalAppearanceSettings(history:SettingsDraftHistory,onLoading:(Boolean)->Unit,
    bitmap:Bitmap?=rememberTerminalPreviewBackground(history.current.background)) {
    val context=LocalContext.current
    val draft=history.current.value
    val fonts=remember{WorkspaceFonts(context)}
    val styles=remember(draft.fontIds){fonts.styles(draft.fontIds)}
    Column(verticalArrangement=Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("终端预览",style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary)
            WorkspaceTerminalPreview(draft,bitmap)
            val simulated=listOf("粗体" to 1,"斜体" to 2,"粗斜体" to 3)
                .filter{(_,i)->styles.bold[i] || styles.italic[i]}.joinToString("、"){it.first}
            Text("支持同一家族 TTF/OTF，每文件最大 200 MiB。推荐使用等宽字体。"+
                if(simulated.isEmpty())"" else " $simulated 使用模拟效果。",
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Text("背景仅替换终端默认底色，程序指定的背景色仍会显示。保存后生效。",
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        WorkspaceFontSettings(history,onLoading)
        WorkspaceBackgroundSettings(history,bitmap)
    }
}

internal enum class TerminalPreviewMode { APPEARANCE, ANCHOR_MASK }

@Composable internal fun WorkspaceTerminalPreview(settings:WorkspaceSettingsValue,bitmap:Bitmap?,mode:TerminalPreviewMode=TerminalPreviewMode.APPEARANCE) {
    val background=settings.background.normalized()
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
        .background(if(background.mode=="color")Color(background.color)else Color.Black)
        .testTag(if(mode==TerminalPreviewMode.APPEARANCE)"terminal-preview" else "anchor-mask-preview").semantics {
            contentDescription=if(mode==TerminalPreviewMode.APPEARANCE)"终端外观演示：字体、样式和背景" else "锚点遮罩预览：ASCII、中文、emoji、组合字符"
            if(mode==TerminalPreviewMode.ANCHOR_MASK)stateDescription="#%06X · 透明度 %d%%".format(settings.terminalAnchorMaskColor and 0xffffff,settings.terminalAnchorMaskTransparencyPercent)
        }) {
        if(background.mode=="image" && bitmap!=null) {
            Image(bitmap.asImageBitmap(),null,Modifier.matchParentSize(),contentScale=ContentScale.Crop)
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha=background.dim)))
        }
        AndroidView(factory={TerminalAppearancePreview(it)},update={it.update(settings,mode)},
            modifier=Modifier.fillMaxWidth().padding(12.dp).wrapContentHeight())
    }
}

internal data class TerminalPreviewLine(val text:String,val sgr:String,val masked:Boolean=false)
internal val terminalPreviewLines=listOf(
    TerminalPreviewLine("VTM Workspace","1;97"),
    TerminalPreviewLine("已连接 · Secure session","32"),
    TerminalPreviewLine("任务完成 12/12 · 0 errors","1;3;97"),
    TerminalPreviewLine("提示：Ctrl+C 可中断任务","3;37"),
    TerminalPreviewLine("~/workspace $","36")
)

/** Split using terminal column widths, preserving complete Unicode code points and styles. */
internal fun terminalPreviewRows(columns:Int,mode:TerminalPreviewMode=TerminalPreviewMode.APPEARANCE):List<TerminalPreviewLine> {
    require(columns>=2)
    val lines=if(mode==TerminalPreviewMode.APPEARANCE)terminalPreviewLines else
        listOf(terminalPreviewLines.first().copy(text="A 中 😀 e\u0301",masked=true))+terminalPreviewLines.drop(1)
    return lines.flatMap { line ->
        val rows=mutableListOf<TerminalPreviewLine>()
        val text=StringBuilder();var width=0
        line.text.codePoints().forEach { codePoint ->
            val cells=WcWidth.width(codePoint).coerceAtLeast(0)
            if(width+cells>columns && text.isNotEmpty()) {
                rows+=line.copy(text=text.toString());text.setLength(0);width=0
            }
            text.appendCodePoint(codePoint);width+=cells
        }
        rows+=line.copy(text=text.toString());rows
    }
}

internal data class TerminalPreviewCell(val column:Int,val row:Int)

/** Recompute targets after wrapping; continuation cells resolve through the terminal's glyph ownership. */
internal fun terminalPreviewMaskCells(rows:List<TerminalPreviewLine>):List<TerminalPreviewCell> = buildList {
    rows.forEachIndexed { row,line ->
        if(line.masked) {
            var column=0
            line.text.codePoints().forEach { point ->
                val width=WcWidth.width(point).coerceAtLeast(0)
                if(width>0 && !Character.isWhitespace(point))add(TerminalPreviewCell(column+width-1,row))
                column+=width
            }
        }
    }
}

/** Measurement and painting only: no session, network connection, or native process. */
internal class TerminalAppearancePreview(context:Context):View(context) {
    private val fonts=WorkspaceFonts(context)
    private var fontIds:List<String>?=null
    private var fontSize=0f
    private var cellWidth=0f
    private var lineHeight=0f
    private var renderer:TerminalRenderer?=null
    private var emulator:TerminalEmulator?=null
    private var measuredColumns=0
    private var mode=TerminalPreviewMode.APPEARANCE
    private var maskArgb=0
    private var maskCells=emptyList<TerminalPreviewCell>()
    private val marker=AnchorCellMarker()
    // Keep the frame independent of the draft typography and wrapped content.
    private val previewHeight:Int by lazy {
        val pixels=(12f*resources.displayMetrics.density).toInt().coerceAtLeast(1)
        val baseline=TerminalRenderer(pixels,Typeface.MONOSPACE,1f)
        val paint=Paint().apply{typeface=Typeface.MONOSPACE;textSize=pixels.toFloat()}
        terminalPreviewLines.size*baseline.fontLineSpacing+baseline.fontLineSpacing+ceil(paint.ascent()).toInt()
    }
    internal var contentRows=0
        private set
    private val output=object:TerminalOutput(){
        override fun write(data:ByteArray,offset:Int,count:Int){}
        override fun titleChanged(old:String?,new:String?){}
        override fun onCopyTextToClipboard(text:String){}
        override fun onPasteTextFromClipboard(){}
        override fun onBell(){}
        override fun onColorsChanged(){}
    }
    fun update(value:WorkspaceSettingsValue,mode:TerminalPreviewMode=TerminalPreviewMode.APPEARANCE) {
        val typographyChanged=fontIds!=value.fontIds || fontSize!=value.font || cellWidth!=value.cellWidth || lineHeight!=value.lineHeight
        val contentChanged=this.mode!=mode
        val argb=AnchorMaskStyle.argb(value.terminalAnchorMaskColor,value.terminalAnchorMaskTransparencyPercent)
        val maskChanged=maskArgb!=argb
        this.mode=mode;maskArgb=argb
        if(typographyChanged) {
            fontIds=value.fontIds.toList();fontSize=value.font;cellWidth=value.cellWidth;lineHeight=value.lineHeight
            val styles=fonts.styles(value.fontIds)
            val pixels=(value.font*resources.displayMetrics.density).toInt().coerceAtLeast(1)
            renderer=TerminalRenderer(pixels,styles.faces[0],value.cellWidth,value.lineHeight).apply {
                setFontStyles(styles.faces,styles.bold,styles.italic);customBackground=true
            }
        }
        if(typographyChanged || contentChanged) { measuredColumns=0;requestLayout() }
        if(typographyChanged || contentChanged || maskChanged)invalidate()
    }
    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
        val width=resolveSize((320*resources.displayMetrics.density).toInt(),widthMeasureSpec)
        val current=renderer
        if(current==null){setMeasuredDimension(width,resolveSize(previewHeight,heightMeasureSpec));return}
        val columns=(width/current.fontWidth).toInt().coerceAtLeast(2)
        if(columns!=measuredColumns) {
            val rows=terminalPreviewRows(columns,mode)
            contentRows=rows.size
            maskCells=terminalPreviewMaskCells(rows)
            emulator=TerminalEmulator(output,columns,rows.size,8,16,rows.size,TermuxCallbacks()).also { e ->
                val text="\u001b[?25l"+rows.joinToString("\r\n"){"\u001b[0;${it.sgr}m${it.text}"}+"\u001b[0m"
                val bytes=text.toByteArray();e.append(bytes,bytes.size)
            }
            measuredColumns=columns
        }
        setMeasuredDimension(width,resolveSize(previewHeight,heightMeasureSpec))
    }
    internal fun maskRegions():List<TapRegion> {
        val e=emulator?:return emptyList()
        val r=renderer?:return emptyList()
        if(mode!=TerminalPreviewMode.ANCHOR_MASK || width<=0 || height<=0)return emptyList()
        return maskCells.flatMap { cell -> GlyphFootprint.at(e.screen,cell.column,cell.row,0,measuredColumns,contentRows) }
            .mapNotNull { span ->
                val first=TerminalGridGeometry.cell(span.left,span.row,measuredColumns,contentRows,width,height,false,r.fontWidth,r.fontLineSpacing,r.topPadding)
                val last=TerminalGridGeometry.cell(span.right-1,span.row,measuredColumns,contentRows,width,height,false,r.fontWidth,r.fontLineSpacing,r.topPadding)
                val region=TapRegion(first.left.coerceIn(0f,width.toFloat()),first.top.coerceIn(0f,height.toFloat()),
                    last.right.coerceIn(0f,width.toFloat()),first.bottom.coerceIn(0f,height.toFloat()))
                region.takeIf{it.width()>0f && it.height()>0f}
            }
    }
    override fun onDraw(canvas:Canvas) {
        super.onDraw(canvas)
        val saved=canvas.save()
        try {
            canvas.clipRect(0,0,width,height)
            emulator?.let{renderer?.render(it,canvas,0,-1,-1,-1,-1)}
            for(region in maskRegions())marker.drawMask(canvas,region,maskArgb)
        } finally {canvas.restoreToCount(saved)}
    }
}
