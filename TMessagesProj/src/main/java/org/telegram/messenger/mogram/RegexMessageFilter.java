// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Pure-Java regex message filter engine with ReDoS nested-quantifier guard.
 * Matches Desktop mogram_history_filters.cpp logic. Zero Android imports for unit tests.
 */
public final class RegexMessageFilter {
    public static final int MAX_PATTERN_LEN = 256;
    private static final int MAX_TEXT_SCAN_LEN = 4096;

    public static final class Rule {
        public String pattern = "";
        public boolean ignoreCase = true;
        public boolean reversed = false;
        public boolean enabled = true;
        public Pattern compiled;
    }

    private RegexMessageFilter() {
    }

    /**
     * Conservative check against catastrophic backtracking patterns like (a+)+ or (a|aa)+.
     */
    public static boolean hasDangerousNestedQuantifiers(String pattern) {
        if (pattern == null) {
            return false;
        }
        List<Boolean> quantifiedStack = new ArrayList<>();
        boolean inCharClass = false;
        for (int i = 0; i < pattern.length(); i++) {
            char ch = pattern.charAt(i);
            if (inCharClass) {
                if (ch == ']') {
                    inCharClass = false;
                } else if (ch == '\\') {
                    i++;
                }
                continue;
            }
            if (ch == '\\') {
                i++;
            } else if (ch == '[') {
                inCharClass = true;
            } else if (ch == '(') {
                quantifiedStack.add(false);
            } else if (ch == ')') {
                if (quantifiedStack.isEmpty()) {
                    return false;
                }
                boolean bodyHas = quantifiedStack.remove(quantifiedStack.size() - 1);
                int j = i + 1;
                while (j < pattern.length() && Character.isWhitespace(pattern.charAt(j))) {
                    j++;
                }
                boolean outer = j < pattern.length()
                    && (pattern.charAt(j) == '*' || pattern.charAt(j) == '+' || pattern.charAt(j) == '{');
                if (bodyHas && outer) {
                    return true;
                }
                if (outer && !quantifiedStack.isEmpty()) {
                    quantifiedStack.set(quantifiedStack.size() - 1, true);
                }
            } else if (ch == '|' || ch == '*' || ch == '+' || ch == '{') {
                if (!quantifiedStack.isEmpty()) {
                    quantifiedStack.set(quantifiedStack.size() - 1, true);
                }
            }
        }
        return false;
    }

    public static Pattern compileSafe(String pattern, boolean ignoreCase) {
        if (pattern == null) {
            return null;
        }
        String p = pattern.trim();
        if (p.isEmpty() || p.length() > MAX_PATTERN_LEN || hasDangerousNestedQuantifiers(p)) {
            return null;
        }
        try {
            int flags = ignoreCase ? Pattern.CASE_INSENSITIVE : 0;
            return Pattern.compile(p, flags);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isValid(String pattern, boolean ignoreCase) {
        return compileSafe(pattern, ignoreCase) != null;
    }

    /**
     * Format on disk / settings string: one rule per line as flags|pattern
     * where flags is e.g. "i" (ignoreCase), "r" (reversed), "x" (disabled).
     */
    public static List<Rule> parseRules(String raw) {
        List<Rule> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        String[] lines = raw.split("\\r?\\n");
        for (String line : lines) {
            if (line == null || line.isEmpty()) {
                continue;
            }
            int sep = line.indexOf('|');
            if (sep <= 0) {
                continue;
            }
            String flags = line.substring(0, sep);
            String pat = line.substring(sep + 1);
            Rule r = new Rule();
            r.ignoreCase = flags.contains("i");
            r.reversed = flags.contains("r");
            r.enabled = !flags.contains("x");
            r.pattern = pat;
            if (r.enabled) {
                r.compiled = compileSafe(pat, r.ignoreCase);
            }
            out.add(r);
        }
        return out;
    }

    public static String serializeRules(List<Rule> rules) {
        if (rules == null || rules.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Rule r : rules) {
            if (r == null || r.pattern == null || r.pattern.trim().isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(r.ignoreCase ? 'i' : '-');
            if (r.reversed) {
                sb.append('r');
            }
            if (!r.enabled) {
                sb.append('x');
            }
            sb.append('|').append(r.pattern.replace("\n", " ").replace("\r", ""));
        }
        return sb.toString();
    }

    public static boolean matchesAny(String text, List<Rule> rules) {
        if (text == null || text.isEmpty() || rules == null || rules.isEmpty()) {
            return false;
        }
        String bounded = text.length() > MAX_TEXT_SCAN_LEN ? text.substring(0, MAX_TEXT_SCAN_LEN) : text;
        for (Rule r : rules) {
            if (!r.enabled || r.compiled == null) {
                continue;
            }
            boolean found = r.compiled.matcher(bounded).find();
            if (r.reversed) {
                found = !found;
            }
            if (found) {
                return true;
            }
        }
        return false;
    }
}

