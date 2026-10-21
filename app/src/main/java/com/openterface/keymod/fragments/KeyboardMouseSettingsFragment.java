package com.openterface.keymod.fragments;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.SeekBar;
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

        // Keyboard layout selection
        RadioButton layoutUs = view.findViewById(R.id.km_basic_keyboard_layout_us);
        RadioButton layoutUk = view.findViewById(R.id.km_basic_keyboard_layout_uk);
        RadioButton layoutIt = view.findViewById(R.id.km_basic_keyboard_layout_it);
        RadioButton layoutEsLatam = view.findViewById(R.id.km_basic_keyboard_layout_es_latam);
        RadioButton layoutEsSpain = view.findViewById(R.id.km_basic_keyboard_layout_es_spain);
        RadioButton layoutDe = view.findViewById(R.id.km_basic_keyboard_layout_de);
        RadioButton layoutFr = view.findViewById(R.id.km_basic_keyboard_layout_fr);
        RadioButton layoutBe = view.findViewById(R.id.km_basic_keyboard_layout_be);
        RadioButton layoutJp = view.findViewById(R.id.km_basic_keyboard_layout_jp);
        RadioButton layoutDk = view.findViewById(R.id.km_basic_keyboard_layout_dk);
        BasicKeyboardLayoutManager layoutManager = BasicKeyboardLayoutManager.get(requireContext());
        BasicKeyboardLayout currentLayout = layoutManager.getCurrentLayout();
        if (currentLayout == BasicKeyboardLayout.UK_QWERTY) {
            layoutUk.setChecked(true);
        } else if (currentLayout == BasicKeyboardLayout.IT_QWERTY) {
            layoutIt.setChecked(true);
        } else if (currentLayout == BasicKeyboardLayout.ES_LATAM_QWERTY) {
            layoutEsLatam.setChecked(true);
        } else if (currentLayout == BasicKeyboardLayout.ES_SPAIN_QWERTY) {
            layoutEsSpain.setChecked(true);
        } else if (currentLayout == BasicKeyboardLayout.DE_QWERTZ) {
            layoutDe.setChecked(true);
        } else if (currentLayout == BasicKeyboardLayout.FR_AZERTY) {
            layoutFr.setChecked(true);
        } else if (currentLayout == BasicKeyboardLayout.BE_AZERTY) {
            layoutBe.setChecked(true);
        } else if (currentLayout == BasicKeyboardLayout.JP_JIS) {
            layoutJp.setChecked(true);
        } else if (currentLayout == BasicKeyboardLayout.DK_QWERTY) {
            layoutDk.setChecked(true);
        } else {
            layoutUs.setChecked(true);
        }

        RadioGroup layoutGroup = view.findViewById(R.id.km_basic_keyboard_layout_group);
        layoutGroup.setOnCheckedChangeListener(
                (group, checkedId) -> {
                    if (loading) {
                        return;
                    }
                    BasicKeyboardLayout selectedLayout;
                    if (checkedId == R.id.km_basic_keyboard_layout_uk) {
                        selectedLayout = BasicKeyboardLayout.UK_QWERTY;
                    } else if (checkedId == R.id.km_basic_keyboard_layout_it) {
                        selectedLayout = BasicKeyboardLayout.IT_QWERTY;
                    } else if (checkedId == R.id.km_basic_keyboard_layout_es_latam) {
                        selectedLayout = BasicKeyboardLayout.ES_LATAM_QWERTY;
                    } else if (checkedId == R.id.km_basic_keyboard_layout_es_spain) {
                        selectedLayout = BasicKeyboardLayout.ES_SPAIN_QWERTY;
                    } else if (checkedId == R.id.km_basic_keyboard_layout_de) {
                        selectedLayout = BasicKeyboardLayout.DE_QWERTZ;
                    } else if (checkedId == R.id.km_basic_keyboard_layout_fr) {
                        selectedLayout = BasicKeyboardLayout.FR_AZERTY;
                    } else if (checkedId == R.id.km_basic_keyboard_layout_be) {
                        selectedLayout = BasicKeyboardLayout.BE_AZERTY;
                    } else if (checkedId == R.id.km_basic_keyboard_layout_jp) {
                        selectedLayout = BasicKeyboardLayout.JP_JIS;
                    } else if (checkedId == R.id.km_basic_keyboard_layout_dk) {
                        selectedLayout = BasicKeyboardLayout.DK_QWERTY;
                    } else {
                        selectedLayout = BasicKeyboardLayout.US_QWERTY;
                    }
                    layoutManager.setLayout(selectedLayout);
                });

        return view;
    }

    private void updateSustainCardVisibility(boolean chordModeSelected) {
        if (sustainCard != null) {
            sustainCard.setVisibility(chordModeSelected ? View.VISIBLE : View.GONE);
        }
    }
}
