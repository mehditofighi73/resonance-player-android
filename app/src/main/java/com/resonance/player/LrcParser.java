package com.resonance.player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses synchronized LRC lyrics, including multiple timestamps on one line. */
public final class LrcParser {
    private static final Pattern TIMESTAMP =
            Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:\\.(\\d{1,3}))?\\]");

    private LrcParser() {}

    public static final class Line {
        public final long timestampMillis;
        public final String text;

        Line(long timestampMillis, String text) {
            this.timestampMillis = timestampMillis;
            this.text = text;
        }
    }

    public static ArrayList<Line> parse(String contents) {
        ArrayList<Line> result = new ArrayList<>();
        if (contents == null || contents.trim().isEmpty()) {
            result.add(new Line(-1L, "متنی برای نمایش وجود ندارد."));
            return result;
        }

        for (String sourceLine : contents.split("\\r?\\n")) {
            Matcher matcher = TIMESTAMP.matcher(sourceLine);
            ArrayList<Long> timestamps = new ArrayList<>();
            int lastTimestampEnd = -1;

            while (matcher.find()) {
                long minutes = Long.parseLong(matcher.group(1));
                long seconds = Long.parseLong(matcher.group(2));
                if (seconds > 59) continue;

                String fraction = matcher.group(3);
                long millis = fraction == null ? 0L
                        : Long.parseLong((fraction + "00").substring(0, 3));
                timestamps.add((minutes * 60L + seconds) * 1000L + millis);
                lastTimestampEnd = matcher.end();
            }

            if (!timestamps.isEmpty()) {
                String lyric = sourceLine.substring(lastTimestampEnd).trim();
                for (Long timestamp : timestamps) {
                    result.add(new Line(timestamp, lyric));
                }
            }
        }

        if (result.isEmpty()) {
            result.add(new Line(-1L, contents.trim()));
        } else {
            Collections.sort(result, new Comparator<Line>() {
                @Override
                public int compare(Line left, Line right) {
                    return Long.compare(left.timestampMillis, right.timestampMillis);
                }
            });
        }
        return result;
    }
}
