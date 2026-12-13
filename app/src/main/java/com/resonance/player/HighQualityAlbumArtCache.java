package com.resonance.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.os.AsyncTask;
import android.os.Environment;
import android.util.LruCache;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

public class HighQualityAlbumArtCache {
    private static final String TAG = "HQAlbumArtCache";
    private static HighQualityAlbumArtCache instance;
    
    // دو کش جداگانه: یکی برای تصاویر کوچک، یکی برای تصاویر اصلی
    private LruCache<String, Bitmap> thumbnailCache;
    private LruCache<String, Bitmap> fullQualityCache;
    
    private Context context;
    private File thumbnailCacheDir;
    private File fullQualityCacheDir;
    
    private static final int THUMBNAIL_CACHE_SIZE = 5 * 1024 * 1024; // 5MB
    private static final int FULL_QUALITY_CACHE_SIZE = 20 * 1024 * 1024; // 20MB
    private static final int THUMBNAIL_SIZE = 60;
    private static final int FULL_QUALITY_SIZE = 300;
    
    // برای پیگیری وضعیت بارگذاری
    private Map<String, LoadRequest> loadRequests;
    
    public interface AlbumArtListener {
        void onAlbumArtLoaded(String path, Bitmap bitmap, boolean isThumbnail);
        void onAlbumArtError(String path, String error);
    }
    
    private class LoadRequest {
        String path;
        boolean loadThumbnail;
        ArrayList<AlbumArtListener> listeners = new ArrayList<>();
        int requestId;
    }
    
    private HighQualityAlbumArtCache(Context context) {
        this.context = context.getApplicationContext();
        initCaches();
        initCacheDirs();
        loadRequests = new HashMap<>();
    }
    
    public static synchronized HighQualityAlbumArtCache getInstance(Context context) {
        if (instance == null) {
            instance = new HighQualityAlbumArtCache(context);
        }
        return instance;
    }
    
    private void initCaches() {
        // کش تصاویر کوچک
        thumbnailCache = new LruCache<String, Bitmap>(THUMBNAIL_CACHE_SIZE) {
            @Override
            protected int sizeOf(String key, Bitmap bitmap) {
                return bitmap.getByteCount();
            }
        };
        
        // کش تصاویر اصلی با کیفیت
        fullQualityCache = new LruCache<String, Bitmap>(FULL_QUALITY_CACHE_SIZE) {
            @Override
            protected int sizeOf(String key, Bitmap bitmap) {
                return bitmap.getByteCount();
            }
        };
    }
    
    private void initCacheDirs() {
        try {
            String state = Environment.getExternalStorageState();
            
            if (Environment.MEDIA_MOUNTED.equals(state)) {
                thumbnailCacheDir = new File(context.getExternalCacheDir(), "album_thumbs");
                fullQualityCacheDir = new File(context.getExternalCacheDir(), "album_full");
            } else {
                thumbnailCacheDir = new File(context.getCacheDir(), "album_thumbs");
                fullQualityCacheDir = new File(context.getCacheDir(), "album_full");
            }
            
            if (!thumbnailCacheDir.exists()) thumbnailCacheDir.mkdirs();
            if (!fullQualityCacheDir.exists()) fullQualityCacheDir.mkdirs();
            
        } catch (Exception e) {
            thumbnailCacheDir = new File(context.getCacheDir(), "album_thumbs");
            fullQualityCacheDir = new File(context.getCacheDir(), "album_full");
            if (!thumbnailCacheDir.exists()) thumbnailCacheDir.mkdirs();
            if (!fullQualityCacheDir.exists()) fullQualityCacheDir.mkdirs();
        }
    }
    
