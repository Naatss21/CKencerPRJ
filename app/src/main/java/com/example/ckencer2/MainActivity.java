package com.example.ckencer2;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends AppCompatActivity {

    private static final int METRONOME_OFF = 0;
    private static final int METRONOME_ON = 1;
    private static final int METRONOME_STANDBY = 2;

    private int metronomeState = METRONOME_OFF;
    private boolean recordModeOn = false;
    private boolean sequencerPlaying = false;

    private ImageButton playPauseButton;
    private ImageButton metronomeButton;
    private ImageButton btnRecord;
    private TextView beatIndicatorLabel;
    private TextView bpmValueLabel;

    private TextView tvPatternAName;
    private TextView tvPatternBName;
    private Switch switchPatternAB;

    private final List<Long> tapTimestamps = new ArrayList<>();

    private final Handler beatPollHandler = new Handler(Looper.getMainLooper());
    private final Runnable beatPollRunnable = new Runnable() {
        @Override
        public void run() {
            int beatIndex = NativeAudio.getMetronomeBeatIndex();
            int beatsPerMeasure = NativeAudio.getMetronomeBeatsPerMeasure();
            if (beatIndicatorLabel != null) {
                beatIndicatorLabel.setText((beatIndex + 1) + "/" + beatsPerMeasure);
            }

            boolean playing = NativeAudio.isSequencerPlaying();
            if (sequencerPlaying != playing) {
                sequencerPlaying = playing;
                if (playPauseButton != null) {
                    playPauseButton.setImageResource(sequencerPlaying ? R.drawable.ic_pause_bars : R.drawable.ic_play_triangle);
                }
                AudioPlaybackService.startOrUpdateService(MainActivity.this, sequencerPlaying, NativeAudio.loadedPatternAName);
            }

            int nativeBpm = NativeAudio.getSequencerBpm();
            if (nativeBpm >= 40 && nativeBpm <= 200 && bpmValueLabel != null) {
                String currentText = bpmValueLabel.getText().toString().replace(" bpm", "");
                try {
                    int uiBpm = Integer.parseInt(currentText);
                    if (uiBpm != nativeBpm) {
                        bpmValueLabel.setText(nativeBpm + " bpm");
                    }
                } catch (NumberFormatException ignored) {}
            }

            boolean metroEnabled = NativeAudio.getMetronomeEnabled();
            int expectedMetroState = metroEnabled ? METRONOME_ON : (sequencerPlaying ? METRONOME_STANDBY : METRONOME_OFF);
            if (metronomeState != expectedMetroState) {
                setMetronomeState(expectedMetroState);
            }

            beatPollHandler.postDelayed(this, 30);
        }
    };

    private void setMetronomeState(int newState) {
        metronomeState = newState;
        switch (metronomeState) {
            case METRONOME_ON:
                NativeAudio.setMetronomeEnabled(true);
                if (metronomeButton != null) {
                    metronomeButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF34C759)); // Vert
                }
                break;

            case METRONOME_STANDBY:
                NativeAudio.setMetronomeEnabled(false);
                if (metronomeButton != null) {
                    metronomeButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFFF9500)); // Orange
                }
                break;

            case METRONOME_OFF:
            default:
                NativeAudio.setMetronomeEnabled(false);
                if (metronomeButton != null) {
                    metronomeButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFFF3B30)); // Rouge
                }
                break;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Pré-ouverture du flux audio natif à latence minimale
        NativeAudio.startSequencerStream();

        playPauseButton = findViewById(R.id.playBouton);
        ImageButton stopButton = findViewById(R.id.pauseBouton);
        btnRecord = findViewById(R.id.btn_record);
        metronomeButton = findViewById(R.id.btn_metronome);
        beatIndicatorLabel = findViewById(R.id.beatIndicatorLabel);
        bpmValueLabel = findViewById(R.id.bpmValueLabel);

        Button btnBpmMinus = findViewById(R.id.btn_bpm_minus);
        Button btnBpmPlus = findViewById(R.id.btn_bpm_plus);
        Button btnTapTempo = findViewById(R.id.btn_tap_tempo);

        Button btnLoadPatternA = findViewById(R.id.btn_load_pattern_a);
        Button btnLoadPatternB = findViewById(R.id.btn_load_pattern_b);
        tvPatternAName = findViewById(R.id.tv_pattern_a_name);
        tvPatternBName = findViewById(R.id.tv_pattern_b_name);
        switchPatternAB = findViewById(R.id.switch_pattern_ab);

        Button openPatternButton = findViewById(R.id.openPatternButton);

        if (btnRecord != null) {
            btnRecord.setOnClickListener(v -> {
                recordModeOn = !recordModeOn;
                btnRecord.setBackgroundTintList(android.content.res.ColorStateList.valueOf(recordModeOn ? 0xFFFF3B30 : 0xFF000000));
            });
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 101);
            }
        }

        playPauseButton.setOnClickListener(v -> {
            if (!sequencerPlaying) {
                String currentText = bpmValueLabel.getText().toString().replace(" bpm", "");
                try {
                    int currentBpm = Integer.parseInt(currentText);
                    NativeAudio.setSequencerBpm(currentBpm);
                } catch (NumberFormatException ignored) {}

                if (metronomeState == METRONOME_STANDBY) {
                    setMetronomeState(METRONOME_ON);
                }

                NativeAudio.startSequencerStream();
                NativeAudio.setSequencerPlaying(true);
                sequencerPlaying = true;
                playPauseButton.setImageResource(R.drawable.ic_pause_bars);
                AudioPlaybackService.startOrUpdateService(this, true, NativeAudio.loadedPatternAName);
            } else {
                NativeAudio.setSequencerPlaying(false);
                sequencerPlaying = false;
                playPauseButton.setImageResource(R.drawable.ic_play_triangle);

                if (metronomeState == METRONOME_ON) {
                    setMetronomeState(METRONOME_STANDBY);
                }
                AudioPlaybackService.startOrUpdateService(this, false, NativeAudio.loadedPatternAName);
            }
        });

        stopButton.setOnClickListener(v -> {
            NativeAudio.setSequencerPlaying(false);
            NativeAudio.stopSequencerStream();
            NativeAudio.restartSequencer();
            sequencerPlaying = false;
            playPauseButton.setImageResource(R.drawable.ic_play_triangle);

            if (metronomeState == METRONOME_ON) {
                setMetronomeState(METRONOME_STANDBY);
            }
            AudioPlaybackService.stopService(this);
        });

        metronomeButton.setOnClickListener(v -> {
            if (metronomeState == METRONOME_OFF) {
                setMetronomeState(METRONOME_ON);
                NativeAudio.startSequencerStream();
            } else {
                setMetronomeState(METRONOME_OFF);
                if (!sequencerPlaying) {
                    NativeAudio.stopSequencerStream();
                }
            }
        });

        metronomeButton.setOnLongClickListener(v -> {
            android.widget.PopupMenu menu = new android.widget.PopupMenu(this, v);
            menu.getMenu().add("4/4");
            menu.getMenu().add("2/4");
            menu.getMenu().add("3/4");
            menu.getMenu().add("8/4");
            menu.getMenu().add("6/8");
            menu.getMenu().add("12/8");
            menu.setOnMenuItemClickListener(item -> {
                String label = item.getTitle().toString();
                String[] parts = label.split("/");
                int num = Integer.parseInt(parts[0]);
                int den = Integer.parseInt(parts[1]);
                NativeAudio.setMetronomeTimeSignature(num, den);
                return true;
            });
            menu.show();
            return true;
        });

        btnTapTempo.setOnClickListener(v -> processTapTempo());
        setupAutoRepeatBpmButton(btnBpmMinus, -1);
        setupAutoRepeatBpmButton(btnBpmPlus, 1);

        btnLoadPatternA.setOnClickListener(v -> loadPatternSlotFromFile(0));
        btnLoadPatternB.setOnClickListener(v -> loadPatternSlotFromFile(1));

        switchPatternAB.setOnCheckedChangeListener((buttonView, isChecked) -> {
            int targetSlot = isChecked ? 1 : 0;
            NativeAudio.requestPatternSwitch(targetSlot);
            Toast.makeText(this, isChecked ? "Bascule vers Pattern B à la fin de la mesure" : "Bascule vers Pattern A à la fin de la mesure", Toast.LENGTH_SHORT).show();
        });

        openPatternButton.setOnClickListener(v ->
                startActivity(new Intent(this, PatternActivity.class)));

        Button btnMasterFx = findViewById(R.id.btn_master_fx);
        if (btnMasterFx != null) {
            btnMasterFx.setOnClickListener(v -> {
                MasterEffectsRackDialog dialog = new MasterEffectsRackDialog(this);
                dialog.show();
            });
        }

        beatPollHandler.post(beatPollRunnable);
    }

    private void processTapTempo() {
        long now = SystemClock.elapsedRealtime();

        if (!tapTimestamps.isEmpty()) {
            long lastTap = tapTimestamps.get(tapTimestamps.size() - 1);
            if (now - lastTap > 2000) {
                tapTimestamps.clear();
            }
        }

        tapTimestamps.add(now);

        if (tapTimestamps.size() > 5) {
            tapTimestamps.remove(0);
        }

        if (tapTimestamps.size() >= 2) {
            long totalDiff = 0;
            int count = tapTimestamps.size() - 1;
            for (int i = 0; i < count; i++) {
                totalDiff += (tapTimestamps.get(i + 1) - tapTimestamps.get(i));
            }
            double avgIntervalMs = (double) totalDiff / count;
            if (avgIntervalMs > 0) {
                int newBpm = (int) Math.round(60000.0 / avgIntervalMs);
                if (newBpm >= 40 && newBpm <= 200) {
                    NativeAudio.setSequencerBpm(newBpm);
                    bpmValueLabel.setText(newBpm + " bpm");
                }
            }
        }
    }

    private void setupAutoRepeatBpmButton(Button button, final int direction) {
        final Handler handler = new Handler(Looper.getMainLooper());
        final Runnable runnable = new Runnable() {
            private int executionCount = 0;

            @Override
            public void run() {
                try {
                    String currentText = bpmValueLabel.getText().toString().replace(" bpm", "");
                    int currentBpm = Integer.parseInt(currentText);
                    int nextBpm = currentBpm + direction;

                    if (nextBpm >= 40 && nextBpm <= 200) {
                        NativeAudio.setSequencerBpm(nextBpm);
                        bpmValueLabel.setText(nextBpm + " bpm");
                        executionCount++;

                        long nextDelay = 250;
                        if (executionCount > 15) {
                            nextDelay = 30;
                        } else if (executionCount > 6) {
                            nextDelay = 80;
                        }

                        handler.postDelayed(this, nextDelay);
                    }
                } catch (NumberFormatException ignored) {}
            }
        };

        button.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    handler.removeCallbacks(runnable);
                    try {
                        String currentText = bpmValueLabel.getText().toString().replace(" bpm", "");
                        int currentBpm = Integer.parseInt(currentText);
                        int nextBpm = currentBpm + direction;
                        if (nextBpm >= 40 && nextBpm <= 200) {
                            NativeAudio.setSequencerBpm(nextBpm);
                            bpmValueLabel.setText(nextBpm + " bpm");
                        }
                    } catch (NumberFormatException ignored) {}

                    handler.postDelayed(runnable, 400);
                    v.setPressed(true);
                    return true;

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(runnable);
                    v.setPressed(false);
                    return true;
            }
            return false;
        });
    }

    private void loadPatternSlotFromFile(int slotIndex) {
        File dir = new File(getExternalFilesDir(null), "SqNat");
        if (!dir.exists() || dir.listFiles() == null || dir.listFiles().length == 0) {
            Toast.makeText(this, "Aucun pattern trouvé dans le dossier SqNat", Toast.LENGTH_SHORT).show();
            return;
        }

        final File[] files = dir.listFiles((d, name) -> name.endsWith(".pbt"));
        if (files == null || files.length == 0) {
            Toast.makeText(this, "Aucun fichier .pbt trouvé", Toast.LENGTH_SHORT).show();
            return;
        }

        String[] fileNames = new String[files.length];
        for (int i = 0; i < files.length; i++) {
            fileNames[i] = NativeAudio.stripExtension(files[i].getName());
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(slotIndex == 0 ? "Sélectionner Pattern A" : "Sélectionner Pattern B");
        builder.setItems(fileNames, (dialog, which) -> {
            File selectedFile = files[which];
            executeLoadSlot(slotIndex, selectedFile);
        });
        builder.show();
    }

    private void executeLoadSlot(int slotIndex, File file) {
        try {
            BufferedReader reader = new BufferedReader(new FileReader(file));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
            reader.close();

            JSONObject root = new JSONObject(sb.toString());
            int bpm = root.getInt("bpm");
            bpmValueLabel.setText(bpm + " bpm");

            int num = 4;
            int den = 4;
            int sub = 8;

            if (root.has("numerator") && root.has("denominator")) {
                num = root.getInt("numerator");
                den = root.getInt("denominator");
            } else if (root.has("subdivision")) {
                int oldSub = root.getInt("subdivision");
                if (oldSub == 3 || oldSub == 6) {
                    num = 6;
                    den = 8;
                }
            }

            sub = (den == 8) ? 6 : 8;
            int totalSteps = (den == 8) ? (num * 2) : (num * sub);

            NativeAudio.setPatternSlotInfo(slotIndex, bpm, num, den, sub, totalSteps);

            JSONArray tracksArray = root.getJSONArray("tracks");
            for (int i = 0; i < tracksArray.length(); i++) {
                JSONObject trackObj = tracksArray.getJSONObject(i);
                int trackIndex = trackObj.getInt("trackIndex");
                if (trackIndex < 0 || trackIndex >= 4) continue;

                String soundFile = trackObj.getString("soundFile");
                float vol = trackObj.has("volume") ? (float) trackObj.getDouble("volume") : 1.0f;
                float pan = trackObj.has("pan") ? (float) trackObj.getDouble("pan") : 0.0f;

                JSONArray stepsArray = trackObj.getJSONArray("steps");
                boolean[] steps = new boolean[64];
                for (int s = 0; s < stepsArray.length() && s < 64; s++) {
                    steps[s] = stepsArray.getBoolean(s);
                }

                NativeAudio.loadPatternSlotTrack(slotIndex, trackIndex, getAssets(), soundFile, vol, steps);
                NativeAudio.setTrackPan(trackIndex, pan);

                if (trackObj.has("fx")) {
                    JSONObject fxObj = trackObj.getJSONObject("fx");
                    boolean majSaved = fxObj.optBoolean("majSaved", false);

                    boolean eqOn = majSaved && fxObj.optBoolean("eqEnabled", false);
                    boolean revOn = majSaved && fxObj.optBoolean("reverbEnabled", false);
                    float revMix = (float) fxObj.optDouble("reverbMix", 0.35);
                    float revRoom = (float) fxObj.optDouble("reverbRoomSize", 0.8);
                    float revDamp = (float) fxObj.optDouble("reverbDamping", 0.4);

                    boolean delOn = majSaved && fxObj.optBoolean("delayEnabled", false);
                    float delMix = (float) fxObj.optDouble("delayMix", 0.30);
                    float delTime = (float) fxObj.optDouble("delayTimeMs", 300.0);
                    float delFb = (float) fxObj.optDouble("delayFeedback", 0.40);

                    NativeAudio.setTrackEqEnabled(trackIndex, eqOn);
                    NativeAudio.setTrackReverbEnabled(trackIndex, revOn);
                    NativeAudio.setTrackDelayEnabled(trackIndex, delOn);
                    NativeAudio.setTrackReverbParams(trackIndex, revMix, revRoom, revDamp);
                    NativeAudio.setTrackDelayParams(trackIndex, delMix, delTime, delFb);

                    if (fxObj.has("eqBands")) {
                        JSONArray eqArray = fxObj.getJSONArray("eqBands");
                        for (int b = 0; b < eqArray.length() && b < 4; b++) {
                            JSONObject bObj = eqArray.getJSONObject(b);
                            int type = bObj.getInt("type");
                            float freq = (float) bObj.getDouble("freq");
                            float gain = (float) bObj.getDouble("gain");
                            int slope = bObj.getInt("slope");
                            NativeAudio.setTrackEqBand(trackIndex, b, type, freq, gain, slope);
                        }
                    }
                } else {
                    NativeAudio.setTrackEqEnabled(trackIndex, false);
                    NativeAudio.setTrackReverbEnabled(trackIndex, false);
                    NativeAudio.setTrackDelayEnabled(trackIndex, false);
                }
            }

            NativeAudio.finalizePatternSlot(slotIndex);

            SharedPreferences prefs = getSharedPreferences("ckencer2_prefs", MODE_PRIVATE);
            if (slotIndex == 0) {
                prefs.edit().putString("last_pattern_a", file.getName()).apply();
                NativeAudio.loadedPatternAName = "Pattern A : " + NativeAudio.stripExtension(file.getName());
                if (tvPatternAName != null) {
                    tvPatternAName.setText(NativeAudio.loadedPatternAName);
                }
            } else {
                prefs.edit().putString("last_pattern_b", file.getName()).apply();
                NativeAudio.loadedPatternBName = "Pattern B : " + NativeAudio.stripExtension(file.getName());
                if (tvPatternBName != null) {
                    tvPatternBName.setText(NativeAudio.loadedPatternBName);
                }
            }

            Toast.makeText(this, "Pattern " + (slotIndex == 0 ? "A" : "B") + " '" + file.getName() + "' chargé !", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Erreur de chargement: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        NativeAudio.startSequencerStream();
        if (tvPatternAName != null) {
            tvPatternAName.setText(NativeAudio.loadedPatternAName);
        }
        if (tvPatternBName != null) {
            tvPatternBName.setText(NativeAudio.loadedPatternBName);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (!sequencerPlaying && metronomeState == METRONOME_OFF) {
            NativeAudio.stopSequencerStream();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        beatPollHandler.removeCallbacks(beatPollRunnable);
        NativeAudio.setSequencerPlaying(false);
        NativeAudio.stopSequencerStream();
        NativeAudio.setMetronomeEnabled(false);
        sequencerPlaying = false;
    }
}
