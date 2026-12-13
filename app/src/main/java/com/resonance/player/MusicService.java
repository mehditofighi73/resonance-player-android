package com.resonance.player;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.AsyncTask;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;

public class MusicService extends Service implements 
        MediaPlayer.OnCompletionListener,
        MediaPlayer.OnPreparedListener,
        MediaPlayer.OnErrorListener,
        AudioManager.OnAudioFocusChangeListener {
    
    private static final String TAG = "MusicService";
    private static final String CHANNEL_ID = "resonance_music_channel";
    private static final int NOTIFICATION_ID = 101;
    
    // Broadcast Actions
    public static final String ACTION_PLAY = "com.resonance.player.ACTION_PLAY";
    public static final String ACTION_PAUSE = "com.resonance.player.ACTION_PAUSE";
    public static final String ACTION_NEXT = "com.resonance.player.ACTION_NEXT";
    public static final String ACTION_PREV = "com.resonance.player.ACTION_PREV";
    public static final String ACTION_STOP = "com.resonance.player.ACTION_STOP";
    public static final String ACTION_TOGGLE_SHUFFLE = "com.resonance.player.ACTION_TOGGLE_SHUFFLE";
    public static final String ACTION_TOGGLE_REPEAT = "com.resonance.player.ACTION_TOGGLE_REPEAT";
    
    // Actions جدید برای نوتفیکیشن
    private static final String ACTION_TOGGLE = "ACTION_TOGGLE";
    private static final String ACTION_NEXT_CUSTOM = "ACTION_NEXT";
    private static final String ACTION_PREV_CUSTOM = "ACTION_PREV";
    private static final String ACTION_SHUFFLE = "ACTION_SHUFFLE";
    
    // Status Broadcast
    public static final String BROADCAST_STATUS = "com.resonance.player.STATUS";
    public static final String EXTRA_PLAYING = "playing";
    public static final String EXTRA_CURRENT_POS = "current_pos";
    public static final String EXTRA_CURRENT_TIME = "current_time";
    public static final String EXTRA_DURATION = "duration";
    public static final String EXTRA_SONG_TITLE = "song_title";
    public static final String EXTRA_SONG_ARTIST = "song_artist";
    public static final String EXTRA_QUEUE_SIZE = "queue_size";
    public static final String EXTRA_QUEUE_POSITION = "queue_position";
    public static final String EXTRA_SHUFFLE = "shuffle";
    public static final String EXTRA_REPEAT = "repeat";
    public static final String EXTRA_REPEAT_ONE = "repeat_one";
    
    private MediaPlayer mediaPlayer;
    private ArrayList<SongItem> songList;
    private QueueManager queueManager;
    private AlbumArtCache albumArtCache;
    
    // MediaSession برای یکپارچگی با سیستم عامل
    private MediaSession mediaSession;
    
    private final IBinder musicBinder = new MusicBinder();
    private NotificationManager notificationManager;
    private Handler updateHandler;
    private Runnable updateRunnable;
    
    // Handler برای به‌روزرسانی نوار پیشرفت در نوتفیکیشن
    private Handler progressHandler = new Handler();
    private Runnable progressUpdater;
    
    // Audio Focus members
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;
    
    private boolean isPrepared = false;
    private volatile String notificationCoverRequestPath = null;

    // محدودیت پرش خودکار پشت‌سرهم بعد از خطا
    private static final int MAX_CONSECUTIVE_ERROR_SKIPS = 3;
    private static final int MEDIA_ERROR_INVALID_OPERATION = -38;
    private int consecutiveErrorSkips = 0;
    
    // متغیر کمکی برای مدیریت Audio Focus
    private boolean wasPlayingBeforeFocusLoss = false;
    private boolean notificationReceiverRegistered = false;
    private boolean stopAfterCurrentSong = false;
    private Handler sleepTimerHandler;
    private Runnable sleepTimerRunnable;
    private long sleepTimerDeadlineElapsed = 0L;

    public SongItem getCurrentSong() {
        return queueManager != null ? queueManager.getCurrentSong() : null;
    }

    public boolean loadQueueState(String savedQueue) {
        if (savedQueue == null || savedQueue.trim().isEmpty() || queueManager == null || songList == null) {
            return false;
        }
        try {
            JSONObject state = new JSONObject(savedQueue);
            JSONArray savedSongs = state.optJSONArray("songs");
            if (savedSongs == null || savedSongs.length() == 0) return false;

            ArrayList<SongItem> restored = new ArrayList<>();
            for (int i = 0; i < savedSongs.length(); i++) {
                JSONObject savedSong = savedSongs.optJSONObject(i);
                if (savedSong == null) continue;
                long id = savedSong.optLong("id", -1L);
                String path = savedSong.optString("path", "");
                SongItem match = null;
                for (SongItem candidate : songList) {
                    if ((id >= 0 && candidate.id == id)
                            || (!path.isEmpty() && path.equals(candidate.path))) {
                        match = candidate;
                        break;
                    }
                }
                if (match != null) restored.add(match);
            }

            if (restored.isEmpty()) return false;
            int position = Math.max(0, Math.min(state.optInt("position", 0), restored.size() - 1));
            queueManager.createQueue(restored, position);
            queueManager.setRepeat(state.optBoolean("repeat", false));
            queueManager.setRepeatOne(state.optBoolean("repeatOne", false));
            if (state.optBoolean("shuffle", false)) queueManager.shuffleQueue();
            broadcastQueueStatus();
            broadcastStatus();
            updatePlaybackState();
            return true;
        } catch (Exception e) {
            Log.e(TAG, "خطا در بازیابی صف ذخیره‌شده", e);
            return false;
        }
    }

    public String saveQueueState() {
        if (queueManager == null || queueManager.getQueueSize() == 0) return null;
        try {
            JSONObject state = new JSONObject();
            JSONArray savedSongs = new JSONArray();
            for (SongItem song : queueManager.getCurrentQueue()) {
                if (song == null) continue;
                JSONObject savedSong = new JSONObject();
                savedSong.put("id", song.id);
                savedSong.put("path", song.path == null ? "" : song.path);
                savedSongs.put(savedSong);
            }
            state.put("songs", savedSongs);
            state.put("position", queueManager.getQueuePosition());
            state.put("shuffle", queueManager.isShuffled());
            state.put("repeat", queueManager.isRepeat());
            state.put("repeatOne", queueManager.isRepeatOne());
            return state.toString();
        } catch (Exception e) {
            Log.e(TAG, "خطا در ذخیره صف", e);
            return null;
        }
    }

    public void setSleepTimer(long milliseconds) {
        if (milliseconds <= 0L || sleepTimerHandler == null) return;
        cancelSleepTimer();
        stopAfterCurrentSong = false;
        sleepTimerDeadlineElapsed = SystemClock.elapsedRealtime() + milliseconds;
        sleepTimerRunnable = new Runnable() {
            @Override
            public void run() {
                long remaining = sleepTimerDeadlineElapsed - SystemClock.elapsedRealtime();
                if (remaining <= 0L) {
                    sleepTimerDeadlineElapsed = 0L;
                    sleepTimerRunnable = null;
                    pause();
                    abandonAudioFocus();
                } else {
                    sleepTimerHandler.postDelayed(this, Math.min(remaining, 1000L));
                }
            }
        };
        sleepTimerHandler.postDelayed(sleepTimerRunnable, Math.min(milliseconds, 1000L));
    }

    public void cancelSleepTimer() {
        if (sleepTimerHandler != null && sleepTimerRunnable != null) {
            sleepTimerHandler.removeCallbacks(sleepTimerRunnable);
        }
        sleepTimerRunnable = null;
        sleepTimerDeadlineElapsed = 0L;
    }

    public long getSleepTimerRemainingMs() {
        return Math.max(0L, sleepTimerDeadlineElapsed - SystemClock.elapsedRealtime());
    }

    public void setStopAfterCurrentSong(boolean enabled) {
        stopAfterCurrentSong = enabled;
        if (enabled) cancelSleepTimer();
    }

    public boolean isStopAfterCurrentSong() {
        return stopAfterCurrentSong;
    }
    
    public class MusicBinder extends Binder {
        MusicService getService() {
            return MusicService.this;
        }
    }
    
    private BroadcastReceiver notificationReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (action == null) return;
            
            switch (action) {
                case ACTION_PLAY:
                    play();
                    break;
                case ACTION_PAUSE:
                    pause();
                    break;
                case ACTION_NEXT:
                    playNext();
                    break;
                case ACTION_PREV:
                    playPrevious();
                    break;
                case ACTION_STOP:
                    stopSelf();
                    break;
                case ACTION_TOGGLE_SHUFFLE:
                    toggleShuffle();
                    break;
                case ACTION_TOGGLE_REPEAT:
                    toggleRepeat();
                    break;
            }
        }
    };
    
    @Override
    public void onCreate() {
        super.onCreate();
        Log.d(TAG, "MusicService onCreate");
        
        try {
            albumArtCache = AlbumArtCache.getInstance(this);
            audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            
            mediaPlayer = new MediaPlayer();
            mediaPlayer.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
            
            // تنظیم Audio Attributes برای نسخه‌های جدیدتر
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                mediaPlayer.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build());
            } else {
                mediaPlayer.setAudioStreamType(AudioManager.STREAM_MUSIC);
            }
            
            mediaPlayer.setOnCompletionListener(this);
            mediaPlayer.setOnPreparedListener(this);
            mediaPlayer.setOnErrorListener(this);
            mediaPlayer.setOnSeekCompleteListener(mp -> {
                broadcastStatus();
                updatePlaybackState();
            });

            queueManager = new QueueManager();
            songList = new ArrayList<>();
            updateHandler = new Handler();
            sleepTimerHandler = new Handler();
            
            notificationManager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            createNotificationChannel();
            
            IntentFilter filter = new IntentFilter();
            filter.addAction(ACTION_PLAY);
            filter.addAction(ACTION_PAUSE);
            filter.addAction(ACTION_NEXT);
            filter.addAction(ACTION_PREV);
            filter.addAction(ACTION_STOP);
            filter.addAction(ACTION_TOGGLE_SHUFFLE);
            filter.addAction(ACTION_TOGGLE_REPEAT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(notificationReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(notificationReceiver, filter);
            }
            notificationReceiverRegistered = true;
            
            // تنظیم MediaSession برای یکپارچگی با سیستم
            setupMediaSession();
            
            // مقداردهی اولیه متغیر کمکی
            wasPlayingBeforeFocusLoss = false;
            
            // مقداردهی اولیه progressUpdater
            setupProgressUpdater();
            
        } catch (Exception e) {
            Log.e(TAG, "خطا در onCreate: " + e.getMessage());
            e.printStackTrace();
        }
    }
    
    // تنظیم progressUpdater
    private void setupProgressUpdater() {
        progressUpdater = new Runnable() {
            @Override
            public void run() {
                if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                    updatePlaybackState();
                    progressHandler.postDelayed(this, 1000);
                }
            }
        };
    }
    
    // تنظیم MediaSession برای کنترل از دکمه‌های سخت‌افزاری
    private void setupMediaSession() {
        mediaSession = new MediaSession(this, "ResonancePlayer");
        mediaSession.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() { 
                play();
                updatePlaybackState();
            }
            
            @Override
            public void onPause() { 
                pause();
                updatePlaybackState();
            }
            
            @Override
            public void onSkipToNext() { 
                playNext();
                updatePlaybackState();
            }
            
            @Override
            public void onSkipToPrevious() { 
                playPrevious();
                updatePlaybackState();
            }
            
            @Override
            public void onSeekTo(long pos) {
                if (mediaPlayer != null && isPrepared) {
                    mediaPlayer.seekTo((int) pos);
                    updatePlaybackState();
                    broadcastStatus();
                }
            }
        });
        
        mediaSession.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | 
                              MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        // Keep the session inactive until the user explicitly starts playback.
        // This prevents Android's media-resume handling from auto-starting music on app launch.
        mediaSession.setActive(false);
    }
    
    // به‌روزرسانی وضعیت پخش برای MediaSession
    private void updatePlaybackState() {
        if (mediaSession == null) return;
        
        int state;
        if (!isPrepared) {
            state = PlaybackState.STATE_STOPPED;
        } else if (mediaPlayer != null && mediaPlayer.isPlaying()) {
            state = PlaybackState.STATE_PLAYING;
        } else {
            state = PlaybackState.STATE_PAUSED;
        }
        
        long position = getCurrentPosition();
        
        long actions = PlaybackState.ACTION_PLAY | 
                      PlaybackState.ACTION_PAUSE | 
                      PlaybackState.ACTION_SKIP_TO_NEXT | 
                      PlaybackState.ACTION_SKIP_TO_PREVIOUS |
                      PlaybackState.ACTION_SEEK_TO;
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            PlaybackState.Builder stateBuilder = new PlaybackState.Builder()
                    .setActions(actions)
                    .setState(state, position, 1.0f);
            
            mediaSession.setPlaybackState(stateBuilder.build());
        }
    }
    
    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.d(TAG, "MusicService onStartCommand");
        
        // پردازش اکشن‌های نوتفیکیشن
        if (intent != null && intent.getAction() != null) {
            String action = intent.getAction();
            switch (action) {
                case ACTION_TOGGLE:
                    togglePlay();
                    break;
                case ACTION_NEXT_CUSTOM:
                    playNext();
                    break;
                case ACTION_PREV_CUSTOM:
                    playPrevious();
                    break;
                case ACTION_SHUFFLE:
                    toggleShuffle();
                    onStateChanged(); // برای تغییر رنگ یا آیکون دکمه
                    break;
            }
        }
        
        return START_STICKY;
    }
    
    @Override
    public IBinder onBind(Intent intent) {
        return musicBinder;
    }
    
    @Override
    public boolean onUnbind(Intent intent) {
        return super.onUnbind(intent);
    }
    
    @Override
    public void onDestroy() {
        Log.d(TAG, "MusicService onDestroy");
        
        try {
            if (mediaPlayer != null) {
                if (mediaPlayer.isPlaying()) {
                    mediaPlayer.stop();
                }
                mediaPlayer.release();
                mediaPlayer = null;
            }
            
            stopUpdates();
            stopProgressUpdates();
            
            if (notificationReceiverRegistered) {
                unregisterReceiver(notificationReceiver);
                notificationReceiverRegistered = false;
            }
            cancelSleepTimer();
            
            abandonAudioFocus();
            
            if (mediaSession != null) {
                mediaSession.release();
                mediaSession = null;
            }
            
            notificationManager.cancel(NOTIFICATION_ID);
            stopForeground(true);
            
        } catch (Exception e) {
            Log.e(TAG, "خطا در onDestroy: " + e.getMessage());
        }
        
        super.onDestroy();
    }
    
    // ── Audio Focus Management ─────────────────────────────────────────────
    
    private boolean requestAudioFocus() {
        if (audioManager == null) return false;
        
        int result;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build())
                    .setAcceptsDelayedFocusGain(true)
                    .setOnAudioFocusChangeListener(this)
                    .build();
            result = audioManager.requestAudioFocus(focusRequest);
        } else {
            result = audioManager.requestAudioFocus(this, 
                    AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        }
        
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }
    
    private void abandonAudioFocus() {
        if (audioManager == null) return;
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && focusRequest != null) {
            audioManager.abandonAudioFocusRequest(focusRequest);
        } else {
            audioManager.abandonAudioFocus(this);
        }
    }
    
    @Override
    public void onAudioFocusChange(int focusChange) {
        switch (focusChange) {
            case AudioManager.AUDIOFOCUS_GAIN:
                if (mediaPlayer != null) {
                    mediaPlayer.setVolume(1.0f, 1.0f);
                    
                    if (wasPlayingBeforeFocusLoss) {
                        try {
                            if (isPrepared && !mediaPlayer.isPlaying()) {
                                mediaPlayer.start();
                                broadcastStatus();
                                startUpdates();
                                startProgressUpdates();
                                updatePlaybackState();
                                updateNotificationAsync(); // آپدیت نوتفیکیشن در ترد جدا
                            }
                        } catch (Exception e) {
                            Log.e(TAG, "خطا در بازگشت Audio Focus", e);
                        }
                        wasPlayingBeforeFocusLoss = false;
                    }
                }
                break;
                
            case AudioManager.AUDIOFOCUS_LOSS:
                if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                    wasPlayingBeforeFocusLoss = true;
                    pause();
                    updatePlaybackState();
                }
                break;
                
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
                if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                    wasPlayingBeforeFocusLoss = true; 
                    try {
                        mediaPlayer.pause();
                        broadcastStatus();
                        updatePlaybackState();
                        stopProgressUpdates();
                    } catch (Exception e) {
                        Log.e(TAG, "خطا در Audio Focus Loss Transient", e);
                    }
                }
                break;
                
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
                if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                    mediaPlayer.setVolume(0.1f, 0.1f);
                }
                break;
        }
    }
    
    // ── Queue & Playback Controls ──────────────────────────────────────────
    
    public void setSongList(ArrayList<SongItem> songs) {
        this.songList = songs;
        if (queueManager.getQueueSize() == 0 && !songs.isEmpty()) {
            queueManager.createQueue(songs, 0);
        }
        updatePlaybackState();
    }
    
    public void playSong(int position) {
        if (songList == null || position < 0 || position >= songList.size()) {
            return;
        }

        // A track selection is an explicit user playback request.
        if (mediaSession != null && !mediaSession.isActive()) {
            mediaSession.setActive(true);
        }
        
        queueManager.createQueue(songList, position);
        playSong(); // فراخوانی متد جدید
    }
    
    // ─ـ متد جدید: پخش آهنگ با رفع مشکل Skip Loop ──────────────────────────
    
    public void playSong() {
        if (mediaPlayer == null) return;
        
        SongItem song = queueManager.getCurrentSong();
        if (song == null) {
            Log.e(TAG, "هیچ آهنگی در صف موجود نیست");
            return;
        }
        
        if (!requestAudioFocus()) {
            Log.w(TAG, "Audio focus دریافت نشد");
            return;
        }
        
        try {
            if (mediaPlayer.isPlaying()) {
                mediaPlayer.stop();
            }
            
            mediaPlayer.reset(); // آزادسازی منابع قبلی
            isPrepared = false;
            
            // ۱. ابتدا منبع آهنگ را ست می‌کنیم
            mediaPlayer.setDataSource(song.path);
            
            // ۲. به جای prepare، از prepareAsync استفاده می‌کنیم تا رابط کاربری قفل نشود
            mediaPlayer.prepareAsync();
            
            Log.d(TAG, "آماده‌سازی آهنگ: " + song.title);
            
            wasPlayingBeforeFocusLoss = false;
            
            // ۳. اطلاع‌رسانی به MainActivity برای تغییر نام و متن (بدون لود عکس سنگین)
            broadcastSongChanged(song);
            updateNotificationAsync();
            requestCoverForNotification(song.path);

        } catch (IllegalStateException e) {
            Log.e(TAG, "خطای IllegalStateException در playSong: " + e.getMessage());
            resetMediaPlayer();
            tryAgainCurrentSong();
        } catch (Exception e) {
            Log.e(TAG, "خطا در بارگذاری فایل آهنگ: " + e.getMessage());
            
            // پرش کنترل‌شده به آهنگ بعدی؛ از رد شدن بی‌نهایت کل صف جلوگیری می‌کند.
            scheduleSkipAfterError(2000);
            
            Toast.makeText(this, "خطا در پخش: " + song.title, Toast.LENGTH_SHORT).show();
        }
    }
    
    private void playCurrentSong() {
        playSong(); // استفاده از متد جدید
    }

    private void scheduleSkipAfterError(long delayMs) {
        if (consecutiveErrorSkips >= MAX_CONSECUTIVE_ERROR_SKIPS) {
            Log.w(TAG, "تعداد پرش‌های خودکار پشت‌سرهم به سقف رسید؛ پخش متوقف شد");
            consecutiveErrorSkips = 0;
            broadcastStatus();
            updatePlaybackState();
            return;
        }
        consecutiveErrorSkips++;
        new Handler(Looper.getMainLooper()).postDelayed(() -> playNext(), delayMs);
    }
    
    private void tryAgainCurrentSong() {
        try {
            SongItem song = queueManager.getCurrentSong();
            if (song != null) {
                mediaPlayer.setDataSource(song.path);
                mediaPlayer.prepareAsync();
            }
        } catch (Exception e) {
            Log.e(TAG, "تلاش مجدد هم ناموفق بود", e);
        }
    }
    
    private void resetMediaPlayer() {
        try {
            if (mediaPlayer != null) {
                mediaPlayer.release();
            }
        } catch (Exception ignored) {}
        
        mediaPlayer = new MediaPlayer();
        mediaPlayer.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            mediaPlayer.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
        } else {
            mediaPlayer.setAudioStreamType(AudioManager.STREAM_MUSIC);
        }
        
        mediaPlayer.setOnCompletionListener(this);
        mediaPlayer.setOnPreparedListener(this);
        mediaPlayer.setOnErrorListener(this);
        mediaPlayer.setOnSeekCompleteListener(mp -> {
            broadcastStatus();
            updatePlaybackState();
        });
        isPrepared = false;
        updatePlaybackState();
    }
    
    public void addToQueue(SongItem song) {
        queueManager.addToQueue(song);
        broadcastQueueStatus();
    }
    
    public void addNextInQueue(SongItem song) {
        queueManager.addNextInQueue(song);
        broadcastQueueStatus();
    }
    
    public boolean removeFromQueue(int position) {
        boolean result = queueManager.removeFromQueue(position);
        broadcastQueueStatus();
        return result;
    }
    
    public void clearQueue() {
        queueManager.clearQueue();
        broadcastQueueStatus();
    }
    
    public void shuffleQueue() {
        queueManager.shuffleQueue();
        broadcastQueueStatus();
    }
    
    public void unshuffleQueue() {
        queueManager.unshuffleQueue();
        broadcastQueueStatus();
    }
    
    public ArrayList<SongItem> getCurrentQueue() {
        return queueManager.getCurrentQueue();
    }
    
    public int getQueueSize() {
        return queueManager.getQueueSize();
    }
    
    public int getQueuePosition() {
        return queueManager.getQueuePosition();
    }
    
    public void jumpToQueuePosition(int position) {
        SongItem song = queueManager.jumpTo(position);
        if (song != null) {
            playCurrentSong();
        }
    }
    
    public boolean moveSong(int fromPosition, int toPosition) {
        return queueManager.moveSong(fromPosition, toPosition);
    }
    
    public ArrayList<SongItem> getSongList() {
        return songList;
    }
    
    public boolean isSongInQueue(String path) {
        for (SongItem song : queueManager.getCurrentQueue()) {
            if (song.path.equals(path)) {
                return true;
            }
        }
        return false;
    }
    
    // ── Basic Playback Controls ────────────────────────────────────────────
    
    public void play() {
        if (!isPrepared || mediaPlayer == null) {
            Log.w(TAG, "تلاش برای پخش در حالی که آماده نیست");
            return;
        }
        
        if (mediaSession != null && !mediaSession.isActive()) {
            mediaSession.setActive(true);
        }

        if (requestAudioFocus() && !mediaPlayer.isPlaying()) {
            try {
                mediaPlayer.start();
                broadcastStatus();
                startUpdates();
                startProgressUpdates();
                updatePlaybackState();
                
                wasPlayingBeforeFocusLoss = false;
                
                // آپدیت نوتفیکیشن در ترد جدا
                updateNotificationAsync();
                
            } catch (Exception e) {
                Log.e(TAG, "خطا در play()", e);
            }
        }
    }
    
    public void pause() {
        try {
            if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                mediaPlayer.pause();
                broadcastStatus();
                stopUpdates();
                stopProgressUpdates();
                updatePlaybackState();
                
                wasPlayingBeforeFocusLoss = false;
                
                // آپدیت نوتفیکیشن در ترد جدا
                updateNotificationAsync();
            }
        } catch (Exception e) {
            Log.e(TAG, "خطا در pause()", e);
        }
    }
    
    public void pauseSong() {
        pause();
    }
    
    public void resumeSong() {
        play();
    }
    
    public void nextSong() {
        playNext();
    }
    
    public void previousSong() {
        playPrevious();
    }
    
    public void togglePlay() {
        if (isPlaying()) {
            pause();
        } else {
            play();
        }
        updatePlaybackState();
    }
    
    public void playNext() {
        SongItem nextSong = queueManager.getNext();
        if (nextSong != null) {
            playCurrentSong();
        } else {
            try {
                if (mediaPlayer.isPlaying()) mediaPlayer.stop();
                mediaPlayer.reset();
                isPrepared = false;
                broadcastStatus();
                stopUpdates();
                stopProgressUpdates();
                updatePlaybackState();
                
                wasPlayingBeforeFocusLoss = false;
                
            } catch (Exception e) {
                Log.e(TAG, "خطا در playNext", e);
            }
        }
    }
    
    public void playPrevious() {
        SongItem prevSong = queueManager.getPrevious();
        if (prevSong != null) {
            playCurrentSong();
        }
    }
    
    public void seekTo(int position) {
        if (mediaPlayer != null && isPrepared) {
            try {
                int duration = mediaPlayer.getDuration();
                int target = Math.max(0, Math.min(position, duration));
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    mediaPlayer.seekTo(target, MediaPlayer.SEEK_CLOSEST);
                } else {
                    mediaPlayer.seekTo(target);
                }
            } catch (Exception e) {
                Log.e(TAG, "خطا در seekTo", e);
                broadcastStatus();
            }
        }
    }
    
    public boolean isPlaying() {
        try {
            return mediaPlayer != null && isPrepared && mediaPlayer.isPlaying();
        } catch (Exception e) {
            return false;
        }
    }
    
    public int getCurrentPosition() {
        try {
            return (mediaPlayer != null && isPrepared) ? mediaPlayer.getCurrentPosition() : 0;
        } catch (Exception e) {
            return 0;
        }
    }
    
    public int getDuration() {
        try {
            return (mediaPlayer != null && isPrepared) ? mediaPlayer.getDuration() : 0;
        } catch (Exception e) {
            return 0;
        }
    }
    
    public String getCurrentSongTitle() {
        SongItem song = queueManager.getCurrentSong();
        return song != null ? song.title : "";
    }
    
    public String getCurrentSongArtist() {
        SongItem song = queueManager.getCurrentSong();
        return song != null ? song.artist : "";
    }
    
    public String getCurrentSongPath() {
        SongItem song = queueManager.getCurrentSong();
        return song != null ? song.path : null;
    }
    
    public Bitmap getCurrentAlbumArt() {
        String path = getCurrentSongPath();
        return path != null ? albumArtCache.getAlbumArt(path, 300, 300, true) : null;
    }
    
    public void clearAlbumArtCache() {
        if (albumArtCache != null) {
            albumArtCache.clearAllCaches();
        }
    }
    
    // ── Shuffle & Repeat Controls ──────────────────────────────────────────
    
    public void setShuffle(boolean shuffle) {
        if (shuffle) {
            queueManager.shuffleQueue();
        } else {
            queueManager.unshuffleQueue();
        }
        broadcastQueueStatus();
        updatePlaybackState();
    }
    
    public void setRepeat(boolean repeat) {
        queueManager.setRepeat(repeat);
        broadcastQueueStatus();
        updatePlaybackState();
    }
    
    public void setRepeatOne(boolean repeatOne) {
        queueManager.setRepeatOne(repeatOne);
        broadcastQueueStatus();
        updatePlaybackState();
    }
    
    public boolean getShuffle() {
        return queueManager.isShuffled();
    }
    
    public boolean getRepeat() {
        return queueManager.isRepeat();
    }
    
    public boolean getRepeatOne() {
        return queueManager.isRepeatOne();
    }
    
    public void toggleShuffle() {
        setShuffle(!getShuffle());
        updatePlaybackState();
    }
    
    public void toggleRepeat() {
        if (!getRepeat() && !getRepeatOne()) {
            setRepeat(true);
        } else if (getRepeat()) {
            setRepeat(false);
            setRepeatOne(true);
        } else {
            setRepeatOne(false);
        }
        updatePlaybackState();
    }
    
    public int getAudioSessionId() {
        try {
            return mediaPlayer != null ? mediaPlayer.getAudioSessionId() : 0;
        } catch (Exception e) {
            return 0;
        }
    }
    
    // ── MediaPlayer Callbacks ──────────────────────────────────────────────
    
    @Override
    public void onCompletion(MediaPlayer mp) {
        if (stopAfterCurrentSong) {
            stopAfterCurrentSong = false;
            stopUpdates();
            stopProgressUpdates();
            abandonAudioFocus();
            broadcastStatus();
            updatePlaybackState();
            updateNotificationAsync();
            return;
        }
        if (queueManager.isRepeatOne()) {
            try {
                mp.seekTo(0);
                mp.start();
                updatePlaybackState();
            } catch (Exception e) {
                Log.e(TAG, "خطا در تکرار یک آهنگ", e);
            }
        } else {
            playNext();
        }
    }
    
    @Override
    public void onPrepared(MediaPlayer mp) {
        isPrepared = true;
        consecutiveErrorSkips = 0;
        
        try {
            // آهنگ آماده پخش است
            mp.start();
            
            // اطلاع‌رسانی وضعیت
            broadcastStatus();
            broadcastQueueStatus();
            startUpdates();
            startProgressUpdates();
            updatePlaybackState();
            
            wasPlayingBeforeFocusLoss = false;
            
            // ۴. حالا که پخش شروع شده، نوتفیکیشن و مدیاسشن را در یک ترد جدا آپدیت کن
            // این کار باعث می‌شود لود شدن عکس باکیفیت، خللی در شروع پخش ایجاد نکند
            updateNotificationAsync();
            
        } catch (Exception e) {
            Log.e(TAG, "خطا در onPrepared", e);
            resetMediaPlayer();
        }
    }
    
    @Override
    public boolean onError(MediaPlayer mp, int what, int extra) {
        Log.e(TAG, "MediaPlayer Error: what=" + what + ", extra=" + extra);
        // -38 نشان‌دهنده INVALID_OPERATION است، نه الزاماً خرابی فایل صوتی.
        if (what == MEDIA_ERROR_INVALID_OPERATION) {
            Log.w(TAG, "خطای حالت نامعتبر MediaPlayer نادیده گرفته شد");
            return true;
        }
        isPrepared = false;
        updatePlaybackState();
        
        String msg = "خطا در پخش آهنگ";
        if (what == MediaPlayer.MEDIA_ERROR_SERVER_DIED) {
            resetMediaPlayer();
        }
        
        Toast.makeText(getApplicationContext(), msg, Toast.LENGTH_SHORT).show();
        
        scheduleSkipAfterError(1200);
        
        return true;
    }
    
    // ── Notification Management ────────────────────────────────────────────
    
    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Resonance Playback",
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Controls for music playback");
            channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            channel.setShowBadge(false);
            channel.setSound(null, null);
            notificationManager.createNotificationChannel(channel);
        }
    }
    
    // ─ـ قابلیت جدید: آپدیت نوتفیکیشن در ترد جدا ────────────────────────────
    
    private void updateNotificationAsync() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                updateNotification();
            }
        }).start();
    }

    // بارگذاری کاور باکیفیت برای آهنگ فعلی؛ پاسخ آهنگ قبلی اجازهٔ تغییر اعلان را ندارد.
    private synchronized void requestCoverForNotification(final String path) {
        if (path == null || path.isEmpty()) return;
        if (path.equals(notificationCoverRequestPath)) return;
        notificationCoverRequestPath = path;

        HighQualityAlbumArtCache cache = HighQualityAlbumArtCache.getInstance(this);
        Bitmap cached = cache.getFullQuality(path);
        if (cached != null) {
            if (path.equals(notificationCoverRequestPath)) {
                notificationCoverRequestPath = null;
            }
            updateNotificationWithBitmap(cached, path);
            return;
        }

        cache.loadFullQualityAsync(path, new HighQualityAlbumArtCache.AlbumArtListener() {
            @Override
            public void onAlbumArtLoaded(String loadedPath, Bitmap bitmap, boolean isThumbnail) {
                if (path.equals(notificationCoverRequestPath)) {
                    notificationCoverRequestPath = null;
                }
                if (!isThumbnail && bitmap != null && path.equals(loadedPath)) {
                    updateNotificationWithBitmap(bitmap, path);
                }
            }

            @Override
            public void onAlbumArtError(String loadedPath, String error) {
                if (path.equals(notificationCoverRequestPath)) {
                    notificationCoverRequestPath = null;
                }
            }
        });
    }

    // ─ـ قابلیت جدید: لود آنی کاور ──────────────────────────────────────────
    
    private void onSongChanged() {
        // ۱. ابتدا نوتفیکیشن را با یک تصویر موقت یا آیکون سریعاً نشان بده (بدون تاخیر)
        showQuickNotification();
        
        // ۲. حالا در پس‌زمینه عکس باکیفیت را لود و نوتفیکیشن را آپدیت کن
        SongItem currentSong = queueManager.getCurrentSong();
        if (currentSong != null) {
            new LoadCoverTask().execute(currentSong.path);
        }
    }

    private void showQuickNotification() {
        updateNotificationWithBitmap(null); // ارسال null یعنی فعلاً از آیکون پیش‌فرض استفاده کن
    }

    // کلاس کمکی برای لود آسنکرون تصویر
    private class LoadCoverTask extends AsyncTask<String, Void, Bitmap> {
        @Override
        protected Bitmap doInBackground(String... params) {
            // استخراج تصویر در ترد پس‌زمینه (بدون فریز کردن برنامه)
            return HighQualityAlbumArtCache.getInstance(MusicService.this).getFullQuality(params[0]);
        }

        @Override
        protected void onPostExecute(Bitmap fullArt) {
            // وقتی عکس آماده شد، نوتفیکیشن را با کیفیت اصلی نهایی کن
            if (fullArt != null) {
                updateNotificationWithBitmap(fullArt);
            }
        }
    }
    
    // متد برای موقعیت‌هایی که حالت پخش تغییر می‌کند
    private void onStateChanged() {
        updateNotificationAsync();
    }
    
    // متد اصلی برای به‌روزرسانی نوتفیکیشن (بدون پارامتر)
    private void updateNotification() {
        updateNotificationWithBitmap(null);
    }
    
    // متد بهبودیافته برای به‌روزرسانی نوتفیکیشن
    private void updateNotificationWithBitmap(Bitmap highResArt) {
        updateNotificationWithBitmap(highResArt, null);
    }

    private void updateNotificationWithBitmap(Bitmap highResArt, String expectedPath) {
        try {
            SongItem currentSong = queueManager.getCurrentSong();
            if (currentSong == null) return;
            if (expectedPath != null && !expectedPath.equals(currentSong.path)) return;

            // ابتدا تصویر کامل کش‌شده، سپس thumbnail؛ در cache miss کاور کامل را بارگذاری کن.
            if (highResArt == null) {
                HighQualityAlbumArtCache cache = HighQualityAlbumArtCache.getInstance(this);
                highResArt = cache.getFullQuality(currentSong.path);
                if (highResArt == null) {
                    highResArt = cache.getThumbnail(currentSong.path);
                    requestCoverForNotification(currentSong.path);
                }
            }

            // بروزرسانی متادیتا برای صفحه قفل (Lockscreen)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && mediaSession != null) {
                mediaSession.setMetadata(new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, currentSong.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, currentSong.artist)
                    .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, highResArt) // نمایش سریع
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, getDuration())
                    .build());
            }

            // ایجاد Intent برای باز کردن اپلیکیشن
            Intent openApp = new Intent(this, MainActivity.class);
            openApp.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            int pendingIntentFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                pendingIntentFlags |= PendingIntent.FLAG_IMMUTABLE;
            }
            PendingIntent piOpen = PendingIntent.getActivity(this, 0, openApp, pendingIntentFlags);

            Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? new Notification.Builder(this, CHANNEL_ID)
                    : new Notification.Builder(this);
            builder.setSmallIcon(android.R.drawable.ic_media_play)
                    .setLargeIcon(highResArt) // ست کردن تصویر
                    .setContentTitle(currentSong.title)
                    .setContentText(currentSong.artist)
                    .setOngoing(mediaPlayer.isPlaying())
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setCategory(Notification.CATEGORY_TRANSPORT)
                    .setContentIntent(piOpen);

            // قابلیت جدید: دکمه شافل (تغییر آیکون بر اساس وضعیت)
            int shuffleIcon = queueManager.isShuffled() ? android.R.drawable.ic_menu_directions : android.R.drawable.ic_menu_help;
            builder.addAction(new Notification.Action.Builder(shuffleIcon, "Shuffle", createPendingIntent(ACTION_SHUFFLE)).build());
            
            builder.addAction(new Notification.Action.Builder(android.R.drawable.ic_media_previous, "Prev", createPendingIntent(ACTION_PREV_CUSTOM)).build());
            
            int playIcon = mediaPlayer.isPlaying() ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play;
            builder.addAction(new Notification.Action.Builder(playIcon, "Toggle", createPendingIntent(ACTION_TOGGLE)).build());
            
            builder.addAction(new Notification.Action.Builder(android.R.drawable.ic_media_next, "Next", createPendingIntent(ACTION_NEXT_CUSTOM)).build());

            // قابلیت جدید: فعال‌سازی استایل مدیا با نمایش دکمه‌های اصلی در حالت کوچک
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && mediaSession != null) {
                builder.setStyle(new Notification.MediaStyle()
                    .setMediaSession(mediaSession.getSessionToken())
                    .setShowActionsInCompactView(1, 2, 3)); // نمایش دکمه‌های اصلی در حالت کوچک
            }

            // نمایش نوتفیکیشن (استفاده از ID ثابت باعث می‌شود قبلی‌ها جایگزین شوند)
            Notification notification = builder.build();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
            
            // شروع به‌روزرسانی خودکار نوار زمان
            progressHandler.removeCallbacks(progressUpdater);
            if (mediaPlayer.isPlaying()) {
                progressHandler.post(progressUpdater);
            }
            
        } catch (Exception e) {
            Log.e(TAG, "خطا در ساخت نوتفیکیشن", e);
        }
    }
    
    private PendingIntent createPendingIntent(String action) {
        Intent intent = new Intent(this, MusicService.class);
        intent.setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getService(this, 0, intent, flags);
    }
    
    // ── Progress Updates Management ────────────────────────────────────────
    
    private void startProgressUpdates() {
        progressHandler.removeCallbacks(progressUpdater);
        if (mediaPlayer != null && mediaPlayer.isPlaying()) {
            progressHandler.post(progressUpdater);
        }
    }
    
    private void stopProgressUpdates() {
        progressHandler.removeCallbacks(progressUpdater);
    }
    
    // ── Status Broadcasting ────────────────────────────────────────────────
    
    private void broadcastStatus() {
        try {
            Intent intent = new Intent(BROADCAST_STATUS);
            intent.putExtra(EXTRA_PLAYING, isPlaying());
            intent.putExtra(EXTRA_CURRENT_POS, getCurrentPosition());
            intent.putExtra(EXTRA_CURRENT_TIME, getCurrentPosition());
            intent.putExtra(EXTRA_DURATION, getDuration());
            intent.putExtra(EXTRA_SONG_TITLE, getCurrentSongTitle());
            intent.putExtra(EXTRA_SONG_ARTIST, getCurrentSongArtist());
            // Include queue state in every status event so UI receivers cannot
            // observe stale repeat/shuffle/position values between broadcasts.
            intent.putExtra(EXTRA_QUEUE_SIZE, getQueueSize());
            intent.putExtra(EXTRA_QUEUE_POSITION, getQueuePosition());
            intent.putExtra(EXTRA_SHUFFLE, getShuffle());
            intent.putExtra(EXTRA_REPEAT, getRepeat());
            intent.putExtra(EXTRA_REPEAT_ONE, getRepeatOne());
            sendBroadcast(intent);
        } catch (Exception e) {
            Log.e(TAG, "خطا در broadcastStatus", e);
        }
    }
    
    private void broadcastQueueStatus() {
        try {
            Intent intent = new Intent(BROADCAST_STATUS);
            intent.putExtra(EXTRA_PLAYING, isPlaying());
            intent.putExtra(EXTRA_QUEUE_SIZE, getQueueSize());
            intent.putExtra(EXTRA_QUEUE_POSITION, getQueuePosition());
            intent.putExtra(EXTRA_SHUFFLE, getShuffle());
            intent.putExtra(EXTRA_REPEAT, getRepeat());
            intent.putExtra(EXTRA_REPEAT_ONE, getRepeatOne());
            sendBroadcast(intent);
        } catch (Exception e) {
            Log.e(TAG, "خطا در broadcastQueueStatus", e);
        }
    }
    
    private void broadcastSongChanged(SongItem song) {
        try {
            Intent intent = new Intent("com.resonance.player.SONG_CHANGED");
            intent.putExtra("title", song.title);
            intent.putExtra("artist", song.artist);
            intent.putExtra("path", song.path);
            sendBroadcast(intent);
            
            broadcastStatus();
        } catch (Exception e) {
            Log.e(TAG, "خطا در broadcastSongChanged", e);
        }
    }
    
    // ── Position Update Loop ───────────────────────────────────────────────
    
    private void startUpdates() {
        stopUpdates();
        
        updateRunnable = new Runnable() {
            @Override
            public void run() {
                if (isPlaying()) {
                    broadcastStatus();
                    updatePlaybackState();
                    updateHandler.postDelayed(this, 950);
                }
            }
        };
        
        updateHandler.post(updateRunnable);
    }
    
    private void stopUpdates() {
        if (updateHandler != null && updateRunnable != null) {
            updateHandler.removeCallbacks(updateRunnable);
            updateRunnable = null;
        }
    }
    
    public MediaSession getMediaSession() {
        return mediaSession;
    }
}