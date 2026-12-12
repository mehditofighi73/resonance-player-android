package com.resonance.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

public class SleepTimerActivity extends Activity {

    private TextView txtTimerStatus;
    private Button btn15min, btn30min, btn60min, btnCustom, btnEndOfSong, btnCancelTimer, btnBack;

    private Handler timerHandler;
    private Runnable timerRunnable;
    private long sleepTime = 0L;
    private boolean isTimerActive = false;
    private boolean isEndOfSongTimer = false;

    private MusicService musicService;
    private boolean isServiceBound = false;

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            MusicService.MusicBinder musicBinder = (MusicService.MusicBinder) binder;
            musicService = musicBinder.getService();
            isServiceBound = true;

            long remaining = musicService.getSleepTimerRemainingMs();
            if (remaining > 0L) {
                sleepTime = System.currentTimeMillis() + remaining;
                isTimerActive = true;
                isEndOfSongTimer = false;
                btnCancelTimer.setVisibility(View.VISIBLE);
                startUiCountdown();
            } else if (musicService.isStopAfterCurrentSong()) {
                isTimerActive = true;
                isEndOfSongTimer = true;
                btnCancelTimer.setVisibility(View.VISIBLE);
                updateTimerStatus();
            } else {
                updateTimerStatus();
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            musicService = null;
            isServiceBound = false;
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sleep_timer);

        timerHandler = new Handler();
        initViews();
        setupButtons();

        bindService(new Intent(this, MusicService.class), serviceConnection, Context.BIND_AUTO_CREATE);
    }

    @Override
    protected void onDestroy() {
        if (timerHandler != null && timerRunnable != null) {
            timerHandler.removeCallbacks(timerRunnable);
        }
        if (isServiceBound) {
            unbindService(serviceConnection);
            isServiceBound = false;
        }
        // The actual deadline lives in MusicService and survives this screen being closed.
        super.onDestroy();
    }

    private void initViews() {
        txtTimerStatus = (TextView) findViewById(R.id.txtTimerStatus);
        btn15min = (Button) findViewById(R.id.btn15min);
        btn30min = (Button) findViewById(R.id.btn30min);
        btn60min = (Button) findViewById(R.id.btn60min);
        btnCustom = (Button) findViewById(R.id.btnCustom);
        btnEndOfSong = (Button) findViewById(R.id.btnEndOfSong);
        btnCancelTimer = (Button) findViewById(R.id.btnCancelTimer);
        btnBack = (Button) findViewById(R.id.btnBack);
        btnCancelTimer.setVisibility(View.GONE);
        txtTimerStatus.setText("Sleep Timer غیرفعال است");
    }

    private void setupButtons() {
        btn15min.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setSleepTimer(15L * 60L * 1000L);
            }
        });

        btn30min.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setSleepTimer(30L * 60L * 1000L);
            }
        });

        btn60min.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setSleepTimer(60L * 60L * 1000L);
            }
        });

        btnCustom.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showCustomTimeDialog();
            }
        });

        btnEndOfSong.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setEndOfSongTimer();
            }
        });

        btnCancelTimer.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cancelSleepTimer();
            }
        });

        btnBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
    }

    private void setSleepTimer(long milliseconds) {
        if (musicService == null) {
            Toast.makeText(this, "سرویس پخش هنوز آماده نیست؛ دوباره تلاش کنید.", Toast.LENGTH_SHORT).show();
            return;
        }

        musicService.setSleepTimer(milliseconds);
        sleepTime = System.currentTimeMillis() + milliseconds;
        isTimerActive = true;
        isEndOfSongTimer = false;
        btnCancelTimer.setVisibility(View.VISIBLE);
        startUiCountdown();
        Toast.makeText(this, "Sleep Timer تنظیم شد", Toast.LENGTH_SHORT).show();
    }

    private void startUiCountdown() {
        if (timerHandler == null) return;
        if (timerRunnable != null) timerHandler.removeCallbacks(timerRunnable);

        timerRunnable = new Runnable() {
            @Override
            public void run() {
                if (!isTimerActive || isEndOfSongTimer) return;

                long remaining = sleepTime - System.currentTimeMillis();
                if (remaining <= 0L) {
                    isTimerActive = false;
                    timerRunnable = null;
                    btnCancelTimer.setVisibility(View.GONE);
                    txtTimerStatus.setText("زمان به پایان رسید؛ پخش متوقف شد.");
                    return;
                }

                updateTimerStatus();
                timerHandler.postDelayed(this, 1000L);
            }
        };

        updateTimerStatus();
        timerHandler.post(timerRunnable);
    }

    private void setEndOfSongTimer() {
        if (musicService == null || musicService.getCurrentSong() == null) {
            Toast.makeText(this, "ابتدا یک آهنگ را پخش کنید.", Toast.LENGTH_SHORT).show();
            return;
        }

        musicService.setStopAfterCurrentSong(true);
        isTimerActive = true;
        isEndOfSongTimer = true;
        if (timerRunnable != null) timerHandler.removeCallbacks(timerRunnable);
        timerRunnable = null;
        btnCancelTimer.setVisibility(View.VISIBLE);
        updateTimerStatus();
        Toast.makeText(this, "پخش پس از پایان آهنگ فعلی متوقف می‌شود.", Toast.LENGTH_SHORT).show();
    }

    private void showCustomTimeDialog() {
        final CharSequence[] times = {"5 دقیقه", "10 دقیقه", "20 دقیقه", "45 دقیقه", "90 دقیقه", "120 دقیقه"};

        new AlertDialog.Builder(this)
                .setTitle("انتخاب زمان دلخواه")
                .setItems(times, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        long minutes = 0L;
                        switch (which) {
                            case 0: minutes = 5L; break;
                            case 1: minutes = 10L; break;
                            case 2: minutes = 20L; break;
                            case 3: minutes = 45L; break;
                            case 4: minutes = 90L; break;
                            case 5: minutes = 120L; break;
                        }
                        setSleepTimer(minutes * 60L * 1000L);
                    }
                })
                .setNegativeButton("لغو", null)
                .show();
    }

    private void cancelSleepTimer() {
        if (timerHandler != null && timerRunnable != null) {
            timerHandler.removeCallbacks(timerRunnable);
        }
        if (musicService != null) {
            musicService.cancelSleepTimer();
            musicService.setStopAfterCurrentSong(false);
        }

        timerRunnable = null;
        isTimerActive = false;
        isEndOfSongTimer = false;
        sleepTime = 0L;
        btnCancelTimer.setVisibility(View.GONE);
        txtTimerStatus.setText("Sleep Timer غیرفعال است");
        Toast.makeText(this, "Sleep Timer لغو شد", Toast.LENGTH_SHORT).show();
    }

    private void updateTimerStatus() {
        if (txtTimerStatus == null) return;
        if (!isTimerActive) {
            txtTimerStatus.setText("Sleep Timer غیرفعال است");
            return;
        }
        if (isEndOfSongTimer) {
            txtTimerStatus.setText("پخش پس از پایان آهنگ فعلی متوقف می‌شود.");
            return;
        }

        long remaining = Math.max(0L, sleepTime - System.currentTimeMillis());
        long seconds = remaining / 1000L;
        long minutes = seconds / 60L;
        long hours = minutes / 60L;
        seconds %= 60L;
        minutes %= 60L;

        String status = hours > 0L
                ? String.format("Sleep Timer فعال: %d:%02d:%02d باقی مانده", hours, minutes, seconds)
                : String.format("Sleep Timer فعال: %d:%02d باقی مانده", minutes, seconds);
        txtTimerStatus.setText(status);
    }
}
