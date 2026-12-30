// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
import org.telegram.messenger.mogram.RegexMessageFilter;

import java.util.Collections;
import java.util.List;

/**
 * Pure-Java unit tests for RegexMessageFilter.
 */
public final class RegexMessageFilterTest {
    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        assertTrue(RegexMessageFilter.hasDangerousNestedQuantifiers("(a+)+"), "nested + should be flagged");
        assertTrue(RegexMessageFilter.hasDangerousNestedQuantifiers("(a|aa)*"), "alternation under * should be flagged");
        assertTrue(!RegexMessageFilter.hasDangerousNestedQuantifiers("\\bpromo\\d+\\b"), "normal pattern should be safe");

        List<RegexMessageFilter.Rule> rules = RegexMessageFilter.parseRules("i|crypto\\s+giveaway\nir|important_word");
        assertTrue(rules.size() == 2, "parsed 2 rules");
        assertTrue(RegexMessageFilter.matchesAny("Free CRYPTO GIVEAWAY now", rules), "case insensitive rule matches");

        List<RegexMessageFilter.Rule> normalOnly = Collections.singletonList(rules.get(0));
        assertTrue(!RegexMessageFilter.matchesAny("Hello friend", normalOnly), "normal message passes");

        String ser = RegexMessageFilter.serializeRules(rules);
        assertTrue(ser.contains("i|crypto"), "serialize preserves flags and pattern");

        System.out.println("RegexMessageFilterTest OK");
    }
}
