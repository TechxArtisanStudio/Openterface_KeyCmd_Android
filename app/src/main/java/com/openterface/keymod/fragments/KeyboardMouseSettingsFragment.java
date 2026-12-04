package com.openterface.keymod.fragments;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ImageButton;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SwitchCompat;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;

import com.openterface.fragment.KeyboardMouseFragment;
import com.openterface.keymod.R;
import com.openterface.keymod.basic.KmBasicKeyboardPrefs;
import com.openterface.keymod.basic.KmBasicTouchpadPrefs;
import com.openterface.keymod.keyboard.BasicKeyboardLayout;
import com.openterface.keymod.keyboard.BasicKeyboardLayoutManager;

/**
 * KM Basic keyboard and touchpad preferences (modifier behavior, long-press, strip scroll
 * sensitivity). Opened from the Setup gear button in {@link com.openterface.fragment.KeyboardMouseFragment}
 * chrome (same host as submodes).
 */
public class KeyboardMouseSettingsFragment extends Fragment {

    private SharedPreferences prefs;
    private boolean loading;
    private View sustainCard;
    private SwitchCompat sustainSwitch;
    private SeekBar stripScrollSensitivitySeekBar;
    private TextView stripScrollSensitivityValueText;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_settings_keyboard_mouse, container, false);
        prefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
        RadioButton sticky = view.findViewById(R.id.km_basic_modifier_sticky);
        RadioButton chord = view.findViewById(R.id.km_basic_modifier_chord);
        RadioButton longPressRepeat = view.findViewById(R.id.km_basic_long_press_repeat);
        RadioButton longPressHold = view.findViewById(R.id.km_basic_long_press_hold);
        sustainCard = view.findViewById(R.id.km_basic_chord_sustain_card);
        sustainSwitch = view.findViewById(R.id.km_basic_chord_sustain_switch);
        stripScrollSensitivitySeekBar = view.findViewById(R.id.km_basic_strip_scroll_sensitivity_seekbar);
        stripScrollSensitivityValueText = view.findViewById(R.id.km_basic_strip_scroll_sensitivity_value_text);

        ImageButton back = view.findViewById(R.id.km_basic_settings_back_button);
        back.setOnClickListener(
                v -> {
                    Fragment parent = getParentFragment();
                    if (parent instanceof KeyboardMouseFragment) {
                        ((KeyboardMouseFragment) parent)
                                .requestSubmode(KeyboardMouseFragment.SUBMODE_KEYBOARD);
                    }
                });

        loading = true;
        if (KmBasicKeyboardPrefs.VALUE_MOMENTARY_CHORD.equals(
                prefs.getString(KmBasicKeyboardPrefs.PREF_KEY, KmBasicKeyboardPrefs.PREF_DEFAULT_VALUE))) {
            chord.setChecked(true);
        } else {
            sticky.setChecked(true);
        }
        if (KmBasicKeyboardPrefs.VALUE_LONG_PRESS_HOLD.equals(
                prefs.getString(
                        KmBasicKeyboardPrefs.PREF_LONG_PRESS_BEHAVIOR,
                        KmBasicKeyboardPrefs.PREF_LONG_PRESS_DEFAULT))) {
            longPressHold.setChecked(true);
        } else {
            longPressRepeat.setChecked(true);
        }
        sustainSwitch.setChecked(KmBasicKeyboardPrefs.isChordSustainHidEnabled(requireContext()));

        int stripPercent = KmBasicTouchpadPrefs.getStripScrollSensitivityPercent(requireContext());
        int stripSeekProgress =
                Math.max(
                        0,
                        Math.min(
                                180,
                                stripPercent - KmBasicTouchpadPrefs.STRIP_SCROLL_SENSITIVITY_MIN_PERCENT));
        stripScrollSensitivitySeekBar.setProgress(stripSeekProgress);
        stripScrollSensitivityValueText.setText(String.format("%.1fx", stripPercent / 100f));

        loading = false;

        updateSustainCardVisibility(chord.isChecked());

        RadioGroup behaviorGroup = view.findViewById(R.id.km_basic_modifier_behavior_group);
        behaviorGroup.setOnCheckedChangeListener(
                (group, checkedId) -> {
                    if (loading) {
                        return;
                    }
                    String value =
                            checkedId == R.id.km_basic_modifier_chord
                                    ? KmBasicKeyboardPrefs.VALUE_MOMENTARY_CHORD
                                    : KmBasicKeyboardPrefs.VALUE_STICKY;
                    prefs.edit().putString(KmBasicKeyboardPrefs.PREF_KEY, value).apply();
                    updateSustainCardVisibility(checkedId == R.id.km_basic_modifier_chord);
                });

        sustainSwitch.setOnCheckedChangeListener(
                (buttonView, isChecked) ->
                        prefs.edit().putBoolean(KmBasicKeyboardPrefs.PREF_CHORD_SUSTAIN_HID, isChecked).apply());

        RadioGroup longPressGroup = view.findViewById(R.id.km_basic_long_press_behavior_group);
        longPressGroup.setOnCheckedChangeListener(
                (group, checkedId) -> {
                    if (loading) {
                        return;
                    }
                    String value =
                            checkedId == R.id.km_basic_long_press_hold
                                    ? KmBasicKeyboardPrefs.VALUE_LONG_PRESS_HOLD
                                    : KmBasicKeyboardPrefs.VALUE_LONG_PRESS_REPEAT;
                    prefs.edit().putString(KmBasicKeyboardPrefs.PREF_LONG_PRESS_BEHAVIOR, value).apply();
                });

        stripScrollSensitivitySeekBar.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                        if (loading) {
                            return;
                        }
                        int sensitivityPercent =
                                progress + KmBasicTouchpadPrefs.STRIP_SCROLL_SENSITIVITY_MIN_PERCENT;
                        stripScrollSensitivityValueText.setText(
                                String.format("%.1fx", sensitivityPercent / 100f));
                        prefs.edit()
                                .putInt(
                                        KmBasicTouchpadPrefs.PREF_STRIP_SCROLL_SENSITIVITY,
                                        sensitivityPercent)
                                .apply();
                    }

                    @Override
                    public void onStartTrackingTouch(SeekBar seekBar) {}

                    @Override
                    public void onStopTrackingTouch(SeekBar seekBar) {}
                });

        // Keyboard layout selection via Spinner
        BasicKeyboardLayoutManager layoutManager = BasicKeyboardLayoutManager.get(requireContext());
        Spinner layoutSpinner = view.findViewById(R.id.km_basic_keyboard_layout_spinner);
        if (layoutSpinner != null) {
            final BasicKeyboardLayout[] layoutOrder = {
                    BasicKeyboardLayout.US_QWERTY,
                    BasicKeyboardLayout.UK_QWERTY,
                    BasicKeyboardLayout.IT_QWERTY,
                    BasicKeyboardLayout.ES_LATAM_QWERTY,
                    BasicKeyboardLayout.ES_SPAIN_QWERTY,
                    BasicKeyboardLayout.DE_QWERTZ,
                    BasicKeyboardLayout.FR_AZERTY,
                    BasicKeyboardLayout.BE_AZERTY,
                    BasicKeyboardLayout.JP_JIS,
                    BasicKeyboardLayout.DK_QWERTY,
                    BasicKeyboardLayout.PT_QWERTY,
                    BasicKeyboardLayout.AU_QWERTY,
                    BasicKeyboardLayout.CH_QWERTZ,
                    BasicKeyboardLayout.NORDIC_QWERTY,
                    BasicKeyboardLayout.CA_QWERTY
            };

            int[] stringResIds = {
                    R.string.settings_km_basic_layout_us,
                    R.string.settings_km_basic_layout_uk,
                    R.string.settings_km_basic_layout_it,
                    R.string.settings_km_basic_layout_es_latam,
                    R.string.settings_km_basic_layout_es_spain,
                    R.string.settings_km_basic_layout_de,
                    R.string.settings_km_basic_layout_fr,
                    R.string.settings_km_basic_layout_be,
                    R.string.settings_km_basic_layout_jp,
                    R.string.settings_km_basic_layout_dk,
                    R.string.settings_km_basic_layout_pt,
                    R.string.settings_km_basic_layout_au,
                    R.string.settings_km_basic_layout_ch,
                    R.string.settings_km_basic_layout_nordic,
                    R.string.settings_km_basic_layout_ca
            };
            String[] displayNames = new String[layoutOrder.length];
            for (int i = 0; i < displayNames.length; i++) {
                displayNames[i] = getString(stringResIds[i]);
            }

            ArrayAdapter<String> adapter = new ArrayAdapter<>(
                    requireContext(),
                    android.R.layout.simple_spinner_item,
                    displayNames);
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            layoutSpinner.setAdapter(adapter);

            // Set current selection
            BasicKeyboardLayout currentLayout = layoutManager.getCurrentLayout();
            int currentIndex = 0;
            for (int i = 0; i < layoutOrder.length; i++) {
                if (layoutOrder[i] == currentLayout) {
                    currentIndex = i;
                    break;
                }
            }
            final boolean[] suppressCallback = {true};
            layoutSpinner.setSelection(currentIndex);
            suppressCallback[0] = false;

            layoutSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                    if (suppressCallback[0] || position < 0 || position >= layoutOrder.length) {
                        return;
                    }
                    layoutManager.setLayout(layoutOrder[position]);
                }

                @Override
                public void onNothingSelected(AdapterView<?> parent) {
                    // no-op
                }
            });
        }

        return view;
    }

    private void updateSustainCardVisibility(boolean chordModeSelected) {
        if (sustainCard != null) {
            sustainCard.setVisibility(chordModeSelected ? View.VISIBLE : View.GONE);
        }
    }
}
