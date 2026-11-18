package com.openterface.keymod.keymap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Guards the migration contract for {@code AppPrefs/km_pro_keyboard_layout}: every value an
 * earlier build could have written must keep resolving to the same layout, and anything
 * unexpected must degrade to US instead of throwing.
 */
public class LegacyPrefMappingTest {

    @Test
    public void canonicalIdsRoundTrip() {
        Set<String> persisted = new LinkedHashSet<>();
        for (LayoutId id : LayoutId.ordered()) {
            persisted.add(id.prefId());
            assertEquals(id, LayoutId.fromPref(id.prefId()));
        }
        assertEquals(10, persisted.size());
    }

    @Test
    public void legacyValuesFromEarlierBuildsStillResolve() {
        // The ten values shipped by KmProKeyboardLayoutPrefs before LayoutId existed.
        assertEquals(LayoutId.US, LayoutId.fromPref("us"));
        assertEquals(LayoutId.UK, LayoutId.fromPref("uk"));
        assertEquals(LayoutId.IT, LayoutId.fromPref("it"));
        assertEquals(LayoutId.ES_LATAM, LayoutId.fromPref("es_latam"));
        assertEquals(LayoutId.ES_SPAIN, LayoutId.fromPref("es_spain"));
        assertEquals(LayoutId.DE, LayoutId.fromPref("de"));
        assertEquals(LayoutId.FR, LayoutId.fromPref("fr"));
        assertEquals(LayoutId.BE, LayoutId.fromPref("be"));
        assertEquals(LayoutId.JP, LayoutId.fromPref("jp"));
        assertEquals(LayoutId.DK, LayoutId.fromPref("dk"));
    }

    @Test
    public void localeStyleAliasesResolve() {
        assertEquals(LayoutId.US, LayoutId.fromPref("en"));
        assertEquals(LayoutId.US, LayoutId.fromPref("en-US"));
        assertEquals(LayoutId.UK, LayoutId.fromPref("en_gb"));
        assertEquals(LayoutId.ES_SPAIN, LayoutId.fromPref("es"));
        assertEquals(LayoutId.ES_LATAM, LayoutId.fromPref("es-419"));
        assertEquals(LayoutId.DE, LayoutId.fromPref("de-DE"));
        assertEquals(LayoutId.FR, LayoutId.fromPref("fr-FR"));
        assertEquals(LayoutId.JP, LayoutId.fromPref("ja"));
        assertEquals(LayoutId.DK, LayoutId.fromPref("da"));
    }

    @Test
    public void unknownValuesFallBackToUs() {
        assertEquals(LayoutId.US, LayoutId.fromPref(null));
        assertEquals(LayoutId.US, LayoutId.fromPref(""));
        assertEquals(LayoutId.US, LayoutId.fromPref("   "));
        assertEquals(LayoutId.US, LayoutId.fromPref("klingon"));
        assertEquals(LayoutId.US, LayoutId.fromPref("12"));
    }

    @Test
    public void matchingIsCaseAndWhitespaceInsensitive() {
        assertEquals(LayoutId.DE, LayoutId.fromPref(" DE "));
        assertEquals(LayoutId.FR, LayoutId.fromPref("Fr"));
    }

    @Test
    public void isoFlagMatchesThePhysicalFamily() {
        assertFalse(LayoutId.US.isIso());
        assertFalse(LayoutId.ES_LATAM.isIso());
        assertTrue(LayoutId.UK.isIso());
        assertTrue(LayoutId.DE.isIso());
        assertTrue(LayoutId.JP.isIso());
    }

    @Test
    public void displayNamesArePresent() {
        for (LayoutId id : LayoutId.ordered()) {
            assertNotNull(id.prefId());
            assertFalse(id.prefId().isEmpty());
            assertNotNull(id.displayName());
            assertFalse(id.displayName().isEmpty());
        }
    }

    @Test
    public void orderedFollowsPickerOrder() {
        LayoutId[] ordered = LayoutId.ordered();
        assertEquals(10, ordered.length);
        assertEquals(LayoutId.US, ordered[0]);
        assertEquals(LayoutId.DK, ordered[9]);
    }
}
