// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later

import org.telegram.messenger.mogram.QuickCommandsParser;

import java.util.HashMap;
import java.util.Map;

public class QuickCommandsTest {
    public static void main(String[] args) {
        String aliases = "rm = del\n.m = .mute\nпомощь = help\nbad = unknown_cmd";

        QuickCommandsParser.ParsedCommand p1 = QuickCommandsParser.parse(".rm 5", aliases);
        if (p1 == null || !"del".equals(p1.command) || !p1.hasNumber || p1.numberValue != 5) {
            throw new AssertionError("Alias rm -> del failed");
        }

        QuickCommandsParser.ParsedCommand p2 = QuickCommandsParser.parse(".m 2h", aliases);
        if (p2 == null || !"mute".equals(p2.command) || p2.durationSeconds != 7200) {
            throw new AssertionError("Alias .m 2h failed");
        }

        QuickCommandsParser.ParsedCommand pAll = QuickCommandsParser.parse(".del all", aliases);
        if (pAll == null || !"del".equals(pAll.command) || !pAll.isAll) {
            throw new AssertionError(".del all failed");
        }

        QuickCommandsParser.ParsedCommand pFalsePositive = QuickCommandsParser.parse(".del is not a command here", aliases);
        if (pFalsePositive != null) {
            throw new AssertionError("Unexpected command match for prose starting with .del");
        }

        QuickCommandsParser.ParsedCommand pTr = QuickCommandsParser.parse(".tr en привет мир", aliases);
        if (pTr == null || !"tr".equals(pTr.command) || !"en привет мир".equals(pTr.arg)) {
            throw new AssertionError(".tr failed");
        }

        String[] calc = QuickCommandsParser.calcPreview(".calc (10+5)*2", aliases);
        if (calc == null || !"30".equals(calc[1])) {
            throw new AssertionError(".calc preview failed");
        }

        Map<String, String> snips = new HashMap<>();
        snips.put("hi", "Hello there!");
        String expanded = QuickCommandsParser.expandSnippets("Say ;hi to everyone, keep;hi untouched", snips);
        if (!"Say Hello there! to everyone, keep;hi untouched".equals(expanded)) {
            throw new AssertionError("Snippet expansion mismatch: " + expanded);
        }

        System.out.println("QuickCommandsTest: ALL PASSED");
    }
}
