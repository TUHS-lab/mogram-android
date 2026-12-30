// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
import org.telegram.messenger.mogram.LrcParser;

public class LrcParserTest {
    private static void check(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        String lrc = "[00:12.34]First line\n[00:15.0][00:25.5]Chorus\n[00:05.100]Intro";
        LrcParser.Lyrics parsed = LrcParser.parseLrc(lrc);
        check(parsed.found && parsed.synced, "Should parse synced LRC");
        check(parsed.lines.size() == 4, "Should expand dual timestamps");
        check(parsed.lines.get(0).timeMs == 5100L && "Intro".equals(parsed.lines.get(0).text), "Should sort timestamps");
        check(parsed.lines.get(1).timeMs == 12340L, "Should convert 2-digit centiseconds");
        check(parsed.lines.get(3).timeMs == 25500L && "Chorus".equals(parsed.lines.get(3).text), "Should duplicate Chorus at 25.5s");

        check(LrcParser.findActiveLineIndex(parsed.lines, 4000L) == -1, "Before first line");
        check(LrcParser.findActiveLineIndex(parsed.lines, 5000L) == -1, "Do not switch before the timestamp");
        check(LrcParser.findActiveLineIndex(parsed.lines, 5100L) == 0, "Switch at the playback timestamp");
        check(LrcParser.findActiveLineIndex(parsed.lines, 20000L) == 2, "At 20s active is 15s chorus");

        LrcParser.Lyrics scaled = LrcParser.scaleTimes(parsed, 1.2);
        check(scaled.lines.get(0).timeMs == 6120L, "Should scale timestamps by ratio");
        LrcParser.Lyrics enhanced = LrcParser.parseLrc("[00:05.0]<00:05.0>One <00:05.5>two<00:06.0>\n[00:08.0]Next");
        LrcParser.Line line = enhanced.lines.get(0);
        check("One two".equals(line.text) && line.words.size() == 2, "Remove word markers from display text");
        check(LrcParser.filledCharacters(line, 5500, 8000) == 4f, "Start the second word on its timestamp");
        check(LrcParser.filledCharacters(line, 5750, 8000) == 5.5f, "Fill a word according to its own duration");
        check(LrcParser.seekTimeAt(line, 5) == 5500, "Seek to the selected word");
        check(LrcParser.scaleTimes(enhanced, 2).lines.get(0).words.get(1).startMs == 11000, "Scale word timestamps");

        LrcParser.Lyrics plain = LrcParser.parsePlain("Line A\n[00:10]Line B");
        check(plain.found && !plain.synced, "Plain lyrics fallback");
        check("Line B".equals(plain.lines.get(1).text), "Plain lyrics strip LRC tags");

        check("Nightcall".equals(LrcParser.withoutBrackets("Nightcall (slowed + reverb)")), "Strip brackets");
        check("Numb".equals(LrcParser.cleanTitle("Linkin Park - Numb", "Linkin Park")), "Clean artist prefix");

        System.out.println("LrcParserTest passed");
    }
}
