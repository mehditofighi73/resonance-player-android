package com.resonance.player;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Compact, service-backed mini player shared by library and queue screens.
 * It only controls the existing MusicService; it does not own playback state.
 */
public class MiniPlayerBar extends LinearLayout {
    private final Context appContext;
    private final ImageView coverView;
    private final TextView titleView;
    private final TextView artistView;
    private final ImageButton playButton;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MusicService musicService;
    private boolean bound;
    private boolean attached;

    private final Runnable refreshTask = new Runnable() {
        @Override public void run() {
            refresh();
            if (attached) handler.postDelayed(this, 1000);
        }
    };

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            musicService = ((MusicService.MusicBinder) binder).getService();
            refresh();
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            musicService = null;
            refresh();
        }
    };

    public MiniPlayerBar(Context context) {
        this(context, null);
    }

    public MiniPlayerBar(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public MiniPlayerBar(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        appContext = context.getApplicationContext();
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        int horizontal = dp(12);
        setPadding(horizontal, dp(9), horizontal, dp(9));
        GradientDrawable panel = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.rgb(31, 29, 49), Color.rgb(20, 20, 28)});
        panel.setCornerRadius(dp(18));
        panel.setStroke(dp(1), Color.argb(38, 255, 255, 255));
        setBackground(panel);
        setElevation(dp(3));
        setClickable(true);
        setFocusable(true);
        setContentDescription("مینی‌پلیر؛ لمس برای بازگشت به پخش‌کننده");

        coverView = new ImageView(context);
        GradientDrawable coverShape = new GradientDrawable();
        coverShape.setShape(GradientDrawable.OVAL);
        coverShape.setColor(Color.rgb(42, 37, 73));
        coverShape.setStroke(dp(1), Color.rgb(61, 225, 255));
        coverView.setBackground(coverShape);
        coverView.setClipToOutline(true);
        coverView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverView.setImageResource(android.R.drawable.ic_media_play);
        addView(coverView, new LayoutParams(dp(42), dp(42)));

        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(VERTICAL);
        labels.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams labelsParams = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        labelsParams.setMargins(dp(10), 0, dp(8), 0);
        addView(labels, labelsParams);

        titleView = new TextView(context);
        titleView.setText("در حال حاضر آهنگی پخش نمی‌شود");
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(13);
        titleView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        titleView.setSingleLine(true);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        labels.addView(titleView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        artistView = new TextView(context);
        artistView.setText("برای بازگشت به پخش‌کننده لمس کنید");
        artistView.setTextColor(Color.rgb(157, 169, 193));
        artistView.setTextSize(10);
        artistView.setSingleLine(true);
        artistView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        labels.addView(artistView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        playButton = new ImageButton(context);
        GradientDrawable playBg = new GradientDrawable();
        playBg.setShape(GradientDrawable.OVAL);
        playBg.setColor(Color.rgb(124, 92, 255));
        playButton.setBackground(playBg);
        playButton.setImageResource(android.R.drawable.ic_media_play);
        playButton.setColorFilter(Color.WHITE);
        playButton.setContentDescription("پخش یا توقف");
        addView(playButton, new LayoutParams(dp(40), dp(40)));

        setOnClickListener(new OnClickListener() {
            @Override public void onClick(View view) {
                Intent intent = new Intent(getContext(), MainActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                getContext().startActivity(intent);
            }
        });
        playButton.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View view) {
                if (musicService == null || musicService.getCurrentSong() == null) return;
                musicService.togglePlay();
                refresh();
            }
        });
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        try {
            Intent serviceIntent = new Intent(getContext(), MusicService.class);
            getContext().startService(serviceIntent);
            bound = getContext().bindService(serviceIntent, serviceConnection, Context.BIND_AUTO_CREATE);
        } catch (Exception ignored) {
            bound = false;
        }
        handler.removeCallbacks(refreshTask);
        handler.post(refreshTask);
    }

    @Override protected void onDetachedFromWindow() {
        attached = false;
        handler.removeCallbacks(refreshTask);
        if (bound) {
            try { getContext().unbindService(serviceConnection); } catch (Exception ignored) { }
            bound = false;
        }
        musicService = null;
        super.onDetachedFromWindow();
    }

    private void refresh() {
        if (musicService == null) {
            playButton.setImageResource(android.R.drawable.ic_media_play);
            return;
        }
        SongItem song = musicService.getCurrentSong();
        if (song == null) {
            titleView.setText("در حال حاضر آهنگی پخش نمی‌شود");
            artistView.setText("برای بازگشت به پخش‌کننده لمس کنید");
            coverView.setImageResource(android.R.drawable.ic_media_play);
            playButton.setImageResource(android.R.drawable.ic_media_play);
            return;
        }
        titleView.setText(song.title == null ? "بدون عنوان" : song.title);
        artistView.setText(song.artist == null ? "هنرمند نامشخص" : song.artist);
        Bitmap artwork = musicService.getCurrentAlbumArt();
        if (artwork != null) coverView.setImageBitmap(artwork);
        else coverView.setImageResource(android.R.drawable.ic_media_play);
        playButton.setImageResource(musicService.isPlaying()
                ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
    }
}
