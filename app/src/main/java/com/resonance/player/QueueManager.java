package com.resonance.player;

import android.util.Log;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;

public class QueueManager {
    private static final String TAG = "QueueManager";
    
    private ArrayList<SongItem> currentQueue;
    private ArrayList<SongItem> originalQueue;
    private int queuePosition = 0;
    private boolean isShuffled = false;
    private boolean isRepeat = false;
    private boolean isRepeatOne = false;
    
    public QueueManager() {
        currentQueue = new ArrayList<>();
        originalQueue = new ArrayList<>();
    }
    
    // ایجاد صف جدید
    public void createQueue(ArrayList<SongItem> songs, int startPosition) {
        originalQueue.clear();
        originalQueue.addAll(songs);
        
        currentQueue.clear();
        currentQueue.addAll(songs);
        
        queuePosition = Math.max(0, Math.min(startPosition, currentQueue.size() - 1));
        isShuffled = false;
        
        Log.d(TAG, "صف جدید ایجاد شد. تعداد آهنگ‌ها: " + currentQueue.size() + ", موقعیت شروع: " + queuePosition);
    }
    
    // افزودن آهنگ به انتهای صف
    public void addToQueue(SongItem song) {
        currentQueue.add(song);
        if (!isShuffled) {
            originalQueue.add(song);
        }
        Log.d(TAG, "آهنگ به صف اضافه شد: " + song.title);
    }
    
    // افزودن آهنگ بعد از آهنگ در حال پخش
    public void addNextInQueue(SongItem song) {
        if (queuePosition + 1 < currentQueue.size()) {
            currentQueue.add(queuePosition + 1, song);
            if (!isShuffled) {
                // پیدا کردن موقعیت در صف اصلی
                int originalPos = originalQueue.indexOf(currentQueue.get(queuePosition));
                if (originalPos >= 0 && originalPos + 1 < originalQueue.size()) {
                    originalQueue.add(originalPos + 1, song);
                } else {
                    originalQueue.add(song);
                }
            }
            Log.d(TAG, "آهنگ بعدی اضافه شد: " + song.title);
        } else {
            addToQueue(song);
        }
    }
    
    // حذف آهنگ از صف
    public boolean removeFromQueue(int position) {
        if (position >= 0 && position < currentQueue.size()) {
            SongItem removedSong = currentQueue.remove(position);
            
            if (!isShuffled) {
                originalQueue.remove(removedSong);
            }
            
            // تنظیم مجدد موقعیت اگر آهنگ حذف شده قبل از موقعیت فعلی بوده
            if (position < queuePosition) {
                queuePosition--;
            } else if (position == queuePosition) {
                // اگر آهنگ در حال پخش حذف شد، موقعیت را تنظیم کن
                if (queuePosition >= currentQueue.size()) {
                    queuePosition = Math.max(0, currentQueue.size() - 1);
                }
            }
            
            Log.d(TAG, "آهنگ حذف شد: " + removedSong.title);
            return true;
        }
        return false;
    }
    
    // حذف آهنگ با مسیر
    public boolean removeFromQueueByPath(String path) {
        if (path == null) return false;
        for (int i = 0; i < currentQueue.size(); i++) {
            if (currentQueue.get(i) != null && path.equals(currentQueue.get(i).path)) {
                return removeFromQueue(i);
            }
        }
        return false;
    }
    
    // پاک کردن کامل صف
    public void clearQueue() {
        currentQueue.clear();
        originalQueue.clear();
        queuePosition = 0;
        isShuffled = false;
        Log.d(TAG, "صف پاک شد");
    }
    
    // مرتب‌سازی تصادفی صف
    public void shuffleQueue() {
        if (currentQueue.isEmpty()) return;
        
        // ذخیره آهنگ در حال پخش
        SongItem currentSong = currentQueue.get(queuePosition);
        
        // ایجاد لیست موقت بدون آهنگ فعلی
        ArrayList<SongItem> tempList = new ArrayList<>(currentQueue);
        tempList.remove(queuePosition);
        
        // مرتب‌سازی تصادفی
        Collections.shuffle(tempList, new Random(System.currentTimeMillis()));
        
        // اضافه کردن آهنگ فعلی به ابتدا
        currentQueue.clear();
        currentQueue.add(currentSong);
        currentQueue.addAll(tempList);
        
        queuePosition = 0;
        isShuffled = true;
        
        Log.d(TAG, "صف تصادفی شد");
    }
    
