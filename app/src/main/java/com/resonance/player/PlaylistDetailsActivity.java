package com.resonance.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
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

public class PlaylistDetailsActivity extends Activity {

    private TextView txtPlaylistTitle, txtPlaylistInfo;
    private Button btnPlayAll, btnBack;
    private ListView listPlaylistSongs;
    
    private DatabaseHelper dbHelper;
    private long playlistId;
    private String playlistName;
    private ArrayList<SongItem> playlistSongs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_playlist_details);
        
        playlistId = getIntent().getLongExtra("playlist_id", -1);
        playlistName = getIntent().getStringExtra("playlist_name");
        
        if (playlistId == -1) {
            Toast.makeText(this, "خطا در بارگذاری پلی‌لیست", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        
        dbHelper = new DatabaseHelper(this);
        initViews();
        loadPlaylistSongs();
    }
    
    private void initViews() {
        txtPlaylistTitle = (TextView) findViewById(R.id.txtPlaylistTitle);
        txtPlaylistInfo = (TextView) findViewById(R.id.txtPlaylistInfo);
        btnPlayAll = (Button) findViewById(R.id.btnPlayAll);
        btnBack = (Button) findViewById(R.id.btnBack);
        listPlaylistSongs = (ListView) findViewById(R.id.listPlaylistSongs);
        
        txtPlaylistTitle.setText(playlistName);
        
        btnPlayAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { playAllSongs(); }
        });
        
        btnBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { finish(); }
        });
        
        listPlaylistSongs.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                playSongFromPlaylist(position);
            }
        });
        
        listPlaylistSongs.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                showSongOptions(position);
                return true;
            }
        });
    }
    
    private void loadPlaylistSongs() {
        Playlist playlist = dbHelper.getPlaylistById(playlistId);
        if (playlist != null) {
            playlistSongs = playlist.songs;
        } else {
            playlistSongs = new ArrayList<SongItem>();
        }
        
        txtPlaylistInfo.setText(String.valueOf(playlistSongs.size()) + " آهنگ");
        
        ArrayList<String> songDisplayList = new ArrayList<String>();
        for (SongItem song : playlistSongs) {
            songDisplayList.add(song.title + "\n" + song.artist);
        }
        
        listPlaylistSongs.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, songDisplayList));
    }
    
    private void playAllSongs() {
        if (playlistSongs.isEmpty()) {
            Toast.makeText(this, "پلی‌لیست خالی است", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent resultIntent = new Intent();
        resultIntent.putExtra("playlist_songs", true);
        resultIntent.putExtra("playlist_id", playlistId);
        setResult(Activity.RESULT_OK, resultIntent);
        finish();
    }
    
    private void playSongFromPlaylist(int position) {
        if (position < 0 || position >= playlistSongs.size()) return;
        SongItem song = playlistSongs.get(position);
        Intent resultIntent = new Intent();
        resultIntent.putExtra("play_song", true);
        resultIntent.putExtra("song_path", song.path);
        resultIntent.putExtra("song_title", song.title);
        resultIntent.putExtra("song_artist", song.artist);
        setResult(Activity.RESULT_OK, resultIntent);
        finish();
    }
    
    private void showSongOptions(final int position) {
        final SongItem song = playlistSongs.get(position);
        new AlertDialog.Builder(this).setTitle(song.title)
            .setItems(new CharSequence[]{"حذف از پلی‌لیست", "لغو"}, new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    if (w == 0) removeSongFromPlaylist(position);
                }
            }).show();
    }
    
    private void removeSongFromPlaylist(int position) {
        SongItem song = playlistSongs.get(position);
        if (dbHelper.removeSongFromPlaylist(playlistId, song.path)) {
            loadPlaylistSongs();
        }
    }
}