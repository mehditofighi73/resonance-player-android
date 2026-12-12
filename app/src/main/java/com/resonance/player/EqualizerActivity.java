package com.resonance.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.media.audiofx.Equalizer;
import android.os.Bundle;
import android.text.InputType;
import android.view.MotionEvent;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;

public class EqualizerActivity extends Activity {

    private Equalizer equalizer;
    private int[] bandValues = {0, 0, 0, 0, 0};
    private TextView[] valueViews = new TextView[5];
    private LinearLayout[] bandLayouts = new LinearLayout[5];
    private Spinner spinnerPresets;
    private Button buttonSavePreset, buttonBack;
    private ArrayAdapter<String> presetAdapter;
    private ArrayList<String> presetNames;
    private SharedPreferences prefs;
    private int audioSessionId;

    private static final String[] BUILT_IN_PRESETS = {
        "Flat", "Bass Boost", "Vocal Clarity", "Classical", "Electronic"
    };
    private static final int[][] BUILT_IN_VALUES = {
        {0, 0, 0, 0, 0},
        {6, 4, 0, -2, -4},
        {-2, 0, 2, 4, 2},
        {-3, -1, 0, 1, 2},
        {2, 0, -1, 3, 4}
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_equalizer);

        audioSessionId = getIntent().getIntExtra("audio_session_id", 0);
        
        prefs = getSharedPreferences("eq_presets", MODE_PRIVATE);
        initViews();
        loadUserPresets();
        setupEqualizer();
        setupListeners();
        applyPreset(0);
    }

    private void initViews() {
        bandLayouts[0] = (LinearLayout) findViewById(R.id.band31);
        bandLayouts[1] = (LinearLayout) findViewById(R.id.band125);
        bandLayouts[2] = (LinearLayout) findViewById(R.id.band500);
        bandLayouts[3] = (LinearLayout) findViewById(R.id.band2000);
        bandLayouts[4] = (LinearLayout) findViewById(R.id.band8000);

        // مقداردهی TextViewهای جدید
        valueViews[0] = (TextView) findViewById(R.id.value31);
        valueViews[1] = (TextView) findViewById(R.id.value125);
        valueViews[2] = (TextView) findViewById(R.id.value500);
        valueViews[3] = (TextView) findViewById(R.id.value2000);
        valueViews[4] = (TextView) findViewById(R.id.value8000);

        spinnerPresets = (Spinner) findViewById(R.id.spinnerPresets);
        buttonSavePreset = (Button) findViewById(R.id.buttonSavePreset);
        buttonBack = (Button) findViewById(R.id.buttonBack);
    }

    private void loadUserPresets() {
        presetNames = new ArrayList<>(Arrays.asList(BUILT_IN_PRESETS));
        HashSet<String> keys = (HashSet<String>) prefs.getStringSet("preset_keys", new HashSet<String>());
        for (String key : keys) {
            if (!Arrays.asList(BUILT_IN_PRESETS).contains(key)) {
                presetNames.add(key);
            }
        }
        presetAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, presetNames);
        presetAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerPresets.setAdapter(presetAdapter);
    }

    private void setupEqualizer() {
        try {
            equalizer = new Equalizer(0, audioSessionId);
            equalizer.setEnabled(true);
        } catch (Exception e) {
            Toast.makeText(this, "اکولایزر پشتیبانی نمی‌شود", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    private void setupListeners() {
        for (int i = 0; i < 5; i++) {
            final int bandIndex = i;
            bandLayouts[i].setOnTouchListener(new View.OnTouchListener() {
                @Override
                public boolean onTouch(View v, MotionEvent event) {
                    if (event.getAction() == MotionEvent.ACTION_DOWN || event.getAction() == MotionEvent.ACTION_MOVE) {
                        float y = event.getY();
                        float height = v.getHeight();
                        int dB = (int) Math.round(10 - (y / height) * 20);
                        dB = Math.max(-10, Math.min(10, dB));
                        bandValues[bandIndex] = dB;
                        updateBandView(bandIndex, dB);
                        applyEqualizer();
                        return true;
                    }
                    return false;
                }
            });
        }

        spinnerPresets.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position < BUILT_IN_PRESETS.length) {
                    bandValues = BUILT_IN_VALUES[position].clone();
                } else {
                    String name = presetNames.get(position);
                    String key = "preset_" + name;
                    String valuesStr = prefs.getString(key, "0,0,0,0,0");
                    bandValues = parseValues(valuesStr);
                }
                refreshUI();
                applyEqualizer();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        buttonSavePreset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSavePresetDialog();
            }
        });

        buttonBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
    }

    private void showSavePresetDialog() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint("نام Preset");

        new AlertDialog.Builder(this)
            .setTitle("ذخیره Preset")
            .setView(input)
            .setPositiveButton("ذخیره", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int whichButton) {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(EqualizerActivity.this, "نام را وارد کنید", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (presetNames.contains(name)) {
                        Toast.makeText(EqualizerActivity.this, "نام تکراری است", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    SharedPreferences.Editor editor = prefs.edit();
                    String valuesStr = bandValues[0] + "," + bandValues[1] + "," + bandValues[2] + "," + bandValues[3] + "," + bandValues[4];
                    editor.putString("preset_" + name, valuesStr);
                    HashSet<String> keys = (HashSet<String>) prefs.getStringSet("preset_keys", new HashSet<String>());
                    keys.add(name);
                    editor.putStringSet("preset_keys", keys);
                    editor.apply();

                    presetNames.add(name);
                    presetAdapter.notifyDataSetChanged();
                    spinnerPresets.setSelection(presetNames.size() - 1);
                    Toast.makeText(EqualizerActivity.this, "ذخیره شد", Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("لغو", null)
            .show();
    }

    private int[] parseValues(String valuesStr) {
        String[] parts = valuesStr.split(",");
        int[] result = new int[5];
        for (int i = 0; i < 5 && i < parts.length; i++) {
            try {
                result[i] = Integer.parseInt(parts[i]);
            } catch (NumberFormatException e) {
                result[i] = 0;
            }
        }
        return result;
    }

    private void applyPreset(int index) {
        bandValues = BUILT_IN_VALUES[index].clone();
        refreshUI();
        applyEqualizer();
    }

    private void updateBandView(int index, int dB) {
        if (valueViews[index] != null) {
            valueViews[index].setText((dB >= 0 ? "+" : "") + dB + " dB");
        }
    }

    private void refreshUI() {
        for (int i = 0; i < 5; i++) {
            updateBandView(i, bandValues[i]);
        }
    }

    private void applyEqualizer() {
        if (equalizer == null) return;
        try {
            equalizer.setBandLevel((short) 0, (short) (bandValues[0] * 100));
            equalizer.setBandLevel((short) 1, (short) (bandValues[1] * 100));
            equalizer.setBandLevel((short) 2, (short) (bandValues[2] * 100));
            equalizer.setBandLevel((short) 3, (short) (bandValues[3] * 100));
            equalizer.setBandLevel((short) 4, (short) (bandValues[4] * 100));
        } catch (Exception e) {
            // ignore
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (equalizer != null) {
            equalizer.release();
        }
    }
}