    private String generateKey(String path) {
        if (path == null) return "default";
        
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            digest.update(path.getBytes());
            byte[] hashBytes = digest.digest();
            
            StringBuilder hexString = new StringBuilder();
            for (byte b : hashBytes) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
            
        } catch (NoSuchAlgorithmException e) {
            return String.valueOf(path.hashCode());
        }
    }
    
    // ========== PUBLIC METHODS ==========
    
    /**
     * دریافت تصویر کوچک برای لیست (60x60)
     */
    public Bitmap getThumbnail(String path) {
        return getAlbumArt(path, THUMBNAIL_SIZE, THUMBNAIL_SIZE, true);
    }
    
    /**
     * دریافت تصویر اصلی با کیفیت بالا (300x300)
     */
    public Bitmap getFullQuality(String path) {
        return getAlbumArt(path, FULL_QUALITY_SIZE, FULL_QUALITY_SIZE, false);
    }
    
    /**
     * دریافت تصویر اصلی بدون تغییر سایز (کیفیت اصلی)
     */
    public Bitmap getOriginalQuality(String path) {
        String key = generateKey(path);
        
        // اول از کش بررسی کن
        Bitmap bitmap = fullQualityCache.get(key + "_original");
        if (bitmap != null) {
            return bitmap;
        }
        
        // از دیسک بررسی کن
        bitmap = getFromDiskCache(fullQualityCacheDir, key + "_original");
        if (bitmap != null) {
            fullQualityCache.put(key + "_original", bitmap);
            return bitmap;
        }
        
        // اگر در کش نبود، از مدیا استور بارگذاری کن
        loadOriginalAsync(path);
        return null;
    }
    
    /**
     * بارگذاری تصویر کوچک (برای لیست)
     */
    public void loadThumbnailAsync(String path, AlbumArtListener listener) {
        loadAlbumArtAsync(path, THUMBNAIL_SIZE, THUMBNAIL_SIZE, true, listener);
    }
    
    /**
     * بارگذاری تصویر اصلی (برای کاور بزرگ)
     */
    public void loadFullQualityAsync(String path, AlbumArtListener listener) {
        loadAlbumArtAsync(path, FULL_QUALITY_SIZE, FULL_QUALITY_SIZE, false, listener);
    }
    
    /**
     * بارگذاری تصویر اصلی با کیفیت اورجینال
     */
    public void loadOriginalAsync(String path) {
        new OriginalQualityLoader().execute(path);
    }
    
    // ========== PRIVATE METHODS ==========
    
    private Bitmap getAlbumArt(String path, int width, int height, boolean isThumbnail) {
        if (path == null || path.isEmpty()) {
            return createDefaultAlbumArt(width, height);
        }
        
        String key = generateKey(path);
        String cacheKey = key + (isThumbnail ? "_thumb" : "_full");
        
        LruCache<String, Bitmap> targetCache = isThumbnail ? thumbnailCache : fullQualityCache;
        File cacheDir = isThumbnail ? thumbnailCacheDir : fullQualityCacheDir;
        
        // 1. بررسی کش حافظه
        Bitmap bitmap = targetCache.get(cacheKey);
        if (bitmap != null) {
            return bitmap;
        }
        
        // 2. بررسی کش دیسک
        bitmap = getFromDiskCache(cacheDir, cacheKey);
        if (bitmap != null) {
            targetCache.put(cacheKey, bitmap);
            return bitmap;
        }
        
        // 3. اگر موجود نبود، null برگردان (بارگذاری async انجام شود)
        return null;
    }
    
    private void loadAlbumArtAsync(String path, int width, int height, boolean isThumbnail, AlbumArtListener listener) {
        if (path == null || path.isEmpty()) {
            if (listener != null) listener.onAlbumArtError(path, "مسیر آهنگ نامعتبر است");
            return;
        }

        String key = generateKey(path);
        final String cacheKey = key + (isThumbnail ? "_thumb" : "_full");
        final LoadRequest request;

        synchronized (loadRequests) {
            LoadRequest pending = loadRequests.get(cacheKey);
            if (pending != null) {
                // درخواست هم‌زمان برای یک کاور نباید listener جدید را از دست بدهد.
                if (listener != null && !pending.listeners.contains(listener)) {
                    pending.listeners.add(listener);
                }
                return;
            }

            request = new LoadRequest();
            request.path = path;
            request.loadThumbnail = isThumbnail;
            request.requestId = (cacheKey + "_" + System.currentTimeMillis()).hashCode();
            if (listener != null) request.listeners.add(listener);
            loadRequests.put(cacheKey, request);
        }

        new AlbumArtLoader(request).execute();
    }
    
    private Bitmap createDefaultAlbumArt(int width, int height) {
        try {
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
            android.graphics.Paint paint = new android.graphics.Paint();
            
            // گرادیان زیبا برای کاور پیش‌فرض
            android.graphics.Shader shader = new android.graphics.LinearGradient(
                0, 0, width, height,
                new int[] {0xFF1E3C72, 0xFF2A5298},
                null, android.graphics.Shader.TileMode.CLAMP
            );
            paint.setShader(shader);
            canvas.drawRect(0, 0, width, height, paint);
            
            // آیکون موزیک
            paint.setShader(null);
            paint.setColor(0x80FFFFFF);
            paint.setTextSize(width / 3);
            paint.setTextAlign(android.graphics.Paint.Align.CENTER);
            paint.setTypeface(android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL));
            
            android.graphics.Rect bounds = new android.graphics.Rect();
            paint.getTextBounds("♪", 0, 1, bounds);
            canvas.drawText("♪", width / 2, height / 2 + bounds.height() / 2, paint);
            
            return bitmap;
            
        } catch (Exception e) {
            return null;
        }
    }
    
    private Bitmap getFromDiskCache(File cacheDir, String key) {
        File file = new File(cacheDir, key + ".jpg");
        
        if (!file.exists()) {
            return null;
        }
        
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(file);
            return BitmapFactory.decodeStream(fis);
        } catch (Exception e) {
            return null;
        } finally {
            if (fis != null) {
                try {
                    fis.close();
                } catch (IOException e) {
                    // ignore
                }
            }
        }
    }
    
    private void saveToDiskCache(File cacheDir, String key, Bitmap bitmap) {
        if (key == null || bitmap == null) return;
        
        File file = new File(cacheDir, key + ".jpg");
        FileOutputStream fos = null;
        
        try {
            fos = new FileOutputStream(file);
            
            // برای تصاویر کوچک کیفیت پایین‌تر
            int quality = key.contains("_thumb") ? 70 : 90;
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, fos);
            fos.flush();
            
        } catch (Exception e) {
            // ignore
        } finally {
            if (fos != null) {
                try {
                    fos.close();
                } catch (IOException e) {
                    // ignore
                }
            }
        }
    }
    
    private Bitmap loadAlbumArtFromMediaStore(String path, int targetWidth, int targetHeight, boolean keepOriginal) {
        try {
            MediaMetadataRetriever mmr = new MediaMetadataRetriever();
            mmr.setDataSource(path);
            
            byte[] artBytes = mmr.getEmbeddedPicture();
            mmr.release();
            
            if (artBytes != null) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                
                if (keepOriginal) {
                    // کیفیت اصلی بدون تغییر
                    return BitmapFactory.decodeByteArray(artBytes, 0, artBytes.length);
                } else {
                    // بهینه‌سازی برای سایز مورد نظر
                    options.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(artBytes, 0, artBytes.length, options);
                    
                    // محاسبه نسبت نمونه‌برداری
                    options.inSampleSize = calculateInSampleSize(options, targetWidth, targetHeight);
                    options.inJustDecodeBounds = false;
                    
                    // برای تصاویر اصلی از کیفیت بهتر استفاده کن
                    if (targetWidth >= FULL_QUALITY_SIZE) {
                        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
                    } else {
                        options.inPreferredConfig = Bitmap.Config.RGB_565;
                    }
                    
                    Bitmap bitmap = BitmapFactory.decodeByteArray(artBytes, 0, artBytes.length, options);
                    
                    // فقط اگر خیلی بزرگ است، resize کن
                    if (bitmap != null && (bitmap.getWidth() > targetWidth * 1.5 || bitmap.getHeight() > targetHeight * 1.5)) {
                        Bitmap resized = Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true);
                        if (resized != bitmap) {
                            bitmap.recycle();
                        }
                        return resized;
                    }
                    
                    return bitmap;
                }
            }
        } catch (Exception e) {
            android.util.Log.e(TAG, "خطا در بارگذاری آلبوم آرت: " + e.getMessage());
        }
        
        return null;
    }
    
    private int calculateInSampleSize(BitmapFactory.Options options, int reqWidth, int reqHeight) {
        final int height = options.outHeight;
        final int width = options.outWidth;
        int inSampleSize = 1;
        
        if (height > reqHeight || width > reqWidth) {
            final int halfHeight = height / 2;
            final int halfWidth = width / 2;
            
            while ((halfHeight / inSampleSize) >= reqHeight
                    && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2;
            }
        }
        
        return inSampleSize;
    }
    
    // ========== ASYNC LOADERS ==========
    
    private class AlbumArtLoader extends AsyncTask<Void, Void, Bitmap> {
        private LoadRequest request;
        private long startTime;
        
        AlbumArtLoader(LoadRequest request) {
            this.request = request;
        }
        
        @Override
        protected void onPreExecute() {
            startTime = System.currentTimeMillis();
        }
        
        @Override
        protected Bitmap doInBackground(Void... params) {
            try {
                // بارگذاری از مدیا استور
                Bitmap bitmap = loadAlbumArtFromMediaStore(
                    request.path, 
                    request.loadThumbnail ? THUMBNAIL_SIZE : FULL_QUALITY_SIZE,
                    request.loadThumbnail ? THUMBNAIL_SIZE : FULL_QUALITY_SIZE,
                    false
                );
                
                if (bitmap == null) {
                    // اگر تصویری نبود، یک تصویر پیش‌فرض بساز
                    return createDefaultAlbumArt(
                        request.loadThumbnail ? THUMBNAIL_SIZE : FULL_QUALITY_SIZE,
                        request.loadThumbnail ? THUMBNAIL_SIZE : FULL_QUALITY_SIZE
                    );
                }
                
                return bitmap;
                
            } catch (Exception e) {
                return null;
            }
        }
        
        @Override
        protected void onPostExecute(Bitmap bitmap) {
            String key = generateKey(request.path);
            String cacheKey = key + (request.loadThumbnail ? "_thumb" : "_full");

            if (bitmap != null) {
                LruCache<String, Bitmap> targetCache = request.loadThumbnail ? thumbnailCache : fullQualityCache;
                File cacheDir = request.loadThumbnail ? thumbnailCacheDir : fullQualityCacheDir;
                targetCache.put(cacheKey, bitmap);
                saveToDiskCache(cacheDir, cacheKey, bitmap);
            }

            ArrayList<AlbumArtListener> callbacks;
            synchronized (loadRequests) {
                if (loadRequests.get(cacheKey) == request) {
                    loadRequests.remove(cacheKey);
                }
                callbacks = new ArrayList<>(request.listeners);
            }

            // تمام درخواست‌کننده‌های منتظر، نتیجهٔ همین بارگذاری را دریافت می‌کنند.
            for (AlbumArtListener callback : callbacks) {
                try {
                    if (bitmap != null) {
                        callback.onAlbumArtLoaded(request.path, bitmap, request.loadThumbnail);
                    } else {
                        callback.onAlbumArtError(request.path, "خطا در بارگذاری تصویر");
                    }
                } catch (Exception callbackError) {
                    android.util.Log.e(TAG, "خطا در callback کاور", callbackError);
                }
            }

            long duration = System.currentTimeMillis() - startTime;
            android.util.Log.d(TAG, "تصویر " + (request.loadThumbnail ? "کوچک" : "اصلی") +
                " بارگذاری شد در " + duration + "ms");
        }
    }
    
    private class OriginalQualityLoader extends AsyncTask<String, Void, Bitmap> {
        @Override
        protected Bitmap doInBackground(String... params) {
            String path = params[0];
            if (path == null) return null;
            
            try {
                Bitmap bitmap = loadAlbumArtFromMediaStore(path, 0, 0, true);
                
                if (bitmap != null) {
                    String key = generateKey(path);
                    
                    // ذخیره در کش
                    fullQualityCache.put(key + "_original", bitmap);
                    saveToDiskCache(fullQualityCacheDir, key + "_original", bitmap);
                }
                
                return bitmap;
                
            } catch (Exception e) {
                return null;
            }
        }
    }
    
    // ========== UTILITY METHODS ==========
    
    public void preloadThumbnails(final java.util.List<SongItem> songs) {
        if (songs == null || songs.isEmpty()) return;
        
        new AsyncTask<Void, Void, Void>() {
            @Override
            protected Void doInBackground(Void... params) {
                int count = Math.min(songs.size(), 30); // فقط 30 تا اول
                for (int i = 0; i < count; i++) {
                    SongItem song = songs.get(i);
                    if (song != null && song.path != null) {
                        getThumbnail(song.path);
                    }
                }
                return null;
            }
        }.execute();
    }
    
    public void clearCaches() {
        thumbnailCache.evictAll();
        fullQualityCache.evictAll();
        loadRequests.clear();
        
        // پاک کردن فایل‌های کش
        deleteCacheDir(thumbnailCacheDir);
        deleteCacheDir(fullQualityCacheDir);
        
        android.util.Log.i(TAG, "تمام کش‌ها پاک شدند");
    }
    
    private void deleteCacheDir(File dir) {
        if (dir != null && dir.exists()) {
            File[] files = dir.listFiles();
            if (files != null) {
                for (File file : files) {
                    file.delete();
                }
            }
        }
    }
    
    public String getCacheStats() {
        int thumbCount = thumbnailCache.snapshot().size();
        int thumbSize = thumbnailCache.size();
        int fullCount = fullQualityCache.snapshot().size();
        int fullSize = fullQualityCache.size();
        
        return String.format(
            "📊 آمار کش:\n\n" +
            "تصاویر کوچک: %d تصویر (%.1fKB)\n" +
            "تصاویر اصلی: %d تصویر (%.1fKB)\n" +
            "در حال بارگذاری: %d تصویر",
            thumbCount, thumbSize / 1024.0,
            fullCount, fullSize / 1024.0,
            loadRequests.size()
        );
    }
}