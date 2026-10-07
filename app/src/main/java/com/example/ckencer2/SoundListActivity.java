package com.example.ckencer2;

import android.content.Intent;
import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import androidx.appcompat.app.AppCompatActivity;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Liste de manière récursive tous les fichiers .wav présents dans assets/sounds/
 * et ses sous-dossiers (Kick/, Snare/, Shaker/...), et renvoie le chemin relatif.
 */
public class SoundListActivity extends AppCompatActivity {

    public static final String EXTRA_SOUND_FILE = "sound_file";
    private static final String SOUNDS_DIR = "sounds";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sound_list);

        List<String> fullPaths = new ArrayList<>();
        findWavFiles(SOUNDS_DIR, fullPaths);

        List<String> displayNames = new ArrayList<>();
        for (String fullPath : fullPaths) {
            String relative = fullPath.startsWith(SOUNDS_DIR + "/") ? fullPath.substring(SOUNDS_DIR.length() + 1) : fullPath;
            displayNames.add(relative.replace('/', ' '));
        }

        ListView listView = findViewById(R.id.soundListView);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_list_item_1, displayNames);
        listView.setAdapter(adapter);

        listView.setOnItemClickListener((parent, view, position, id) -> {
            String chosenFullPath = fullPaths.get(position);
            Intent result = new Intent();
            result.putExtra(EXTRA_SOUND_FILE, chosenFullPath);
            setResult(RESULT_OK, result);
            finish();
        });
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
}
