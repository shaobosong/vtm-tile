package com.termux.view

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.termux.terminal.DirectScreen
import com.termux.terminal.GlyphFootprint
import org.junit.Assert.*
import org.junit.Test

class AnchorCellMarkerTest {
    private fun composite(background:Int,overlay:Int):Int {
        val alpha=Color.alpha(overlay)
        fun channel(b:Int,s:Int)=(s*alpha+b*(255-alpha)+127)/255
        return Color.rgb(channel(Color.red(background),Color.red(overlay)),channel(Color.green(background),Color.green(overlay)),
            channel(Color.blue(background),Color.blue(overlay)))
    }
    private fun assertColor(expected:Int,actual:Int) {
        assertEquals(Color.alpha(expected),Color.alpha(actual))
        assertEquals(Color.red(expected).toFloat(),Color.red(actual).toFloat(),1f)
        assertEquals(Color.green(expected).toFloat(),Color.green(actual).toFloat(),1f)
        assertEquals(Color.blue(expected).toFloat(),Color.blue(actual).toFloat(),1f)
    }

    @Test fun translucentMaskBlendsUniformlyWithoutOpaqueOutlinesOnLightAndDarkBackgrounds() {
        for(background in listOf(Color.BLACK,Color.WHITE,Color.rgb(30,90,140))) {
            val bitmap=Bitmap.createBitmap(120,120,Bitmap.Config.ARGB_8888)
            try {
                val canvas=Canvas(bitmap);canvas.drawColor(background)
                val argb=AnchorMaskStyle.argb(AnchorMaskStyle.DEFAULT_COLOR,75)
                AnchorCellMarker().drawMask(canvas,TapRegion(20f,20f,100f,100f),argb)
                for((x,y) in listOf(20 to 50,21 to 50,23 to 50,60 to 60,40 to 50))assertColor(composite(background,argb),bitmap.getPixel(x,y))
                assertEquals(background,bitmap.getPixel(19,50));assertEquals(background,bitmap.getPixel(100,50))
                assertEquals(background,bitmap.getPixel(50,19));assertEquals(background,bitmap.getPixel(50,100))
            } finally {bitmap.recycle()}
        }
    }

    @Test fun fullyTransparentAndFullyOpaqueSettingsHaveExactResultsEvenForOnePixelCells() {
        for(transparency in listOf(0,100)) {
            val bitmap=Bitmap.createBitmap(40,40,Bitmap.Config.ARGB_8888)
            try {
                val canvas=Canvas(bitmap);canvas.drawColor(Color.YELLOW)
                val rgb=0xff123456.toInt()
                AnchorCellMarker().drawMask(canvas,TapRegion(20f,10f,21f,30f),AnchorMaskStyle.argb(rgb,transparency))
                assertEquals(if(transparency==0)rgb else Color.YELLOW,bitmap.getPixel(20,15))
                assertEquals(Color.YELLOW,bitmap.getPixel(19,15));assertEquals(Color.YELLOW,bitmap.getPixel(21,15))
            } finally {bitmap.recycle()}
        }
    }

    @Test fun missingFragmentsRemainUnpaintedAndSharedRowEdgesDoNotAccumulateAlpha() {
        val screen=object:DirectScreen(5,3) {
            private fun present(i:Int)=i/5<2 && i%5<4 && i!=1
            override fun text(i:Int)=if(present(i))"大" else ""
            override fun foreground(i:Int)=0
            override fun background(i:Int)=0
            override fun effects(i:Int)=0
            override fun width(i:Int)=4
            override fun height(i:Int)=2
            override fun offsetX(i:Int)=if(present(i))i%5+1 else 0
            override fun offsetY(i:Int)=if(present(i))i/5+1 else 0
        }
        val bitmap=Bitmap.createBitmap(100,60,Bitmap.Config.ARGB_8888)
        try {
            val canvas=Canvas(bitmap);canvas.drawColor(Color.BLACK)
            val marker=AnchorCellMarker();val argb=AnchorMaskStyle.argb(AnchorMaskStyle.DEFAULT_COLOR,75)
            for(span in GlyphFootprint.at(screen,0,0,0,5,3)) {
                val first=TerminalGridGeometry.cell(span.left,span.row,5,3,100,60,true,20f,20,0)
                val last=TerminalGridGeometry.cell(span.right-1,span.row,5,3,100,60,true,20f,20,0)
                marker.drawMask(canvas,TapRegion(first.left,first.top,last.right,first.bottom),argb)
            }
            assertEquals(Color.BLACK,bitmap.getPixel(30,10))
            for((x,y) in listOf(10 to 10,50 to 10,10 to 19,10 to 20,30 to 30))assertColor(composite(Color.BLACK,argb),bitmap.getPixel(x,y))
        } finally {bitmap.recycle()}
    }

}
