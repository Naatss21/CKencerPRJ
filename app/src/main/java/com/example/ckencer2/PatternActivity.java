package com.example.ckencer2;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

public class PatternActivity extends AppCompatActivity {

    private static final int MAX_STEPS = 64;

    private TextView tvPatternName;
    private HorizontalScrollView sequencerScrollView;
    private final List<Long> tapTimestamps = new ArrayList<>();

    private final LinearLayout[] containers = new LinearLayout[4];
    private final boolean[][] stepStates = new boolean[4][MAX_STEPS];
    private int currentNumerator = 4;
    private int currentDenominator = 4;
    private int currentSubdivision = 8; // 8 = Binaire, 6 = Ternaire
    private int currentPatternSlot = 0; // 0 = Pattern A, 1 = Pattern B

    private static final int METRONOME_OFF = 0;
    private static final int METRONOME_ON = 1;
    private static final int METRONOME_STANDBY = 2;

    private int metronomeState = METRONOME_OFF;
    private boolean recordModeOn = false;

    private ImageButton metronomeButton;
    private ImageButton playPauseButton;
    private ImageButton btnRecord;
    private boolean sequencerPlaying = false;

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

    private int activeTrackForSoundPicker = -1;
    private String[] loadedTrackPath = new String[]{"sounds/Kick/KICK_1.wav", "sounds/Snare/SNARE_1.wav", "sounds/Shaker/SHAKER_3.wav", "sounds/HIT_SOFT.wav"};
    private final boolean[] trackSoundLoaded = new boolean[4];
    private final float[] trackVolumes = new float[]{1.0f, 1.0f, 1.0f, 1.0f};
    private final SeekBar[] volumeSeekBars = new SeekBar[4];
    private final float[] trackPans = new float[]{0.0f, 0.0f, 0.0f, 0.0f};
    private final SeekBar[] panSeekBars = new SeekBar[4];
    private final TrackFxState[] trackFxStates = new TrackFxState[4];

