package com.resonance.player;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;

public class DatabaseHelper extends SQLiteOpenHelper {

    private static final String DATABASE_NAME = "resonance_player.db";
    private static final int DATABASE_VERSION = 4; // نسخه دیتابیس را افزایش دادیم

    // جدول تاریخچه پخش
    public static final String TABLE_PLAY_HISTORY = "play_history";
    public static final String COLUMN_SONG_ID = "song_id";
    public static final String COLUMN_LAST_PLAYED = "last_played";
    public static final String COLUMN_PLAY_COUNT = "play_count";
    public static final String COLUMN_LAST_PLAYED_HOUR = "last_played_hour";

    // جدول پلی‌لیست‌ها
    public static final String TABLE_PLAYLISTS = "playlists";
    public static final String COLUMN_PLAYLIST_ID = "playlist_id";
    public static final String COLUMN_PLAYLIST_NAME = "playlist_name";
    public static final String COLUMN_PLAYLIST_DESC = "playlist_desc";
    public static final String COLUMN_CREATED_DATE = "created_date";

    // جدول آهنگ‌های پلی‌لیست
    public static final String TABLE_PLAYLIST_SONGS = "playlist_songs";
    public static final String COLUMN_PS_ID = "ps_id";
    public static final String COLUMN_PS_PLAYLIST_ID = "playlist_id";
    public static final String COLUMN_PS_SONG_PATH = "song_path";
    public static final String COLUMN_PS_ADDED_DATE = "added_date";
    
    // جدول علاقه‌مندی‌ها (جدید)
    public static final String TABLE_FAVORITES = "favorites";
    public static final String COLUMN_FAV_ID = "fav_id";
    public static final String COLUMN_FAV_PATH = "fav_path";
    public static final String COLUMN_FAV_TITLE = "fav_title";
    public static final String COLUMN_FAV_ARTIST = "fav_artist";

    // جدول آمار کلی (جدید)
    public static final String TABLE_STATS = "statistics";
    public static final String COLUMN_STAT_DATE = "stat_date"; // Format: YYYYMMDD
    public static final String COLUMN_STAT_PLAY_TIME = "stat_play_time"; // Milliseconds

    private Context context;

