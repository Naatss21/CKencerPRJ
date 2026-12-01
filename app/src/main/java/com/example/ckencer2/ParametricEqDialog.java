package com.example.ckencer2;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.Spinner;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;

public class ParametricEqDialog {

    public interface OnEqUpdatedListener {
        void onEqUpdated(int trackIndex, int bandIndex, int type, float freq, float gainDb, int slope);
    }

    private final Context context;
    private final int trackIndex;
    private final ParametricEqView.EqBandData[] trackEqBands;
    private final OnEqUpdatedListener listener;

    private AlertDialog dialog;
    private ParametricEqView eqView;
    private TextView tvInfo;
    private Button[] bandButtons;
    private Spinner spinnerFilter;
    private Spinner spinnerSlope;
    private int selectedBand = 0;
    private boolean isUpdatingUi = false;

    private static final int[] BAND_COLORS = new int[]{0xFFFF3B30, 0xFFFF9500, 0xFF34C759, 0xFF007AFF};

    public ParametricEqDialog(Context context, int trackIndex, ParametricEqView.EqBandData[] trackEqBands, OnEqUpdatedListener listener) {
        this.context = context;
        this.trackIndex = trackIndex;
        this.trackEqBands = trackEqBands;
        this.listener = listener;
    }

    public void show() {
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_parametric_eq, null);
        builder.setView(view);

        dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        TextView tvTitle = view.findViewById(R.id.tv_eq_dialog_title);
        if (tvTitle != null) {
            tvTitle.setText("Égaliseur Paramétrique - Piste " + (trackIndex + 1));
        }

        Button btnClose = view.findViewById(R.id.btn_close_eq_dialog);
        if (btnClose != null) {
            btnClose.setOnClickListener(v -> dialog.dismiss());
        }

        eqView = view.findViewById(R.id.parametricEqView);
        tvInfo = view.findViewById(R.id.tv_eq_info);

        bandButtons = new Button[4];
        bandButtons[0] = view.findViewById(R.id.btn_band_1);
        bandButtons[1] = view.findViewById(R.id.btn_band_2);
        bandButtons[2] = view.findViewById(R.id.btn_band_3);
        bandButtons[3] = view.findViewById(R.id.btn_band_4);

        for (int b = 0; b < 4; b++) {
            final int bandIdx = b;
            if (bandButtons[b] != null) {
                bandButtons[b].setOnClickListener(v -> selectBand(bandIdx));
            }
        }

        spinnerFilter = view.findViewById(R.id.spinner_filter_type);
        spinnerSlope = view.findViewById(R.id.spinner_slope_type);

        String[] filterOptions = new String[]{"Passe-bas (LPF)", "Passe-haut (HPF)", "Passe-bande (Peak)", "Coupe-bande (Notch)"};
        ArrayAdapter<String> filterAdapter = new ArrayAdapter<String>(context, R.layout.spinner_item_white, filterOptions) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                if (v instanceof TextView) ((TextView) v).setTextColor(0xFFFFFFFF);
                return v;
            }
            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                View v = super.getDropDownView(position, convertView, parent);
                if (v instanceof TextView) ((TextView) v).setTextColor(0xFFFFFFFF);
                return v;
            }
        };
        spinnerFilter.setAdapter(filterAdapter);

        String[] slopeOptions = new String[]{"Petite (Douce, Q=0.7)", "Moyenne (Normale, Q=1.8)", "Grande (Raide, Q=5.0)"};
        ArrayAdapter<String> slopeAdapter = new ArrayAdapter<String>(context, R.layout.spinner_item_white, slopeOptions) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                if (v instanceof TextView) ((TextView) v).setTextColor(0xFFFFFFFF);
                return v;
            }
            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                View v = super.getDropDownView(position, convertView, parent);
                if (v instanceof TextView) ((TextView) v).setTextColor(0xFFFFFFFF);
                return v;
            }
        };
        spinnerSlope.setAdapter(slopeAdapter);

        if (eqView != null) {
            for (int b = 0; b < 4; b++) {
                if (trackEqBands != null && trackEqBands[b] != null) {
                    eqView.setBandData(b, trackEqBands[b].type, trackEqBands[b].freq, trackEqBands[b].gainDb, trackEqBands[b].slope);
                }
            }

            eqView.setOnEqChangeListener(new ParametricEqView.OnEqChangeListener() {
                @Override
                public void onBandChanged(int bandIndex, int type, float freq, float gainDb, int slope) {
                    if (trackEqBands != null && trackEqBands[bandIndex] != null) {
                        trackEqBands[bandIndex].freq = freq;
                        trackEqBands[bandIndex].gainDb = gainDb;
                    }
                    updateInfoText(bandIndex);
                    if (listener != null) {
                        listener.onEqUpdated(trackIndex, bandIndex, type, freq, gainDb, slope);
                    }
                }

                @Override
                public void onBandSelected(int bandIndex) {
                    selectBand(bandIndex);
                }
            });
        }

        spinnerFilter.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                if (isUpdatingUi) return;
                if (trackEqBands != null && trackEqBands[selectedBand] != null) {
                    trackEqBands[selectedBand].type = position;
                    eqView.setBandData(selectedBand, position, trackEqBands[selectedBand].freq, trackEqBands[selectedBand].gainDb, trackEqBands[selectedBand].slope);
                    if (listener != null) {
                        listener.onEqUpdated(trackIndex, selectedBand, position, trackEqBands[selectedBand].freq, trackEqBands[selectedBand].gainDb, trackEqBands[selectedBand].slope);
                    }
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        spinnerSlope.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                if (isUpdatingUi) return;
                if (trackEqBands != null && trackEqBands[selectedBand] != null) {
                    trackEqBands[selectedBand].slope = position;
                    eqView.setBandData(selectedBand, trackEqBands[selectedBand].type, trackEqBands[selectedBand].freq, trackEqBands[selectedBand].gainDb, position);
                    if (listener != null) {
                        listener.onEqUpdated(trackIndex, selectedBand, trackEqBands[selectedBand].type, trackEqBands[selectedBand].freq, trackEqBands[selectedBand].gainDb, position);
                    }
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        selectBand(0);
        dialog.show();
    }

    private void selectBand(int index) {
        selectedBand = index;
        if (eqView != null) {
            eqView.setSelectedBand(index);
        }

        for (int b = 0; b < 4; b++) {
            if (bandButtons[b] != null) {
                bandButtons[b].setBackgroundTintList(android.content.res.ColorStateList.valueOf(b == index ? BAND_COLORS[b] : 0xFF444444));
            }
        }

        isUpdatingUi = true;
        if (trackEqBands != null && trackEqBands[index] != null) {
            spinnerFilter.setSelection(trackEqBands[index].type);
            spinnerSlope.setSelection(trackEqBands[index].slope);
        }
        isUpdatingUi = false;

        updateInfoText(index);
    }

    private void updateInfoText(int bandIndex) {
        if (tvInfo != null && trackEqBands != null && trackEqBands[bandIndex] != null) {
            ParametricEqView.EqBandData b = trackEqBands[bandIndex];
            String freqStr = b.freq >= 1000 ? String.format("%.2f kHz", b.freq / 1000.0f) : String.format("%.0f Hz", b.freq);
            String gainStr = String.format("%+.1f dB", b.gainDb);
            tvInfo.setText("Point " + (bandIndex + 1) + " : " + freqStr + " | " + gainStr);
            tvInfo.setTextColor(BAND_COLORS[bandIndex]);
        }
    }
}
