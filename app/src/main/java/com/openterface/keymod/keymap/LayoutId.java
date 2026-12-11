package com.openterface.keymod.keymap;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.openterface.keymod.R;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Keyboard layout identity for KM Pro multi-language input.
 *
 * <p>This enum is the single source of truth for which layouts exist. The persisted value
 * ({@link #prefId()}) is stored by {@code KmProKeyboardLayoutPrefs}; the physical key data
 * lives in {@link LayoutTable} instances registered by {@link LayoutTableRegistry}.
 *
 * <p>Layer contract: this type carries no {@code Context} and no I/O so that tables and the
 * report translator stay unit-testable on the JVM.
 */
public enum LayoutId {

    US("us", "US (ANSI)", R.string.km_pro_layout_us, false),
    UK("uk", "UK (ISO)", R.string.km_pro_layout_uk, true),
    IT("it", "IT QWERTY", R.string.km_pro_layout_it, true),
    ES_LATAM("es_latam", "ES (Latin America)", R.string.km_pro_layout_es_latam, true),
    ES_SPAIN("es_spain", "ES (Spain)", R.string.km_pro_layout_es_spain, true),
    DE("de", "DE QWERTZ", R.string.km_pro_layout_de, true),
    FR("fr", "FR AZERTY", R.string.km_pro_layout_fr, true),
    BE("be", "BE AZERTY", R.string.km_pro_layout_be, true),
    JP("jp", "JP JIS", R.string.km_pro_layout_jp, true),
    DK("dk", "DK QWERTY", R.string.km_pro_layout_dk, true),
    PT("pt", "PT QWERTY", R.string.km_pro_layout_pt, true),
    AU("au", "AU QWERTY", R.string.km_pro_layout_au, false),
    CH("ch", "CH QWERTZ", R.string.km_pro_layout_ch, true),
    NORDIC("nordic", "NORDIC QWERTY", R.string.km_pro_layout_nordic, true),
    CA("ca", "CA QWERTY", R.string.km_pro_layout_ca, false);

    private final String prefId;
    private final String displayName;
    @StringRes
    private final int displayNameResId;
    private final boolean iso;

    LayoutId(String prefId, String displayName, @StringRes int displayNameResId, boolean iso) {
        this.prefId = prefId;
        this.displayName = displayName;
        this.displayNameResId = displayNameResId;
        this.iso = iso;
    }

    /** Persisted identifier, also used as the stable key in logs and docs. */
    @NonNull
    public String prefId() {
        return prefId;
    }

    /** English display name; the settings UI may map this to a string resource. */
    @NonNull
    public String displayName() {
        return displayName;
    }

    /** String resource id for the localized display name; resolved by the {@code prefs} layer. */
    @StringRes
    public int displayNameResId() {
        return displayNameResId;
    }

    /** True when the physical keyboard family has the extra ISO key (HID usage 0x64). */
    public boolean isIso() {
        return iso;
    }

    private static final Map<String, LayoutId> BY_PREF_ID = new LinkedHashMap<>();
    private static final Map<String, LayoutId> ALIASES = new HashMap<>();

    static {
        for (LayoutId id : values()) {
            BY_PREF_ID.put(id.prefId, id);
        }
        // Tolerate values written by earlier builds or by KM Basic before the two
        // layout pickers were unified. Unknown values always fall back to US.
        ALIASES.put("en", US);
        ALIASES.put("en_us", US);
        ALIASES.put("en-us", US);
        ALIASES.put("en_gb", UK);
        ALIASES.put("en-gb", UK);
        ALIASES.put("it_it", IT);
        ALIASES.put("it-it", IT);
        ALIASES.put("es", ES_SPAIN);
        ALIASES.put("es_es", ES_SPAIN);
        ALIASES.put("es-es", ES_SPAIN);
        ALIASES.put("es_419", ES_LATAM);
        ALIASES.put("es-419", ES_LATAM);
        ALIASES.put("es_latam", ES_LATAM);
        ALIASES.put("de_de", DE);
        ALIASES.put("de-de", DE);
        ALIASES.put("de_ch", CH);
        ALIASES.put("de-ch", CH);
        ALIASES.put("fr_fr", FR);
        ALIASES.put("fr-fr", FR);
        ALIASES.put("fr_ch", CH);
        ALIASES.put("fr-ch", CH);
        ALIASES.put("fr_ca", CA);
        ALIASES.put("fr-ca", CA);
        ALIASES.put("fr_be", BE);
        ALIASES.put("fr-be", BE);
        ALIASES.put("be_be", BE);
        ALIASES.put("be-be", BE);
        ALIASES.put("ja", JP);
        ALIASES.put("ja_jp", JP);
        ALIASES.put("ja-jp", JP);
        ALIASES.put("da", DK);
        ALIASES.put("da_dk", DK);
        ALIASES.put("da-dk", DK);
        ALIASES.put("pt", PT);
        ALIASES.put("pt_pt", PT);
        ALIASES.put("pt-pt", PT);
        ALIASES.put("pt_br", PT);
        ALIASES.put("pt-br", PT);
        ALIASES.put("en_au", AU);
        ALIASES.put("en-au", AU);
        ALIASES.put("en_ca", CA);
        ALIASES.put("en-ca", CA);
        ALIASES.put("sv", NORDIC);
        ALIASES.put("sv_se", NORDIC);
        ALIASES.put("sv-se", NORDIC);
        ALIASES.put("no", NORDIC);
        ALIASES.put("no_no", NORDIC);
        ALIASES.put("no-no", NORDIC);
        ALIASES.put("fi", NORDIC);
        ALIASES.put("fi_fi", NORDIC);
        ALIASES.put("fi-fi", NORDIC);
    }

    /** All layout ids in picker order. */
    @NonNull
    public static LayoutId[] ordered() {
        return values();
    }

    /**
     * Resolves a persisted value. Never returns {@code null}: unknown or blank values fall
     * back to {@link #US} so a corrupt preference can never block input.
     */
    @NonNull
    public static LayoutId fromPref(String value) {
        if (value == null) {
            return US;
        }
        String key = value.trim().toLowerCase(Locale.ROOT);
        if (key.isEmpty()) {
            return US;
        }
        LayoutId direct = BY_PREF_ID.get(key);
        if (direct != null) {
            return direct;
        }
        LayoutId alias = ALIASES.get(key);
        return alias != null ? alias : US;
    }
}
