package com.resonance.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.IBinder;
import android.util.Log;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;

public class QueueActivity extends Activity {

    private static final String TAG = "QueueActivity";
    
    private ListView listQueue;
    private TextView txtQueueTitle, txtQueueInfo;
    private Button btnShuffleQueue, btnClearQueue, btnPlayAll, btnSaveQueue, btnLoadQueue, btnBack;
    
    private MusicService musicService;
    private boolean isServiceBound = false;
    private ArrayList<SongItem> queueSongs;
    private ArrayAdapter<String> queueAdapter;
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_queue);
        
        Log.d(TAG, "QueueActivity شروع شد");
        
        initViews();
        setupButtons();
        
        // اتصال به سرویس
        Intent serviceIntent = new Intent(this, MusicService.class);
        bindService(serviceIntent, serviceConnection, Context.BIND_AUTO_CREATE);
    }
    
    private ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            MusicService.MusicBinder binder = (MusicService.MusicBinder) service;
            musicService = binder.getService();
            isServiceBound = true;
            
            // بارگذاری لیست صف
            loadQueue();
            updateShuffleButton();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            isServiceBound = false;
            musicService = null;
        }
    };
    
    private void initViews() {
        listQueue = (ListView) findViewById(R.id.listQueue);
        txtQueueTitle = (TextView) findViewById(R.id.txtQueueTitle);
        txtQueueInfo = (TextView) findViewById(R.id.txtQueueInfo);
        btnShuffleQueue = (Button) findViewById(R.id.btnShuffleQueue);
        btnClearQueue = (Button) findViewById(R.id.btnClearQueue);
        btnPlayAll = (Button) findViewById(R.id.btnPlayAll);
        btnSaveQueue = (Button) findViewById(R.id.btnSaveQueue);
        btnLoadQueue = (Button) findViewById(R.id.btnLoadQueue);
        btnBack = (Button) findViewById(R.id.btnBack);
    }
    
    private void setupButtons() {
        btnShuffleQueue.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleShuffleQueue();
            }
        });
        
        btnClearQueue.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                clearQueue();
            }
        });
        
        btnPlayAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                playAllFromQueue();
            }
        });
        
        btnSaveQueue.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveQueue();
            }
        });
        
        btnLoadQueue.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                loadSavedQueue();
            }
        });
        
        btnBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        
        listQueue.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                playSongFromQueue(position);
            }
        });
        
        listQueue.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                showQueueItemOptions(position);
                return true;
            }
        });
    }
    
    private void loadQueue() {
        if (!isServiceBound || musicService == null) {
            Toast.makeText(this, "سرویس آماده نیست", Toast.LENGTH_SHORT).show();
            return;
        }
        
        queueSongs = musicService.getCurrentQueue();
        updateQueueDisplay();
        updateShuffleButton();
    }
    
    private void updateQueueDisplay() {
        if (queueSongs == null || queueSongs.isEmpty()) {
            txtQueueInfo.setText("صف خالی است");
            
            ArrayList<String> emptyList = new ArrayList<>();
            emptyList.add("🎵 هیچ آهنگی در صف نیست");
            emptyList.add("از لیست اصلی آهنگ‌ها را به صف اضافه کنید");
            
            queueAdapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_list_item_1,
                emptyList
            );
        } else {
            int queueSize = queueSongs.size();
            int currentPosition = musicService.getQueuePosition();
            
            String infoText = (currentPosition + 1) + " از " + queueSize + " آهنگ";
            if (musicService.getShuffle()) {
                infoText += " (🔀 تصادفی)";
            }
            txtQueueInfo.setText(infoText);
            
            ArrayList<String> queueItems = new ArrayList<>();
            for (int i = 0; i < queueSongs.size(); i++) {
                SongItem song = queueSongs.get(i);
                String prefix;
                if (i == currentPosition) {
                    prefix = "▶️ ";
                } else if (i < currentPosition) {
                    prefix = "✓ ";
                } else {
                    prefix = (i + 1) + ". ";
                }
                queueItems.add(prefix + song.title + "\n" + song.artist);
            }
            
            queueAdapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_list_item_1,
                queueItems
            );
        }
        
        listQueue.setAdapter(queueAdapter);
        
        // highlight آهنگ در حال پخش
        if (queueSongs != null && !queueSongs.isEmpty()) {
            int currentPosition = musicService.getQueuePosition();
            if (currentPosition >= 0 && currentPosition < queueSongs.size()) {
                listQueue.setSelection(currentPosition);
            }
        }
    }
    
    private void updateShuffleButton() {
        if (!isServiceBound || musicService == null) return;
        
        if (musicService.getShuffle()) {
            btnShuffleQueue.setText("🔀✓");
        } else {
            btnShuffleQueue.setText("🔀");
        }
    }
    
    private void toggleShuffleQueue() {
        if (!isServiceBound || musicService == null) return;
        
        if (musicService.getShuffle()) {
            musicService.setShuffle(false);
            btnShuffleQueue.setText("🔀");
            Toast.makeText(this, "حالت تصادفی غیرفعال شد", Toast.LENGTH_SHORT).show();
        } else {
            musicService.setShuffle(true);
            btnShuffleQueue.setText("🔀✓");
            Toast.makeText(this, "حالت تصادفی فعال شد", Toast.LENGTH_SHORT).show();
        }
        
        loadQueue(); // رفرش نمایش
    }
    
    private void clearQueue() {
        if (!isServiceBound || musicService == null) return;
        
        if (musicService.getQueueSize() == 0) {
            Toast.makeText(this, "صف از قبل خالی است", Toast.LENGTH_SHORT).show();
            return;
        }
        
        new AlertDialog.Builder(this)
            .setTitle("پاک کردن صف")
            .setMessage("آیا مطمئنید که می‌خواهید تمام آهنگ‌های صف را پاک کنید؟")
            .setPositiveButton("بله", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    musicService.clearQueue();
                    loadQueue();
                    Toast.makeText(QueueActivity.this, "صف پاک شد", Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("خیر", null)
            .show();
    }
    
    private void playAllFromQueue() {
        if (!isServiceBound || musicService == null) return;
        
        if (musicService.getQueueSize() == 0) {
            Toast.makeText(this, "صف خالی است", Toast.LENGTH_SHORT).show();
            return;
        }
        
        // اگر در حال پخش است، متوقف کن و از ابتدا شروع کن
        if (musicService.isPlaying()) {
            musicService.pause();
        }
        
        // پخش از ابتدای صف
        musicService.jumpToQueuePosition(0);
        Toast.makeText(this, "پخش از ابتدای صف شروع شد", Toast.LENGTH_SHORT).show();
        
        // بازگشت به صفحه اصلی
        finish();
    }
    
    private void playSongFromQueue(int position) {
        if (!isServiceBound || musicService == null) return;
        
        if (position >= 0 && position < queueSongs.size()) {
            musicService.jumpToQueuePosition(position);
            Toast.makeText(this, "آهنگ انتخاب شده پخش می‌شود", Toast.LENGTH_SHORT).show();
            
            // بازگشت به صفحه اصلی
            finish();
        }
    }
    
    private void showQueueItemOptions(final int position) {
        if (position < 0 || position >= queueSongs.size()) return;
        
        final SongItem song = queueSongs.get(position);
        
        CharSequence[] options = {
            "▶️ پخش این آهنگ",
            "➡️ حذف از صف",
            "⬆️ انتقال به بالا",
            "⬇️ انتقال به پایین",
            "📌 پخش بعد از این",
            "ℹ️ اطلاعات آهنگ",
            "✖️ لغو"
        };
        
        new AlertDialog.Builder(this)
            .setTitle(song.title)
            .setItems(options, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    switch (which) {
                        case 0: // پخش این آهنگ
                            playSongFromQueue(position);
                            break;
                            
                        case 1: // حذف از صف
                            removeFromQueue(position);
                            break;
                            
                        case 2: // انتقال به بالا
                            moveSongUp(position);
                            break;
                            
                        case 3: // انتقال به پایین
                            moveSongDown(position);
                            break;
                            
                        case 4: // پخش بعد از این
                            // این قابلیت نیاز به تغییر در QueueManager دارد
                            Toast.makeText(QueueActivity.this, "به زودی اضافه می‌شود", Toast.LENGTH_SHORT).show();
                            break;
                            
                        case 5: // اطلاعات آهنگ
                            showSongInfo(song);
                            break;
                    }
                }
            })
            .show();
    }
    
    private void removeFromQueue(int position) {
        if (!isServiceBound || musicService == null) return;
        
        if (musicService.removeFromQueue(position)) {
            Toast.makeText(this, "آهنگ از صف حذف شد", Toast.LENGTH_SHORT).show();
            loadQueue(); // رفرش نمایش
        } else {
            Toast.makeText(this, "خطا در حذف آهنگ", Toast.LENGTH_SHORT).show();
        }
    }
    
    private void moveSongUp(int position) {
        if (!isServiceBound || musicService == null) return;
        
        if (position > 0 && musicService.moveSong(position, position - 1)) {
            Toast.makeText(this, "آهنگ به بالا منتقل شد", Toast.LENGTH_SHORT).show();
            loadQueue(); // رفرش نمایش
        } else if (position == 0) {
            Toast.makeText(this, "آهنگ در ابتدای صف است", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "خطا در انتقال آهنگ", Toast.LENGTH_SHORT).show();
        }
    }
    
    private void moveSongDown(int position) {
        if (!isServiceBound || musicService == null) return;
        
        if (position < queueSongs.size() - 1 && musicService.moveSong(position, position + 1)) {
            Toast.makeText(this, "آهنگ به پایین منتقل شد", Toast.LENGTH_SHORT).show();
            loadQueue(); // رفرش نمایش
        } else if (position == queueSongs.size() - 1) {
            Toast.makeText(this, "آهنگ در انتهای صف است", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "خطا در انتقال آهنگ", Toast.LENGTH_SHORT).show();
        }
    }
    
    private void showSongInfo(SongItem song) {
        String duration = formatTime((int)song.duration);
        String info = "🎵 اطلاعات آهنگ:\n\n" +
                     "عنوان: " + song.title + "\n" +
                     "هنرمند: " + song.artist + "\n" +
                     "مدت زمان: " + duration + "\n" +
                     "مسیر: " + (song.path.length() > 50 ? "..." + song.path.substring(song.path.length() - 50) : song.path);
        
        new AlertDialog.Builder(this)
            .setTitle("ℹ️ اطلاعات آهنگ")
            .setMessage(info)
            .setPositiveButton("باشه", null)
            .show();
    }
    
    private String formatTime(int milliseconds) {
        int totalSeconds = milliseconds / 1000;
        int seconds = totalSeconds % 60;
        int minutes = totalSeconds / 60;
        int hours = minutes / 60;
        minutes %= 60;
        
        if (hours > 0) {
            return String.format("%d:%02d:%02d", hours, minutes, seconds);
        } else {
            return String.format("%d:%02d", minutes, seconds);
        }
    }
    
    private void saveQueue() {
        if (!isServiceBound || musicService == null) return;
        
        String queueState = musicService.saveQueueState();
        if (queueState != null && !queueState.isEmpty()) {
            // ذخیره در SharedPreferences
            getSharedPreferences("queue_prefs", MODE_PRIVATE)
                .edit()
                .putString("saved_queue", queueState)
                .apply();
            
            Toast.makeText(this, "صف ذخیره شد", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "صف خالی است یا خطایی رخ داد", Toast.LENGTH_SHORT).show();
        }
    }
    
    private void loadSavedQueue() {
        if (!isServiceBound || musicService == null) return;
        
        final String savedQueue = getSharedPreferences("queue_prefs", MODE_PRIVATE)
            .getString("saved_queue", null);
        
        if (savedQueue != null && !savedQueue.isEmpty()) {
            new AlertDialog.Builder(this)
                .setTitle("بارگذاری صف ذخیره شده")
                .setMessage("آیا می‌خواهید صف ذخیره شده را بارگذاری کنید؟\n(صف فعلی پاک می‌شود)")
                .setPositiveButton("بله", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        boolean success = musicService.loadQueueState(savedQueue);
                        if (success) {
                            Toast.makeText(QueueActivity.this, "صف بارگذاری شد", Toast.LENGTH_SHORT).show();
                            loadQueue();
                        } else {
                            Toast.makeText(QueueActivity.this, "خطا در بارگذاری صف", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("خیر", null)
                .show();
        } else {
            Toast.makeText(this, "صف ذخیره‌شده‌ای وجود ندارد", Toast.LENGTH_SHORT).show();
        }
    }
    
    @Override
    protected void onResume() {
        super.onResume();
        if (isServiceBound) {
            loadQueue();
        }
    }
    
    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (isServiceBound) {
            unbindService(serviceConnection);
            isServiceBound = false;
        }
    }
}