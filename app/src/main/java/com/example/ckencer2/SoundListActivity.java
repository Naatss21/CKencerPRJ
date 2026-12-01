package com.example.ckencer2;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Liste de manière récursive tous les fichiers .wav présents dans assets/sounds/
 * et ses sous-dossiers (Kick/, Snare/, Shaker/...), et renvoie le chemin relatif.
 * Permet également d'écouter un aperçu du son grâce à un bouton play à droite.
 */
public class SoundListActivity extends AppCompatActivity {

    public static final String EXTRA_SOUND_FILE = "sound_file";
    private static final String SOUNDS_DIR = "sounds";

    private final List<String> fullPaths = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sound_list);

        findWavFiles(SOUNDS_DIR, fullPaths);

        List<String> displayNames = new ArrayList<>();
        for (String fullPath : fullPaths) {
            String relative = fullPath.startsWith(SOUNDS_DIR + "/") ? fullPath.substring(SOUNDS_DIR.length() + 1) : fullPath;
            displayNames.add(NativeAudio.stripExtension(relative.replace('/', ' ')));
        }

        ListView listView = findViewById(R.id.soundListView);
        SoundAdapter adapter = new SoundAdapter(this, displayNames);
        listView.setAdapter(adapter);
    }

    private void selectSound(String chosenFullPath) {
        Intent result = new Intent();
        result.putExtra(EXTRA_SOUND_FILE, chosenFullPath);
        setResult(RESULT_OK, result);
        finish();
    }

    private void findWavFiles(String path, List<String> resultList) {
        try {
            String[] list = getAssets().list(path);
            if (list != null) {
                for (String item : list) {
                    String subPath = path.isEmpty() ? item : path + "/" + item;
                    if (item.toLowerCase().endsWith(".wav")) {
                        resultList.add(subPath);
                    } else {
                        // explorer récursivement les sous-dossiers (Kick, Snare, Shaker...)
                        findWavFiles(subPath, resultList);
                    }
                }
            }
        } catch (IOException ignored) {
        }
    }

    private class SoundAdapter extends ArrayAdapter<String> {

        public SoundAdapter(Context context, List<String> displayNames) {
            super(context, R.layout.item_sound, displayNames);
        }

        @NonNull
        @Override
        public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            if (convertView == null) {
                convertView = LayoutInflater.from(getContext()).inflate(R.layout.item_sound, parent, false);
            }

            TextView tvName = convertView.findViewById(R.id.tv_sound_name);
            ImageButton btnPreview = convertView.findViewById(R.id.btn_preview_sound);

            String displayName = getItem(position);
            String fullPath = fullPaths.get(position);

            if (tvName != null) {
                tvName.setText(displayName);
            }

            // Clic sur toute la ligne / texte -> sélectionne le son
            convertView.setOnClickListener(v -> selectSound(fullPath));

            // Clic sur le petit bouton play à droite -> aperçu sonore
            if (btnPreview != null) {
                btnPreview.setOnClickListener(v -> {
                    boolean ok = NativeAudio.loadSound(getAssets(), fullPath);
                    if (ok) {
                        NativeAudio.startAudio();
                    }
                });
            }

            return convertView;
        }
    }
}