    public DatabaseHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
        this.context = context;
    }

    public Playlist getPlaylistById(long playlistId) {
        SQLiteDatabase db = this.getReadableDatabase();
        Playlist playlist = null;
        
        Cursor cursor = db.query(TABLE_PLAYLISTS,
                new String[]{COLUMN_PLAYLIST_ID, COLUMN_PLAYLIST_NAME, COLUMN_PLAYLIST_DESC, COLUMN_CREATED_DATE},
                COLUMN_PLAYLIST_ID + " = ?",
                new String[]{String.valueOf(playlistId)},
                null, null, null);
        
        if (cursor != null && cursor.moveToFirst()) {
            long id = cursor.getLong(cursor.getColumnIndex(COLUMN_PLAYLIST_ID));
            String name = cursor.getString(cursor.getColumnIndex(COLUMN_PLAYLIST_NAME));
            String desc = cursor.getString(cursor.getColumnIndex(COLUMN_PLAYLIST_DESC));
            long createdDate = cursor.getLong(cursor.getColumnIndex(COLUMN_CREATED_DATE));
            
            playlist = new Playlist(id, name, desc);
            playlist.createdDate = createdDate;
            
            // بارگذاری آهنگ‌های پلی‌لیست
            loadPlaylistSongs(playlist);
            
            cursor.close();
        }
        db.close();
        return playlist;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        // ایجاد جدول تاریخچه پخش
        String CREATE_TABLE_PLAY_HISTORY = 
            "CREATE TABLE " + TABLE_PLAY_HISTORY + " (" +
            COLUMN_SONG_ID + " INTEGER PRIMARY KEY, " +
            COLUMN_LAST_PLAYED + " INTEGER, " +
            COLUMN_PLAY_COUNT + " INTEGER, " +
            COLUMN_LAST_PLAYED_HOUR + " INTEGER" +
            ");";
        
        // ایجاد جدول پلی‌لیست‌ها
        String CREATE_TABLE_PLAYLISTS = 
            "CREATE TABLE " + TABLE_PLAYLISTS + " (" +
            COLUMN_PLAYLIST_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
            COLUMN_PLAYLIST_NAME + " TEXT NOT NULL, " +
            COLUMN_PLAYLIST_DESC + " TEXT, " +
            COLUMN_CREATED_DATE + " INTEGER" +
            ");";
        
        // ایجاد جدول آهنگ‌های پلی‌لیست
        String CREATE_TABLE_PLAYLIST_SONGS = 
            "CREATE TABLE " + TABLE_PLAYLIST_SONGS + " (" +
            COLUMN_PS_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
            COLUMN_PS_PLAYLIST_ID + " INTEGER, " +
            COLUMN_PS_SONG_PATH + " TEXT NOT NULL, " +
            COLUMN_PS_ADDED_DATE + " INTEGER, " +
            "FOREIGN KEY(" + COLUMN_PS_PLAYLIST_ID + ") REFERENCES " + 
            TABLE_PLAYLISTS + "(" + COLUMN_PLAYLIST_ID + ")" +
            ");";
            
        // ایجاد جدول علاقه‌مندی‌ها
        String CREATE_TABLE_FAVORITES = 
            "CREATE TABLE " + TABLE_FAVORITES + " (" +
            COLUMN_FAV_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
            COLUMN_FAV_PATH + " TEXT UNIQUE, " +
            COLUMN_FAV_TITLE + " TEXT, " +
            COLUMN_FAV_ARTIST + " TEXT" +
            ");";

        // ایجاد جدول آمار
        String CREATE_TABLE_STATS = 
            "CREATE TABLE " + TABLE_STATS + " (" +
            COLUMN_STAT_DATE + " INTEGER PRIMARY KEY, " +
            COLUMN_STAT_PLAY_TIME + " INTEGER DEFAULT 0" +
            ");";
        
        db.execSQL(CREATE_TABLE_PLAY_HISTORY);
        db.execSQL(CREATE_TABLE_PLAYLISTS);
        db.execSQL(CREATE_TABLE_PLAYLIST_SONGS);
        db.execSQL(CREATE_TABLE_FAVORITES);
        db.execSQL(CREATE_TABLE_STATS);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE " + TABLE_PLAY_HISTORY + 
                      " ADD COLUMN " + COLUMN_LAST_PLAYED_HOUR + " INTEGER DEFAULT -1;");
        }
        if (oldVersion < 4) {
            // برای ورژن‌های قدیمی، جداول جدید را اضافه می‌کنیم
            db.execSQL("DROP TABLE IF EXISTS " + TABLE_FAVORITES);
            db.execSQL("DROP TABLE IF EXISTS " + TABLE_STATS);
            
            String CREATE_TABLE_FAVORITES = 
                "CREATE TABLE " + TABLE_FAVORITES + " (" +
                COLUMN_FAV_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                COLUMN_FAV_PATH + " TEXT UNIQUE, " +
                COLUMN_FAV_TITLE + " TEXT, " +
                COLUMN_FAV_ARTIST + " TEXT" +
                ");";

            String CREATE_TABLE_STATS = 
                "CREATE TABLE " + TABLE_STATS + " (" +
                COLUMN_STAT_DATE + " INTEGER PRIMARY KEY, " +
                COLUMN_STAT_PLAY_TIME + " INTEGER DEFAULT 0" +
                ");";
                
            db.execSQL(CREATE_TABLE_FAVORITES);
            db.execSQL(CREATE_TABLE_STATS);
        }
    }

    // --- متدهای مدیریت علاقه‌مندی‌ها (Favorites) ---

    public boolean addToFavorites(String path, String title, String artist) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(COLUMN_FAV_PATH, path);
        values.put(COLUMN_FAV_TITLE, title);
        values.put(COLUMN_FAV_ARTIST, artist);
        
        long result = db.insert(TABLE_FAVORITES, null, values);
        db.close();
        return result != -1;
    }

    public boolean removeFromFavorites(String path) {
        SQLiteDatabase db = this.getWritableDatabase();
        int result = db.delete(TABLE_FAVORITES, COLUMN_FAV_PATH + " = ?", new String[]{path});
        db.close();
        return result > 0;
    }

    public void updateFavoriteDetails(String path, String title, String artist) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(COLUMN_FAV_TITLE, title);
        values.put(COLUMN_FAV_ARTIST, artist);
        try {
            db.update(TABLE_FAVORITES, values, COLUMN_FAV_PATH + " = ?", new String[]{path});
        } finally {
            db.close();
        }
    }

    public boolean isFavorite(String path) {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor cursor = db.rawQuery("SELECT * FROM " + TABLE_FAVORITES + " WHERE " + COLUMN_FAV_PATH + " = ?", new String[]{path});
        boolean exists = cursor.getCount() > 0;
        cursor.close();
        db.close();
        return exists;
    }

    public int getFavoriteCount() {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor cursor = db.rawQuery("SELECT COUNT(*) FROM " + TABLE_FAVORITES, null);
        int count = 0;
        if (cursor.moveToFirst()) {
            count = cursor.getInt(0);
        }
        cursor.close();
        db.close();
        return count;
    }

    public ArrayList<SongItem> getFavoriteSongs() {
        ArrayList<SongItem> songs = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor cursor = db.rawQuery("SELECT * FROM " + TABLE_FAVORITES, null);
        
        if (cursor.moveToFirst()) {
            do {
                String path = cursor.getString(cursor.getColumnIndex(COLUMN_FAV_PATH));
                String title = cursor.getString(cursor.getColumnIndex(COLUMN_FAV_TITLE));
                String artist = cursor.getString(cursor.getColumnIndex(COLUMN_FAV_ARTIST));
                
                // ایجاد آبجکت موقت
                SongItem song = new SongItem(0, title, artist, "", artist, "", 0, 0);
                song.path = path;
                songs.add(song);
            } while (cursor.moveToNext());
        }
        cursor.close();
        db.close();
        return songs;
    }

    // --- متدهای آمار (Statistics) ---

    private long getTodayDateCode() {
        Calendar cal = Calendar.getInstance();
        return cal.get(Calendar.YEAR) * 10000 + (cal.get(Calendar.MONTH) + 1) * 100 + cal.get(Calendar.DAY_OF_MONTH);
    }

    public void updateStatistics(long durationPlayed) {
        if (durationPlayed <= 0) return;
        
        long today = getTodayDateCode();
        SQLiteDatabase db = this.getWritableDatabase();
        
        // چک کن آیا برای امروز رکوردی هست
        Cursor cursor = db.rawQuery("SELECT " + COLUMN_STAT_PLAY_TIME + " FROM " + TABLE_STATS + " WHERE " + COLUMN_STAT_DATE + " = " + today, null);
        
        if (cursor.moveToFirst()) {
            long currentDuration = cursor.getLong(0);
            ContentValues values = new ContentValues();
            values.put(COLUMN_STAT_PLAY_TIME, currentDuration + durationPlayed);
            db.update(TABLE_STATS, values, COLUMN_STAT_DATE + " = ?", new String[]{String.valueOf(today)});
        } else {
            ContentValues values = new ContentValues();
            values.put(COLUMN_STAT_DATE, today);
            values.put(COLUMN_STAT_PLAY_TIME, durationPlayed);
            db.insert(TABLE_STATS, null, values);
        }
        cursor.close();
        db.close();
    }

    public int getTodayPlayCount() {
        // تعداد آهنگ‌هایی که در ۲۴ ساعت گذشته پخش شده‌اند
        SQLiteDatabase db = this.getReadableDatabase();
        long oneDayAgo = System.currentTimeMillis() - (24 * 60 * 60 * 1000);
        
        Cursor cursor = db.rawQuery("SELECT COUNT(*) FROM " + TABLE_PLAY_HISTORY + 
                                  " WHERE " + COLUMN_LAST_PLAYED + " > " + oneDayAgo, null);
        
        int count = 0;
        if (cursor.moveToFirst()) {
            count = cursor.getInt(0);
        }
        cursor.close();
        db.close();
        return count;
    }

    public long getTodayPlayTime() {
        long today = getTodayDateCode();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor cursor = db.rawQuery("SELECT " + COLUMN_STAT_PLAY_TIME + " FROM " + TABLE_STATS + " WHERE " + COLUMN_STAT_DATE + " = " + today, null);
        
        long time = 0;
        if (cursor.moveToFirst()) {
            time = cursor.getLong(0);
        }
        cursor.close();
        db.close();
        return time;
    }

    public ArrayList<String> getWeeklyStatistics() {
        ArrayList<String> stats = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        
        // گرفتن آمار ۷ روز گذشته
        Cursor cursor = db.rawQuery("SELECT * FROM " + TABLE_STATS + " ORDER BY " + COLUMN_STAT_DATE + " DESC LIMIT 7", null);
        
        if (cursor.moveToFirst()) {
            do {
                long dateCode = cursor.getLong(cursor.getColumnIndex(COLUMN_STAT_DATE));
                long time = cursor.getLong(cursor.getColumnIndex(COLUMN_STAT_PLAY_TIME));
                
                long minutes = time / (1000 * 60);
                String dateStr = String.valueOf(dateCode); // فرمت ساده YYYYMMDD
                
                stats.add("تاریخ " + dateStr + ": " + minutes + " دقیقه پخش");
            } while (cursor.moveToNext());
        } else {
            stats.add("داده‌ای برای هفته گذشته موجود نیست.");
        }
        
        cursor.close();
        db.close();
        return stats;
    }
    
    // --- متدهای مدیریت پلی‌لیست‌ها (کدهای قبلی بدون تغییر) ---
    public long addPlaylist(Playlist playlist) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(COLUMN_PLAYLIST_NAME, playlist.name);
        values.put(COLUMN_PLAYLIST_DESC, playlist.description);
        values.put(COLUMN_CREATED_DATE, playlist.createdDate);
        long id = db.insert(TABLE_PLAYLISTS, null, values);
        db.close();
        if (id != -1) {
            Toast.makeText(context, "پلی‌لیست ایجاد شد", Toast.LENGTH_SHORT).show();
        }
        return id;
    }
    
    public ArrayList<Playlist> getAllPlaylists() {
        ArrayList<Playlist> playlists = new ArrayList<Playlist>();
        String query = "SELECT * FROM " + TABLE_PLAYLISTS + " ORDER BY " + COLUMN_PLAYLIST_NAME + " ASC";
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor cursor = db.rawQuery(query, null);
        if (cursor.moveToFirst()) {
            do {
                long id = cursor.getLong(cursor.getColumnIndex(COLUMN_PLAYLIST_ID));
                String name = cursor.getString(cursor.getColumnIndex(COLUMN_PLAYLIST_NAME));
                String desc = cursor.getString(cursor.getColumnIndex(COLUMN_PLAYLIST_DESC));
                Playlist playlist = new Playlist(id, name, desc);
                playlist.createdDate = cursor.getLong(cursor.getColumnIndex(COLUMN_CREATED_DATE));
                loadPlaylistSongs(playlist);
                playlists.add(playlist);
            } while (cursor.moveToNext());
        }
        cursor.close();
        db.close();
        return playlists;
    }
    
    public boolean updatePlaylist(Playlist playlist) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(COLUMN_PLAYLIST_NAME, playlist.name);
        values.put(COLUMN_PLAYLIST_DESC, playlist.description);
        int rowsAffected = db.update(TABLE_PLAYLISTS, values, COLUMN_PLAYLIST_ID + " = ?", new String[]{String.valueOf(playlist.id)});
        db.close();
        return rowsAffected > 0;
    }
    
    public boolean deletePlaylist(long playlistId) {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(TABLE_PLAYLIST_SONGS, COLUMN_PS_PLAYLIST_ID + " = ?", new String[]{String.valueOf(playlistId)});
        int rowsAffected = db.delete(TABLE_PLAYLISTS, COLUMN_PLAYLIST_ID + " = ?", new String[]{String.valueOf(playlistId)});
        db.close();
        return rowsAffected > 0;
    }
    
    private void loadPlaylistSongs(Playlist playlist) {
        String query = "SELECT * FROM " + TABLE_PLAYLIST_SONGS + 
                      " WHERE " + COLUMN_PS_PLAYLIST_ID + " = " + playlist.id +
                      " ORDER BY " + COLUMN_PS_ADDED_DATE + " DESC";
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor cursor = db.rawQuery(query, null);
        if (cursor.moveToFirst()) {
            do {
                String songPath = cursor.getString(cursor.getColumnIndex(COLUMN_PS_SONG_PATH));
                SongItem song = new SongItem(0, "Unknown", "Unknown", "", "", "", 0, 0);
                song.path = songPath;
                playlist.addSong(song);
            } while (cursor.moveToNext());
        }
        cursor.close();
        db.close();
    }
    
    public boolean addSongToPlaylist(long playlistId, String songPath, String songTitle, String songArtist) {
        if (isSongInPlaylist(playlistId, songPath)) {
            return false;
        }
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(COLUMN_PS_PLAYLIST_ID, playlistId);
        values.put(COLUMN_PS_SONG_PATH, songPath);
        values.put(COLUMN_PS_ADDED_DATE, System.currentTimeMillis());
        long id = db.insert(TABLE_PLAYLIST_SONGS, null, values);
        db.close();
        return id != -1;
    }
    
    public boolean removeSongFromPlaylist(long playlistId, String songPath) {
        SQLiteDatabase db = this.getWritableDatabase();
        int rowsAffected = db.delete(TABLE_PLAYLIST_SONGS, 
                                    COLUMN_PS_PLAYLIST_ID + " = ? AND " + COLUMN_PS_SONG_PATH + " = ?",
                                    new String[]{String.valueOf(playlistId), songPath});
        db.close();
        return rowsAffected > 0;
    }
    
    public boolean isSongInPlaylist(long playlistId, String songPath) {
        String query = "SELECT COUNT(*) FROM " + TABLE_PLAYLIST_SONGS + 
                      " WHERE " + COLUMN_PS_PLAYLIST_ID + " = ? AND " + 
                      COLUMN_PS_SONG_PATH + " = ?";
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor cursor = db.rawQuery(query, new String[]{String.valueOf(playlistId), songPath});
        boolean exists = false;
        if (cursor.moveToFirst()) {
            exists = cursor.getInt(0) > 0;
        }
        cursor.close();
        db.close();
        return exists;
    }
    
    public void updatePlayHistory(long songId, int hourOfDay) {
        SQLiteDatabase db = this.getWritableDatabase();
        String query = "SELECT * FROM " + TABLE_PLAY_HISTORY + " WHERE " + COLUMN_SONG_ID + " = " + songId;
        Cursor cursor = db.rawQuery(query, null);
        if (cursor.moveToFirst()) {
            int playCount = cursor.getInt(cursor.getColumnIndex(COLUMN_PLAY_COUNT)) + 1;
            ContentValues values = new ContentValues();
            values.put(COLUMN_LAST_PLAYED, System.currentTimeMillis());
            values.put(COLUMN_PLAY_COUNT, playCount);
            values.put(COLUMN_LAST_PLAYED_HOUR, hourOfDay);
            db.update(TABLE_PLAY_HISTORY, values, COLUMN_SONG_ID + " = ?", new String[]{String.valueOf(songId)});
        } else {
            ContentValues values = new ContentValues();
            values.put(COLUMN_SONG_ID, songId);
            values.put(COLUMN_LAST_PLAYED, System.currentTimeMillis());
            values.put(COLUMN_PLAY_COUNT, 1);
            values.put(COLUMN_LAST_PLAYED_HOUR, hourOfDay);
            db.insert(TABLE_PLAY_HISTORY, null, values);
        }
        cursor.close();
        db.close();
    }
    
    public int getSongPlayCount(long songId) {
        SQLiteDatabase db = this.getReadableDatabase();
        String query = "SELECT " + COLUMN_PLAY_COUNT + " FROM " + TABLE_PLAY_HISTORY + " WHERE " + COLUMN_SONG_ID + " = " + songId;
        Cursor cursor = db.rawQuery(query, null);
        int playCount = 0;
        if (cursor.moveToFirst()) {
            playCount = cursor.getInt(0);
        }
        cursor.close();
        db.close();
        return playCount;
    }

    public String exportPlaylistsJson() throws JSONException {
        SQLiteDatabase db = getReadableDatabase();
        JSONArray exportedPlaylists = new JSONArray();
        Cursor playlistsCursor = db.query(TABLE_PLAYLISTS,
                new String[]{COLUMN_PLAYLIST_ID, COLUMN_PLAYLIST_NAME,
                        COLUMN_PLAYLIST_DESC, COLUMN_CREATED_DATE},
                null, null, null, null, COLUMN_PLAYLIST_NAME + " COLLATE NOCASE ASC");
        try {
            while (playlistsCursor.moveToNext()) {
                long playlistId = playlistsCursor.getLong(0);
                JSONObject exportedPlaylist = new JSONObject();
                exportedPlaylist.put("name", playlistsCursor.getString(1));
                exportedPlaylist.put("description", playlistsCursor.getString(2));
                exportedPlaylist.put("created_at", playlistsCursor.getLong(3));

                JSONArray exportedSongs = new JSONArray();
                Cursor songsCursor = db.query(TABLE_PLAYLIST_SONGS,
                        new String[]{COLUMN_PS_SONG_PATH},
                        COLUMN_PS_PLAYLIST_ID + " = ?",
                        new String[]{String.valueOf(playlistId)},
                        null, null, COLUMN_PS_ADDED_DATE + " ASC");
                try {
                    while (songsCursor.moveToNext()) {
                        exportedSongs.put(songsCursor.getString(0));
                    }
                } finally {
                    songsCursor.close();
                }
                exportedPlaylist.put("songs", exportedSongs);
                exportedPlaylists.put(exportedPlaylist);
            }
        } finally {
            playlistsCursor.close();
            db.close();
        }

        JSONObject backup = new JSONObject();
        backup.put("format_version", 1);
        backup.put("playlists", exportedPlaylists);
        return backup.toString(2);
    }

    public int importPlaylistsJson(String json) throws JSONException {
        JSONObject backup = new JSONObject(json);
        if (backup.optInt("format_version", -1) != 1) {
            throw new JSONException("Unsupported playlist backup format");
        }
        JSONArray importedPlaylists = backup.optJSONArray("playlists");
        if (importedPlaylists == null || importedPlaylists.length() > 1000) {
            throw new JSONException("Invalid playlist list");
        }

        SQLiteDatabase db = getWritableDatabase();
        int importedCount = 0;
        db.beginTransaction();
        try {
            for (int i = 0; i < importedPlaylists.length(); i++) {
                JSONObject source = importedPlaylists.optJSONObject(i);
                if (source == null) continue;
                String name = source.optString("name", "").trim();
                if (name.isEmpty() || name.length() > 100) continue;

                Cursor existing = db.query(TABLE_PLAYLISTS,
                        new String[]{COLUMN_PLAYLIST_ID},
                        "LOWER(" + COLUMN_PLAYLIST_NAME + ") = LOWER(?)",
                        new String[]{name}, null, null, null);
                boolean duplicate;
                try {
                    duplicate = existing.moveToFirst();
                } finally {
                    existing.close();
                }
                if (duplicate) continue;

                ContentValues playlistValues = new ContentValues();
                playlistValues.put(COLUMN_PLAYLIST_NAME, name);
                String description = source.optString("description", "");
                playlistValues.put(COLUMN_PLAYLIST_DESC,
                        description.length() > 500 ? description.substring(0, 500) : description);
                long createdAt = source.optLong("created_at", System.currentTimeMillis());
                playlistValues.put(COLUMN_CREATED_DATE,
                        createdAt > 0 ? createdAt : System.currentTimeMillis());
                long playlistId = db.insertOrThrow(TABLE_PLAYLISTS, null, playlistValues);

                JSONArray songs = source.optJSONArray("songs");
                if (songs != null) {
                    if (songs.length() > 5000) throw new JSONException("Too many songs in playlist");
                    HashSet<String> uniquePaths = new HashSet<>();
                    for (int j = 0; j < songs.length(); j++) {
                        String path = songs.optString(j, "").trim();
                        if (path.isEmpty() || path.length() > 4096 || !uniquePaths.add(path)) continue;
                        ContentValues songValues = new ContentValues();
                        songValues.put(COLUMN_PS_PLAYLIST_ID, playlistId);
                        songValues.put(COLUMN_PS_SONG_PATH, path);
                        songValues.put(COLUMN_PS_ADDED_DATE, System.currentTimeMillis());
                        db.insertOrThrow(TABLE_PLAYLIST_SONGS, null, songValues);
                    }
                }
                importedCount++;
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
            db.close();
        }
        return importedCount;
    }

    public ArrayList<Long> getOrderedSongIds(boolean mostPlayedFirst) {
        ArrayList<Long> songIds = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        String order = mostPlayedFirst
                ? COLUMN_PLAY_COUNT + " DESC, " + COLUMN_LAST_PLAYED + " DESC"
                : COLUMN_LAST_PLAYED + " DESC";
        Cursor cursor = db.query(TABLE_PLAY_HISTORY,
                new String[]{COLUMN_SONG_ID},
                null, null, null, null, order);
        try {
            while (cursor.moveToNext()) {
                songIds.add(cursor.getLong(0));
            }
        } finally {
            cursor.close();
            db.close();
        }
        return songIds;
    }
}