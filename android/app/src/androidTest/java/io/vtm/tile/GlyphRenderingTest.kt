package io.vtm.tile

import android.graphics.*
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import com.termux.terminal.TerminalColors
import com.termux.terminal.TextStyle
import com.termux.terminal.WcWidth
import com.termux.view.TerminalRenderer
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

/** Bitmap rendering only. No TerminalSession, PTY or native process. */
class GlyphRenderingTest {
    private fun emulator(text:String)=TerminalEmulator(object:TerminalOutput() {
        override fun write(data:ByteArray,offset:Int,count:Int){}
        override fun titleChanged(oldTitle:String?,newTitle:String?){}
        override fun onCopyTextToClipboard(text:String?){}
        override fun onPasteTextFromClipboard(){}
        override fun onBell(){}
        override fun onColorsChanged(){}
    },12,4,12,24,10,null).also {
        val bytes=("\u001b[?25l"+text).toByteArray();it.append(bytes,bytes.size)
    }
    private fun ink(bitmap:Bitmap,left:Int=0,right:Int=bitmap.width):Rect {
        val bounds=Rect(bitmap.width,bitmap.height,0,0)
        for(y in 0 until bitmap.height)for(x in left until min(right,bitmap.width)) {
            if(Color.red(bitmap.getPixel(x,y))>100) {
                bounds.left=min(bounds.left,x);bounds.top=min(bounds.top,y)
                bounds.right=max(bounds.right,x+1);bounds.bottom=max(bounds.bottom,y+1)
            }
        }
        assertFalse("No visible glyph",bounds.isEmpty)
        return bounds
    }
    @Test fun geometricSymbolsKeepTheirFontProportions() {
        for(size in listOf(32,48))for(style in listOf(0,1,3)) {
            val face=Typeface.MONOSPACE
            val renderer=TerminalRenderer(size,face)
            val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface=face;textSize=size.toFloat();color=Color.WHITE
                isFakeBoldText=style==1;textSkewX=if(style==3)-.35f else 0f
            }
            for(symbol in listOf("□","◉","○","●","■")) {
                val reference=Bitmap.createBitmap(192,192,Bitmap.Config.ARGB_8888)
                val actual=Bitmap.createBitmap(192,192,Bitmap.Config.ARGB_8888)
                try {
                    Canvas(reference).drawText(symbol,32f,96f,paint)
                    renderer.render(emulator("\u001b[${style};97m$symbol"),Canvas(actual),0,-1,-1,-1,-1)
                    val source=ink(reference);val fitted=ink(actual)
                    val sx=fitted.width().toFloat()/source.width()
                    val sy=fitted.height().toFloat()/source.height()
                    assertTrue("$symbol size=$size style=$style sx=$sx sy=$sy",abs(sx-sy)<.16f)
                    assertTrue(fitted.width()<=ceil(renderer.fontWidth*WcWidth.width(symbol[0].code)).toInt()+2)
                } finally {reference.recycle();actual.recycle()}
            }
        }
    }
    @Test fun fittingDoesNotMoveFollowingTextOrChangeLogicalColumns() {
        for(face in listOf(Typeface.MONOSPACE,brailleFace())) {
            val renderer=TerminalRenderer(32,face)
            for(prefix in listOf("□","◉","中","e\u0301","□□","─","█","⠿","⣶","⠿⣶")) {
                val columns=prefix.codePoints().toArray().sumOf{WcWidth.width(it)}
                val reference=Bitmap.createBitmap(384,192,Bitmap.Config.ARGB_8888)
                val actual=Bitmap.createBitmap(384,192,Bitmap.Config.ARGB_8888)
                try {
                    val terminal=emulator(prefix+"\u001b[31mA")
                    assertEquals(columns+1,terminal.cursorCol)
                    renderer.render(terminal,Canvas(actual),0,-1,-1,-1,-1)
                    renderer.render(emulator(" ".repeat(columns)+"\u001b[31mA"),Canvas(reference),0,-1,-1,-1,-1)
                    // The red sentinel must render identically regardless of preceding glyph fitting.
                    for(y in 0 until actual.height)for(x in 0 until actual.width) {
                        fun red(pixel:Int)=Color.red(pixel)>Color.green(pixel)+30
                        assertEquals("$prefix x=$x y=$y",red(reference.getPixel(x,y)),red(actual.getPixel(x,y)))
                    }
                } finally {reference.recycle();actual.recycle()}
            }
        }
    }
    @Test fun decorationsAndBackgroundStillSpanTheCell() {
        val renderer=TerminalRenderer(32,Typeface.MONOSPACE)
        for(style in listOf("4","9","1;3;4")) {
            val bitmap=Bitmap.createBitmap(384,192,Bitmap.Config.ARGB_8888)
            try {
                renderer.render(emulator("\u001b[${style};97;44m◉\u001b[0mA"),Canvas(bitmap),0,-1,-1,-1,-1)
                // Decorations keep their baseline and span the grid even when the glyph shrinks.
                val lineY=if(style=="9")renderer.fontLineSpacing-32*.3f else renderer.fontLineSpacing+32/12f
                for(x in 1 until floor(renderer.fontWidth).toInt()-1)
                    assertTrue("$style decoration at $x",Color.red(bitmap.getPixel(x,ceil(lineY).toInt()))>200)
            } finally {bitmap.recycle()}
        }
        val palette=TerminalColors().mCurrentColors
        for(inverse in listOf(false,true))for(selected in listOf(false,true)) {
            val bitmap=Bitmap.createBitmap(384,192,Bitmap.Config.ARGB_8888)
            try {
                val terminal=emulator("\u001b[97;44m"+(if(inverse)"\u001b[7m" else "")+"◉")
                renderer.render(terminal,Canvas(bitmap),0,if(selected)0 else -1,if(selected)0 else -1,0,0)
                val expected=if(inverse xor selected)palette[15] else palette[4]
                // Interior corner is outside the centered glyph and must retain full cell coverage.
                val metrics=Paint().apply{typeface=Typeface.MONOSPACE;textSize=32f}
                val rowTop=renderer.fontLineSpacing+ceil(metrics.ascent()).toInt()
                assertEquals(expected,bitmap.getPixel(1,rowTop+1))
            } finally {bitmap.recycle()}
        }
    }
    @Test fun verticalBoxDrawingConnectsAcrossTerminalRowsWithAndWithoutFit() {
        for(size in listOf(16,24,37))for(face in listOf(Typeface.MONOSPACE,Typeface.SERIF))for(fit in listOf(false,true)) {
            val renderer=TerminalRenderer(size,face)
            for(symbol in listOf("│","┃","║")) {
                val bitmap=Bitmap.createBitmap(257,384,Bitmap.Config.ARGB_8888)
                try {
                    renderer.render(emulator("$symbol\r\n$symbol\r\n$symbol"),Canvas(bitmap),0,-1,-1,-1,-1,257,384,fit)
                    val paint=Paint().apply{typeface=face;textSize=size.toFloat()}
                    val top=if(fit)0 else renderer.fontLineSpacing+ceil(paint.ascent()).toInt()
                    val height=if(fit)96f else renderer.fontLineSpacing.toFloat()
                    val width=if(fit)257f/12 else renderer.fontWidth
                    for(y in top until top+(height*3).toInt()) {
                        assertTrue("$symbol size=$size fit=$fit gap at $y",(0 until ceil(width).toInt()).any{x->Color.red(bitmap.getPixel(x,y))>100})
                    }
                } finally {bitmap.recycle()}
            }
        }
    }
    private fun brailleFace() = Typeface.createFromAsset(
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets,
        "braille-fit.ttf")

    @Test fun fittedBraillePreservesUpperAndLowerDotRows() {
        val face=brailleFace()
        for(size in listOf(24,32,48))for(style in listOf(0,1,3))for(fit in listOf(false,true)) {
            val renderer=TerminalRenderer(size,face)
            val paint=Paint().apply{typeface=face;textSize=size.toFloat()}
            assertTrue("Fixture must trigger fitting",paint.measureText("⠿")>renderer.fontWidth*1.01f)
            fun bounds(symbol:String):Rect {
                val bitmap=Bitmap.createBitmap(384,256,Bitmap.Config.ARGB_8888)
                try {
                    renderer.render(emulator("\u001b[${style};97m$symbol"),Canvas(bitmap),0,-1,-1,-1,-1,384,256,fit)
                    return ink(bitmap)
                } finally {bitmap.recycle()}
            }
            val upper=bounds("⠿");val lower=bounds("⣶")
            assertTrue("size=$size style=$style fit=$fit: upper dot rows lost",lower.top>upper.top+1)
            assertTrue("size=$size style=$style fit=$fit: lower dot rows lost",lower.bottom>upper.bottom+1)
            assertTrue("Equal patterns must keep equal heights",abs(upper.height()-lower.height())<=2)
        }
    }

    @Test fun allBraillePatternsKeepTheirDotsAndLogicalColumn() {
        val renderer=TerminalRenderer(48,brailleFace())
        val bitmap=Bitmap.createBitmap(192,192,Bitmap.Config.ARGB_8888)
        try {
            renderer.render(emulator("\u001b[97m⣿"),Canvas(bitmap),0,-1,-1,-1,-1)
            val grid=ink(bitmap)
            val dotBits=intArrayOf(0,1,2,6,3,4,5,7)
            for(mask in 0..255) {
                bitmap.eraseColor(Color.TRANSPARENT)
                val terminal=emulator("\u001b[97m"+(0x2800+mask).toChar())
                assertEquals("braille mask=$mask",1,terminal.cursorCol)
                renderer.render(terminal,Canvas(bitmap),0,-1,-1,-1,-1)
                // Fixed fixture grid: 120-unit dots, 250-unit row pitch; all
                // patterns must retain the same eight positions as the full cell.
                for(column in 0..1)for(row in 0..3) {
                    val x=(grid.left+grid.width()*(60+200*column)/320f).toInt()
                    val y=(grid.top+grid.height()*(60+250*row)/870f).toInt()
                    val expected=mask and (1 shl dotBits[column*4+row]) != 0
                    assertEquals("mask=$mask column=$column row=$row",expected,
                        Color.red(bitmap.getPixel(x,y))>100)
                }
                // Each fixture dot produces one contiguous ink band in its column.
                // Count bands independently on the left and right, including the empty pattern.
                for(column in 0..1) {
                    val left=if(column==0)0 else ceil(renderer.fontWidth/2).toInt()
                    val right=if(column==0)left+floor(renderer.fontWidth/2).toInt() else ceil(renderer.fontWidth).toInt()
                    var bands=0;var previous=false
                    for(y in 0 until bitmap.height) {
                        val present=(left until right).any{x->Color.red(bitmap.getPixel(x,y))>100}
                        if(present && !previous)bands++
                        previous=present
                    }
                    val bits=if(column==0)0x47 else 0xb8
                    assertEquals("mask=$mask column=$column",Integer.bitCount(mask and bits),bands)
                }
            }
        } finally {bitmap.recycle()}
    }

    @Test fun cursorGeometryDoesNotShrinkWithGlyphs() {
        val renderer=TerminalRenderer(32,Typeface.MONOSPACE)
        for(style in listOf(0,1,2)) {
            fun draw(text:String):Bitmap {
                val terminal=emulator(text+"\r\u001b[${style*2+2} q\u001b[?25h")
                terminal.setCursorBlinkingEnabled(false)
                return Bitmap.createBitmap(192,192,Bitmap.Config.ARGB_8888).also {
                    renderer.render(terminal,Canvas(it),0,-1,-1,-1,-1)
                }
            }
            val plain=draw(" ");val symbol=draw("◉")
            try {
                val cursor=TerminalColors().mCurrentColors[TextStyle.COLOR_INDEX_CURSOR]
                val bottom=(0 until 192).last{y->(0 until 192).any{x->plain.getPixel(x,y)==cursor}}
                var checked=0
                for(y in 0 until 192)for(x in 0 until 192) {
                    // The bottom edge is outside the centered symbol, for all cursor shapes.
                    if(y==bottom && plain.getPixel(x,y)==cursor) {
                        assertEquals("cursor style=$style x=$x y=$y",cursor,symbol.getPixel(x,y));checked++
                    }
                }
                assertTrue("No cursor pixels checked",checked>0)
            } finally {plain.recycle();symbol.recycle()}
        }
    }
}
