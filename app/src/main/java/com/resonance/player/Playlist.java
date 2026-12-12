package com.resonance.player;

import java.util.ArrayList;

public class Playlist {
    public long id;
    public String name;
    public String description;
    public long createdDate;
    public ArrayList<SongItem> songs;
    
    public Playlist(long id, String name, String description) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.createdDate = System.currentTimeMillis();
        this.songs = new ArrayList<SongItem>();
    }
    
    public Playlist(String name, String description) {
        this.id = -1;
        this.name = name;
        this.description = description;
        this.createdDate = System.currentTimeMillis();
        this.songs = new ArrayList<SongItem>();
    }
    
    public void addSong(SongItem song) {
        if (!songExists(song.path)) {
            songs.add(song);
        }
    }
    
    public void removeSong(String songPath) {
        for (int i = 0; i < songs.size(); i++) {
            if (songs.get(i).path.equals(songPath)) {
                songs.remove(i);
                break;
            }
        }
    }
    
    public boolean songExists(String songPath) {
        for (SongItem song : songs) {
            if (song.path.equals(songPath)) {
                return true;
            }
        }
        return false;
    }
    
    public int getSongCount() {
        return songs.size();
    }
    
    public String getInfo() {
        return getSongCount() + " آهنگ | ایجاد شده در " + formatDate(createdDate);
    }
    
    private String formatDate(long timestamp) {
        java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy/MM/dd");
        return sdf.format(new java.util.Date(timestamp));
    }
}