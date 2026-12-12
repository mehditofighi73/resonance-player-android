package com.resonance.player;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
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
import java.util.ArrayList;

public class MainActivity extends Activity {

    private static final String TAG = "MainActivity";
    private static final int PERMISSION_REQUEST_CODE = 101;
    
    private ListView listSongs;
    private TextView textTitle, textArtist, txtCurrentTime, txtRemainingTime, txtStats;
    private ImageView imageCover;
    private SeekBar seekBar;
    private ImageButton btnPlay, btnPrev, btnNext, btnShuffle, btnRepeat;
    private ImageButton btnEqualizer, btnPlaylist, btnSettings, btnSearch, btnFavorites, btnSleepTimer, btnStats, btnQueue;
    private EditText editSearch;

    private ArrayList<SongItem> allSongs = new ArrayList<>();
    private ArrayList<SongItem> filteredSongs = new ArrayList<>();
    private int currentPos = -1;
    private boolean isSeeking = false;
    
    private Handler handler = new Handler();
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
                        String path = intent.getStringExtra("path"); // قابلیت جدید از کد دوم
                        
                        if (textTitle != null) textTitle.setText(title);
                        if (textArtist != null) textArtist.setText(artist);
                        updateCoverImage();
                        
                        // استفاده از path برای بهینه‌سازی بارگذاری کاور
                        if (path != null && songAdapter != null && imageCover != null) {
                            songAdapter.loadFullQualityCover(path, imageCover);
                        }
                        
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
                
                if (musicService != null && musicService.isPlaying()) {
                    if (btnPlay != null) btnPlay.setImageResource(android.R.drawable.ic_media_pause);
                    if (imageCover != null) imageCover.startAnimation(rotateAnim);
                    updatePlayerUIFromService();
                }
                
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
            if (textTitle != null) textTitle.setText(title);
            if (textArtist != null) textArtist.setText(artist);
            
            if (songAdapter != null && path != null && imageCover != null) {
                songAdapter.loadFullQualityCover(path, imageCover);
            }
            
            // همچنین وضعیت پخش را به‌روزرسانی کن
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
            editSearch = (EditText) findViewById(R.id.editSearch);
            
            if (txtCurrentTime != null) txtCurrentTime.setText("0:00");
            if (txtRemainingTime != null) txtRemainingTime.setText("-0:00");
            if (txtStats != null) txtStats.setText("در حال بارگذاری...");
            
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
            editSearch.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) { 
                    filterSongs(s.toString()); 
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
            if (query.isEmpty()) {
                filteredSongs.addAll(allSongs);
            } else {
                String lowerCaseQuery = query.toLowerCase();
                for (SongItem song : allSongs) {
                    if ((song.title != null && song.title.toLowerCase().contains(lowerCaseQuery)) || 
                        (song.artist != null && song.artist.toLowerCase().contains(lowerCaseQuery)) ||
                        (song.album != null && song.album.toLowerCase().contains(lowerCaseQuery))) {
                        filteredSongs.add(song);
                    }
                }
            }
            
            songAdapter = new HighQualitySongAdapter(this, filteredSongs);
            if (listSongs != null) {
                listSongs.setAdapter(songAdapter);
            }
            
            if (filteredSongs.isEmpty() && !query.isEmpty()) {
                Toast.makeText(this, "هیچ آهنگی با '" + query + "' یافت نشد", Toast.LENGTH_SHORT).show();
            }
            
        } catch (Exception e) {
            Log.e(TAG, "خطا در filterSongs: " + e.getMessage());
        }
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
                    "ℹ️ اطلاعات آهنگ",
                    "✖️ لغو"
                };
            } else if (isFavorite && !inQueueHolder[0]) {
                options = new CharSequence[] {
                    "▶️ پخش این آهنگ",
                    "📋 اضافه به صف پخش",
                    "❌ حذف از علاقه‌مندی‌ها",
                    "📁 افزودن به پلی‌لیست",
                    "ℹ️ اطلاعات آهنگ",
                    "✖️ لغو"
                };
            } else if (!isFavorite && inQueueHolder[0]) {
                options = new CharSequence[] {
                    "▶️ پخش این آهنگ",
                    "📋 حذف از صف پخش",
                    "❤️ افزودن به علاقه‌مندی‌ها",
                    "📁 افزودن به پلی‌لیست",
                    "ℹ️ اطلاعات آهنگ",
                    "✖️ لغو"
                };
            } else {
                options = new CharSequence[] {
                    "▶️ پخش این آهنگ",
                    "📋 اضافه به صف پخش",
                    "❤️ افزودن به علاقه‌مندی‌ها",
                    "📁 افزودن به پلی‌لیست",
                    "ℹ️ اطلاعات آهنگ",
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
                                   showSongInfo(song);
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
                
                dbHelper.updatePlayHistory(song.id, java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY));
                dbHelper.updateStatistics(song.duration);
                updateStats();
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
            boolean repeat = !musicService.getRepeat();
            musicService.setRepeat(repeat);
            if (btnRepeat != null) btnRepeat.setAlpha(repeat ? 1.0f : 0.4f);
            Toast.makeText(this, repeat ? "حالت تکرار فعال شد" : "حالت تکرار غیرفعال شد", Toast.LENGTH_SHORT).show();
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
                .setMessage("نسخه 1.0\n\nپخش‌کننده موسیقی سبک و قدرتمند")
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
            if (currentPath != null) {
                songAdapter.loadFullQualityCover(currentPath, imageCover);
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
            
            if (dur > 0) {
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
            
            if (dur > 0) {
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
    }
    
    @Override
    protected void onDestroy() {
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