    // بازگرداندن به ترتیب اصلی
    public void unshuffleQueue() {
        if (!isShuffled || originalQueue.isEmpty()) return;
        
        // پیدا کردن موقعیت آهنگ فعلی در لیست اصلی
        SongItem currentSong = currentQueue.get(queuePosition);
        int newPosition = originalQueue.indexOf(currentSong);
        
        if (newPosition >= 0) {
            currentQueue.clear();
            currentQueue.addAll(originalQueue);
            queuePosition = newPosition;
            isShuffled = false;
            Log.d(TAG, "صف به حالت اصلی بازگشت");
        }
    }
    
    // حرکت به آهنگ بعدی
    public SongItem getNext() {
        if (currentQueue.isEmpty() || queuePosition < 0 || queuePosition >= currentQueue.size()) return null;
        if (isRepeatOne) {
            // حالت تکرار یک آهنگ
            return currentQueue.get(queuePosition);
        }
        
        if (isRepeat) {
            // حالت تکرار کل صف
            queuePosition = (queuePosition + 1) % currentQueue.size();
        } else {
            if (queuePosition < currentQueue.size() - 1) {
                queuePosition++;
            } else {
                // به انتهای صف رسیده‌ایم و تکرار فعال نیست
                return null;
            }
        }
        
        return currentQueue.get(queuePosition);
    }
    
    // حرکت به آهنگ قبلی
    public SongItem getPrevious() {
        if (currentQueue.isEmpty() || queuePosition < 0 || queuePosition >= currentQueue.size()) return null;
        if (isRepeatOne) {
            // حالت تکرار یک آهنگ
            return currentQueue.get(queuePosition);
        }
        
        if (queuePosition > 0) {
            queuePosition--;
        } else if (isRepeat) {
            // در ابتدای صف هستیم و تکرار فعال است
            queuePosition = currentQueue.size() - 1;
        } else {
            // در ابتدای صف هستیم و تکرار فعال نیست
            return null;
        }
        
        return currentQueue.get(queuePosition);
    }
    
    // پریدن به آهنگ خاص
    public SongItem jumpTo(int position) {
        if (position >= 0 && position < currentQueue.size()) {
            queuePosition = position;
            return currentQueue.get(queuePosition);
        }
        return null;
    }
    
    // جابجایی آهنگ‌ها در صف
    public boolean moveSong(int fromPosition, int toPosition) {
        if (fromPosition >= 0 && fromPosition < currentQueue.size() &&
            toPosition >= 0 && toPosition < currentQueue.size()) {
            
            SongItem song = currentQueue.remove(fromPosition);
            currentQueue.add(toPosition, song);
            
            // تنظیم مجدد موقعیت
            if (fromPosition == queuePosition) {
                queuePosition = toPosition;
            } else if (fromPosition < queuePosition && toPosition >= queuePosition) {
                queuePosition--;
            } else if (fromPosition > queuePosition && toPosition <= queuePosition) {
                queuePosition++;
            }
            
            if (!isShuffled) {
                // به‌روزرسانی صف اصلی
                int originalFrom = originalQueue.indexOf(song);
                if (originalFrom >= 0) {
                    originalQueue.remove(originalFrom);
                    // محاسبه موقعیت جدید در صف اصلی
                    int newOriginalPosition = toPosition;
                    originalQueue.add(newOriginalPosition, song);
                }
            }
            
            Log.d(TAG, "آهنگ از موقعیت " + fromPosition + " به " + toPosition + " منتقل شد");
            return true;
        }
        return false;
    }
    
    // --- Getter Methods ---
    public ArrayList<SongItem> getCurrentQueue() {
        return new ArrayList<>(currentQueue);
    }
    
    public int getQueueSize() {
        return currentQueue.size();
    }
    
    public int getQueuePosition() {
        return queuePosition;
    }
    
    public SongItem getCurrentSong() {
        if (queuePosition >= 0 && queuePosition < currentQueue.size()) {
            return currentQueue.get(queuePosition);
        }
        return null;
    }
    
    public boolean isShuffled() {
        return isShuffled;
    }
    
    public boolean isRepeat() {
        return isRepeat;
    }
    
    public boolean isRepeatOne() {
        return isRepeatOne;
    }
    
    public boolean hasNext() {
        if (isRepeat || isRepeatOne) return true;
        return queuePosition < currentQueue.size() - 1;
    }
    
