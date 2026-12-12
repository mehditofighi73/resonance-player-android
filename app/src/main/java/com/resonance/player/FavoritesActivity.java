package com.resonance.player;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;

public class FavoritesActivity extends Activity {

    private ListView listFavorites;
    private TextView txtFavoritesCount;
    private Button btnBack;
    
    private DatabaseHelper dbHelper;
    private ArrayList<SongItem> favoriteSongs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_favorites);
        
        dbHelper = new DatabaseHelper(this);
        
        initViews();
        loadFavoriteSongs();
    }
    
    private void initViews() {
        listFavorites = (ListView) findViewById(R.id.listFavorites);
        txtFavoritesCount = (TextView) findViewById(R.id.txtFavoritesCount);
        btnBack = (Button) findViewById(R.id.btnBack);
        
        btnBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        
        listFavorites.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                playFavoriteSong(position);
            }
        });
    }
    
    private void loadFavoriteSongs() {
        favoriteSongs = dbHelper.getFavoriteSongs();
        
        txtFavoritesCount.setText(favoriteSongs.size() + " آهنگ مورد علاقه");
        
        ArrayList<String> displayList = new ArrayList<>();
        for (SongItem song : favoriteSongs) {
            displayList.add(song.title + "\n" + song.artist + " - " + song.getFormattedDuration());
        }
        
        listFavorites.setAdapter(new ArrayAdapter<String>(
                this, 
                android.R.layout.simple_list_item_1, 
                displayList));
        
        if (favoriteSongs.isEmpty()) {
            Toast.makeText(this, "هنوز هیچ آهنگی را به علاقه‌مندی‌ها اضافه نکرده‌اید", Toast.LENGTH_SHORT).show();
        }
    }
    
    private void playFavoriteSong(int position) {
        if (position < 0 || position >= favoriteSongs.size()) return;
        
        SongItem song = favoriteSongs.get(position);
        
        // ارسال آهنگ انتخاب شده به MainActivity
        Intent resultIntent = new Intent();
        resultIntent.putExtra("play_song", true);
        resultIntent.putExtra("song_path", song.path);
        resultIntent.putExtra("song_title", song.title);
        resultIntent.putExtra("song_artist", song.artist);
        setResult(Activity.RESULT_OK, resultIntent);
        finish();
    }
}