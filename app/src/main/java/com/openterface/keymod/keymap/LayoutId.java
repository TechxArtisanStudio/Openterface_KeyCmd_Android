package com.openterface.keymod.keymap;

import androidx.annotation.NonNull;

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

    US("us", "US (ANSI)", false),
    UK("uk", "UK (ISO)", true),
    IT("it", "IT QWERTY", true),
    ES_LATAM("es_latam", "ES (Latin America)", false),
    ES_SPAIN("es_spain", "ES (Spain)", true),
    DE("de", "DE QWERTZ", true),
    FR("fr", "FR AZERTY", true),
    BE("be", "BE AZERTY", true),
    JP("jp", "JP JIS", true),
    DK("dk", "DK QWERTY", true);

    private final String prefId;
    private final String displayName;
    private final boolean iso;

    LayoutId(String prefId, String displayName, boolean iso) {
        this.prefId = prefId;
        this.displayName = displayName;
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
        ALIASES.put("de_ch", DE);
        ALIASES.put("fr_fr", FR);
        ALIASES.put("fr-fr", FR);
        ALIASES.put("be_be", BE);
        ALIASES.put("be-be", BE);
        ALIASES.put("ja", JP);
        ALIASES.put("ja_jp", JP);
        ALIASES.put("ja-jp", JP);
        ALIASES.put("da", DK);
        ALIASES.put("da_dk", DK);
        ALIASES.put("da-dk", DK);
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