    private TextView beatIndicatorLabel;
    private TextView tvBpm;
    private int lastHighlightedStep = -1;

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
                AudioPlaybackService.startOrUpdateService(PatternActivity.this, sequencerPlaying, tvPatternName != null ? tvPatternName.getText().toString() : "Pattern Beat 1");
            }

            int nativeBpm = NativeAudio.getSequencerBpm();
            if (nativeBpm >= 40 && nativeBpm <= 200 && tvBpm != null) {
                String currentText = tvBpm.getText().toString().replace(" bpm", "");
                try {
                    int uiBpm = Integer.parseInt(currentText);
                    if (uiBpm != nativeBpm) {
                        tvBpm.setText(nativeBpm + " bpm");
                    }
                } catch (NumberFormatException ignored) {}
            }

            boolean metroEnabled = NativeAudio.getMetronomeEnabled();
            int expectedMetroState = metroEnabled ? METRONOME_ON : (sequencerPlaying ? METRONOME_STANDBY : METRONOME_OFF);
            if (metronomeState != expectedMetroState) {
                setMetronomeState(expectedMetroState);
            }

            int currentStep = sequencerPlaying ? NativeAudio.getSequencerCurrentStep() : -1;
            updatePlayhead(currentStep);

            beatPollHandler.postDelayed(this, 30);
        }
    };

    private void updatePlayhead(int currentStep) {
        if (currentStep == lastHighlightedStep) {
            return;
        }

        // Effacer la surbrillance du pas précédent
        if (lastHighlightedStep >= 0 && lastHighlightedStep < MAX_STEPS) {
            for (int track = 0; track < 4; track++) {
                LinearLayout container = containers[track];
                if (container != null && lastHighlightedStep < container.getChildCount()) {
                    View cell = container.getChildAt(lastHighlightedStep);
                    if (cell instanceof Button) {
                        cell.setBackgroundColor(stepStates[track][lastHighlightedStep] ? 0xFFCEEF34 : 0xFFFFFFFF);
                    }
                }
            }
        }

        // Appliquer la surbrillance sur le pas courant (tête de lecture)
        if (currentStep >= 0 && currentStep < MAX_STEPS) {
            for (int track = 0; track < 4; track++) {
                LinearLayout container = containers[track];
                if (container != null && currentStep < container.getChildCount()) {
                    View cell = container.getChildAt(currentStep);
                    if (cell instanceof Button) {
                        boolean active = stepStates[track][currentStep];
                        cell.setBackgroundColor(active ? 0xFFFF5252 : 0xFF81D4FA);
                    }
                }
            }

            // Déplacer automatiquement la grille (scrolling) pour suivre la tête de lecture
            if (sequencerScrollView != null && containers[0] != null && currentStep < containers[0].getChildCount()) {
                View targetCell = containers[0].getChildAt(currentStep);
                if (targetCell != null) {
                    int cellLeft = targetCell.getLeft();
                    int cellWidth = targetCell.getWidth();
                    int scrollWidth = sequencerScrollView.getWidth();

                    if (scrollWidth > 0 && cellWidth > 0) {
                        int targetScrollX = cellLeft + (cellWidth / 2) - (scrollWidth / 2);
                        if (targetScrollX < 0) {
                            targetScrollX = 0;
                        }

                        if (currentStep == 0) {
                            sequencerScrollView.scrollTo(0, 0); // Réinitialisation instantanée au début du pattern
                        } else {
                            sequencerScrollView.smoothScrollTo(targetScrollX, 0); // Défilement fluide
                        }
                    }
                }
            }
        }

        lastHighlightedStep = currentStep;
    }

    private Button getSoundButtonForTrack(int trackIndex) {
        if (trackIndex == 0) return findViewById(R.id.btn_select_sound_1);
        if (trackIndex == 1) return findViewById(R.id.btn_select_sound_2);
        if (trackIndex == 2) return findViewById(R.id.btn_select_sound_3);
        if (trackIndex == 3) return findViewById(R.id.btn_select_sound_4);
        return null;
    }

    private final ActivityResultLauncher<Intent> soundPicker =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    String fileName = result.getData().getStringExtra(SoundListActivity.EXTRA_SOUND_FILE);
                    if (fileName != null && activeTrackForSoundPicker >= 0 && activeTrackForSoundPicker < 4) {
                        boolean ok = NativeAudio.loadTrackSound(activeTrackForSoundPicker, getAssets(), fileName);
                        if (ok) {
                            loadedTrackPath[activeTrackForSoundPicker] = fileName;
                            trackSoundLoaded[activeTrackForSoundPicker] = true;

                            String shortName = fileName.substring(fileName.lastIndexOf('/') + 1);
                            shortName = NativeAudio.stripExtension(shortName);
                            Button targetButton = getSoundButtonForTrack(activeTrackForSoundPicker);
                            if (targetButton != null) {
                                targetButton.setText(shortName);
                                targetButton.setTextSize(9);
                            }
                        } else {
                            Toast.makeText(this, "Impossible de charger ce fichier", Toast.LENGTH_SHORT).show();
                        }
                    }
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_paterrn);

        // Pré-ouverture du flux audio natif à latence minimale
        NativeAudio.startSequencerStream();

        containers[0] = findViewById(R.id.container_track_1);
        containers[1] = findViewById(R.id.container_track_2);
        containers[2] = findViewById(R.id.container_track_3);
        containers[3] = findViewById(R.id.container_track_4);

        tvPatternName = findViewById(R.id.tv_pattern_name);
        Button btnToggleSlot = findViewById(R.id.btn_toggle_pattern_slot);
        if (btnToggleSlot != null) {
            btnToggleSlot.setOnClickListener(v -> {
                currentPatternSlot = (currentPatternSlot == 0) ? 1 : 0;
                btnToggleSlot.setText(currentPatternSlot == 0 ? "Édition : Pattern A" : "Édition : Pattern B");
                btnToggleSlot.setBackgroundTintList(android.content.res.ColorStateList.valueOf(currentPatternSlot == 0 ? 0xFF007AFF : 0xFF5856D6));
                NativeAudio.requestPatternSwitch(currentPatternSlot);
                Toast.makeText(this, "Basculé sur " + (currentPatternSlot == 0 ? "Pattern A" : "Pattern B"), Toast.LENGTH_SHORT).show();
            });
        }

        sequencerScrollView = findViewById(R.id.sequencerScrollView);

        playPauseButton = findViewById(R.id.btn_play_pause);
        ImageButton stopButton = findViewById(R.id.btn_stop);
        btnRecord = findViewById(R.id.btn_record);
        metronomeButton = findViewById(R.id.btn_metronome);
        beatIndicatorLabel = findViewById(R.id.beatIndicatorLabel);
        tvBpm = findViewById(R.id.tv_bpm);

        if (btnRecord != null) {
            btnRecord.setOnClickListener(v -> {
                recordModeOn = !recordModeOn;
                btnRecord.setBackgroundTintList(android.content.res.ColorStateList.valueOf(recordModeOn ? 0xFFFF3B30 : 0xFF000000));
            });
        }

        Button btnBpmMinus = findViewById(R.id.btn_bpm_minus);
        Button btnBpmPlus = findViewById(R.id.btn_bpm_plus);
        Button btnTapTempo = findViewById(R.id.btn_tap_tempo);

        btnTapTempo.setOnClickListener(v -> processTapTempo());

        Button btnSelectSound1 = findViewById(R.id.btn_select_sound_1);
        Button btnSelectSound2 = findViewById(R.id.btn_select_sound_2);
        Button btnSelectSound3 = findViewById(R.id.btn_select_sound_3);
        Button btnSelectSound4 = findViewById(R.id.btn_select_sound_4);

        for (int t = 0; t < 4; t++) {
            trackFxStates[t] = new TrackFxState();
            NativeAudio.setTrackEqEnabled(t, trackFxStates[t].eqEnabled);
            NativeAudio.setTrackReverbEnabled(t, trackFxStates[t].reverbEnabled);
            NativeAudio.setTrackDelayEnabled(t, trackFxStates[t].delayEnabled);
            NativeAudio.setTrackReverbParams(t, trackFxStates[t].reverbMix, trackFxStates[t].reverbRoomSize, trackFxStates[t].reverbDamping);
            NativeAudio.setTrackDelayParams(t, trackFxStates[t].delayMix, trackFxStates[t].delayTimeMs, trackFxStates[t].delayFeedback);
            for (int b = 0; b < 4; b++) {
                NativeAudio.setTrackEqBand(t, b, trackFxStates[t].eqBands[b].type, trackFxStates[t].eqBands[b].freq, trackFxStates[t].eqBands[b].gainDb, trackFxStates[t].eqBands[b].slope);
            }
        }

        btnSelectSound1.setOnClickListener(v -> { activeTrackForSoundPicker = 0; soundPicker.launch(new Intent(this, SoundListActivity.class)); });
        btnSelectSound2.setOnClickListener(v -> { activeTrackForSoundPicker = 1; soundPicker.launch(new Intent(this, SoundListActivity.class)); });
        btnSelectSound3.setOnClickListener(v -> { activeTrackForSoundPicker = 2; soundPicker.launch(new Intent(this, SoundListActivity.class)); });
        btnSelectSound4.setOnClickListener(v -> { activeTrackForSoundPicker = 3; soundPicker.launch(new Intent(this, SoundListActivity.class)); });

        btnSelectSound1.setOnLongClickListener(v -> { openEffectsRackDialog(0); return true; });
        btnSelectSound2.setOnLongClickListener(v -> { openEffectsRackDialog(1); return true; });
        btnSelectSound3.setOnLongClickListener(v -> { openEffectsRackDialog(2); return true; });
        btnSelectSound4.setOnLongClickListener(v -> { openEffectsRackDialog(3); return true; });

        int[] padIds = new int[]{R.id.btn_pad_track_1, R.id.btn_pad_track_2, R.id.btn_pad_track_3, R.id.btn_pad_track_4};
        for (int t = 0; t < 4; t++) {
            final int trackIdx = t;
            Button padBtn = findViewById(padIds[t]);
            if (padBtn != null) {
                padBtn.setOnClickListener(v -> handlePadTrigger(trackIdx));
            }
        }

        volumeSeekBars[0] = findViewById(R.id.sb_volume_track_1);
        volumeSeekBars[1] = findViewById(R.id.sb_volume_track_2);
        volumeSeekBars[2] = findViewById(R.id.sb_volume_track_3);
        volumeSeekBars[3] = findViewById(R.id.sb_volume_track_4);

        for (int t = 0; t < 4; t++) {
            final int trackIdx = t;
            if (volumeSeekBars[t] != null) {
                volumeSeekBars[t].setProgress((int) (trackVolumes[t] * 100));
                volumeSeekBars[t].setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                        float vol = progress / 100.0f;
                        trackVolumes[trackIdx] = vol;
                        NativeAudio.setTrackVolume(trackIdx, vol);
                    }

                    @Override
                    public void onStartTrackingTouch(SeekBar seekBar) {}

                    @Override
                    public void onStopTrackingTouch(SeekBar seekBar) {}
                });
            }
        }

        panSeekBars[0] = findViewById(R.id.sb_pan_track_1);
        panSeekBars[1] = findViewById(R.id.sb_pan_track_2);
        panSeekBars[2] = findViewById(R.id.sb_pan_track_3);
        panSeekBars[3] = findViewById(R.id.sb_pan_track_4);

        for (int t = 0; t < 4; t++) {
            final int trackIdx = t;
            if (panSeekBars[t] != null) {
                int initialProgress = (int) ((trackPans[t] + 1.0f) * 100);
                panSeekBars[t].setProgress(initialProgress);

                GestureDetector gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onDoubleTap(MotionEvent e) {
                        panSeekBars[trackIdx].setProgress(100);
                        trackPans[trackIdx] = 0.0f;
                        NativeAudio.setTrackPan(trackIdx, 0.0f);
                        Toast.makeText(PatternActivity.this, "Pan piste " + (trackIdx + 1) + " centré", Toast.LENGTH_SHORT).show();
                        return true;
                    }
                });

                panSeekBars[t].setOnTouchListener((v, event) -> {
                    gestureDetector.onTouchEvent(event);
                    return false;
                });

                panSeekBars[t].setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                        float pan = (progress - 100) / 100.0f;
                        trackPans[trackIdx] = pan;
                        NativeAudio.setTrackPan(trackIdx, pan);
                    }

                    @Override
                    public void onStartTrackingTouch(SeekBar seekBar) {}

                    @Override
                    public void onStopTrackingTouch(SeekBar seekBar) {}
                });
            }
        }

        playPauseButton.setOnClickListener(v -> {
            if (!sequencerPlaying) {
                for (int t = 0; t < 4; t++) {
                    if (!trackSoundLoaded[t]) {
                        NativeAudio.loadTrackSound(t, getAssets(), loadedTrackPath[t]);
                        trackSoundLoaded[t] = true;
                        Button targetButton = getSoundButtonForTrack(t);
                        if (targetButton != null) {
                            String shortName = loadedTrackPath[t].substring(loadedTrackPath[t].lastIndexOf('/') + 1);
                            shortName = NativeAudio.stripExtension(shortName);
                            targetButton.setText(shortName);
                            targetButton.setTextSize(9);
                        }
                    }
                }

                String currentText = tvBpm.getText().toString().replace(" bpm", "");
                int currentBpm = Integer.parseInt(currentText);
                NativeAudio.setSequencerBpm(currentBpm);

                if (metronomeState == METRONOME_STANDBY) {
                    setMetronomeState(METRONOME_ON);
                }

                NativeAudio.startSequencerStream();
                NativeAudio.setSequencerPlaying(true);
                sequencerPlaying = true;
                playPauseButton.setImageResource(R.drawable.ic_pause_bars);
                AudioPlaybackService.startOrUpdateService(this, true, tvPatternName != null ? tvPatternName.getText().toString() : "Pattern Beat 1");
            } else {
                NativeAudio.setSequencerPlaying(false);
                sequencerPlaying = false;
                playPauseButton.setImageResource(R.drawable.ic_play_triangle);

                if (metronomeState == METRONOME_ON) {
                    setMetronomeState(METRONOME_STANDBY);
                }
                AudioPlaybackService.startOrUpdateService(this, false, tvPatternName != null ? tvPatternName.getText().toString() : "Pattern Beat 1");
            }
        });

        stopButton.setOnClickListener(v -> {
            NativeAudio.setSequencerPlaying(false);
            NativeAudio.stopSequencerStream();
            NativeAudio.restartSequencer();
            sequencerPlaying = false;
            playPauseButton.setImageResource(R.drawable.ic_play_triangle);
            updatePlayhead(-1);
            if (sequencerScrollView != null) {
                sequencerScrollView.scrollTo(0, 0);
            }

            if (metronomeState == METRONOME_ON) {
                setMetronomeState(METRONOME_STANDBY);
            }
            AudioPlaybackService.stopService(this);
        });

        buildGrid();

        beatPollHandler.post(beatPollRunnable);
        NativeAudio.setMetronomeTimeSignature(4, 4);

        // Dialogue pour changer le BPM au clic sur le texte "90 bpm"
        tvBpm.setOnClickListener(v -> {
            AlertDialog.Builder builder = new AlertDialog.Builder(this);
            builder.setTitle("Modifier le BPM (40 - 200)");

            final EditText input = new EditText(this);
            input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            String currentText = tvBpm.getText().toString().replace(" bpm", "");
            input.setText(currentText);
            input.setSelection(input.getText().length());

            builder.setView(input);

            builder.setPositiveButton("Valider", (dialog, which) -> {
                String value = input.getText().toString();
                if (!value.isEmpty()) {
                    try {
                        int newBpm = Integer.parseInt(value);
                        if (newBpm >= 40 && newBpm <= 200) {
                            NativeAudio.setSequencerBpm(newBpm);
                            tvBpm.setText(newBpm + " bpm");
                        } else {
                            Toast.makeText(this, "Le BPM doit être compris entre 40 et 200", Toast.LENGTH_SHORT).show();
                        }
                    } catch (NumberFormatException e) {
                        Toast.makeText(this, "Valeur invalide", Toast.LENGTH_SHORT).show();
                    }
                }
            });
            builder.setNegativeButton("Annuler", (dialog, which) -> dialog.cancel());

            builder.show();
        });

        // Configuration de la répétition et de l'accélération automatique pour les boutons + et -
        setupAutoRepeatBpmButton(btnBpmMinus, -1);
        setupAutoRepeatBpmButton(btnBpmPlus, 1);

        Button btnSavePattern = findViewById(R.id.btn_save_pattern);
        Button btnLoadPattern = findViewById(R.id.btn_load_pattern);
        Button btnDeletePattern = findViewById(R.id.btn_delete_pattern);

        Button btnMajPattern = findViewById(R.id.btn_maj_pattern);
        Button btnCopyBeat = findViewById(R.id.btn_copy_beat);
        Button btnClearPattern = findViewById(R.id.btn_clear_pattern);

        btnSavePattern.setOnClickListener(v -> savePatternToFile());
        btnLoadPattern.setOnClickListener(v -> loadPatternFromFile());
        btnDeletePattern.setOnClickListener(v -> deletePatternFromFile());

        btnMajPattern.setOnClickListener(v -> updateCurrentPatternFile());
        btnCopyBeat.setOnClickListener(v -> copyBeatOneToMeasure());
        btnClearPattern.setOnClickListener(v -> clearGridPattern());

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
            PopupMenu menu = new PopupMenu(this, v);
            menu.getMenu().add("4/4");
            menu.getMenu().add("2/4");
            menu.getMenu().add("3/4");
            menu.getMenu().add("8/4");
            menu.getMenu().add("6/8");
            menu.getMenu().add("12/8");
            menu.setOnMenuItemClickListener(item -> {
                String label = item.getTitle().toString();
                String[] parts = label.split("/");
                currentNumerator = Integer.parseInt(parts[0]);
                currentDenominator = Integer.parseInt(parts[1]);
                NativeAudio.setMetronomeTimeSignature(currentNumerator, currentDenominator);

                if (currentDenominator == 8) {
                    currentSubdivision = 6;
                } else {
                    currentSubdivision = 8;
                }

                // Reconstruire immédiatement la grille selon le type de signature choisi
                buildGrid();
                return true;
            });
            menu.show();
            return true;
        });
    }

    private void buildGrid() {
        int totalSteps;
        int beats;

        if (currentDenominator == 8) {
            currentSubdivision = 6; // 6 doubles croches par temps ternaire
            totalSteps = currentNumerator * 2; // ex: 6/8 = 12 pas, 12/8 = 24 pas
            beats = currentNumerator / 3;      // ex: 6/8 = 2 temps, 12/8 = 4 temps
        } else {
            currentSubdivision = 8; // 8 quadruples/doubles croches par temps binaire
            totalSteps = currentNumerator * currentSubdivision; // ex: 4/4 = 32 pas, 3/4 = 24 pas, 2/4 = 16 pas
            beats = currentNumerator;                            // ex: 4/4 = 4 temps, 3/4 = 3 temps, 2/4 = 2 temps
        }

        NativeAudio.setSequencerSubdivision(currentSubdivision);
        NativeAudio.setSequencerLength(totalSteps);

        int marginPx = (int) (2 * getResources().getDisplayMetrics().density);
        int groupGapPx = marginPx * 4;
        int cellSizePx = (int) (32 * getResources().getDisplayMetrics().density);

        // --- GÉNÉRATION DES MARQUEURS DE TEMPS PAR CROCHE ---
        LinearLayout timeMarkersContainer = findViewById(R.id.container_time_markers);
        if (timeMarkersContainer != null) {
            timeMarkersContainer.removeAllViews();

            int crochesPerBeat = currentSubdivision / 2; // 4 croches par temps en binaire, 3 en ternaire
            int crocheWidthPx = (cellSizePx * 2) + (marginPx * 4);

            for (int b = 0; b < beats; b++) {
                for (int c = 0; c < crochesPerBeat; c++) {
                    TextView timeText = new TextView(this);
                    timeText.setText((b + 1) + "." + (c + 1));
                    timeText.setGravity(Gravity.CENTER);
                    timeText.setTextSize(10);
                    timeText.setTypeface(null, android.graphics.Typeface.BOLD);
                    timeText.setTextColor(0xFFFFFFFF);

                    boolean endOfGroup = (c == crochesPerBeat - 1) && (b < beats - 1);
                    int width = crocheWidthPx + (endOfGroup ? groupGapPx - marginPx * 2 : 0);

                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                            width, LinearLayout.LayoutParams.MATCH_PARENT);
                    timeText.setLayoutParams(params);
                    timeMarkersContainer.addView(timeText);
                }
            }
        }

        // --- GÉNÉRATION DES PISTES ---
        for (int track = 0; track < 4; track++) {
            LinearLayout container = containers[track];
            if (container == null) continue;
            container.removeAllViews();

            Arrays.fill(stepStates[track], false);

            for (int i = 0; i < totalSteps; i++) {
                NativeAudio.setTrackStepActive(track, i, false);

                Button cell = new Button(this);
                cell.setText("");
                cell.setBackgroundColor(0xFFFFFFFF);

                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        cellSizePx, LinearLayout.LayoutParams.MATCH_PARENT);

                boolean endOfGroup = (i + 1) % currentSubdivision == 0 && i != totalSteps - 1;
                params.setMargins(marginPx, marginPx, endOfGroup ? groupGapPx : marginPx, marginPx);
                cell.setLayoutParams(params);

                final int trackIndex = track;
                final int stepIndex = i;
                final Button cellRef = cell;

                cell.setOnClickListener(v -> {
                    stepStates[trackIndex][stepIndex] = !stepStates[trackIndex][stepIndex];
                    cellRef.setBackgroundColor(stepStates[trackIndex][stepIndex] ? 0xFFCEEF34 : 0xFFFFFFFF);
                    NativeAudio.setTrackStepActive(trackIndex, stepIndex, stepStates[trackIndex][stepIndex]);
                });
                container.addView(cell);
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
                    String currentText = tvBpm.getText().toString().replace(" bpm", "");
                    int currentBpm = Integer.parseInt(currentText);
                    int nextBpm = currentBpm + direction;

                    if (nextBpm >= 40 && nextBpm <= 200) {
                        NativeAudio.setSequencerBpm(nextBpm);
                        tvBpm.setText(nextBpm + " bpm");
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
                        String currentText = tvBpm.getText().toString().replace(" bpm", "");
                        int currentBpm = Integer.parseInt(currentText);
                        int nextBpm = currentBpm + direction;
                        if (nextBpm >= 40 && nextBpm <= 200) {
                            NativeAudio.setSequencerBpm(nextBpm);
                            tvBpm.setText(nextBpm + " bpm");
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
                    tvBpm.setText(newBpm + " bpm");
                }
            }
        }
    }

    private void handlePadTrigger(int trackIndex) {
        if (trackIndex < 0 || trackIndex >= 4) return;

        if (!trackSoundLoaded[trackIndex]) {
            NativeAudio.loadTrackSound(trackIndex, getAssets(), loadedTrackPath[trackIndex]);
            trackSoundLoaded[trackIndex] = true;
        }

        // Jouer le son de la piste immédiatement
        NativeAudio.triggerTrackSound(trackIndex);

        // Si le mode enregistrement est actif (1) ET que le séquenceur est en lecture
        if (recordModeOn && sequencerPlaying) {
            int currentStep = NativeAudio.getSequencerCurrentStep();
            if (currentStep >= 0 && currentStep < MAX_STEPS) {
                stepStates[trackIndex][currentStep] = true;
                NativeAudio.setTrackStepActive(trackIndex, currentStep, true);

                LinearLayout container = containers[trackIndex];
                if (container != null && currentStep < container.getChildCount()) {
                    View cell = container.getChildAt(currentStep);
                    if (cell instanceof Button) {
                        cell.setBackgroundColor(0xFFCEEF34);
                    }
                }
            }
        }
    }

    private void openEffectsRackDialog(int trackIndex) {
        EffectsRackDialog rackDialog = new EffectsRackDialog(this, trackIndex, trackFxStates[trackIndex]);
        rackDialog.show();
    }

    private void updateCurrentPatternFile() {
        String filename = tvPatternName != null ? tvPatternName.getText().toString().trim() : "Pattern Beat 1";
        if (filename.isEmpty() || filename.equalsIgnoreCase("Pattern Beat 1")) {
            filename = "Pattern Beat 1.pbt";
        }
        if (!filename.endsWith(".pbt")) {
            filename += ".pbt";
        }

        try {
            JSONObject root = new JSONObject();
            root.put("version", 1);

            String currentText = tvBpm.getText().toString().replace(" bpm", "");
            root.put("bpm", Integer.parseInt(currentText));
            root.put("numerator", currentNumerator);
            root.put("denominator", currentDenominator);
            root.put("subdivision", currentSubdivision);

            int totalSteps;
            if (currentDenominator == 8) {
                totalSteps = currentNumerator * 2;
            } else {
                totalSteps = currentNumerator * currentSubdivision;
            }
            root.put("totalSteps", totalSteps);

            JSONArray tracksArray = new JSONArray();
            for (int t = 0; t < 4; t++) {
                JSONObject trackObj = new JSONObject();
                trackObj.put("trackIndex", t);
                trackObj.put("soundFile", loadedTrackPath[t]);
                trackObj.put("volume", trackVolumes[t]);
                trackObj.put("pan", trackPans[t]);

                JSONArray stepsArray = new JSONArray();
                for (int s = 0; s < totalSteps; s++) {
                    stepsArray.put(stepStates[t][s]);
                }
                trackObj.put("steps", stepsArray);

                JSONObject fxObj = new JSONObject();
                fxObj.put("majSaved", true);
                fxObj.put("eqEnabled", trackFxStates[t].eqEnabled);
                fxObj.put("reverbEnabled", trackFxStates[t].reverbEnabled);
                fxObj.put("reverbMix", trackFxStates[t].reverbMix);
                fxObj.put("reverbRoomSize", trackFxStates[t].reverbRoomSize);
                fxObj.put("reverbDamping", trackFxStates[t].reverbDamping);

                fxObj.put("delayEnabled", trackFxStates[t].delayEnabled);
                fxObj.put("delayMix", trackFxStates[t].delayMix);
                fxObj.put("delayTimeMs", trackFxStates[t].delayTimeMs);
                fxObj.put("delayFeedback", trackFxStates[t].delayFeedback);

                JSONArray eqArray = new JSONArray();
                for (int b = 0; b < 4; b++) {
                    JSONObject bObj = new JSONObject();
                    bObj.put("type", trackFxStates[t].eqBands[b].type);
                    bObj.put("freq", trackFxStates[t].eqBands[b].freq);
                    bObj.put("gain", trackFxStates[t].eqBands[b].gainDb);
                    bObj.put("slope", trackFxStates[t].eqBands[b].slope);
                    eqArray.put(bObj);
                }
                fxObj.put("eqBands", eqArray);
                trackObj.put("fx", fxObj);

                tracksArray.put(trackObj);
            }
            root.put("tracks", tracksArray);

            File dir = new File(getExternalFilesDir(null), "SqNat");
            if (!dir.exists()) {
                dir.mkdirs();
            }

            File file = new File(dir, filename);
            FileWriter writer = new FileWriter(file);
            writer.write(root.toString(2));
            writer.close();

            if (tvPatternName != null) {
                tvPatternName.setText(NativeAudio.stripExtension(file.getName()));
            }

            SharedPreferences prefs = getSharedPreferences("ckencer2_prefs", MODE_PRIVATE);
            if (currentPatternSlot == 0) {
                prefs.edit().putString("last_pattern_a", file.getName()).apply();
                NativeAudio.loadedPatternAName = "Pattern A : " + NativeAudio.stripExtension(file.getName());
            } else {
                prefs.edit().putString("last_pattern_b", file.getName()).apply();
                NativeAudio.loadedPatternBName = "Pattern B : " + NativeAudio.stripExtension(file.getName());
            }
            syncCurrentPatternToSlot(currentPatternSlot, Integer.parseInt(currentText), currentNumerator, currentDenominator, currentSubdivision, totalSteps);

            Toast.makeText(this, "Pattern '" + NativeAudio.stripExtension(file.getName()) + "' mis à jour !", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Erreur de mise à jour: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void clearGridPattern() {
        int totalSteps = (currentDenominator == 8) ? (currentNumerator * 2) : (currentNumerator * currentSubdivision);

        for (int track = 0; track < 4; track++) {
            Arrays.fill(stepStates[track], false);
            for (int i = 0; i < totalSteps; i++) {
                NativeAudio.setTrackStepActive(track, i, false);
            }
            if (trackFxStates[track] != null) {
                trackFxStates[track].eqEnabled = false;
                trackFxStates[track].reverbEnabled = false;
                trackFxStates[track].delayEnabled = false;
            }

            NativeAudio.setTrackEqEnabled(track, false);
            NativeAudio.setTrackReverbEnabled(track, false);
            NativeAudio.setTrackDelayEnabled(track, false);

            LinearLayout container = containers[track];
            if (container != null) {
                for (int s = 0; s < container.getChildCount(); s++) {
                    View cell = container.getChildAt(s);
                    if (cell instanceof Button) {
                        cell.setBackgroundColor(0xFFFFFFFF);
                    }
                }
            }
        }
        updatePlayhead(-1);
        Toast.makeText(this, "Grille effacée !", Toast.LENGTH_SHORT).show();
    }

    private void copyBeatOneToMeasure() {
        int beatStepCount = currentSubdivision; // 8 en binaire, 6 en ternaire
        int totalSteps = (currentDenominator == 8) ? (currentNumerator * 2) : (currentNumerator * currentSubdivision);

        for (int track = 0; track < 4; track++) {
            boolean[] beat1Steps = new boolean[beatStepCount];
            for (int s = 0; s < beatStepCount && s < totalSteps; s++) {
                beat1Steps[s] = stepStates[track][s];
            }

            for (int s = beatStepCount; s < totalSteps; s++) {
                boolean active = beat1Steps[s % beatStepCount];
                stepStates[track][s] = active;
                NativeAudio.setTrackStepActive(track, s, active);
            }

            LinearLayout container = containers[track];
            if (container != null) {
                for (int s = beatStepCount; s < totalSteps && s < container.getChildCount(); s++) {
                    View cell = container.getChildAt(s);
                    if (cell instanceof Button) {
                        cell.setBackgroundColor(stepStates[track][s] ? 0xFFCEEF34 : 0xFFFFFFFF);
                    }
                }
            }
        }

        Toast.makeText(this, "Temps 1 copié sur toute la mesure !", Toast.LENGTH_SHORT).show();
    }

    private void savePatternToFile() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Nommer le pattern");

        final EditText input = new EditText(this);
        input.setHint("mon_rythme");
        builder.setView(input);

        builder.setPositiveButton("Sauvegarder", (dialog, which) -> {
            String filename = input.getText().toString().trim();
            if (filename.isEmpty()) {
                Toast.makeText(this, "Le nom ne peut pas être vide", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!filename.endsWith(".pbt")) {
                filename += ".pbt";
            }

            try {
                JSONObject root = new JSONObject();
                root.put("version", 1);

                String currentText = tvBpm.getText().toString().replace(" bpm", "");
                root.put("bpm", Integer.parseInt(currentText));
                root.put("numerator", currentNumerator);
                root.put("denominator", currentDenominator);
                root.put("subdivision", currentSubdivision);

                int totalSteps;
                if (currentDenominator == 8) {
                    totalSteps = currentNumerator * 2;
                } else {
                    totalSteps = currentNumerator * currentSubdivision;
                }
                root.put("totalSteps", totalSteps);

                JSONArray tracksArray = new JSONArray();
                for (int t = 0; t < 4; t++) {
                    JSONObject trackObj = new JSONObject();
                    trackObj.put("trackIndex", t);
                    trackObj.put("soundFile", loadedTrackPath[t]);
                    trackObj.put("volume", trackVolumes[t]);
                    trackObj.put("pan", trackPans[t]);

                    JSONArray stepsArray = new JSONArray();
                    for (int s = 0; s < totalSteps; s++) {
                        stepsArray.put(stepStates[t][s]);
                    }
                    trackObj.put("steps", stepsArray);

                    JSONObject fxObj = new JSONObject();
                    fxObj.put("majSaved", false);
                    fxObj.put("eqEnabled", false);
                    fxObj.put("reverbEnabled", false);
                    fxObj.put("reverbMix", trackFxStates[t].reverbMix);
                    fxObj.put("reverbRoomSize", trackFxStates[t].reverbRoomSize);
                    fxObj.put("reverbDamping", trackFxStates[t].reverbDamping);

                    fxObj.put("delayEnabled", false);
                    fxObj.put("delayMix", trackFxStates[t].delayMix);
                    fxObj.put("delayTimeMs", trackFxStates[t].delayTimeMs);
                    fxObj.put("delayFeedback", trackFxStates[t].delayFeedback);

                    JSONArray eqArray = new JSONArray();
                    for (int b = 0; b < 4; b++) {
                        JSONObject bObj = new JSONObject();
                        bObj.put("type", trackFxStates[t].eqBands[b].type);
                        bObj.put("freq", trackFxStates[t].eqBands[b].freq);
                        bObj.put("gain", trackFxStates[t].eqBands[b].gainDb);
                        bObj.put("slope", trackFxStates[t].eqBands[b].slope);
                        eqArray.put(bObj);
                    }
                    fxObj.put("eqBands", eqArray);
                    trackObj.put("fx", fxObj);

                    tracksArray.put(trackObj);
                }
                root.put("tracks", tracksArray);

                File dir = new File(getExternalFilesDir(null), "SqNat");
                if (!dir.exists()) {
                    dir.mkdirs();
                }

                File file = new File(dir, filename);
                FileWriter writer = new FileWriter(file);
                writer.write(root.toString(2));
                writer.close();

                if (tvPatternName != null) {
                    tvPatternName.setText(NativeAudio.stripExtension(file.getName()));
                }

                SharedPreferences prefs = getSharedPreferences("ckencer2_prefs", MODE_PRIVATE);
                if (currentPatternSlot == 0) {
                    prefs.edit().putString("last_pattern_a", file.getName()).apply();
                    NativeAudio.loadedPatternAName = "Pattern A : " + NativeAudio.stripExtension(file.getName());
                } else {
                    prefs.edit().putString("last_pattern_b", file.getName()).apply();
                    NativeAudio.loadedPatternBName = "Pattern B : " + NativeAudio.stripExtension(file.getName());
                }
                syncCurrentPatternToSlot(currentPatternSlot, Integer.parseInt(currentText), currentNumerator, currentDenominator, currentSubdivision, totalSteps);

                Toast.makeText(this, "Sauvegardé sous " + NativeAudio.stripExtension(filename) + " !", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "Erreur de sauvegarde: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
        builder.setNegativeButton("Annuler", (dialog, which) -> dialog.cancel());
        builder.show();
    }

    private void loadPatternFromFile() {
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
        builder.setTitle("Sélectionner un pattern à charger");
        builder.setItems(fileNames, (dialog, which) -> {
            File selectedFile = files[which];
            executeLoad(selectedFile);
        });
        builder.show();
    }

    private void deletePatternFromFile() {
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
        builder.setTitle("Sélectionner un pattern à supprimer");
        builder.setItems(fileNames, (dialog, which) -> {
            File selectedFile = files[which];
            confirmAndDeleteFile(selectedFile);
        });
        builder.setNegativeButton("Annuler", (dialog, which) -> dialog.cancel());
        builder.show();
    }

    private void confirmAndDeleteFile(File file) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Confirmer la suppression");
        builder.setMessage("Voulez-vous vraiment supprimer " + NativeAudio.stripExtension(file.getName()) + " ?");
        builder.setPositiveButton("Supprimer", (dialog, which) -> {
            if (file.delete()) {
                if (tvPatternName != null && file.getName().equalsIgnoreCase(tvPatternName.getText().toString())) {
                    tvPatternName.setText("Pattern Beat 1");
                }
                Toast.makeText(this, "Pattern '" + NativeAudio.stripExtension(file.getName()) + "' supprimé !", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Impossible de supprimer le fichier", Toast.LENGTH_SHORT).show();
            }
        });
        builder.setNegativeButton("Annuler", (dialog, which) -> dialog.cancel());
        builder.show();
    }

    private void executeLoad(File file) {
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
            tvBpm.setText(bpm + " bpm");
            NativeAudio.setSequencerBpm(bpm);

            // Charger la signature si présente (défaut selon la subdivision sinon)
            if (root.has("numerator") && root.has("denominator")) {
                currentNumerator = root.getInt("numerator");
                currentDenominator = root.getInt("denominator");
            } else if (root.has("subdivision")) {
                int oldSub = root.getInt("subdivision");
                if (oldSub == 3 || oldSub == 6) {
                    currentNumerator = 6;
                    currentDenominator = 8;
                } else {
                    currentNumerator = 4;
                    currentDenominator = 4;
                }
            } else {
                currentNumerator = 4;
                currentDenominator = 4;
            }

            if (currentDenominator == 8) {
                currentSubdivision = 6;
            } else {
                currentSubdivision = 8;
            }

            NativeAudio.setMetronomeTimeSignature(currentNumerator, currentDenominator);

            int totalSteps = (currentDenominator == 8) ? (currentNumerator * 2) : (currentNumerator * currentSubdivision);

            // Reconstruire la grille AVANT de restaurer sons/steps : buildGrid() réinitialise
            // stepStates et les steps natifs à false, donc si elle est appelée après avoir
            // restauré le pattern, elle écrase tout ce qu'on vient de charger.
            buildGrid();

            JSONArray tracksArray = root.getJSONArray("tracks");
            for (int i = 0; i < tracksArray.length(); i++) {
                JSONObject trackObj = tracksArray.getJSONObject(i);
                int trackIndex = trackObj.getInt("trackIndex");
                if (trackIndex < 0 || trackIndex >= 4) continue;

                String soundFile = trackObj.getString("soundFile");

                loadedTrackPath[trackIndex] = soundFile;
                NativeAudio.loadTrackSound(trackIndex, getAssets(), soundFile);
                trackSoundLoaded[trackIndex] = true;

                float vol = trackObj.has("volume") ? (float) trackObj.getDouble("volume") : 1.0f;
                trackVolumes[trackIndex] = vol;
                NativeAudio.setTrackVolume(trackIndex, vol);
                if (volumeSeekBars[trackIndex] != null) {
                    volumeSeekBars[trackIndex].setProgress((int) (vol * 100));
                }

                float pan = trackObj.has("pan") ? (float) trackObj.getDouble("pan") : 0.0f;
                trackPans[trackIndex] = pan;
                NativeAudio.setTrackPan(trackIndex, pan);
                if (panSeekBars[trackIndex] != null) {
                    panSeekBars[trackIndex].setProgress((int) ((pan + 1.0f) * 100));
                }

                String shortName = soundFile.substring(soundFile.lastIndexOf('/') + 1);
                Button targetButton = getSoundButtonForTrack(trackIndex);
                if (targetButton != null) {
                    targetButton.setText(shortName);
                    targetButton.setTextSize(9);
                }

                JSONArray stepsArray = trackObj.getJSONArray("steps");
                for (int s = 0; s < stepsArray.length() && s < totalSteps; s++) {
                    boolean active = stepsArray.getBoolean(s);
                    stepStates[trackIndex][s] = active;
                    NativeAudio.setTrackStepActive(trackIndex, s, active);
                }

                if (trackObj.has("fx")) {
                    JSONObject fxObj = trackObj.getJSONObject("fx");
                    boolean majSaved = fxObj.optBoolean("majSaved", false);

                    trackFxStates[trackIndex].eqEnabled = majSaved && fxObj.optBoolean("eqEnabled", false);
                    trackFxStates[trackIndex].reverbEnabled = majSaved && fxObj.optBoolean("reverbEnabled", false);
                    trackFxStates[trackIndex].reverbMix = (float) fxObj.optDouble("reverbMix", 0.35);
                    trackFxStates[trackIndex].reverbRoomSize = (float) fxObj.optDouble("reverbRoomSize", 0.8);
                    trackFxStates[trackIndex].reverbDamping = (float) fxObj.optDouble("reverbDamping", 0.4);

                    trackFxStates[trackIndex].delayEnabled = majSaved && fxObj.optBoolean("delayEnabled", false);
                    trackFxStates[trackIndex].delayMix = (float) fxObj.optDouble("delayMix", 0.30);
                    trackFxStates[trackIndex].delayTimeMs = (float) fxObj.optDouble("delayTimeMs", 300.0);
                    trackFxStates[trackIndex].delayFeedback = (float) fxObj.optDouble("delayFeedback", 0.40);

                    if (fxObj.has("eqBands")) {
                        JSONArray eqArray = fxObj.getJSONArray("eqBands");
                        for (int b = 0; b < eqArray.length() && b < 4; b++) {
                            JSONObject bObj = eqArray.getJSONObject(b);
                            int type = bObj.getInt("type");
                            float freq = (float) bObj.getDouble("freq");
                            float gain = (float) bObj.getDouble("gain");
                            int slope = bObj.getInt("slope");
                            trackFxStates[trackIndex].eqBands[b] = new ParametricEqView.EqBandData(type, freq, gain, slope);
                        }
                    }
                } else {
                    trackFxStates[trackIndex].eqEnabled = false;
                    trackFxStates[trackIndex].reverbEnabled = false;
                    trackFxStates[trackIndex].delayEnabled = false;
                }

                NativeAudio.setTrackEqEnabled(trackIndex, trackFxStates[trackIndex].eqEnabled);
                NativeAudio.setTrackReverbEnabled(trackIndex, trackFxStates[trackIndex].reverbEnabled);
                NativeAudio.setTrackDelayEnabled(trackIndex, trackFxStates[trackIndex].delayEnabled);
                NativeAudio.setTrackReverbParams(trackIndex, trackFxStates[trackIndex].reverbMix, trackFxStates[trackIndex].reverbRoomSize, trackFxStates[trackIndex].reverbDamping);
                NativeAudio.setTrackDelayParams(trackIndex, trackFxStates[trackIndex].delayMix, trackFxStates[trackIndex].delayTimeMs, trackFxStates[trackIndex].delayFeedback);
                for (int b = 0; b < 4; b++) {
                    NativeAudio.setTrackEqBand(trackIndex, b, trackFxStates[trackIndex].eqBands[b].type, trackFxStates[trackIndex].eqBands[b].freq, trackFxStates[trackIndex].eqBands[b].gainDb, trackFxStates[trackIndex].eqBands[b].slope);
                }
            }

            // Restaurer visuellement l'état des cases (la grille a déjà été reconstruite plus haut)
            for (int track = 0; track < 4; track++) {
                LinearLayout container = containers[track];
                if (container != null) {
                    for (int s = 0; s < totalSteps; s++) {
                        View cell = container.getChildAt(s);
                        if (cell instanceof Button) {
                            cell.setBackgroundColor(stepStates[track][s] ? 0xFFCEEF34 : 0xFFFFFFFF);
                        }
                    }
                }
            }

            Toast.makeText(this, "Pattern '" + NativeAudio.stripExtension(file.getName()) + "' chargé !", Toast.LENGTH_SHORT).show();
            if (tvPatternName != null) {
                tvPatternName.setText(NativeAudio.stripExtension(file.getName()));
            }

            SharedPreferences prefs = getSharedPreferences("ckencer2_prefs", MODE_PRIVATE);
            if (currentPatternSlot == 0) {
                prefs.edit().putString("last_pattern_a", file.getName()).apply();
                NativeAudio.loadedPatternAName = "Pattern A : " + NativeAudio.stripExtension(file.getName());
            } else {
                prefs.edit().putString("last_pattern_b", file.getName()).apply();
                NativeAudio.loadedPatternBName = "Pattern B : " + NativeAudio.stripExtension(file.getName());
            }
            syncCurrentPatternToSlot(currentPatternSlot, bpm, currentNumerator, currentDenominator, currentSubdivision, totalSteps);
        } catch (Exception e) {
            Toast.makeText(this, "Erreur de chargement: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void syncCurrentPatternToSlot(int slotIndex, int bpm, int num, int den, int sub, int totalSteps) {
        NativeAudio.setPatternSlotInfo(slotIndex, bpm, num, den, sub, totalSteps);
        for (int t = 0; t < 4; t++) {
            boolean[] steps = new boolean[64];
            for (int s = 0; s < totalSteps && s < 64; s++) {
                steps[s] = stepStates[t][s];
            }
            NativeAudio.loadPatternSlotTrack(slotIndex, t, getAssets(), loadedTrackPath[t], trackVolumes[t], steps);
            NativeAudio.setTrackPan(t, trackPans[t]);

            NativeAudio.setTrackEqEnabled(t, trackFxStates[t].eqEnabled);
            NativeAudio.setTrackReverbEnabled(t, trackFxStates[t].reverbEnabled);
            NativeAudio.setTrackDelayEnabled(t, trackFxStates[t].delayEnabled);
            NativeAudio.setTrackReverbParams(t, trackFxStates[t].reverbMix, trackFxStates[t].reverbRoomSize, trackFxStates[t].reverbDamping);
            NativeAudio.setTrackDelayParams(t, trackFxStates[t].delayMix, trackFxStates[t].delayTimeMs, trackFxStates[t].delayFeedback);
            for (int b = 0; b < 4; b++) {
                NativeAudio.setTrackEqBand(t, b, trackFxStates[t].eqBands[b].type, trackFxStates[t].eqBands[b].freq, trackFxStates[t].eqBands[b].gainDb, trackFxStates[t].eqBands[b].slope);
            }
        }
        NativeAudio.finalizePatternSlot(slotIndex);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Pré-ouverture du flux audio à latence ultra-faible pour réponse instantanée (< 5ms) au clic sur Play
        NativeAudio.startSequencerStream();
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
