package com.openterface.keymod.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

public class MaskTransformationMethodTest {

    private static CharSequence mask(CharSequence source) {
        return MaskTransformationMethod.getInstance().getTransformation(source, null);
    }

    @Test
    public void getTransformation_isSingletonMask() {
        assertSame(MaskTransformationMethod.getInstance(), MaskTransformationMethod.getInstance());
    }

    @Test
    public void masksEveryNonLineBreakCharacter_withSameLength() {
        CharSequence out = mask("TxaGuest2026");

        assertEquals(12, out.length());
        for (int i = 0; i < out.length(); i++) {
            assertEquals(MaskTransformationMethod.MASK_CHAR, out.charAt(i));
        }
    }

    @Test
    public void preservesLineBreaks() {
        CharSequence out = mask("line1\nline2\r\nline3");

        assertEquals("line1\nline2\r\nline3".length(), out.length());
        assertEquals('\n', out.charAt(5));
        assertEquals('\r', out.charAt(11));
        assertEquals('\n', out.charAt(12));
        assertEquals(MaskTransformationMethod.MASK_CHAR, out.charAt(0));
    }

    @Test
    public void toStringAndGetChars_matchCharAt() {
        CharSequence source = "ab\ncd";
        CharSequence out = mask(source);

        assertEquals("••\n••", out.toString());

        char[] buf = new char[out.length()];
        ((android.text.GetChars) out).getChars(0, out.length(), buf, 0);
        assertEquals("••\n••", new String(buf));
    }

    @Test
    public void sourceIsNotModified() {
        String source = "TxaGuest2026";
        mask(source);
        assertEquals("TxaGuest2026", source);
        assertNotEquals(source, mask(source).toString());
    }

    @Test
    public void nullSource_returnsNull() {
        assertNull(MaskTransformationMethod.getInstance().getTransformation(null, null));
    }
}
