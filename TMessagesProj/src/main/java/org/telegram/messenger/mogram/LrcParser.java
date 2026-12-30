// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java LRC lyrics parser and title cleaner matching Desktop mogram_lyrics.cpp.
 */
public final class LrcParser {
    public static final class Line {
        public final long timeMs;
        public final String text;
        public final List<Word> words;

        public Line(long timeMs, String text) {
            this(timeMs, text, Collections.emptyList());
        }

        Line(long timeMs, String text, List<Word> words) {
            this.timeMs = timeMs;
            this.text = text;
            this.words = Collections.unmodifiableList(words);
        }
    }

    public static final class Word {
        public final int from, to;
        public final long startMs, endMs;

        Word(int from, int to, long startMs, long endMs) {
            this.from = from;
            this.to = to;
            this.startMs = startMs;
            this.endMs = endMs;
        }
    }

    public static final class Lyrics {
        public final List<Line> lines;
        public final boolean synced;
        public final boolean found;
        public final boolean unavailable;

        public Lyrics(List<Line> lines, boolean synced, boolean found, boolean unavailable) {
            this.lines = Collections.unmodifiableList(lines);
            this.synced = synced;
            this.found = found;
            this.unavailable = unavailable;
        }

        public static Lyrics empty() {
            return new Lyrics(Collections.emptyList(), false, false, false);
        }

        public static Lyrics unavailable() {
            return new Lyrics(Collections.emptyList(), false, false, true);
        }
    }

    private static final Pattern STAMP = Pattern.compile("\\[(\\d+):(\\d+)(?:[.:](\\d+))?\\]");
    private static final Pattern WORD_STAMP = Pattern.compile("<(\\d+):(\\d+)(?:[.:](\\d+))?>");
    private static final Pattern BRACKETS = Pattern.compile("\\s*[\\(\\[][^\\)\\]]*[\\)\\]]");
    private static final Pattern ANY_TAG = Pattern.compile("\\[[^\\]]*\\]");

    private LrcParser() {
    }

    public static Lyrics parseLrc(String text) {
        if (text == null || text.trim().isEmpty()) {
            return Lyrics.empty();
        }
        List<Line> out = new ArrayList<>();
        String[] rawLines = text.split("\\r?\\n");
        for (String raw : rawLines) {
            List<Long> times = new ArrayList<>();
            int lastEnd = 0;
            Matcher m = STAMP.matcher(raw);
            while (m.find() && raw.substring(lastEnd, m.start()).trim().isEmpty()) {
                times.add(readStamp(m));
                lastEnd = m.end();
            }
            if (times.isEmpty()) {
                continue;
            }
            String lyric = raw.substring(lastEnd).trim();
            for (long t : times) {
                out.add(parseLine(t, lyric, t - times.get(0)));
            }
        }
        Collections.sort(out, Comparator.comparingLong(a -> a.timeMs));
        boolean hasLines = !out.isEmpty();
        return new Lyrics(out, hasLines, hasLines, false);
    }

    private static long readStamp(Matcher stamp) {
        String fraction = stamp.group(3);
        long millis = fraction == null ? 0 : Integer.parseInt((fraction + "000").substring(0, 3));
        return Long.parseLong(stamp.group(1)) * 60000 + Long.parseLong(stamp.group(2)) * 1000 + millis;
    }

    private static Line parseLine(long time, String line, long shift) {
        Matcher tags = WORD_STAMP.matcher(line);
        StringBuilder text = new StringBuilder(line.length());
        List<Word> words = new ArrayList<>();
        int lastEnd = 0;
        long start = time;
        while (tags.find()) {
            long end = Math.max(start, readStamp(tags) + shift);
            int from = text.length();
            text.append(line, lastEnd, tags.start());
            if (text.length() > from) words.add(new Word(from, text.length(), start, end));
            lastEnd = tags.end();
            start = end;
        }
        int from = text.length();
        text.append(line, lastEnd, line.length());
        if (lastEnd > 0 && text.length() > from) words.add(new Word(from, text.length(), start, -1));
        return new Line(time, text.toString(), words);
    }

    public static Lyrics scaleTimes(Lyrics lyrics, double ratio) {
        if (lyrics == null || !lyrics.synced || Math.abs(ratio - 1.0) < 0.01) {
            return lyrics;
        }
        List<Line> scaled = new ArrayList<>(lyrics.lines.size());
        for (Line line : lyrics.lines) {
            List<Word> words = new ArrayList<>(line.words.size());
            for (Word word : line.words) {
                words.add(new Word(word.from, word.to, Math.round(word.startMs * ratio),
                        word.endMs < 0 ? -1 : Math.round(word.endMs * ratio)));
            }
            scaled.add(new Line(Math.round(line.timeMs * ratio), line.text, words));
        }
        return new Lyrics(scaled, true, lyrics.found, lyrics.unavailable);
    }

    public static Lyrics parsePlain(String text) {
        if (text == null || text.trim().isEmpty()) {
            return Lyrics.empty();
        }
        String stripped = ANY_TAG.matcher(text).replaceAll("");
        List<Line> out = new ArrayList<>();
        for (String raw : stripped.split("\\r?\\n")) {
            out.add(new Line(0L, raw.trim()));
        }
        boolean hasAny = false;
        for (Line l : out) {
            if (!l.text.isEmpty()) {
                hasAny = true;
                break;
            }
        }
        return hasAny ? new Lyrics(out, false, true, false) : Lyrics.empty();
    }

    public static String withoutBrackets(String text) {
        if (text == null) {
            return "";
        }
        String cleaned = BRACKETS.matcher(text).replaceAll("").trim();
        return cleaned.isEmpty() ? text.trim() : cleaned;
    }

    public static String cleanTitle(String title, String artist) {
        String t = title == null ? "" : title.trim();
        String a = artist == null ? "" : artist.trim();
        if (!a.isEmpty() && t.toLowerCase(Locale.ROOT).startsWith(a.toLowerCase(Locale.ROOT) + " - ")) {
            t = t.substring(a.length() + 3).trim();
        }
        return t;
    }

    public static int findActiveLineIndex(List<Line> lines, long posMs) {
        if (lines == null || lines.isEmpty()) {
            return -1;
        }
        int low = 0, high = lines.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (lines.get(middle).timeMs <= posMs) low = middle + 1;
            else high = middle;
        }
        return low - 1;
    }

    private static final long WORD_LEAD_MS = 300;

    public static float filledCharacters(Line line, long positionMs, long nextLineMs) {
        if (line.words.isEmpty()) {
            return line.text.length() * progress(positionMs, line.timeMs, nextLineMs);
        }
        float filled = 0;
        // подсветка идёт чуть впереди: вывод звука и отрисовка дают заметное отставание
        positionMs += WORD_LEAD_MS;
        for (Word word : line.words) {
            if (positionMs < word.startMs) break;
            long end = word.endMs < 0 ? Math.max(nextLineMs, word.startMs + 120) : word.endMs;
            // слово загорается сразу, а не тянется всю свою длительность
            end = Math.min(end, word.startMs + 160);
            filled = word.from + (word.to - word.from) * progress(positionMs, word.startMs, end);
        }
        return filled;
    }

    public static long seekTimeAt(Line line, int offset) {
        for (Word word : line.words) {
            if (offset >= word.from && offset < word.to) return word.startMs;
        }
        return line.timeMs;
    }

    private static float progress(long pos, long start, long end) {
        return Math.max(0f, Math.min(1f, (float) (pos - start) / Math.max(1L, end - start)));
    }
}