    public boolean hasPrevious() {
        if (isRepeat || isRepeatOne) return true;
        return queuePosition > 0;
    }
    
    // --- Setter Methods ---
    public void setRepeat(boolean repeat) {
        this.isRepeat = repeat;
        if (repeat) {
            isRepeatOne = false;
        }
        Log.d(TAG, "حالت تکرار: " + (repeat ? "فعال" : "غیرفعال"));
    }
    
    public void setRepeatOne(boolean repeatOne) {
        this.isRepeatOne = repeatOne;
        if (repeatOne) {
            isRepeat = false;
        }
        Log.d(TAG, "حالت تکرار یک آهنگ: " + (repeatOne ? "فعال" : "غیرفعال"));
    }
    
    public void setQueuePosition(int position) {
        if (position >= 0 && position < currentQueue.size()) {
            queuePosition = position;
        }
    }
    
    // اطلاعات وضعیت صف
    public String getQueueInfo() {
        if (currentQueue.isEmpty()) {
            return "صف خالی است";
        }
        
        StringBuilder info = new StringBuilder();
        info.append("موقعیت: ").append(queuePosition + 1).append("/").append(currentQueue.size()).append("\n");
        
        if (isShuffled) {
            info.append("🔀 حالت تصادفی\n");
        }
        
        if (isRepeat) {
            info.append("🔁 تکرار کل\n");
        } else if (isRepeatOne) {
            info.append("🔂 تکرار یک\n");
        }
        
        // نمایش 3 آهنگ بعدی
        if (queuePosition < currentQueue.size() - 1) {
            info.append("\nبعدی:\n");
            for (int i = queuePosition + 1; i < Math.min(queuePosition + 4, currentQueue.size()); i++) {
                SongItem song = currentQueue.get(i);
                info.append("• ").append(song.title).append("\n");
            }
        }
        
        return info.toString();
    }
    
    // ذخیره صف (برای بازیابی بعد از بسته شدن برنامه)
    public String saveQueueState() {
        StringBuilder state = new StringBuilder();
        state.append("queue_position:").append(queuePosition).append(";");
        state.append("is_shuffled:").append(isShuffled ? "1" : "0").append(";");
        state.append("is_repeat:").append(isRepeat ? "1" : "0").append(";");
        state.append("is_repeat_one:").append(isRepeatOne ? "1" : "0").append(";");
        
        // ذخیره مسیر آهنگ‌ها
        state.append("songs:");
        for (int i = 0; i < currentQueue.size(); i++) {
            if (i > 0) state.append(",");
            state.append(currentQueue.get(i).path);
        }
        
        return state.toString();
    }
    
    // بارگذاری صف
    public boolean loadQueueState(String state, ArrayList<SongItem> allSongs) {
        if (state == null || state.isEmpty() || allSongs == null) {
            return false;
        }
        
        try {
            clearQueue();
            
            String[] parts = state.split(";");
            for (String part : parts) {
                String[] keyValue = part.split(":", 2);
                if (keyValue.length == 2) {
                    String key = keyValue[0];
                    String value = keyValue[1];
                    
                    switch (key) {
                        case "queue_position":
                            queuePosition = Integer.parseInt(value);
                            break;
                        case "is_shuffled":
                            isShuffled = value.equals("1");
                            break;
                        case "is_repeat":
                            isRepeat = value.equals("1");
                            break;
                        case "is_repeat_one":
                            isRepeatOne = value.equals("1");
                            break;
                        case "songs":
                            String[] songPaths = value.split(",");
                            for (String path : songPaths) {
                                // پیدا کردن آهنگ در لیست کلی
                                for (SongItem song : allSongs) {
                                    if (song.path.equals(path)) {
                                        currentQueue.add(song);
                                        if (!isShuffled) {
                                            originalQueue.add(song);
                                        }
                                        break;
                                    }
                                }
                            }
                            break;
                    }
                }
            }
            
            // تنظیم مجدد موقعیت اگر معتبر نیست
            if (queuePosition >= currentQueue.size()) {
                queuePosition = Math.max(0, currentQueue.size() - 1);
            }
            
            Log.d(TAG, "صف بارگذاری شد. تعداد: " + currentQueue.size());
            return !currentQueue.isEmpty();
            
        } catch (Exception e) {
            Log.e(TAG, "خطا در بارگذاری صف: " + e.getMessage());
            return false;
        }
    }
}