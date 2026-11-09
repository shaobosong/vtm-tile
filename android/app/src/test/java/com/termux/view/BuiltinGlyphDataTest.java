package com.termux.view;

import org.junit.Test;
import static org.junit.Assert.*;

public class BuiltinGlyphDataTest {
    @Test public void exactly324AssignedGlyphsAreCovered() {
        int count=0;
        for(int cp=0;cp<=0x10ffff;cp++) {
            boolean expected=(cp>=0x2500 && cp<=0x259f) || (cp>=0xe0b0 && cp<=0xe0bf) ||
                (cp>=0x1fb00 && cp<=0x1fb94 && cp!=0x1fb93);
            assertEquals(Integer.toHexString(cp),expected,BuiltinGlyphData.supports(cp));
            if(expected)count++;
        }
        assertEquals(324,count);
    }
    @Test public void allInstructionsAreCompleteAndPathsHavePoints() {
        for(int cp=0x2500;cp<=0x1fb94;cp++) {
            BuiltinGlyphData.Instruction[] data=BuiltinGlyphData.get(cp);
            if(data==null)continue;
            assertTrue(data.length>=1 && data.length<=4);
            for(BuiltinGlyphData.Instruction i:data) {
                assertNotNull(i.shape);assertNotNull(i.x1);assertNotNull(i.y1);assertNotNull(i.x2);assertNotNull(i.y2);
                assertTrue(Float.isFinite(i.x1.resolve(40,2)));
                assertTrue(Float.isFinite(i.y2.resolve(40,2)));
            }
        }
    }
    @Test public void halfBlocksAndSupplementaryCharactersHaveCorrectGeometry() {
        BuiltinGlyphData.Instruction upper=BuiltinGlyphData.get(0x2580)[0];
        BuiltinGlyphData.Instruction lower=BuiltinGlyphData.get(0x2584)[0];
        assertEquals(0f,upper.y1.resolve(40,2),0f);
        assertEquals(20f,upper.y2.resolve(40,2),0f);
        assertEquals(20f,lower.y1.resolve(40,2),0f);
        assertEquals(40f,lower.y2.resolve(40,2),0f);
        String sextant=new String(Character.toChars(0x1fb00));
        assertEquals(2,sextant.length());
        assertTrue(BuiltinGlyphData.supports(sextant.codePointAt(0)));
        assertFalse(BuiltinGlyphData.supports(sextant.charAt(0)));
        assertNull(BuiltinGlyphData.get(0x1fb93));
    }
}
