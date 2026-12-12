package com.resonance.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.AsyncTask;
import android.os.Environment;
import android.util.LruCache;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public class AlbumArtCache {
    private static final String TAG = "AlbumArtCache";
    
    private static AlbumArtCache instance;
    private LruCache<String, Bitmap> memoryCache;
    private Context context;
    private File diskCacheDir;
    private Bitmap defaultAlbumArt;
    
    private static final int MEMORY_CACHE_SIZE = 10 * 1024 * 1024;
    private static final int DISK_CACHE_SIZE = 50 * 1024 * 1024;
    private static final int MAX_IMAGE_WIDTH = 300;
    private static final int MAX_IMAGE_HEIGHT = 300;
    private static final Bitmap.CompressFormat COMPRESS_FORMAT = Bitmap.CompressFormat.JPEG;
    private static final int COMPRESS_QUALITY = 80;
    
    private AlbumArtCache(Context context) {
        this.context = context.getApplicationContext();
        initMemoryCache();
        initDiskCache();
        initDefaultAlbumArt();
    }
    
    public static synchronized AlbumArtCache getInstance(Context context) {
        if (instance == null) {
            instance = new AlbumArtCache(context);
        }
        return instance;
    }
    
    private void initMemoryCache() {
        memoryCache = new LruCache<String, Bitmap>(MEMORY_CACHE_SIZE) {
            @Override
            protected int sizeOf(String key, Bitmap bitmap) {
                return bitmap.getByteCount();
            }
        };
    }
    
    private void initDiskCache() {
        try {
            String state = Environment.getExternalStorageState();
            if (Environment.MEDIA_MOUNTED.equals(state)) {
                diskCacheDir = new File(context.getExternalCacheDir(), "album_art");
            } else {
                diskCacheDir = new File(context.getCacheDir(), "album_art");
            }
            
            if (!diskCacheDir.exists()) {
                diskCacheDir.mkdirs();
            }
            
            new Thread(new Runnable() {
                @Override
                public void run() {
                    cleanupDiskCache();
                }
            }).start();
            
        } catch (Exception e) {
            diskCacheDir = new File(context.getCacheDir(), "album_art");
            if (!diskCacheDir.exists()) {
                diskCacheDir.mkdirs();
            }
        }
    }
    
    private void initDefaultAlbumArt() {
        try {
            defaultAlbumArt = Bitmap.createBitmap(MAX_IMAGE_WIDTH, MAX_IMAGE_HEIGHT, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(defaultAlbumArt);
            Paint paint = new Paint();
            
            paint.setColor(0xFF2C3E50);
            canvas.drawRect(0, 0, MAX_IMAGE_WIDTH, MAX_IMAGE_HEIGHT, paint);
            
            paint.setColor(Color.WHITE);
            paint.setTextSize(40);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("♪", MAX_IMAGE_WIDTH/2, MAX_IMAGE_HEIGHT/2 + 15, paint);
            
        } catch (Exception e) {
            defaultAlbumArt = null;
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
    
    public Bitmap getAlbumArt(String path, int width, int height, boolean useDefault) {
        if (path == null || path.isEmpty()) {
            return useDefault ? defaultAlbumArt : null;
        }
        
        String key = generateKey(path);
        
        Bitmap bitmap = getFromMemoryCache(key);
        if (bitmap != null) {
            return bitmap;
        }
        
        bitmap = getFromDiskCache(key);
        if (bitmap != null) {
            addToMemoryCache(key, bitmap);
            return bitmap;
        }
        
        if (useDefault) {
            loadAlbumArtAsync(path, key, width, height);
            return defaultAlbumArt;
        }
        
        return null;
    }
    
    public Bitmap getAlbumArt(String path, int width, int height) {
        return getAlbumArt(path, width, height, false);
    }
    
    public void loadAlbumArtAsync(final String path, final int width, final int height) {
        loadAlbumArtAsync(path, generateKey(path), width, height);
    }
    
    private void loadAlbumArtAsync(final String path, final String key, final int width, final int height) {
        new AsyncTask<Void, Void, Bitmap>() {
            @Override
            protected Bitmap doInBackground(Void... params) {
                return loadAlbumArtFromMediaStore(path, width, height);
            }
            
            @Override
            protected void onPostExecute(Bitmap bitmap) {
                if (bitmap != null) {
                    addToMemoryCache(key, bitmap);
                    saveToDiskCache(key, bitmap);
                }
            }
        }.execute();
    }
    
    private Bitmap getFromMemoryCache(String key) {
        try {
            return memoryCache.get(key);
        } catch (Exception e) {
            return null;
        }
    }
    
    private void addToMemoryCache(String key, Bitmap bitmap) {
        if (key == null || bitmap == null) return;
        
        try {
            if (getFromMemoryCache(key) == null) {
                memoryCache.put(key, bitmap);
            }
        } catch (Exception e) {}
    }
    
    private Bitmap getFromDiskCache(String key) {
        File file = new File(diskCacheDir, key + ".jpg");
        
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
                } catch (IOException e) {}
            }
        }
    }
    
    private void saveToDiskCache(String key, Bitmap bitmap) {
        if (key == null || bitmap == null) return;
        
        File file = new File(diskCacheDir, key + ".jpg");
        FileOutputStream fos = null;
        
        try {
            fos = new FileOutputStream(file);
            bitmap.compress(COMPRESS_FORMAT, COMPRESS_QUALITY, fos);
            fos.flush();
        } catch (Exception e) {
        } finally {
            if (fos != null) {
                try {
                    fos.close();
                } catch (IOException e) {}
            }
        }
    }
    
    private Bitmap loadAlbumArtFromMediaStore(String path, int targetWidth, int targetHeight) {
        try {
            android.media.MediaMetadataRetriever mmr = new android.media.MediaMetadataRetriever();
            mmr.setDataSource(path);
            
            byte[] artBytes = mmr.getEmbeddedPicture();
            mmr.release();
            
            if (artBytes != null) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(artBytes, 0, artBytes.length, options);
                
                options.inSampleSize = calculateInSampleSize(options, targetWidth, targetHeight);
                options.inJustDecodeBounds = false;
                options.inPreferredConfig = Bitmap.Config.RGB_565;
                
                Bitmap bitmap = BitmapFactory.decodeByteArray(artBytes, 0, artBytes.length, options);
                
                if (bitmap != null && (bitmap.getWidth() > targetWidth || bitmap.getHeight() > targetHeight)) {
                    bitmap = Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true);
                }
                
                return bitmap;
            }
        } catch (Exception e) {}
        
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
    
    private void cleanupDiskCache() {
        try {
            if (diskCacheDir == null || !diskCacheDir.exists()) {
                return;
            }
            
            File[] files = diskCacheDir.listFiles();
            if (files == null) return;
            
            long totalSize = 0;
            for (File file : files) {
                totalSize += file.length();
            }
            
            if (totalSize > DISK_CACHE_SIZE) {
                java.util.Arrays.sort(files, new java.util.Comparator<File>() {
                    @Override
                    public int compare(File f1, File f2) {
                        return Long.compare(f1.lastModified(), f2.lastModified());
                    }
                });
                
                for (File file : files) {
                    if (totalSize <= DISK_CACHE_SIZE * 0.8) {
                        break;
                    }
                    
                    long fileSize = file.length();
                    if (file.delete()) {
                        totalSize -= fileSize;
                    }
                }
            }
        } catch (Exception e) {}
    }
    
    public void clearMemoryCache() {
        memoryCache.evictAll();
    }
    
    public void clearDiskCache() {
        if (diskCacheDir != null && diskCacheDir.exists()) {
            File[] files = diskCacheDir.listFiles();
            if (files != null) {
                for (File file : files) {
                    file.delete();
                }
            }
        }
    }
    
    public void clearAllCaches() {
        clearMemoryCache();
        clearDiskCache();
    }
    
    public void preloadAlbumArts(final java.util.List<SongItem> songs, final int width, final int height) {
        if (songs == null || songs.isEmpty()) return;
        
        new AsyncTask<Void, Void, Void>() {
            @Override
            protected Void doInBackground(Void... params) {
                int count = Math.min(songs.size(), 20);
                for (int i = 0; i < count; i++) {
                    SongItem song = songs.get(i);
                    if (song != null && song.path != null) {
                        getAlbumArt(song.path, width, height, true);
                    }
                }
                return null;
            }
        }.execute();
    }
    
    public String getCacheStats() {
        int memorySize = memoryCache.size();
        int memoryCount = memoryCache.snapshot().size();
        
        long diskSize = 0;
        int diskCount = 0;
        
        if (diskCacheDir != null && diskCacheDir.exists()) {
            File[] files = diskCacheDir.listFiles();
            if (files != null) {
                diskCount = files.length;
                for (File file : files) {
                    diskSize += file.length();
                }
            }
        }
        
        return String.format("کش حافظه: %d تصویر (%d KB)\nکش دیسک: %d تصویر (%d KB)",
                           memoryCount, memorySize / 1024,
                           diskCount, diskSize / 1024);
    }
}