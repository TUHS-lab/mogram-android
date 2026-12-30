// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java parser for dot-prefixed quick chat commands (.mute, .del, .calc, .cr, etc.)
 * and user-configured aliases ("rm = del").
 */
public final class QuickCommandsParser {
    private QuickCommandsParser() {
    }

    public static final List<String> KNOWN_COMMANDS = Collections.unmodifiableList(Arrays.asList(
            "mute", "unmute", "ban", "unban", "kick",
            "del", "pin", "unpin", "id", "save",
            "tr", "calc", "cr", "archive", "unarchive",
            "dl", "tag", "note", "snip", "help"
    ));

    private static final Set<String> FREE_TEXT_COMMANDS = new HashSet<>(Arrays.asList(
            "tr", "calc", "cr", "tag", "note", "snip"
    ));

    private static final Pattern COMMAND_RE = Pattern.compile(
            "^\\.([\\p{L}\\d_]+)(?:\\s+(.+))?$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL | Pattern.UNICODE_CASE);

    private static final Pattern NUMBER_RE = Pattern.compile(
            "^(\\d+)\\s*([mhdwмчдн]?)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    public static final class AliasEntry {
        public final String alias;
        public final String command;

        public AliasEntry(String alias, String command) {
            this.alias = alias;
            this.command = command;
        }
    }

    public static final class ParsedCommand {
        public final String command;
        public final String arg;
        public final boolean hasNumber;
        public final int numberValue;
        public final int durationSeconds;
        public final boolean isAll;

        ParsedCommand(String command, String arg, boolean hasNumber, int numberValue, int durationSeconds, boolean isAll) {
            this.command = command;
            this.arg = arg;
            this.hasNumber = hasNumber;
            this.numberValue = numberValue;
            this.durationSeconds = durationSeconds;
            this.isAll = isAll;
        }
    }

    public static List<AliasEntry> parseAliases(String text) {
        if (text == null || text.isEmpty()) {
            return Collections.emptyList();
        }
        List<AliasEntry> out = new ArrayList<>();
        String[] lines = text.split("\n");
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) {
                continue;
            }
            String[] parts = line.indexOf('=') >= 0
                    ? line.split("=", 3)
                    : line.split("\\s+");
            if (parts.length != 2) {
                continue;
            }
            String alias = stripLeadingDots(parts[0].trim().toLowerCase(Locale.ROOT));
            String command = stripLeadingDots(parts[1].trim().toLowerCase(Locale.ROOT));
            if (!alias.isEmpty() && KNOWN_COMMANDS.contains(command)) {
                out.add(new AliasEntry(alias, command));
            }
        }
        return out;
    }

    public static String serializeAliases(List<AliasEntry> list) {
        if (list == null || list.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            AliasEntry e = list.get(i);
            if (i > 0) sb.append('\n');
            sb.append(e.alias).append(" = ").append(e.command);
        }
        return sb.toString();
    }

    private static String stripLeadingDots(String s) {
        int i = 0;
        while (i < s.length() && s.charAt(i) == '.') {
            i++;
        }
        return s.substring(i);
    }

    public static String resolveAlias(String word, String aliasesConfig) {
        if (word == null) {
            return "";
        }
        String low = word.toLowerCase(Locale.ROOT);
        for (AliasEntry entry : parseAliases(aliasesConfig)) {
            if (entry.alias.equals(low)) {
                return entry.command;
            }
        }
        return low;
    }

    public static ParsedCommand parse(String rawText, String aliasesConfig) {
        if (rawText == null) {
            return null;
        }
        String trimmed = rawText.trim();
        Matcher m = COMMAND_RE.matcher(trimmed);
        if (!m.matches()) {
            return null;
        }
        String command = resolveAlias(m.group(1), aliasesConfig);
        if (!KNOWN_COMMANDS.contains(command)) {
            return null;
        }
        String arg = m.group(2) != null ? m.group(2).trim() : "";
        boolean isAll = "all".equalsIgnoreCase(arg);
        Matcher nm = NUMBER_RE.matcher(arg);
        boolean hasNumber = nm.matches();
        if (!FREE_TEXT_COMMANDS.contains(command) && !arg.isEmpty() && !isAll && !hasNumber) {
            return null;
        }
        int numVal = 0;
        int seconds = 0;
        if (hasNumber) {
            try {
                numVal = Integer.parseInt(nm.group(1));
            } catch (NumberFormatException e) {
                return null;
            }
            String unit = nm.group(2) != null ? nm.group(2).toLowerCase(Locale.ROOT) : "";
            int mul;
            if ("h".equals(unit) || "ч".equals(unit)) {
                mul = 3600;
            } else if ("d".equals(unit) || "д".equals(unit)) {
                mul = 86400;
            } else if ("w".equals(unit) || "н".equals(unit)) {
                mul = 7 * 86400;
            } else {
                mul = 60;
            }
            long total = (long) numVal * mul;
            seconds = total > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) total;
        }
        return new ParsedCommand(command, arg, hasNumber, numVal, seconds, isAll);
    }

    public static String[] calcPreview(String rawText, String aliasesConfig) {
        ParsedCommand cmd = parse(rawText, aliasesConfig);
        if (cmd == null || !"calc".equals(cmd.command) || cmd.arg.isEmpty()) {
            return null;
        }
        Double v = InlineEvaluator.evaluateCalc(cmd.arg);
        if (v == null) {
            return null;
        }
        return new String[]{cmd.arg, InlineEvaluator.formatNumber(v)};
    }

    public static InlineEvaluator.Conversion crPreview(String rawText, String aliasesConfig, Map<String, Double> rates) {
        ParsedCommand cmd = parse(rawText, aliasesConfig);
        if (cmd == null || !"cr".equals(cmd.command) || cmd.arg.isEmpty()) {
            return null;
        }
        return InlineEvaluator.convertCurrencyCommand(cmd.arg, rates);
    }

    public static String expandSnippets(String text, Map<String, String> snippets) {
        if (text == null || text.indexOf(';') < 0 || snippets == null || snippets.isEmpty()) {
            return text;
        }
        Pattern re = Pattern.compile("(^|(?<=\\s));([\\p{L}\\d_]{1,24})(?![\\p{L}\\d_])");
        Matcher m = re.matcher(text);
        StringBuffer sb = new StringBuffer();
        boolean any = false;
        while (m.find()) {
            String key = m.group(2).toLowerCase(Locale.ROOT);
            String val = snippets.get(key);
            if (val != null) {
                any = true;
                String prefix = m.group(1) != null ? m.group(1) : "";
                m.appendReplacement(sb, Matcher.quoteReplacement(prefix + val));
            }
        }
        if (!any) {
            return text;
        }
        m.appendTail(sb);
        return sb.toString();
    }
}
