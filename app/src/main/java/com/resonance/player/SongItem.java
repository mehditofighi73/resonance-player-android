package com.resonance.player;

public class SongItem {
    public long id;
    public String title;
    public String artist;
    public String album;
    public String albumArtist;
    public String genre;
    public int year;
    public long duration;
    public long lastPlayed;
    public int playCount;
    public int bpm;
    public int lastPlayedHour;
    public String path;
    public byte[] albumArt;

    public SongItem(long id, String title, String artist, String album, String albumArtist, String genre, int year, long duration) {
        this.id = id;
        this.title = title != null ? title : "ناشناس";
        this.artist = artist != null ? artist : "هنرمند ناشناس";
        this.album = album != null ? album : "آلبوم ناشناس";
        this.albumArtist = albumArtist != null ? albumArtist : this.artist;
        this.genre = genre != null ? genre : "—";
        this.year = year > 0 ? year : 0;
        this.duration = duration > 0 ? duration : 0;
        this.lastPlayed = 0;
        this.playCount = 0;
        this.bpm = 0;
        this.lastPlayedHour = -1;
        this.albumArt = null;
        extractBpmFromTitle(title);
    }

    private void extractBpmFromTitle(String title) {
        if (title == null) return;
        int start = title.indexOf('_');
        int end = title.indexOf("bpm");
        if (start != -1 && end != -1 && end > start) {
            try {
                String numPart = title.substring(start + 1, end).trim();
                this.bpm = Integer.parseInt(numPart);
            } catch (NumberFormatException e) {
                this.bpm = 0;
            }
        }
    }

    public String getDisplayTitle() {
        if (playCount == 0) {
            return title + " - " + artist;
        }
        String timeStr = formatTimestamp(lastPlayed);
        return title + " - " + artist + " (" + playCount + "x, آخرین: " + timeStr + ")";
    }
    
    public String getFormattedDuration() {
        return formatTime((int)duration);
    }

    private String formatTimestamp(long timestamp) {
        if (timestamp == 0) return "—";
        long now = System.currentTimeMillis();
        long diff = now - timestamp;
        long diffDays = diff / (24 * 60 * 60 * 1000);
        if (diffDays == 0) return "امروز";
        if (diffDays == 1) return "دیروز";
        if (diffDays < 7) return diffDays + " روز پیش";
        if (diffDays < 30) return (diffDays / 7) + " هفته پیش";
        return (diffDays / 30) + " ماه پیش";
    }
    
    private String formatTime(int milliseconds) {
        int seconds = (milliseconds / 1000) % 60;
        int minutes = (milliseconds / (1000 * 60)) % 60;
        int hours = (milliseconds / (1000 * 60 * 60)) % 24;
        
        if (hours > 0) {
            return String.format("%d:%02d:%02d", hours, minutes, seconds);
        } else {
            return String.format("%d:%02d", minutes, seconds);
        }
    }
}