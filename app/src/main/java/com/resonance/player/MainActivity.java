package com.resonance.player;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.app.RecoverableSecurityException;
import android.net.Uri;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.content.IntentSender;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.LinearInterpolator;
import android.view.animation.RotateAnimation;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {

    private static final String TAG = "MainActivity";
    private static final int PERMISSION_REQUEST_CODE = 101;
    private static final int REQUEST_LYRICS_FILE = 102;
    private static final int REQUEST_WRITE_MEDIA = 103;
    private static final int REQUEST_WRITE_PERMISSION = 104;
    
    private ListView listSongs;
    private TextView textTitle, textArtist, txtCurrentTime, txtRemainingTime, txtStats;
    private ImageView imageCover;
    private SeekBar seekBar;
    private ImageButton btnPlay, btnPrev, btnNext, btnShuffle, btnRepeat;
    private ImageButton btnEqualizer, btnPlaylist, btnSettings, btnSearch, btnFavorites, btnSleepTimer, btnStats, btnQueue, btnShare;
    private EditText editSearch;
    private TextView chipAllSongs, chipAlbums, chipFolders, chipArtists, chipRecent, chipMostPlayed;

    private ArrayList<SongItem> allSongs = new ArrayList<>();
    private ArrayList<SongItem> filteredSongs = new ArrayList<>();
    private int currentPos = -1;
    private boolean isSeeking = false;
    private String libraryMode = "all";
    private String selectedLibraryValue;
    private SongItem lyricsTargetSong;
    private AlertDialog lyricsDialog;
    private Runnable lyricsUpdater;
    private SongItem pendingMetadataSong;
    private String pendingMetadataTitle;
    private String pendingMetadataArtist;
    
    private Handler handler = new Handler();
    private String shownSongPath = null;

    // همگام‌سازی پشتیبان؛ اگر برودکست تغییر آهنگ از دست رفت، UI از خود سرویس اصلاح می‌شود.
    private final Runnable uiSyncRunnable = new Runnable() {
        @Override
        public void run() {
            syncSongInfoFromService();
            handler.postDelayed(this, 1000);
        }
    };

    private RotateAnimation rotateAnim;
    private DatabaseHelper dbHelper;
    private HighQualitySongAdapter songAdapter;
    private HighQualityAlbumArtCache albumArtCache;
    
    private MusicService musicService;
    private boolean isServiceBound = false;
    private boolean serviceReceiverRegistered = false;
    private Intent serviceIntent;
    
    private BroadcastReceiver serviceReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            try {
                if (intent.getAction() == null) return;
                
                switch (intent.getAction()) {
                    case MusicService.BROADCAST_STATUS:
                        updatePlayerUI(intent);
                        break;
                        
                    case "com.resonance.player.SONG_CHANGED":
                        String title = intent.getStringExtra("title");
                        String artist = intent.getStringExtra("artist");
                        String path = intent.getStringExtra("path");

                        // عنوان، هنرمند و کاور را از یک پیام و با یک مسیر واحد به‌روزرسانی کن.
                        updateMetadata(title, artist, path);
                        
                        // قابلیت جدید از نسخه دوم: نمایش تعداد پخش آهنگ فعلی
                        if (musicService != null) {
                            SongItem current = musicService.getCurrentSong();
                            if (current != null) {
                                int count = dbHelper.getSongPlayCount(current.id);
                                if (txtStats != null) {
                                    txtStats.setText("این آهنگ: " + count + " بار پخش شده");
                                }
                            }
                        }
                        break;
                        
                    case "com.resonance.player.STOP_PLAYBACK":
                        if (musicService != null && musicService.isPlaying()) {
                            musicService.pause();
                            if (btnPlay != null) btnPlay.setImageResource(android.R.drawable.ic_media_play);
                            if (imageCover != null) imageCover.clearAnimation();
                            Toast.makeText(MainActivity.this, "پخش توسط Sleep Timer متوقف شد", Toast.LENGTH_SHORT).show();
                        }
                        break;
                }
            } catch (Exception e) {
                Log.e(TAG, "خطا در دریافت برودکست: " + e.getMessage());
            }
        }
    };
    
    private ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            try {
                MusicService.MusicBinder binder = (MusicService.MusicBinder) service;
                musicService = binder.getService();
                isServiceBound = true;
                
                // قابلیت جدید: اولویت با لیست سرویس (اگر موجود باشد)
                ArrayList<SongItem> serviceSongs = musicService.getSongList();
                if (serviceSongs != null && !serviceSongs.isEmpty()) {
                    allSongs = new ArrayList<>(serviceSongs);
                    filteredSongs.clear();
                    filteredSongs.addAll(allSongs);
                    songAdapter = new HighQualitySongAdapter(MainActivity.this, filteredSongs);
                    if (listSongs != null) {
                        listSongs.setAdapter(songAdapter);
                    }
                } else if (allSongs != null && !allSongs.isEmpty()) {
                    musicService.setSongList(allSongs);
                }
                
                // قابلیت جدید و مهم از کد دوم: به محض اتصال، وضعیت فعلی را از سرویس بگیر
                if (musicService.getCurrentSong() != null) {
                    SongItem current = musicService.getCurrentSong();
                    updateMetadata(current.title, current.artist, current.path);
                }

                boolean currentlyPlaying = musicService.isPlaying();
                if (btnPlay != null) {
                    btnPlay.setImageResource(currentlyPlaying
                            ? android.R.drawable.ic_media_pause
                            : android.R.drawable.ic_media_play);
                }
                if (imageCover != null) {
                    if (currentlyPlaying) imageCover.startAnimation(rotateAnim);
                    else imageCover.clearAnimation();
                }
                // Populate duration/position even when playback is paused or just prepared.
                updatePlayerUIFromService();
                
                if (musicService != null) {
                    if (btnShuffle != null) btnShuffle.setAlpha(musicService.getShuffle() ? 1.0f : 0.4f);
                    if (btnRepeat != null) btnRepeat.setAlpha(musicService.getRepeat() ? 1.0f : 0.4f);
                }
                updateStats();
                
            } catch (Exception e) {
                Log.e(TAG, "خطا در onServiceConnected: " + e.getMessage());
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            isServiceBound = false;
            musicService = null;
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        
        Log.d(TAG, "MainActivity شروع شد");
        
        try {
            albumArtCache = HighQualityAlbumArtCache.getInstance(this);
            dbHelper = new DatabaseHelper(this);
            
            initViews();
            songAdapter = new HighQualitySongAdapter(this, allSongs);
            if (listSongs != null) {
                listSongs.setAdapter(songAdapter);
            }
            
            setupRotation();
            setupButtons();
            
            // قابلیت بهبودیافته از کد دوم: یکپارچه‌سازی start و bind
            startAndBindService();
            
            IntentFilter filter = new IntentFilter();
            filter.addAction(MusicService.BROADCAST_STATUS);
            filter.addAction("com.resonance.player.SONG_CHANGED");
            filter.addAction("com.resonance.player.STOP_PLAYBACK");
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(serviceReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(serviceReceiver, filter);
            }
            serviceReceiverRegistered = true;
            
            checkPermissions();
            
        } catch (Exception e) {
            Log.e(TAG, "خطا در onCreate: " + e.getMessage());
            Toast.makeText(this, "خطا در راه‌اندازی برنامه", Toast.LENGTH_LONG).show();
        }
    }
    
    // قابلیت جدید از کد دوم: یکپارچه‌سازی start و bind سرویس
    private void startAndBindService() {
        try {
            serviceIntent = new Intent(this, MusicService.class);
            startService(serviceIntent);
            bindService(serviceIntent, serviceConnection, Context.BIND_AUTO_CREATE);
        } catch (Exception e) {
            Log.e(TAG, "خطا در startAndBindService: " + e.getMessage());
        }
    }
    
    // قابلیت جدید از کد دوم: آپدیت متادیتا
    private void updateMetadata(String title, String artist, String path) {
        try {
            if (textTitle != null) textTitle.setText(title == null ? "" : title);
            if (textArtist != null) textArtist.setText(artist == null ? "" : artist);

            if (path != null && !path.isEmpty()) {
                shownSongPath = path;
                if (songAdapter != null && imageCover != null) {
                    songAdapter.loadFullQualityCover(path, imageCover);
                }
            }

            updatePlayerUIFromService();
        } catch (Exception e) {
            Log.e(TAG, "خطا در updateMetadata: " + e.getMessage());
        }
    }
    
    private void initViews() {
        try {
            listSongs = (ListView) findViewById(R.id.listSongs);
            textTitle = (TextView) findViewById(R.id.textTitle);
            textArtist = (TextView) findViewById(R.id.textArtist);
            txtCurrentTime = (TextView) findViewById(R.id.txtCurrentTime);
            txtRemainingTime = (TextView) findViewById(R.id.txtRemainingTime);
            txtStats = (TextView) findViewById(R.id.txtStats);
            imageCover = (ImageView) findViewById(R.id.imageCover);
            seekBar = (SeekBar) findViewById(R.id.seekBar);
            btnPlay = (ImageButton) findViewById(R.id.btnPlay);
            btnPrev = (ImageButton) findViewById(R.id.btnPrev);
            btnNext = (ImageButton) findViewById(R.id.btnNext);
            btnShuffle = (ImageButton) findViewById(R.id.btnShuffle);
            btnRepeat = (ImageButton) findViewById(R.id.btnRepeat);
            btnEqualizer = (ImageButton) findViewById(R.id.btnEqualizer);
            btnPlaylist = (ImageButton) findViewById(R.id.btnPlaylist);
            btnSettings = (ImageButton) findViewById(R.id.btnSettings);
            btnSearch = (ImageButton) findViewById(R.id.btnSearch);
            btnFavorites = (ImageButton) findViewById(R.id.btnFavorites);
            btnSleepTimer = (ImageButton) findViewById(R.id.btnSleepTimer);
            btnStats = (ImageButton) findViewById(R.id.btnStats);
            btnQueue = (ImageButton) findViewById(R.id.btnQueue);
            btnShare = (ImageButton) findViewById(R.id.btnShare);
            editSearch = (EditText) findViewById(R.id.editSearch);
            chipAllSongs = (TextView) findViewById(R.id.chipAllSongs);
            chipAlbums = (TextView) findViewById(R.id.chipAlbums);
            chipFolders = (TextView) findViewById(R.id.chipFolders);
            chipArtists = (TextView) findViewById(R.id.chipArtists);
            chipRecent = (TextView) findViewById(R.id.chipRecent);
            chipMostPlayed = (TextView) findViewById(R.id.chipMostPlayed);
            
            if (txtCurrentTime != null) txtCurrentTime.setText("0:00");
            if (txtRemainingTime != null) txtRemainingTime.setText("-0:00");
            if (txtStats != null) txtStats.setText("در حال بارگذاری...");
            updateLibraryChips();
            
            if (seekBar != null) {
                seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                        if (fromUser && isServiceBound && txtCurrentTime != null) {
                            txtCurrentTime.setText(formatTime(progress));
                        }
                    }
                    @Override
                    public void onStartTrackingTouch(SeekBar seekBar) { isSeeking = true; }
                    @Override
                    public void onStopTrackingTouch(SeekBar seekBar) {
                        if (isServiceBound && musicService != null) { 
                            musicService.seekTo(seekBar.getProgress()); 
                        }
                        isSeeking = false;
                    }
                });
            }

            setupSearch();
            
        } catch (Exception e) {
            Log.e(TAG, "خطا در initViews: " + e.getMessage());
        }
    }
    
    private String getAudioPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return Manifest.permission.READ_MEDIA_AUDIO;
        }
        return Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean hasAudioPermission() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                || checkSelfPermission(getAudioPermission()) == PackageManager.PERMISSION_GRANTED;
    }

    private void checkPermissions() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            loadSongs();
            return;
        }

        ArrayList<String> permissions = new ArrayList<>();
        if (!hasAudioPermission()) {
            permissions.add(getAudioPermission());
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS);
        }

        if (permissions.isEmpty()) {
            loadSongs();
        } else {
            requestPermissions(permissions.toArray(new String[0]), PERMISSION_REQUEST_CODE);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_WRITE_PERMISSION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                applyPendingMetadataUpdate();
            } else {
                clearPendingMetadata();
                Toast.makeText(this, "برای ویرایش فایل، اجازهٔ نوشتن لازم است.",
                        Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (requestCode == PERMISSION_REQUEST_CODE) {
            if (hasAudioPermission()) {
                loadSongs();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    Log.i(TAG, "اجازهٔ اعلان‌ها داده نشد؛ پخش موسیقی همچنان قابل استفاده است.");
                }
            } else {
                Toast.makeText(this, "برای نمایش آهنگ‌های دستگاه، دسترسی موسیقی لازم است.", Toast.LENGTH_LONG).show();
                showNoSongsMessage();
            }
        }
    }

    private void setupSearch() {
        if (editSearch != null) {
            final android.os.Handler searchHandler =
                    new android.os.Handler(android.os.Looper.getMainLooper());
            final Runnable[] pendingSearch = new Runnable[1];
            editSearch.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(final CharSequence s, int start, int before, int count) {
                    if (pendingSearch[0] != null) {
                        searchHandler.removeCallbacks(pendingSearch[0]);
                    }
                    pendingSearch[0] = new Runnable() {
                        @Override public void run() {
                            filterSongs(s == null ? "" : s.toString());
                            pendingSearch[0] = null;
                        }
                    };
                    searchHandler.postDelayed(pendingSearch[0], 220L);
                }

                @Override
                public void afterTextChanged(Editable s) {}
            });
        }
    }
    
    private void filterSongs(String query) {
        if (allSongs.isEmpty() || songAdapter == null) return;
        
        try {
            filteredSongs.clear();
            ArrayList<SongItem> candidates = new ArrayList<>(allSongs);
            if ("recent".equals(libraryMode) || "most".equals(libraryMode)) {
                ArrayList<Long> orderedIds = dbHelper.getOrderedSongIds("most".equals(libraryMode));
                final Map<Long, Integer> positions = new HashMap<>();
                for (int i = 0; i < orderedIds.size(); i++) {
                    positions.put(orderedIds.get(i), i);
                }
                // Recent/most-played views must not include tracks with no play history.
                candidates.clear();
                for (SongItem song : allSongs) {
                    if (positions.containsKey(song.id)) candidates.add(song);
                }
                Collections.sort(candidates, new Comparator<SongItem>() {
                    @Override
                    public int compare(SongItem left, SongItem right) {
                        Integer leftPosition = positions.get(left.id);
                        Integer rightPosition = positions.get(right.id);
                        if (leftPosition == null && rightPosition == null) return 0;
                        if (leftPosition == null) return 1;
                        if (rightPosition == null) return -1;
                        return leftPosition.compareTo(rightPosition);
                    }
                });
            } else if (("album".equals(libraryMode) || "artist".equals(libraryMode)
                    || "folder".equals(libraryMode))
                    && selectedLibraryValue != null) {
                candidates.clear();
                for (SongItem song : allSongs) {
                    String value;
                    if ("album".equals(libraryMode)) {
                        value = song.album + "\u0000" + song.albumArtist;
                    } else if ("artist".equals(libraryMode)) {
                        value = song.artist;
                    } else {
                        value = getSongFolder(song.path);
                    }
                    if (selectedLibraryValue.equals(value)) candidates.add(song);
                }
            }

            String lowerCaseQuery = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
            for (SongItem song : candidates) {
                if (lowerCaseQuery.isEmpty()
                        || containsIgnoreCase(song.title, lowerCaseQuery)
                        || containsIgnoreCase(song.artist, lowerCaseQuery)
                        || containsIgnoreCase(song.album, lowerCaseQuery)) {
                    filteredSongs.add(song);
                }
            }
            
            if (songAdapter == null) {
                songAdapter = new HighQualitySongAdapter(this, filteredSongs);
                if (listSongs != null) listSongs.setAdapter(songAdapter);
            } else {
                // Keep the existing adapter and thumbnail cache alive while filtering.
                songAdapter.updateSongs(filteredSongs);
            }
            
            if (filteredSongs.isEmpty() && query != null && !query.trim().isEmpty()) {
                Toast.makeText(this, "هیچ آهنگی با '" + query + "' یافت نشد", Toast.LENGTH_SHORT).show();
            }
            
        } catch (Exception e) {
            Log.e(TAG, "خطا در filterSongs: " + e.getMessage());
        }
    }

    private boolean containsIgnoreCase(String value, String query) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(query);
    }

    private void setLibraryMode(String mode) {
        libraryMode = mode;
        selectedLibraryValue = null;
        updateLibraryChips();
        filterSongs(editSearch == null ? "" : editSearch.getText().toString());
    }

    private void updateLibraryChips() {
        if (chipAllSongs != null) chipAllSongs.setSelected("all".equals(libraryMode));
        if (chipAlbums != null) chipAlbums.setSelected("album".equals(libraryMode));
        if (chipFolders != null) chipFolders.setSelected("folder".equals(libraryMode));
        if (chipArtists != null) chipArtists.setSelected("artist".equals(libraryMode));
        if (chipRecent != null) chipRecent.setSelected("recent".equals(libraryMode));
        if (chipMostPlayed != null) chipMostPlayed.setSelected("most".equals(libraryMode));
    }

    private void chooseLibraryValue(final boolean albums) {
        final ArrayList<String> labels = new ArrayList<>();
        final Map<String, String> valueByLabel = new HashMap<>();
        HashSet<String> seen = new HashSet<>();
        for (SongItem song : allSongs) {
            String value = albums ? song.album + "\u0000" + song.albumArtist : song.artist;
            String label = albums ? song.album + " · " + song.albumArtist : song.artist;
            if (label != null && !label.trim().isEmpty() && seen.add(value)) {
                labels.add(label);
                valueByLabel.put(label, value);
            }
        }
        Collections.sort(labels, String.CASE_INSENSITIVE_ORDER);
        if (labels.isEmpty()) {
            Toast.makeText(this, albums ? "آلبومی برای نمایش نیست" : "هنرمندی برای نمایش نیست",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        String[] options = labels.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle(albums ? "انتخاب آلبوم" : "انتخاب هنرمند")
                .setItems(options, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        libraryMode = albums ? "album" : "artist";
                        selectedLibraryValue = valueByLabel.get(options[which]);
                        updateLibraryChips();
                        filterSongs(editSearch == null ? "" : editSearch.getText().toString());
                    }
                })
                .setNegativeButton("لغو", null)
                .show();
    }

    private void chooseFolder() {
        HashSet<String> uniqueFolders = new HashSet<>();
        for (SongItem song : allSongs) {
            String folder = getSongFolder(song.path);
            if (folder != null) uniqueFolders.add(folder);
        }
        final ArrayList<String> folders = new ArrayList<>(uniqueFolders);
        Collections.sort(folders, String.CASE_INSENSITIVE_ORDER);
        if (folders.isEmpty()) {
            Toast.makeText(this, "پوشه‌ای برای نمایش نیست", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[folders.size()];
        for (int i = 0; i < folders.size(); i++) {
            String folder = folders.get(i);
            int slash = folder.lastIndexOf('/');
            String name = slash >= 0 ? folder.substring(slash + 1) : folder;
            int parentSlash = slash > 0 ? folder.lastIndexOf('/', slash - 1) : -1;
            String parent = parentSlash >= 0 ? folder.substring(parentSlash + 1, slash) : "";
            labels[i] = parent.isEmpty() ? name : name + " · " + parent;
        }
        new AlertDialog.Builder(this)
                .setTitle("انتخاب پوشه")
                .setItems(labels, (dialog, which) -> {
                    libraryMode = "folder";
                    selectedLibraryValue = folders.get(which);
                    updateLibraryChips();
                    filterSongs(editSearch == null ? "" : editSearch.getText().toString());
                })
                .setNegativeButton("لغو", null)
                .show();
    }

    private String getSongFolder(String path) {
        if (path == null) return null;
        int separator = path.lastIndexOf('/');
        return separator > 0 ? path.substring(0, separator) : null;
    }
    
    private void showNoSongsMessage() {
        try {
            ArrayList<String> emptyList = new ArrayList<>();
            emptyList.add("🎵 هیچ آهنگی یافت نشد 🎵");
            emptyList.add("لطفاً:");
            emptyList.add("1. مجوز دسترسی به حافظه را بدهید");
            emptyList.add("2. آهنگ‌های MP3 در دستگاه داشته باشید");
            emptyList.add("3. دوباره تلاش کنید");
            
            ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, 
                android.R.layout.simple_list_item_1, 
                emptyList
            );
            
            if (listSongs != null) {
                listSongs.setAdapter(adapter);
            }
            if (txtStats != null) {
                txtStats.setText("هیچ آهنگی یافت نشد");
            }
            
        } catch (Exception e) {
            Log.e(TAG, "خطا در showNoSongsMessage: " + e.getMessage());
        }
    }
    
    private void setupRotation() {
        try {
            rotateAnim = new RotateAnimation(0, 360, 
                Animation.RELATIVE_TO_SELF, 0.5f, 
                Animation.RELATIVE_TO_SELF, 0.5f);
            rotateAnim.setInterpolator(new LinearInterpolator());
            rotateAnim.setDuration(13500);
            rotateAnim.setRepeatCount(Animation.INFINITE);
        } catch (Exception e) {
            Log.e(TAG, "خطا در setupRotation: " + e.getMessage());
        }
    }

    private void setupButtons() {
        try {
            if (btnPlay != null) {
                btnPlay.setOnClickListener(new View.OnClickListener() { 
                    @Override public void onClick(View v) { togglePlayPause(); } 
                });
            }
            
            if (btnNext != null) {
                btnNext.setOnClickListener(new View.OnClickListener() { 
                    @Override public void onClick(View v) { playNext(); } 
                });
            }
            
            if (btnPrev != null) {
                btnPrev.setOnClickListener(new View.OnClickListener() { 
                    @Override public void onClick(View v) { playPrevious(); } 
                });
            }
            
            if (btnShuffle != null) {
                btnShuffle.setOnClickListener(new View.OnClickListener() { 
                    @Override public void onClick(View v) { toggleShuffle(); } 
                });
            }
            
            if (btnRepeat != null) {
                btnRepeat.setOnClickListener(new View.OnClickListener() { 
                    @Override public void onClick(View v) { toggleRepeat(); } 
                });
            }
            
            if (btnEqualizer != null) {
                btnEqualizer.setOnClickListener(new View.OnClickListener() { 
                    @Override public void onClick(View v) { openEqualizer(); } 
                });
            }
            
            if (btnPlaylist != null) {
                btnPlaylist.setOnClickListener(new View.OnClickListener() { 
                    @Override public void onClick(View v) { openPlaylists(); } 
                });
            }
            
            if (btnFavorites != null) {
                btnFavorites.setOnClickListener(new View.OnClickListener() { 
                    @Override public void onClick(View v) { openFavorites(); } 
                });
            }
            
            if (btnSleepTimer != null) {
                btnSleepTimer.setOnClickListener(new View.OnClickListener() { 
                    @Override public void onClick(View v) { openSleepTimer(); } 
                });
            }
            
            if (btnStats != null) {
                btnStats.setOnClickListener(new View.OnClickListener() { 
                    @Override public void onClick(View v) { showStatistics(); } 
                });
            }
            
            if (btnSettings != null) {
                btnSettings.setOnClickListener(new View.OnClickListener() { 
                    @Override public void onClick(View v) { showSettings(); } 
                });
            }
            
            if (btnQueue != null) {
                btnQueue.setOnClickListener(new View.OnClickListener() { 
                    @Override public void onClick(View v) { openQueueActivity(); } 
                });
            }

            if (btnShare != null) {
                btnShare.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { shareCurrentSong(); }
                });
            }

            if (chipAllSongs != null) {
                chipAllSongs.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { setLibraryMode("all"); }
                });
            }
            if (chipAlbums != null) {
                chipAlbums.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { chooseLibraryValue(true); }
                });
            }
            if (chipFolders != null) {
                chipFolders.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { chooseFolder(); }
                });
            }
            if (chipArtists != null) {
                chipArtists.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { chooseLibraryValue(false); }
                });
            }
            if (chipRecent != null) {
                chipRecent.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { setLibraryMode("recent"); }
                });
            }
            if (chipMostPlayed != null) {
                chipMostPlayed.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { setLibraryMode("most"); }
                });
            }
            
            if (listSongs != null) {
                listSongs.setOnItemClickListener(new AdapterView.OnItemClickListener() {
                    @Override
                    public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                        playSongFromFiltered(position);
                    }
                });
                
                listSongs.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
                    @Override
                    public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                        showSongOptions(position);
                        return true;
                    }
                });
            }
            
        } catch (Exception e) {
            Log.e(TAG, "خطا در setupButtons: " + e.getMessage());
        }
    }
    
    private void shareCurrentSong() {
        try {
            SongItem current = musicService != null ? musicService.getCurrentSong() : null;
            if (current == null) {
                Toast.makeText(this, "ابتدا یک آهنگ را پخش کنید", Toast.LENGTH_SHORT).show();
                return;
            }
            String title = current.title == null ? "بدون عنوان" : current.title;
            String artist = current.artist == null ? "هنرمند نامشخص" : current.artist;
            String shareText = title + " — " + artist + "\\n\\n" + "Shared with Resonance Player";
            Intent sendIntent = new Intent(Intent.ACTION_SEND);
            sendIntent.setType("text/plain");
            sendIntent.putExtra(Intent.EXTRA_TEXT, shareText);
            startActivity(Intent.createChooser(sendIntent, "اشتراک‌گذاری آهنگ"));
        } catch (Exception e) {
            Log.e(TAG, "خطا در اشتراک‌گذاری آهنگ", e);
            Toast.makeText(this, "امکان اشتراک‌گذاری این آهنگ وجود ندارد", Toast.LENGTH_SHORT).show();
        }
    }

    private void openQueueActivity() {
        try {
            Intent intent = new Intent(this, QueueActivity.class);
            startActivity(intent);
        } catch (Exception e) {
            Log.e(TAG, "خطا در openQueueActivity: " + e.getMessage());
            Toast.makeText(this, "خطا در باز کردن صفحه صف", Toast.LENGTH_SHORT).show();
        }
    }
    
    private void showSongOptions(final int filteredPosition) {
        try {
            if (filteredPosition < 0 || filteredPosition >= filteredSongs.size()) {
                return;
            }
            
            final SongItem song = filteredSongs.get(filteredPosition);
            final boolean isFavorite = dbHelper.isFavorite(song.path);
            final boolean[] inQueueHolder = new boolean[1];
            if (isServiceBound && musicService != null) {
                inQueueHolder[0] = musicService.isSongInQueue(song.path);
            } else {
                inQueueHolder[0] = false;
            }
            
            CharSequence[] options;
            
            if (isFavorite && inQueueHolder[0]) {
                options = new CharSequence[]
{
                    "▶️ پخش این آهنگ",
                    "📋 حذف از صف پخش",
                    "❌ حذف از علاقه‌مندی‌ها",
                    "📁 افزودن به پلی‌لیست",
                    "✏️ ویرایش برچسب",
                    "ℹ️ اطلاعات آهنگ",
                    "📝 متن آهنگ",
                    "✖️ لغو"
                };
            } else if (isFavorite && !inQueueHolder[0]) {
                options = new CharSequence[] {
                    "▶️ پخش این آهنگ",
                    "📋 اضافه به صف پخش",
                    "❌ حذف از علاقه‌مندی‌ها",
                    "📁 افزودن به پلی‌لیست",
                    "✏️ ویرایش برچسب",
                    "ℹ️ اطلاعات آهنگ",
                    "📝 متن آهنگ",
                    "✖️ لغو"
                };
            } else if (!isFavorite && inQueueHolder[0]) {
                options = new CharSequence[] {
                    "▶️ پخش این آهنگ",
                    "📋 حذف از صف پخش",
                    "❤️ افزودن به علاقه‌مندی‌ها",
                    "📁 افزودن به پلی‌لیست",
                    "✏️ ویرایش برچسب",
                    "ℹ️ اطلاعات آهنگ",
                    "📝 متن آهنگ",
                    "✖️ لغو"
                };
            } else {
                options = new CharSequence[] {
                    "▶️ پخش این آهنگ",
                    "📋 اضافه به صف پخش",
                    "❤️ افزودن به علاقه‌مندی‌ها",
                    "📁 افزودن به پلی‌لیست",
                    "✏️ ویرایش برچسب",
                    "ℹ️ اطلاعات آهنگ",
                    "📝 متن آهنگ",
                    "✖️ لغو"
                };
            }
            
            AlertDialog.Builder builder = new AlertDialog.Builder(this);
            builder.setTitle(song.title)
                   .setItems(options, new DialogInterface.OnClickListener() {
                       @Override
                       public void onClick(DialogInterface dialog, int which) {
                           switch (which) {
                               case 0:
                                   playSongFromFiltered(filteredPosition);
                                   break;
                               case 1:
                                   if (inQueueHolder[0]) {
                                       removeFromQueue(song);
                                   } else {
                                       addToQueue(song);
                                   }
                                   break;
                               case 2:
                                   if (isFavorite) {
                                       removeFromFavorites(song);
                                   } else {
                                       addToFavorites(song);
                                   }
                                   break;
                               case 3:
                                   addToPlaylist(song);
                                   break;
                               case 4:
                                   showSongMetadataEditor(song);
                                   break;
                               case 5:
                                   showSongInfo(song);
                                   break;
                               case 6:
                                   openLyrics(song);
                                   break;
                           }
                       }
                   });
            
            builder.show();
            
        } catch (Exception e) {
            Log.e(TAG, "خطا در showSongOptions: " + e.getMessage());
        }
    }
    
    private void addToFavorites(SongItem song) {
        try {
            boolean success = dbHelper.addToFavorites(song.path, song.title, song.artist);
            if (success) {
                Toast.makeText(this, "✅ " + song.title + " به علاقه‌مندی‌ها اضافه شد", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "⚠️ آهنگ قبلاً در علاقه‌مندی‌ها است", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Log.e(TAG, "خطا در addToFavorites: " + e.getMessage());
        }
    }
    
    private void removeFromFavorites(SongItem song) {
        try {
            boolean success = dbHelper.removeFromFavorites(song.path);
            if (success) {
                Toast.makeText(this, "❌ " + song.title + " از علاقه‌مندی‌ها حذف شد", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "⚠️ خطا در حذف از علاقه‌مندی‌ها", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Log.e(TAG, "خطا در removeFromFavorites: " + e.getMessage());
        }
    }
    
    private void addToQueue(SongItem song) {
        if (!isServiceBound || musicService == null) {
            Toast.makeText(this, "سرویس موسیقی آماده نیست", Toast.LENGTH_SHORT).show();
            return;
        }
        
        try {
            musicService.addToQueue(song);
            Toast.makeText(this, "✅ " + song.title + " به صف پخش اضافه شد", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Log.e(TAG, "خطا در addToQueue: " + e.getMessage());
            Toast.makeText(this, "خطا در اضافه کردن به صف", Toast.LENGTH_SHORT).show();
        }
    }
    
    private void removeFromQueue(SongItem song) {
        if (!isServiceBound || musicService == null) {
            Toast.makeText(this, "سرویس موسیقی آماده نیست", Toast.LENGTH_SHORT).show();
            return;
        }
        
        try {
            ArrayList<SongItem> queue = musicService.getCurrentQueue();
            for (int i = 0; i < queue.size(); i++) {
                if (queue.get(i).path.equals(song.path)) {
                    musicService.removeFromQueue(i);
                    Toast.makeText(this, "❌ " + song.title + " از صف پخش حذف شد", Toast.LENGTH_SHORT).show();
                    break;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "خطا در removeFromQueue: " + e.getMessage());
            Toast.makeText(this, "خطا در حذف از صف", Toast.LENGTH_SHORT).show();
        }
    }
    
    private void showSongInfo(SongItem song) {
        try {
            String duration = formatTime((int)song.duration);
            String info = "🎵 اطلاعات آهنگ:\n\n" +
                         "عنوان: " + song.title + "\n" +
                         "هنرمند: " + song.artist + "\n" +
                         "مدت زمان: " + duration + "\n" +
                         "مسیر: " + (song.path.length() > 50 ? "..." + song.path.substring(song.path.length() - 50) : song.path) + "\n" +
                         "تعداد پخش: " + dbHelper.getSongPlayCount(song.id) + " بار";
            
            new AlertDialog.Builder(this)
                .setTitle("ℹ️ اطلاعات آهنگ")
                .setMessage(info)
                .setPositiveButton("باشه", null)
                .show();
                
        } catch (Exception e) {
            Log.e(TAG, "خطا در showSongInfo: " + e.getMessage());
        }
    }

    private void showSongMetadataEditor(final SongItem song) {
        final EditText titleInput = new EditText(this);
        titleInput.setSingleLine(true);
        titleInput.setHint("عنوان آهنگ");
        titleInput.setText(song.title);

        final EditText artistInput = new EditText(this);
        artistInput.setSingleLine(true);
        artistInput.setHint("نام هنرمند");
        artistInput.setText(song.artist);

        android.widget.LinearLayout fields = new android.widget.LinearLayout(this);
        fields.setOrientation(android.widget.LinearLayout.VERTICAL);
        int padding = (int) (20 * getResources().getDisplayMetrics().density);
        fields.setPadding(padding, 0, padding, 0);
        fields.addView(titleInput);
        fields.addView(artistInput);

        new AlertDialog.Builder(this)
                .setTitle("ویرایش اطلاعات آهنگ")
                .setView(fields)
                .setPositiveButton("ذخیره", (dialog, which) -> {
                    String title = titleInput.getText().toString().trim();
                    String artist = artistInput.getText().toString().trim();
                    if (title.isEmpty() || artist.isEmpty()) {
                        Toast.makeText(this, "عنوان و نام هنرمند نمی‌توانند خالی باشند.",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    requestMetadataWrite(song, title, artist);
                })
                .setNegativeButton("لغو", null)
                .show();
    }

    private void requestMetadataWrite(SongItem song, String title, String artist) {
        pendingMetadataSong = song;
        pendingMetadataTitle = title;
        pendingMetadataArtist = artist;
        Uri songUri = ContentUris.withAppendedId(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, song.id);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                PendingIntent confirmation = MediaStore.createWriteRequest(
                        getContentResolver(), Collections.singletonList(songUri));
                startIntentSenderForResult(confirmation.getIntentSender(), REQUEST_WRITE_MEDIA,
                        null, 0, 0, 0);
            } catch (Exception e) {
                Log.e(TAG, "درخواست اجازهٔ ویرایش آهنگ ناموفق بود", e);
                clearPendingMetadata();
                Toast.makeText(this, "امکان درخواست اجازهٔ ویرایش این آهنگ نیست.",
                        Toast.LENGTH_LONG).show();
            }
        } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
            applyPendingMetadataUpdate();
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    REQUEST_WRITE_PERMISSION);
        } else {
            applyPendingMetadataUpdate();
        }
    }

    private void applyPendingMetadataUpdate() {
        if (pendingMetadataSong == null) return;
        Uri songUri = ContentUris.withAppendedId(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, pendingMetadataSong.id);
        ContentValues values = new ContentValues();
        values.put(MediaStore.Audio.Media.TITLE, pendingMetadataTitle);
        values.put(MediaStore.Audio.Media.ARTIST, pendingMetadataArtist);

        try {
            int updatedRows = getContentResolver().update(songUri, values, null, null);
            if (updatedRows == 0) {
                throw new IllegalStateException("MediaStore did not update the selected track");
            }
            pendingMetadataSong.title = pendingMetadataTitle;
            pendingMetadataSong.artist = pendingMetadataArtist;
            try {
                dbHelper.updateFavoriteDetails(
                        pendingMetadataSong.path, pendingMetadataTitle, pendingMetadataArtist);
            } catch (Exception e) {
                Log.e(TAG, "آهنگ به‌روزرسانی شد اما همگام‌سازی علاقه‌مندی‌ها ناموفق بود", e);
            }
            if (songAdapter != null) songAdapter.notifyDataSetChanged();
            if (isServiceBound && musicService != null
                    && musicService.getCurrentSong() != null
                    && musicService.getCurrentSong().id == pendingMetadataSong.id) {
                if (textTitle != null) textTitle.setText(pendingMetadataSong.title);
                if (textArtist != null) textArtist.setText(pendingMetadataSong.artist);
            }
            Toast.makeText(this, "اطلاعات آهنگ به‌روزرسانی شد.", Toast.LENGTH_SHORT).show();
            clearPendingMetadata();
        } catch (RecoverableSecurityException e) {
            try {
                startIntentSenderForResult(
                        e.getUserAction().getActionIntent().getIntentSender(),
                        REQUEST_WRITE_MEDIA, null, 0, 0, 0);
            } catch (IntentSender.SendIntentException sendError) {
                Log.e(TAG, "نمایش درخواست اجازهٔ ویرایش ناموفق بود", sendError);
                clearPendingMetadata();
                Toast.makeText(this, "اجازهٔ ویرایش آهنگ درخواست نشد.",
                        Toast.LENGTH_LONG).show();
            }
        } catch (Exception e) {
            Log.e(TAG, "ویرایش اطلاعات آهنگ ناموفق بود", e);
            clearPendingMetadata();
            Toast.makeText(this, "ویرایش اطلاعات آهنگ انجام نشد.", Toast.LENGTH_LONG).show();
        }
    }

    private void clearPendingMetadata() {
        pendingMetadataSong = null;
        pendingMetadataTitle = null;
        pendingMetadataArtist = null;
    }

    private void openLyrics(SongItem song) {
        lyricsTargetSong = song;
        String key = "song_" + song.id;
        String savedUri = getSharedPreferences("lyrics", MODE_PRIVATE).getString(key, null);
        if (savedUri == null) {
            chooseLyricsFile();
            return;
        }

        try {
            showLyricsDialog(song, readTextFile(Uri.parse(savedUri)));
        } catch (Exception e) {
            Log.e(TAG, "بارگذاری متن آهنگ ناموفق بود", e);
            Toast.makeText(this, "فایل متن آهنگ در دسترس نیست؛ فایل دیگری انتخاب کنید.",
                    Toast.LENGTH_LONG).show();
            chooseLyricsFile();
        }
    }

    private void chooseLyricsFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/*");
        startActivityForResult(intent, REQUEST_LYRICS_FILE);
    }

    private String readTextFile(Uri uri) throws Exception {
        StringBuilder text = new StringBuilder();
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IllegalStateException("فایل انتخاب‌شده قابل خواندن نیست");
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(input, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (text.length() + line.length() > 200_000) {
                        throw new IllegalArgumentException("فایل متن آهنگ بیش از حد بزرگ است");
                    }
                    text.append(line).append('\n');
                }
            }
        }
        return text.toString();
    }

    private void showLyricsDialog(final SongItem song, String contents) {
        final ArrayList<LrcParser.Line> lyrics = LrcParser.parse(contents);

        TextView lyricText = new TextView(this);
        lyricText.setTextColor(0xFFF4F6FC);
        lyricText.setTextSize(20);
        lyricText.setGravity(android.view.Gravity.CENTER);
        lyricText.setPadding(24, 32, 24, 32);
        lyricsDialog = new AlertDialog.Builder(this)
                .setTitle(song.title)
                .setView(lyricText)
                .setPositiveButton("بستن", null)
                .setNeutralButton("انتخاب فایل دیگر", null)
                .create();
        lyricsDialog.setOnDismissListener(dialog -> {
            if (lyricsUpdater != null) handler.removeCallbacks(lyricsUpdater);
            lyricsUpdater = null;
            lyricsDialog = null;
        });
        lyricsDialog.setOnShowListener(dialog -> {
            lyricsDialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                lyricsDialog.dismiss();
                chooseLyricsFile();
            });
        });
        lyricsDialog.show();

        lyricsUpdater = new Runnable() {
            @Override
            public void run() {
                if (lyricsDialog == null || !lyricsDialog.isShowing()) return;
                long position = isServiceBound && musicService != null
                        ? musicService.getCurrentPosition() : 0L;
                int activeLine = -1;
                for (int i = 0; i < lyrics.size(); i++) {
                    long timestamp = lyrics.get(i).timestampMillis;
                    if (timestamp < 0 || timestamp <= position) activeLine = i;
                    else break;
                }
                lyricText.setText(activeLine >= 0
                        ? lyrics.get(activeLine).text : "♪");
                handler.postDelayed(this, 500L);
            }
        };
        handler.post(lyricsUpdater);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_WRITE_MEDIA) {
            if (resultCode == RESULT_OK) {
                applyPendingMetadataUpdate();
            } else {
                clearPendingMetadata();
                Toast.makeText(this, "اجازهٔ ویرایش داده نشد.", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (requestCode != REQUEST_LYRICS_FILE || resultCode != RESULT_OK
                || data == null || data.getData() == null) return;
        if (lyricsTargetSong == null) {
            Toast.makeText(this, "ابتدا یک آهنگ انتخاب کنید.", Toast.LENGTH_SHORT).show();
            return;
        }

        Uri uri = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            String content = readTextFile(uri);
            getSharedPreferences("lyrics", MODE_PRIVATE).edit()
                    .putString("song_" + lyricsTargetSong.id, uri.toString())
                    .apply();
            showLyricsDialog(lyricsTargetSong, content);
        } catch (Exception e) {
            Log.e(TAG, "ذخیره یا خواندن فایل متن آهنگ ناموفق بود", e);
            Toast.makeText(this, "فایل انتخاب‌شده قابل ذخیره یا خواندن نیست.",
                    Toast.LENGTH_LONG).show();
        }
    }
    
    private void playSongFromFiltered(int filteredPosition) {
        try {
            if (filteredPosition < 0 || filteredPosition >= filteredSongs.size()) {
                return;
            }
            
            SongItem selectedSong = filteredSongs.get(filteredPosition);
            
            for (int i = 0; i < allSongs.size(); i++) {
                if (allSongs.get(i).path.equals(selectedSong.path)) {
                    playSong(i);
                    break;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "خطا در playSongFromFiltered: " + e.getMessage());
            Toast.makeText(this, "خطا در پخش آهنگ", Toast.LENGTH_SHORT).show();
        }
    }
    
    private void loadSongs() {
        allSongs.clear();
        filteredSongs.clear();
        
        Log.d(TAG, "شروع بارگذاری آهنگ‌ها");
        
        String[] projection = {
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ALBUM
        };
        
        String selection = MediaStore.Audio.Media.IS_MUSIC + " != 0";
        String sortOrder = MediaStore.Audio.Media.TITLE + " ASC";
        
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder
            );
            
            if (cursor == null) {
                Log.e(TAG, "Cursor null است");
                showNoSongsMessage();
                return;
            }
            
            int count = cursor.getCount();
            Log.d(TAG, "تعداد آهنگ‌های یافت شده: " + count);
            
            if (count == 0) {
                showNoSongsMessage();
                return;
            }
            
            while (cursor.moveToNext()) {
                long id = cursor.getLong(0);
                String title = cursor.getString(1);
                String artist = cursor.getString(2);
                String path = cursor.getString(3);
                long duration = cursor.getLong(4);
                String album = cursor.getString(5);
                
                if (path == null || path.trim().isEmpty()) {
                    continue;
                }

                if (title == null || title.trim().isEmpty()) {
                    int lastSlash = path.lastIndexOf('/');
                    if (lastSlash != -1) {
                        title = path.substring(lastSlash + 1);
                        int dotIndex = title.lastIndexOf('.');
                        if (dotIndex > 0) {
                            title = title.substring(0, dotIndex);
                        }
                    } else {
                        title = "آهنگ ناشناس";
                    }
                }
                
                if (artist == null || artist.trim().isEmpty()) {
                    artist = "هنرمند ناشناس";
                }
                
                SongItem song = new SongItem(id, title, artist, "", artist, "", 0, duration);
                song.path = path;
                song.album = album != null ? album : "";
                allSongs.add(song);
                
                if (allSongs.size() <= 5) {
                    Log.d(TAG, "آهنگ: " + title + " - " + artist);
                }
            }
            
            cursor.close();
            
            Log.d(TAG, "تعداد آهنگ‌های بارگذاری شده: " + allSongs.size());
            filteredSongs.addAll(allSongs);
            songAdapter = new HighQualitySongAdapter(this, filteredSongs);
            if (listSongs != null) {
                listSongs.setAdapter(songAdapter);
            }
            updateLibraryChips();
            
            Toast.makeText(this, allSongs.size() + " آهنگ بارگذاری شد", Toast.LENGTH_LONG).show();
            
            if (isServiceBound && musicService != null) {
                musicService.setSongList(allSongs);
            }
            
            updateStats();
            
        } catch (Exception e) {
            Log.e(TAG, "خطا در بارگذاری آهنگ‌ها: " + e.getMessage());
            e.printStackTrace();
            Toast.makeText(this, "خطا در بارگذاری آهنگ‌ها", Toast.LENGTH_LONG).show();
            showNoSongsMessage();
        } finally {
            if (cursor != null && !cursor.isClosed()) {
                cursor.close();
            }
        }
    }
    
    private void updateStats() {
        try {
            int todayPlayCount = dbHelper.getTodayPlayCount();
            long todayPlayTime = dbHelper.getTodayPlayTime();
            long minutes = todayPlayTime / (1000 * 60);
            long hours = minutes / 60;
            minutes %= 60;
            String timeStr = hours > 0 ? String.format("%d:%02d ساعت", hours, minutes) : String.format("%d دقیقه", minutes);
            if (txtStats != null) {
                txtStats.setText("امروز: " + todayPlayCount + " آهنگ (" + timeStr + ")");
            }
        } catch (Exception e) {
            Log.e(TAG, "خطا در updateStats: " + e.getMessage());
        }
    }
    
    private void playSong(int position) {
        if (position < 0 || position >= allSongs.size()) {
            Toast.makeText(this, "آهنگ انتخاب شده معتبر نیست", Toast.LENGTH_SHORT).show();
            return;
        }
        
        try {
            currentPos = position;
            if (isServiceBound && musicService != null) {
                musicService.playSong(position);
                if (btnPlay != null) btnPlay.setImageResource(android.R.drawable.ic_media_pause);
                if (imageCover != null) imageCover.startAnimation(rotateAnim);
                SongItem song = allSongs.get(position);
                if (textTitle != null) textTitle.setText(song.title);
                if (textArtist != null) textArtist.setText(song.artist);
                updateCoverImage();
                
                // Playback has already been requested. Statistics failures must never
                // be reported as playback failures or interrupt the player UI.
                try {
                    dbHelper.updatePlayHistory(song.id,
                            java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY));
                    dbHelper.updateStatistics(song.duration);
                    updateStats();
                } catch (Exception statsError) {
                    Log.e(TAG, "پخش شروع شد اما ثبت آمار ناموفق بود", statsError);
                }
            } else {
                Toast.makeText(this, "سرویس موسیقی آماده نیست", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Log.e(TAG, "خطا در playSong: " + e.getMessage());
            Toast.makeText(this, "خطا در پخش آهنگ", Toast.LENGTH_SHORT).show();
        }
    }
    
    private void togglePlayPause() {
        if (!isServiceBound || musicService == null) {
            Toast.makeText(this, "سرویس موسیقی آماده نیست", Toast.LENGTH_SHORT).show();
            return;
        }
        
        try {
            if (musicService.isPlaying()) {
                musicService.pause();
                if (btnPlay != null) btnPlay.setImageResource(android.R.drawable.ic_media_play);
                if (imageCover != null) imageCover.clearAnimation();
            } else {
                if (currentPos == -1 && !allSongs.isEmpty()) {
                    playSong(0);
                } else if (currentPos != -1) {
                    musicService.play();
                    if (btnPlay != null) btnPlay.setImageResource(android.R.drawable.ic_media_pause);
                    if (imageCover != null) imageCover.startAnimation(rotateAnim);
                } else {
                    Toast.makeText(this, "هیچ آهنگی برای پخش وجود ندارد", Toast.LENGTH_SHORT).show();
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "خطا در togglePlayPause: " + e.getMessage());
            Toast.makeText(this, "خطا در کنترل پخش", Toast.LENGTH_SHORT).show();
        }
    }
    
    private void playNext() {
        if (isServiceBound && musicService != null) {
            try {
                musicService.playNext();
            } catch (Exception e) {
                Log.e(TAG, "خطا در playNext: " + e.getMessage());
            }
        }
    }
    
    private void playPrevious() {
        if (isServiceBound && musicService != null) {
            try {
                musicService.playPrevious();
            } catch (Exception e) {
                Log.e(TAG, "خطا در playPrevious: " + e.getMessage());
            }
        }
    }
    
    private void toggleShuffle() {
        if (!isServiceBound || musicService == null) return;
        try {
            boolean shuffle = !musicService.getShuffle();
            musicService.setShuffle(shuffle);
            if (btnShuffle != null) btnShuffle.setAlpha(shuffle ? 1.0f : 0.4f);
            Toast.makeText(this, shuffle ? "حالت تصادفی فعال شد" : "حالت تصادفی غیرفعال شد", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Log.e(TAG, "خطا در toggleShuffle: " + e.getMessage());
        }
    }
    
    private void toggleRepeat() {
        if (!isServiceBound || musicService == null) return;
        try {
            // Cycle through off -> repeat-all -> repeat-one -> off.
            musicService.toggleRepeat();
            boolean repeatAll = musicService.getRepeat();
            boolean repeatOne = musicService.getRepeatOne();
            if (btnRepeat != null) {
                btnRepeat.setAlpha((repeatAll || repeatOne) ? 1.0f : 0.4f);
            }
            String state = repeatOne ? "تکرار همین آهنگ"
                    : (repeatAll ? "تکرار صف پخش" : "تکرار غیرفعال");
            Toast.makeText(this, state, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Log.e(TAG, "خطا در toggleRepeat: " + e.getMessage());
        }
    }
    
    private void openEqualizer() {
        if (!isServiceBound || musicService == null) {
            Toast.makeText(this, "سرویس موسیقی آماده نیست", Toast.LENGTH_SHORT).show();
            return;
        }
        
        try {
            int audioSessionId = musicService.getAudioSessionId();
            Intent intent = new Intent(this, EqualizerActivity.class);
            intent.putExtra("audio_session_id", audioSessionId);
            startActivity(intent);
        } catch (Exception e) {
            Log.e(TAG, "خطا در openEqualizer: " + e.getMessage());
            Toast.makeText(this, "خطا در باز کردن اکولایزر", Toast.LENGTH_SHORT).show();
        }
    }
    
    private void openPlaylists() {
        try {
            startActivity(new Intent(this, PlaylistsActivity.class));
        } catch (Exception e) {
            Log.e(TAG, "خطا در openPlaylists: " + e.getMessage());
        }
    }
    
    private void openFavorites() {
        try {
            startActivity(new Intent(this, FavoritesActivity.class));
        } catch (Exception e) {
            Log.e(TAG, "خطا در openFavorites: " + e.getMessage());
        }
    }
    
    private void openSleepTimer() {
        try {
            startActivity(new Intent(this, SleepTimerActivity.class));
        } catch (Exception e) {
            Log.e(TAG, "خطا در openSleepTimer: " + e.getMessage());
        }
    }
    
    private void showStatistics() {
        try {
            ArrayList<String> stats = dbHelper.getWeeklyStatistics();
            StringBuilder sb = new StringBuilder("آمار هفتگی:\n\n");
            for (String s : stats) {
                sb.append(s).append("\n");
            }
            new AlertDialog.Builder(this)
                .setTitle("آمار پخش")
                .setMessage(sb.toString())
                .setPositiveButton("باشه", null)
                .show();
        } catch (Exception e) {
            Log.e(TAG, "خطا در showStatistics: " + e.getMessage());
        }
    }
    
    private void showSettings() {
        try {
            new AlertDialog.Builder(this)
                .setTitle("تنظیمات")
                .setItems(new CharSequence[]{
                    "بارگذاری مجدد آهنگ‌ها", 
                    "آمار کش تصاویر",
                    "پاک کردن کش",
                    "درباره", 
                    "خروج"}, 
                    new DialogInterface.OnClickListener() {
                    @Override 
                    public void onClick(DialogInterface d, int w) { 
                        if (w == 0) {
                            loadSongs();
                        } else if (w == 1) {
                            showCacheStats();
                        } else if (w == 2) {
                            clearCache();
                        } else if (w == 3) {
                            showAboutDialog();
                        } else if (w == 4) {
                            finish();
                        }
                    }
                }).show();
        } catch (Exception e) {
            Log.e(TAG, "خطا در showSettings: " + e.getMessage());
        }
    }
    
    private void showCacheStats() {
        try {
            String stats = albumArtCache.getCacheStats();
            new AlertDialog.Builder(this)
                .setTitle("آمار کش تصاویر")
                .setMessage(stats)
                .setPositiveButton("باشه", null)
                .setNeutralButton("پاک کردن کش", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        clearCache();
                    }
                })
                .show();
        } catch (Exception e) {
            Log.e(TAG, "خطا در showCacheStats: " + e.getMessage());
        }
    }
    
    private void clearCache() {
        try {
            albumArtCache.clearCaches();
            Toast.makeText(this, "کش تصاویر پاک شد", Toast.LENGTH_SHORT).show();
            
            updateCoverImage();
            
            if (songAdapter != null) {
                songAdapter.clearCache();
                songAdapter.notifyDataSetChanged();
            }
        } catch (Exception e) {
            Log.e(TAG, "خطا در clearCache: " + e.getMessage());
        }
    }
    
    private void addToPlaylist(final SongItem song) {
        try {
            final ArrayList<Playlist> playlists = dbHelper.getAllPlaylists();
            
            if (playlists.isEmpty()) {
                AlertDialog.Builder builder = new AlertDialog.Builder(this);
                builder.setTitle("ایجاد پلی‌لیست")
                       .setMessage("هنوز هیچ پلی‌لیستی ندارید. آیا می‌خواهید یک پلی‌لیست جدید ایجاد کنید؟")
                       .setPositiveButton("بله", new DialogInterface.OnClickListener() {
                           @Override
                           public void onClick(DialogInterface dialog, int which) {
                               openPlaylists();
                           }
                       })
                       .setNegativeButton("خیر", null)
                       .show();
                return;
            }
            
            CharSequence[] playlistNames = new CharSequence[playlists.size()];
            for (int i = 0; i < playlists.size(); i++) {
                playlistNames[i] = playlists.get(i).name + " (" + playlists.get(i).getSongCount() + " آهنگ)";
            }
            
            AlertDialog.Builder builder = new AlertDialog.Builder(this);
            builder.setTitle("انتخاب پلی‌لیست برای: " + song.title)
                   .setItems(playlistNames, new DialogInterface.OnClickListener() {
                       @Override
                       public void onClick(DialogInterface dialog, int which) {
                           Playlist selectedPlaylist = playlists.get(which);
                           
                           if (dbHelper.isSongInPlaylist(selectedPlaylist.id, song.path)) {
                               Toast.makeText(MainActivity.this, 
                                   "⚠️ این آهنگ قبلاً در پلی‌لیست '" + selectedPlaylist.name + "' است", 
                                   Toast.LENGTH_SHORT).show();
                               return;
                           }
                           
                           boolean success = dbHelper.addSongToPlaylist(
                               selectedPlaylist.id, 
                               song.path, 
                               song.title, 
                               song.artist
                           );
                           
                           if (success) {
                               Toast.makeText(MainActivity.this, 
                                   "✅ آهنگ به پلی‌لیست '" + selectedPlaylist.name + "' اضافه شد", 
                                   Toast.LENGTH_SHORT).show();
                           } else {
                               Toast.makeText(MainActivity.this, 
                                   "❌ خطا در افزودن آهنگ به پلی‌لیست", 
                                   Toast.LENGTH_SHORT).show();
                           }
                       }
                   })
                   .setNegativeButton("لغو", null);
            
            builder.show();
            
        } catch (Exception e) {
            Log.e(TAG, "خطا در addToPlaylist: " + e.getMessage());
        }
    }
    
    private void showAboutDialog() {
        try {
            new AlertDialog.Builder(this)
                .setTitle("درباره Resonance Player")
                .setMessage("نسخه " + getPackageManager().getPackageInfo(getPackageName(), 0).versionName
                        + "\n\nپخش‌کننده موسیقی سبک و قدرتمند")
                .setPositiveButton("باشه", null)
                .show();
        } catch (Exception e) {
            Log.e(TAG, "خطا در showAboutDialog: " + e.getMessage());
        }
    }
    
    private void updateCoverImage() {
        if (!isServiceBound || musicService == null || imageCover == null) return;
        
        try {
            String currentPath = musicService.getCurrentSongPath();
            if (currentPath != null && !currentPath.isEmpty()) {
                shownSongPath = currentPath;
                if (songAdapter != null) {
                    songAdapter.loadFullQualityCover(currentPath, imageCover);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "خطا در updateCoverImage: " + e.getMessage());
            if (imageCover != null) {
                imageCover.setImageResource(android.R.drawable.ic_media_play);
            }
        }
    }
    
    private void updatePlayerUI(Intent intent) {
        if (isSeeking) return;
        
        try {
            boolean playing = intent.getBooleanExtra(MusicService.EXTRA_PLAYING, false);
            int cur = intent.getIntExtra(MusicService.EXTRA_CURRENT_POS, 0);
            int dur = intent.getIntExtra(MusicService.EXTRA_DURATION, 0);
            
            if (btnPlay != null) {
                btnPlay.setImageResource(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
            }
            
            if (dur <= 0 && musicService != null && musicService.getCurrentSong() != null) {
                dur = (int) Math.max(0L, musicService.getCurrentSong().duration);
            }
            if (dur > 0) {
                cur = Math.max(0, Math.min(cur, dur));
                if (seekBar != null) {
                    seekBar.setMax(dur);
                    seekBar.setProgress(cur);
                }
                if (txtCurrentTime != null) txtCurrentTime.setText(formatTime(cur));
                if (txtRemainingTime != null) txtRemainingTime.setText("-" + formatTime(dur - cur));
            }
            
            if (imageCover != null) {
                if (playing) {
                    Animation currentAnimation = imageCover.getAnimation();
                    if (currentAnimation == null || !currentAnimation.hasStarted()) {
                        imageCover.startAnimation(rotateAnim);
                    }
                } else {
                    imageCover.clearAnimation();
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "خطا در updatePlayerUI: " + e.getMessage());
        }
    }
    
    private void updatePlayerUIFromService() {
        if (!isServiceBound || musicService == null) return;
        
        try {
            int cur = musicService.getCurrentPosition();
            int dur = musicService.getDuration();
            
            if (dur <= 0 && musicService != null && musicService.getCurrentSong() != null) {
                dur = (int) Math.max(0L, musicService.getCurrentSong().duration);
            }
            if (dur > 0) {
                cur = Math.max(0, Math.min(cur, dur));
                if (seekBar != null) {
                    seekBar.setMax(dur);
                    seekBar.setProgress(cur);
                }
                if (txtCurrentTime != null) txtCurrentTime.setText(formatTime(cur));
                if (txtRemainingTime != null) txtRemainingTime.setText("-" + formatTime(dur - cur));
            }
            
            if (textTitle != null) textTitle.setText(musicService.getCurrentSongTitle());
            if (textArtist != null) textArtist.setText(musicService.getCurrentSongArtist());
            updateCoverImage();
        } catch (Exception e) {
            Log.e(TAG, "خطا در updatePlayerUIFromService: " + e.getMessage());
        }
    }
    
    private String formatTime(int ms) {
        if (ms < 0) return "0:00";
        int totalSeconds = ms / 1000;
        int seconds = totalSeconds % 60;
        int minutes = totalSeconds / 60;
        return String.format("%d:%02d", minutes, seconds);
    }
    
    @Override
    protected void onResume() {
        super.onResume();
        updateStats();
        syncSongInfoFromService();
        handler.removeCallbacks(uiSyncRunnable);
        handler.postDelayed(uiSyncRunnable, 1000);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(uiSyncRunnable);
    }

    private void syncSongInfoFromService() {
        if (!isServiceBound || musicService == null) return;

        try {
            SongItem current = musicService.getCurrentSong();
            if (current != null) {
                String title = current.title == null ? "" : current.title;
                String artist = current.artist == null ? "" : current.artist;

                if (textTitle != null && !title.equals(textTitle.getText().toString())) {
                    textTitle.setText(title);
                }
                if (textArtist != null && !artist.equals(textArtist.getText().toString())) {
                    textArtist.setText(artist);
                }

                if (current.path != null && !current.path.isEmpty()
                        && !current.path.equals(shownSongPath)) {
                    shownSongPath = current.path;
                    if (songAdapter != null && imageCover != null) {
                        songAdapter.loadFullQualityCover(current.path, imageCover);
                    }
                }
            }

            boolean playing = musicService.isPlaying();
            if (btnPlay != null) {
                btnPlay.setImageResource(playing
                        ? android.R.drawable.ic_media_pause
                        : android.R.drawable.ic_media_play);
            }

            if (imageCover != null) {
                if (playing) {
                    Animation animation = imageCover.getAnimation();
                    if (rotateAnim != null && (animation == null || !animation.hasStarted())) {
                        imageCover.startAnimation(rotateAnim);
                    }
                } else {
                    imageCover.clearAnimation();
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "خطا در syncSongInfoFromService: " + e.getMessage());
        }
    }

    @Override
    protected void onDestroy() {
        if (lyricsUpdater != null) handler.removeCallbacks(lyricsUpdater);
        if (lyricsDialog != null) lyricsDialog.dismiss();
        super.onDestroy();
        try {
            if (isServiceBound) {
                unbindService(serviceConnection);
                isServiceBound = false;
            }
            if (serviceReceiverRegistered) {
                unregisterReceiver(serviceReceiver);
                serviceReceiverRegistered = false;
            }
            if (handler != null) {
                handler.removeCallbacksAndMessages(null);
            }
        } catch (Exception e) {
            Log.e(TAG, "خطا در onDestroy: " + e.getMessage());
        }
    }
}