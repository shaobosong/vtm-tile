package com.termux.view;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalOutput;
import com.termux.terminal.WcWidth;
import org.junit.Test;
import static org.junit.Assert.*;

/** Offscreen geometry only: no session, PTY or process. */
public class BuiltinGlyphRendererTest {
    private TerminalEmulator terminal(String text) {
        TerminalOutput output=new TerminalOutput() {
            @Override public void write(byte[] data,int offset,int count) {}
            @Override public void titleChanged(String oldTitle,String title) {}
            @Override public void onCopyTextToClipboard(String text) {}
            @Override public void onPasteTextFromClipboard() {}
            @Override public void onBell() {}
            @Override public void onColorsChanged() {}
        };
        TerminalEmulator terminal=new TerminalEmulator(output,12,4,12,24,10,null);
        byte[] bytes=("\033[?25l\033[97m"+text).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        terminal.append(bytes,bytes.length);
        return terminal;
    }
    @Test public void terminalUsesUnifiedRendererForAllCategoriesIncludingSurrogatePairs() {
        for(int cp:new int[]{0x2502,0x2580,0x2584,0x2588,0xe0b0,0xe0b4,0x1fb00,0x1fb3c,0x1fb94}) {
            for(Typeface face:new Typeface[]{Typeface.MONOSPACE,Typeface.SERIF}) {
                TerminalRenderer renderer=new TerminalRenderer(32,face);
                Bitmap actual=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888);
                Bitmap expected=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888);
                try {
                    TerminalEmulator terminal=terminal("\033[3m"+new String(Character.toChars(cp)));
                    assertEquals(WcWidth.width(cp),terminal.getCursorCol());
                    renderer.render(terminal,new Canvas(actual),0,-1,-1,-1,-1);
                    Paint metrics=new Paint();metrics.setTypeface(face);metrics.setTextSize(32);
                    float top=renderer.getFontLineSpacing()+(float)Math.ceil(metrics.ascent());
                    new BuiltinGlyphRenderer().draw(new Canvas(expected),cp,0,top,
                        renderer.getFontWidth()*WcWidth.width(cp),top+renderer.getFontLineSpacing(),32,Color.WHITE,false);
                    int[] a=new int[256*256],b=new int[a.length];
                    actual.getPixels(a,0,256,0,0,256,256);expected.getPixels(b,0,256,0,0,256,256);
                    assertArrayEquals("font="+face+" cp="+Integer.toHexString(cp),b,a);
                } finally {actual.recycle();expected.recycle();}
            }
        }
    }
    @Test public void fullAtlasAndUnmappedFallback() throws java.io.IOException {
        Bitmap atlas=Bitmap.createBitmap(20*32,17*48,Bitmap.Config.ARGB_8888);
        try {
            BuiltinGlyphRenderer renderer=new BuiltinGlyphRenderer();
            Canvas canvas=new Canvas(atlas);
            int count=0;
            for(int cp=0x2500;cp<=0x1fb94;cp++)if(BuiltinGlyphData.supports(cp)) {
                int x=count%20*32,y=count/20*48;
                assertTrue(renderer.draw(canvas,cp,x,y,x+32,y+48,24,Color.WHITE,false));count++;
            }
            assertEquals(324,count);
            assertFalse(renderer.draw(canvas,0x1fb93,0,0,32,48,24,Color.WHITE,false));
            assertFalse(renderer.draw(canvas,0x25a1,0,0,32,48,24,Color.WHITE,false));
            java.io.File output=new java.io.File(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir(),"builtin-glyph-atlas.png");
            try(java.io.OutputStream stream=new java.io.FileOutputStream(output)) {
                assertTrue(atlas.compress(Bitmap.CompressFormat.PNG,100,stream));
            }
        } finally {atlas.recycle();}
    }
    @Test public void lowerBlockAboveUpperBlockJoinsButOppositeOrderKeepsItsGap() {
        BuiltinGlyphRenderer renderer=new BuiltinGlyphRenderer();
        Bitmap bitmap=Bitmap.createBitmap(40,80,Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas=new Canvas(bitmap);
            renderer.draw(canvas,0x2584,0,0,40,40,24,Color.WHITE,false);
            renderer.draw(canvas,0x2580,0,40,40,80,24,Color.WHITE,false);
            for(int y=20;y<60;y++)for(int x=0;x<40;x++)assertEquals(Color.WHITE,bitmap.getPixel(x,y));
            bitmap.eraseColor(Color.TRANSPARENT);
            renderer.draw(canvas,0x2580,0,0,40,40,24,Color.WHITE,false);
            renderer.draw(canvas,0x2584,0,40,40,80,24,Color.WHITE,false);
            for(int y=20;y<60;y++)for(int x=0;x<40;x++)assertEquals(Color.TRANSPARENT,bitmap.getPixel(x,y));
        } finally {bitmap.recycle();}
    }
    @Test public void shadesHaveStableCoverageAndInversePattern() {
        BuiltinGlyphRenderer renderer=new BuiltinGlyphRenderer();
        Bitmap bitmap=Bitmap.createBitmap(40,40,Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas=new Canvas(bitmap);
            for(int cp=0x2591;cp<=0x2593;cp++) {
                bitmap.eraseColor(Color.TRANSPARENT);
                renderer.draw(canvas,cp,0,0,40,40,24,Color.RED,false);
                int filled=0;
                for(int y=0;y<40;y++)for(int x=0;x<40;x++)if(bitmap.getPixel(x,y)==Color.RED)filled++;
                assertEquals((cp-0x2590)*400,filled);
            }
            bitmap.eraseColor(Color.TRANSPARENT);
            renderer.draw(canvas,0x2592,0,0,20,40,24,Color.WHITE,false);
            renderer.draw(canvas,0x1fb90,20,0,40,40,24,Color.WHITE,false);
            for(int y=0;y<40;y++)for(int x=0;x<20;x++)assertNotEquals(bitmap.getPixel(x,y),bitmap.getPixel(x+20,y));
        } finally {bitmap.recycle();}
    }
    @Test public void verticalAndHorizontalLinesHaveNoSeamsAtFractionalBoundaries() {
        BuiltinGlyphRenderer renderer = new BuiltinGlyphRenderer();
        for (int size : new int[]{12,24,37}) for (boolean bold : new boolean[]{false,true}) {
            for (int code : new int[]{0x2502,0x2503,0x2551}) {
                Bitmap bitmap = Bitmap.createBitmap(41,137,Bitmap.Config.ARGB_8888);
                try {
                    Canvas canvas = new Canvas(bitmap);
                    for (int row=0;row<4;row++) renderer.draw(canvas,code,0,row*137/4f,41,(row+1)*137/4f,size,Color.WHITE,bold);
                    for (int y=0;y<137;y++) {
                        boolean present=false;
                        for(int x=0;x<41;x++) present |= Color.alpha(bitmap.getPixel(x,y))>200;
                        assertTrue("vertical gap code="+code+" y="+y,present);
                    }
                } finally { bitmap.recycle(); }
            }
            for (int code : new int[]{0x2500,0x2501,0x2550}) {
                Bitmap bitmap=Bitmap.createBitmap(137,41,Bitmap.Config.ARGB_8888);
                try {
                    Canvas canvas=new Canvas(bitmap);
                    for(int col=0;col<4;col++) renderer.draw(canvas,code,col*137/4f,0,(col+1)*137/4f,41,size,Color.WHITE,bold);
                    for(int x=0;x<137;x++) {
                        boolean present=false;
                        for(int y=0;y<41;y++) present |= Color.alpha(bitmap.getPixel(x,y))>200;
                        assertTrue("horizontal gap code="+code+" x="+x,present);
                    }
                } finally { bitmap.recycle(); }
            }
        }
    }
    @Test public void dashedAndHalfLinesKeepIntentionalGapsAndDoubleCrossKeepsItsHole() {
        BuiltinGlyphRenderer renderer=new BuiltinGlyphRenderer();
        Bitmap bitmap=Bitmap.createBitmap(40,40,Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas=new Canvas(bitmap);
            renderer.draw(canvas,0x2506,0,0,40,40,24,Color.WHITE,false);
            int empty=0,filled=0;
            for(int y=0;y<40;y++) {if(Color.alpha(bitmap.getPixel(20,y))==0)empty++;else filled++;}
            assertTrue(empty>0 && filled>0);
            bitmap.eraseColor(Color.TRANSPARENT);
            renderer.draw(canvas,0x2575,0,0,40,40,24,Color.WHITE,false);
            assertTrue(Color.alpha(bitmap.getPixel(20,0))>0);
            assertEquals(Color.TRANSPARENT,bitmap.getPixel(20,20));
            assertEquals(Color.TRANSPARENT,bitmap.getPixel(20,39));
            bitmap.eraseColor(Color.TRANSPARENT);
            renderer.draw(canvas,0x256c,0,0,40,40,24,Color.WHITE,false);
            assertEquals(Color.TRANSPARENT,bitmap.getPixel(20,20));
        } finally {bitmap.recycle();}
    }
    @Test public void everyCodePointDrawsInsideItsCell() {
        BuiltinGlyphRenderer renderer=new BuiltinGlyphRenderer();
        Bitmap bitmap=Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas=new Canvas(bitmap);
            for(int code=0;code<=0x1fb94;code++) {
                if(!BuiltinGlyphData.supports(code))continue;
                bitmap.eraseColor(Color.TRANSPARENT);
                renderer.draw(canvas,code,4,4,44,44,24,Color.WHITE,false);
                int ink=0;
                for(int y=0;y<48;y++)for(int x=0;x<48;x++) {
                    if(Color.alpha(bitmap.getPixel(x,y))>0) {ink++;assertTrue(x>=4 && x<44 && y>=4 && y<44);}
                }
                assertTrue("empty glyph "+Integer.toHexString(code),ink>0);
            }
        } finally {bitmap.recycle();}
    }
    @Test public void cornersAndJunctionsMeetTheirRails() {
        BuiltinGlyphRenderer renderer=new BuiltinGlyphRenderer();
        Bitmap bitmap=Bitmap.createBitmap(40,40,Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas=new Canvas(bitmap);
            // Connected corner paths: outer and inner rails must both meet at the corner.
            for(int code : new int[]{0x2554,0x2557,0x255a,0x255d}) {
                bitmap.eraseColor(Color.TRANSPARENT);
                renderer.draw(canvas,code,0,0,40,40,24,Color.WHITE,false);
                assertTrue(Color.alpha(bitmap.getPixel(18,18))>0);
                assertTrue(Color.alpha(bitmap.getPixel(22,22))>0);
            }
            bitmap.eraseColor(Color.TRANSPARENT);
            renderer.draw(canvas,0x253c,0,0,40,40,24,Color.WHITE,false);
            for(int i=0;i<40;i++) {
                assertEquals(Color.WHITE,bitmap.getPixel(20,i));
                assertEquals(Color.WHITE,bitmap.getPixel(i,20));
            }
        } finally {bitmap.recycle();}
    }
}
