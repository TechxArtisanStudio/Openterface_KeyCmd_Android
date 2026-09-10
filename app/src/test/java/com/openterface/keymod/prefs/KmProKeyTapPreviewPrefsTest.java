package com.openterface.keymod.prefs;

import static org.junit.Assert.*;

import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * Unit tests for {@link KmProKeyTapPreviewPrefs}.
 *
 * <p>Covers:
 * <ul>
 *   <li>Default value (true)</li>
 *   <li>Read/write round-trip</li>
 * </ul>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class KmProKeyTapPreviewPrefsTest {

    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("AppPrefs", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test
    public void read_defaultTrue() {
        assertTrue("Default tap preview should be true", KmProKeyTapPreviewPrefs.read(context));
    }

    @Test
    public void writeFalse_thenRead() {
        KmProKeyTapPreviewPrefs.write(context, false);
        assertFalse(KmProKeyTapPreviewPrefs.read(context));
    }

    @Test
    public void writeTrue_afterFalse_thenRead() {
        KmProKeyTapPreviewPrefs.write(context, false);
        assertFalse(KmProKeyTapPreviewPrefs.read(context));

        KmProKeyTapPreviewPrefs.write(context, true);
        assertTrue(KmProKeyTapPreviewPrefs.read(context));
    }
}
