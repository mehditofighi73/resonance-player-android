package com.resonance.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AlphaAnimation;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.TextView;
import java.util.ArrayList;

/**
 * نسخه حرفه‌ای آداپتور آهنگ‌ها با پشتیبانی از کش با کیفیت بالا
 * بازنویسی شده برای حداکثر کارایی در اسکرول و مدیریت حافظه
 */
public class HighQualitySongAdapter extends ArrayAdapter<SongItem> {
    
    private Context context;
    private ArrayList<SongItem> songs;
    private LayoutInflater inflater;
    private HighQualityAlbumArtCache albumArtCache;
    
    private static final int FADE_DURATION = 400;

    public void clearCache() {
        if (albumArtCache != null) {
            albumArtCache.clearCaches();
        }
    } // میلی‌ثانیه برای انیمیشن

    static class ViewHolder {
        ImageView imgItemIcon;
        TextView txtItemTitle;
        TextView txtItemArtist;
        TextView txtItemDuration;
        String currentPath; // برای جلوگیری از نمایش اشتباه تصویر در اسکرول سریع
    }
    
    public HighQualitySongAdapter(Context context, ArrayList<SongItem> songs) {
        super(context, 0, songs);
        this.context = context;
        this.songs = songs;
        this.inflater = LayoutInflater.from(context);
        this.albumArtCache = HighQualityAlbumArtCache.getInstance(context);
        
        // پیش‌بارگذاری تصاویر در پس‌زمینه
        if (songs != null && !songs.isEmpty()) {
            albumArtCache.preloadThumbnails(songs);
        }
    }
    
    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        final ViewHolder holder;
        
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.song_item_layout, parent, false);
            holder = new ViewHolder();
            holder.imgItemIcon = (ImageView) convertView.findViewById(R.id.imgItemIcon);
            holder.txtItemTitle = (TextView) convertView.findViewById(R.id.txtItemTitle);
            holder.txtItemArtist = (TextView) convertView.findViewById(R.id.txtItemArtist);
            holder.txtItemDuration = (TextView) convertView.findViewById(R.id.txtItemDuration);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }
        
        final SongItem song = getItem(position);
        if (song == null) return convertView;

        // تنظیم متون
        holder.txtItemTitle.setText(song.title);
        holder.txtItemArtist.setText(song.artist);
        holder.txtItemDuration.setText(song.getFormattedDuration());
        holder.currentPath = song.path;

        // مدیریت لودینگ تصویر آلبوم
        loadThumbnail(holder, song.path);
        
        return convertView;
    }
    
    private void loadThumbnail(final ViewHolder holder, final String path) {
        // ابتدا تصویر پیش‌فرض را قرار بده
        holder.imgItemIcon.setImageResource(android.R.drawable.ic_media_play);
        
        // بررسی کش حافظه (بسیار سریع)
        Bitmap cachedThumb = albumArtCache.getThumbnail(path);
        
        if (cachedThumb != null) {
            holder.imgItemIcon.setImageBitmap(cachedThumb);
        } else {
            // بارگذاری آسنکرون از دیسک یا فایل اصلی
            albumArtCache.loadThumbnailAsync(path, new HighQualityAlbumArtCache.AlbumArtListener() {
                @Override
                public void onAlbumArtLoaded(String loadedPath, Bitmap bitmap, boolean isThumbnail) {
                    // بررسی اینکه آیا این ViewHolder هنوز متعلق به همین آهنگ است؟
                    if (path != null && path.equals(loadedPath) && path.equals(holder.currentPath) && bitmap != null) {
                        holder.imgItemIcon.setImageBitmap(bitmap);
                        animateFadeIn(holder.imgItemIcon);
                    }
                }
                
                @Override
                public void onAlbumArtError(String loadedPath, String error) {
                    if (path != null && path.equals(loadedPath) && path.equals(holder.currentPath)) {
                        holder.imgItemIcon.setImageResource(android.R.drawable.ic_media_play);
                    }
                }
            });
        }
    }

    private void animateFadeIn(View view) {
        AlphaAnimation fadeIn = new AlphaAnimation(0.2f, 1.0f);
        fadeIn.setDuration(FADE_DURATION);
        view.startAnimation(fadeIn);
    }
    
    public void updateSongs(ArrayList<SongItem> newSongs) {
        this.songs = newSongs;
        notifyDataSetChanged();
        if (newSongs != null && !newSongs.isEmpty()) {
            albumArtCache.preloadThumbnails(newSongs);
        }
    }

    /**
     * متد کمکی برای لود کردن کاور بزرگ در اکتیویتی پخش
     * مستقیماً از پتانسیل کش استفاده می‌کند
     */
    public void loadFullQualityCover(final String path, final ImageView imageView) {
        if (path == null || imageView == null) return;

        // شناسهٔ آهنگ درخواستی را روی View نگه می‌داریم تا پاسخ دیرهنگام قبلی اعمال نشود.
        imageView.setTag(path);

        Bitmap cachedFull = albumArtCache.getFullQuality(path);
        if (cachedFull != null) {
            imageView.setImageBitmap(cachedFull);
        } else {
            imageView.setImageResource(android.R.drawable.ic_media_play);
            albumArtCache.loadFullQualityAsync(path, new HighQualityAlbumArtCache.AlbumArtListener() {
                @Override
                public void onAlbumArtLoaded(String loadedPath, Bitmap bitmap, boolean isThumbnail) {
                    if (!isThumbnail && bitmap != null
                            && path.equals(loadedPath)
                            && path.equals(imageView.getTag())) {
                        imageView.setImageBitmap(bitmap);
                        animateFadeIn(imageView);
                    }
                }
                @Override
                public void onAlbumArtError(String loadedPath, String error) {}
            });
        }
    }
}