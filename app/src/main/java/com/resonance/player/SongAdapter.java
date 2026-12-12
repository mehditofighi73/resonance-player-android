package com.resonance.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

public class SongAdapter extends ArrayAdapter<SongItem> {
    
    private Context context;
    private ArrayList<SongItem> songs;
    private LayoutInflater inflater;
    private AlbumArtCache albumArtCache;
    private Map<String, Integer> loadingTasks;
    private static final int ALBUM_ART_WIDTH = 60;
    private static final int ALBUM_ART_HEIGHT = 60;
    
    public SongAdapter(Context context, ArrayList<SongItem> songs) {
        super(context, 0, songs);
        this.context = context;
        this.songs = songs;
        this.inflater = LayoutInflater.from(context);
        this.albumArtCache = AlbumArtCache.getInstance(context);
        this.loadingTasks = new HashMap<String, Integer>();
        
        if (songs != null && !songs.isEmpty()) {
            albumArtCache.preloadAlbumArts(songs, ALBUM_ART_WIDTH, ALBUM_ART_HEIGHT);
        }
    }
    
    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        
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
        
        SongItem song = getItem(position);
        
        if (song != null) {
            holder.txtItemTitle.setText(song.title != null ? song.title : "ناشناس");
            holder.txtItemArtist.setText(song.artist != null ? song.artist : "هنرمند ناشناس");
            
            if (song.duration > 0) {
                holder.txtItemDuration.setText(formatTime((int)song.duration));
            } else {
                holder.txtItemDuration.setText("");
            }
            
            loadAlbumArt(holder.imgItemIcon, song.path, position);
        }
        
        return convertView;
    }
    
    private void loadAlbumArt(final ImageView imageView, final String path, final int position) {
        if (path == null || path.isEmpty()) {
            imageView.setImageResource(android.R.drawable.ic_media_play);
            return;
        }
        
        if (loadingTasks.containsKey(path) && loadingTasks.get(path) == position) {
            return;
        }
        
        Bitmap cachedBitmap = albumArtCache.getAlbumArt(path, ALBUM_ART_WIDTH, ALBUM_ART_HEIGHT, true);
        
        if (cachedBitmap != null) {
            imageView.setImageBitmap(cachedBitmap);
        } else {
            imageView.setImageResource(android.R.drawable.ic_media_play);
            loadingTasks.put(path, position);
            
            new android.os.AsyncTask<Void, Void, Bitmap>() {
                @Override
                protected Bitmap doInBackground(Void... params) {
                    return albumArtCache.getAlbumArt(path, ALBUM_ART_WIDTH, ALBUM_ART_HEIGHT, false);
                }
                
                @Override
                protected void onPostExecute(Bitmap result) {
                    loadingTasks.remove(path);
                    
                    if (imageView.getTag() != null && imageView.getTag().equals(path)) {
                        if (result != null) {
                            imageView.setImageBitmap(result);
                        } else {
                            imageView.setImageResource(android.R.drawable.ic_media_play);
                        }
                    }
                }
            }.execute();
            
            imageView.setTag(path);
        }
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
    
    static class ViewHolder {
        ImageView imgItemIcon;
        TextView txtItemTitle;
        TextView txtItemArtist;
        TextView txtItemDuration;
    }
    
    public void updateSongs(ArrayList<SongItem> newSongs) {
        this.songs = newSongs;
        loadingTasks.clear();
        notifyDataSetChanged();
        
        if (newSongs != null && !newSongs.isEmpty()) {
            albumArtCache.preloadAlbumArts(newSongs, ALBUM_ART_WIDTH, ALBUM_ART_HEIGHT);
        }
    }
    
    public void clearCache() {
        loadingTasks.clear();
    }
}