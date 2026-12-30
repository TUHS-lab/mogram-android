// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java offline inline evaluator (math AST, unit conversions, timezones, and currency/.cr helper).
 * Mirrors desktop Mogram::Inline line by line.
 */
public final class InlineEvaluator {
    private InlineEvaluator() {
    }

    public static final int MAX_LENGTH = 256;
    private static final int MAX_OPERATIONS = 128;
    private static final int MAX_DEPTH = 32;
    public static final double STAR_USD = 0.015;

    public enum Kind {
        MATH,
        UNIT,
        CURRENCY,
        TIMEZONE
    }

    public static final class Options {
        public final boolean math;
        public final boolean units;
        public final boolean currency;
        public final boolean timeZones;
        public final boolean degrees;

        public Options(boolean math, boolean units, boolean currency, boolean timeZones, boolean degrees) {
            this.math = math;
            this.units = units;
            this.currency = currency;
            this.timeZones = timeZones;
            this.degrees = degrees;
        }

        public static Options defaults() {
            return new Options(true, true, true, true, false);
        }
    }

    public static final class Result {
        public final Kind kind;
        public final String value;
        public final boolean needsRates;

        public Result(Kind kind, String value, boolean needsRates) {
            this.kind = kind;
            this.value = value == null ? "" : value;
            this.needsRates = needsRates;
        }
    }

    public static final class Conversion {
        public final String text;
        public final String compact;
        public final boolean needsRates;

        public Conversion(String text, String compact, boolean needsRates) {
            this.text = text == null ? "" : text;
            this.compact = compact == null ? "" : compact;
            this.needsRates = needsRates;
        }
    }

    static String formatNumber(double value) {
        if (value == 0.0) {
            return "0";
        }
        if (Math.abs(value - Math.rint(value)) < 1e-11 && Math.abs(value) < 1e15) {
            return Long.toString(Math.round(value));
        }
        String s = String.format(Locale.US, "%.12g", value);
        int eIdx = s.indexOf('e');
        if (eIdx < 0) {
            eIdx = s.indexOf('E');
        }
        if (eIdx < 0 && s.indexOf('.') >= 0) {
            int end = s.length();
            while (end > 0 && s.charAt(end - 1) == '0') {
                end--;
            }
            if (end > 0 && s.charAt(end - 1) == '.') {
                end--;
            }
            s = s.substring(0, end);
        }
        return s;
    }

    private static final class Parser {
        private final String text;
        private final boolean degrees;
        private int at = 0;
        private int depth = 0;
        private int operations = 0;
        private boolean valid = true;

        Parser(String raw, boolean degrees) {
            this.degrees = degrees;
            this.text = raw.replace('\u00d7', '*')
                    .replace('\u00f7', '/')
                    .replace('\u2212', '-')
                    .replace("\u03c0", "pi");
        }

        Double parse() {
            double v = expression();
            space();
            if (valid && at == text.length() && Double.isFinite(v)) {
                return v;
            }
            return null;
        }

        private void space() {
            while (at < text.length() && Character.isWhitespace(text.charAt(at))) {
                at++;
            }
        }

        private boolean take(char ch) {
            space();
            if (at >= text.length() || text.charAt(at) != ch) {
                return false;
            }
            at++;
            if (++operations > MAX_OPERATIONS) {
                valid = false;
            }
            return true;
        }

        private double expression() {
            double v = term();
            while (valid) {
                if (take('+')) {
                    v += term();
                } else if (take('-')) {
                    v -= term();
                } else {
                    break;
                }
            }
            return v;
        }

        private double term() {
            double v = unary();
            while (valid) {
                if (take('*')) {
                    v *= unary();
                } else if (take('/')) {
                    double d = unary();
                    if (d == 0.0) {
                        valid = false;
                    } else {
                        v /= d;
                    }
                } else {
                    break;
                }
            }
            return v;
        }

        private double unary() {
            if (++depth > MAX_DEPTH) {
                valid = false;
                depth--;
                return 0.0;
            }
            double v;
            if (take('+')) {
                v = unary();
            } else if (take('-')) {
                v = -unary();
            } else {
                v = power();
            }
            depth--;
            return v;
        }

        private double power() {
            double v = atom();
            while (valid && take('%')) {
                v /= 100.0;
            }
            if (valid && take('^')) {
                v = Math.pow(v, unary());
            }
            return v;
        }

        private double atom() {
            space();
            if (!valid || at >= text.length()) {
                valid = false;
                return 0.0;
            }
            if (take('(')) {
                double v = expression();
                if (!take(')')) {
                    valid = false;
                }
                return v;
            }
            int start = at;
            if (Character.isLetter(text.charAt(at))) {
                while (at < text.length() && Character.isLetter(text.charAt(at))) {
                    at++;
                }
                String name = text.substring(start, at).toLowerCase(Locale.ROOT);
                if ("pi".equals(name)) {
                    return Math.PI;
                }
                if ("e".equals(name)) {
                    return Math.E;
                }
                if (!take('(')) {
                    valid = false;
                    return 0.0;
                }
                double arg = expression();
                if (!take(')')) {
                    valid = false;
                }
                double angle = degrees ? Math.toRadians(arg) : arg;
                switch (name) {
                    case "sqrt": return Math.sqrt(arg);
                    case "abs": return Math.abs(arg);
                    case "sin": return Math.sin(angle);
                    case "cos": return Math.cos(angle);
                    case "tan": return Math.tan(angle);
                    case "ln": return Math.log(arg);
                    case "log": return Math.log10(arg);
                    case "exp": return Math.exp(arg);
                    case "floor": return Math.floor(arg);
                    case "ceil": return Math.ceil(arg);
                    case "round": return Math.rint(arg);
                    default:
                        valid = false;
                        return 0.0;
                }
            }
            boolean decimal = false;
            while (at < text.length()) {
                char c = text.charAt(at);
                if (Character.isDigit(c)) {
                    at++;
                } else if (c == '.' && !decimal) {
                    decimal = true;
                    at++;
                } else {
                    break;
                }
            }
            if (at < text.length() && (text.charAt(at) == 'e' || text.charAt(at) == 'E')) {
                at++;
                if (at < text.length() && (text.charAt(at) == '+' || text.charAt(at) == '-')) {
                    at++;
                }
                while (at < text.length() && Character.isDigit(text.charAt(at))) {
                    at++;
                }
            }
            if (at == start) {
                valid = false;
                return 0.0;
            }
            try {
                return Double.parseDouble(text.substring(start, at));
            } catch (NumberFormatException e) {
                valid = false;
                return 0.0;
            }
        }
    }

    private static final class Unit {
        final List<String> names;
        final int dimension;
        final double scale;
        final double offset;

        Unit(int dimension, double scale, double offset, String... names) {
            this.dimension = dimension;
            this.scale = scale;
            this.offset = offset;
            this.names = Arrays.asList(names);
        }
    }

    private static final List<Unit> UNITS = Arrays.asList(
            new Unit(1, 1.0, 0.0, "m", "meter", "meters", "м"),
            new Unit(1, 1000.0, 0.0, "km", "км"),
            new Unit(1, 0.01, 0.0, "cm", "см"),
            new Unit(1, 0.001, 0.0, "mm", "мм"),
            new Unit(1, 0.0254, 0.0, "in", "inch", "inches", "дюйм"),
            new Unit(1, 0.3048, 0.0, "ft", "foot", "feet"),
            new Unit(1, 0.9144, 0.0, "yd", "yard"),
            new Unit(1, 1609.344, 0.0, "mi", "mile", "miles"),
            new Unit(2, 1.0, 0.0, "kg", "кг"),
            new Unit(2, 0.001, 0.0, "g", "г"),
            new Unit(2, 0.000001, 0.0, "mg", "мг"),
            new Unit(2, 1000.0, 0.0, "t", "tonne", "т"),
            new Unit(2, 0.45359237, 0.0, "lb", "lbs", "pound"),
            new Unit(2, 0.028349523125, 0.0, "oz", "ounce"),
            new Unit(3, 1.0, 0.0, "s", "sec", "с", "сек"),
            new Unit(3, 0.001, 0.0, "ms", "мс"),
            new Unit(3, 60.0, 0.0, "min", "мин"),
            new Unit(3, 3600.0, 0.0, "h", "hr", "hour", "ч"),
            new Unit(3, 86400.0, 0.0, "d", "day", "д"),
            new Unit(4, 1.0, 273.15, "c", "°c", "celsius"),
            new Unit(4, 5.0 / 9.0, 255.3722222222222, "f", "°f", "fahrenheit"),
            new Unit(4, 1.0, 0.0, "k", "kelvin"),
            new Unit(5, 1.0, 0.0, "m/s", "м/с"),
            new Unit(5, 1.0 / 3.6, 0.0, "km/h", "км/ч", "kph"),
            new Unit(5, 0.44704, 0.0, "mph"),
            new Unit(5, 1852.0 / 3600.0, 0.0, "knot", "knots", "kn"),
            new Unit(6, 1.0, 0.0, "m2", "m²", "м2", "м²"),
            new Unit(6, 1000000.0, 0.0, "km2", "km²", "км²"),
            new Unit(6, 10000.0, 0.0, "ha", "га"),
            new Unit(6, 4046.8564224, 0.0, "acre", "acres"),
            new Unit(6, 0.09290304, 0.0, "ft2", "ft²"),
            new Unit(7, 1.0, 0.0, "l", "liter", "litre", "л"),
            new Unit(7, 0.001, 0.0, "ml", "мл"),
            new Unit(7, 1000.0, 0.0, "m3", "m³", "м³"),
            new Unit(7, 3.785411784, 0.0, "gal", "usgal"),
            new Unit(8, 1.0, 0.0, "b", "byte", "bytes", "байт"),
            new Unit(8, 0.125, 0.0, "bit", "bits", "бит"),
            new Unit(8, 1000.0, 0.0, "kb", "кб"),
            new Unit(8, 1000000.0, 0.0, "mb", "мб"),
            new Unit(8, 1000000000.0, 0.0, "gb", "гб"),
            new Unit(8, 1000000000000.0, 0.0, "tb", "тб"),
            new Unit(8, 1024.0, 0.0, "kib"),
            new Unit(8, 1048576.0, 0.0, "mib"),
            new Unit(8, 1073741824.0, 0.0, "gib"),
            new Unit(9, 1.0, 0.0, "rad", "radian"),
            new Unit(9, Math.PI / 180.0, 0.0, "deg", "degree", "°")
    );

    private static Unit findUnit(String name) {
        String low = name.toLowerCase(Locale.ROOT);
        for (Unit u : UNITS) {
            if (u.names.contains(low)) {
                return u;
            }
        }
        return null;
    }

    private static final Map<String, String> TZ_ALIASES = new HashMap<>();
    private static final Map<String, String> AVAILABLE_ZONES = new HashMap<>();

    static {
        TZ_ALIASES.put("utc", "UTC");
        TZ_ALIASES.put("gmt", "UTC");
        TZ_ALIASES.put("msk", "Europe/Moscow");
        TZ_ALIASES.put("мск", "Europe/Moscow");
        TZ_ALIASES.put("moscow", "Europe/Moscow");
        TZ_ALIASES.put("москва", "Europe/Moscow");
        TZ_ALIASES.put("london", "Europe/London");
        TZ_ALIASES.put("лондон", "Europe/London");
        TZ_ALIASES.put("berlin", "Europe/Berlin");
        TZ_ALIASES.put("берлин", "Europe/Berlin");
        TZ_ALIASES.put("new york", "America/New_York");
        TZ_ALIASES.put("nyc", "America/New_York");
        TZ_ALIASES.put("tokyo", "Asia/Tokyo");
        TZ_ALIASES.put("токио", "Asia/Tokyo");
        TZ_ALIASES.put("novosibirsk", "Asia/Novosibirsk");
        TZ_ALIASES.put("новосибирск", "Asia/Novosibirsk");
        for (String id : ZoneId.getAvailableZoneIds()) {
            AVAILABLE_ZONES.put(id.toLowerCase(Locale.ROOT), id);
        }
    }

    private static final Pattern TZ_OFFSET_RE = Pattern.compile("^(?:utc|gmt)([+-])(\\d{1,2})(?::?(\\d{2}))?$");
    private static final Pattern TIME_QUERY_RE = Pattern.compile(
            "^(?:(\\d{4}-\\d{2}-\\d{2})\\s+)?(\\d{1,2}:\\d{2}|now|сейчас)\\s+(.+?)\\s+(?:to|in|в|->|→)\\s+(.+)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern CONVERSION_RE = Pattern.compile(
            "^([+-]?(?:\\d+(?:[.,]\\d+)?|[.,]\\d+))\\s*([^\\s]+)\\s+(?:to|in|в|->|→)\\s+([^\\s]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern CURRENCY_CODE_RE = Pattern.compile("^[A-Za-z]{3}$");
    private static final Pattern MEANINGFUL_MATH_RE = Pattern.compile(
            "[+*/^%()\u00d7\u00f7\u03c0]|[0-9.)]\\s*-|(?:pi|sqrt|sin|cos|tan|log|ln|abs|exp|floor|ceil|round)");

    private static ZoneId resolveZone(String raw) {
        String key = raw.trim().toLowerCase(Locale.ROOT);
        String alias = TZ_ALIASES.get(key);
        if (alias != null) {
            return ZoneId.of(alias);
        }
        Matcher m = TZ_OFFSET_RE.matcher(key);
        if (m.matches()) {
            int hours = Integer.parseInt(m.group(2));
            int minutes = m.group(3) != null ? Integer.parseInt(m.group(3)) : 0;
            if (hours > 14 || minutes > 59 || (hours == 14 && minutes > 0)) {
                return null;
            }
            int sign = "-".equals(m.group(1)) ? -1 : 1;
            return ZoneOffset.ofTotalSeconds(sign * (hours * 3600 + minutes * 60));
        }
        if (key.indexOf('/') < 0) {
            return null;
        }
        String canonical = AVAILABLE_ZONES.get(key);
        return canonical != null ? ZoneId.of(canonical) : null;
    }

    private static Result evaluateTime(String input, long nowMillis) {
        Matcher m = TIME_QUERY_RE.matcher(input);
        if (!m.matches()) {
            return null;
        }
        ZoneId src = resolveZone(m.group(3));
        ZoneId dst = resolveZone(m.group(4));
        if (src == null || dst == null) {
            return null;
        }
        ZonedDateTime moment = Instant.ofEpochMilli(nowMillis).atZone(src);
        String timeStr = m.group(2);
        if (timeStr.indexOf(':') >= 0) {
            String[] parts = timeStr.split(":");
            int h = Integer.parseInt(parts[0]);
            int min = Integer.parseInt(parts[1]);
            if (h < 0 || h > 23 || min < 0 || min > 59) {
                return null;
            }
            try {
                LocalDate date = (m.group(1) == null || m.group(1).isEmpty())
                        ? moment.toLocalDate()
                        : LocalDate.parse(m.group(1));
                moment = ZonedDateTime.of(LocalDateTime.of(date, LocalTime.of(h, min)), src);
            } catch (Exception e) {
                return null;
            }
        }
        ZonedDateTime converted = moment.withZoneSameInstant(dst);
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z", Locale.US);
        return new Result(Kind.TIMEZONE, converted.format(fmt), false);
    }

    public static Result evaluate(String text, Options options, Map<String, Double> usdRates) {
        return evaluate(text, options, usdRates, System.currentTimeMillis());
    }

    public static Result evaluate(String text, Options options, Map<String, Double> usdRates, long nowMillis) {
        if (text == null || text.length() > MAX_LENGTH || text.indexOf('\n') >= 0) {
            return null;
        }
        Options opt = options != null ? options : Options.defaults();
        Map<String, Double> rates = usdRates != null ? usdRates : Collections.emptyMap();
        String trimmedOrig = text.trim();
        String input = trimmedOrig;
        if (input.endsWith("=")) {
            input = input.substring(0, input.length() - 1).trim();
        }
        if (input.isEmpty()) {
            return null;
        }
        if (opt.timeZones) {
            Result tz = evaluateTime(input, nowMillis);
            if (tz != null) {
                return tz;
            }
        }
        Matcher conv = CONVERSION_RE.matcher(input);
        if (conv.matches()) {
            double amount;
            try {
                amount = Double.parseDouble(conv.group(1).replace(',', '.'));
            } catch (NumberFormatException e) {
                return null;
            }
            if (!Double.isFinite(amount)) {
                return null;
            }
            String from = conv.group(2);
            String to = conv.group(3);
            if (opt.units) {
                Unit source = findUnit(from);
                Unit target = findUnit(to);
                if (source != null && target != null && source.dimension == target.dimension) {
                    double base = amount * source.scale + source.offset;
                    if (source.dimension == 4 && base < -1e-10) {
                        return null;
                    }
                    double adjusted = (source.dimension == 4 && Math.abs(base) < 1e-10) ? 0.0 : base;
                    double value = (adjusted - target.offset) / target.scale;
                    if (Double.isFinite(value)) {
                        return new Result(Kind.UNIT, formatNumber(value) + " " + to, false);
                    }
                }
            }
            if (opt.currency && CURRENCY_CODE_RE.matcher(from).matches() && CURRENCY_CODE_RE.matcher(to).matches()) {
                Double sRate = rates.get(from.toLowerCase(Locale.ROOT));
                Double tRate = rates.get(to.toLowerCase(Locale.ROOT));
                if (sRate == null || tRate == null) {
                    return rates.isEmpty() ? new Result(Kind.CURRENCY, "", true) : null;
                }
                if (sRate <= 0.0 || tRate <= 0.0) {
                    return null;
                }
                double value = amount / sRate * tRate;
                if (Double.isFinite(value)) {
                    return new Result(Kind.CURRENCY, "\u2248 " + formatNumber(value) + " " + to.toUpperCase(Locale.ROOT), false);
                }
            }
            return null;
        }
        if (!opt.math) {
            return null;
        }
        if (!MEANINGFUL_MATH_RE.matcher(input).find() && !trimmedOrig.endsWith("=")) {
            return null;
        }
        Double value = new Parser(input, opt.degrees).parse();
        return value != null ? new Result(Kind.MATH, formatNumber(value), false) : null;
    }

    public static Double evaluateCalc(String expr) {
        if (expr == null) {
            return null;
        }
        String normalized = expr.trim().replace(',', '.');
        if (normalized.isEmpty()) {
            return null;
        }
        return new Parser(normalized, false).parse();
    }

    private static String swapLayout(String word, boolean toRussian) {
        final String latin = "qwertyuiop[]asdfghjkl;'zxcvbnm,./`";
        final String cyr = "йцукенгшщзхъфывапролджэячсмитьбю.ё";
        String from = toRussian ? latin : cyr;
        String to = toRussian ? cyr : latin;
        StringBuilder sb = new StringBuilder(word.length());
        for (int i = 0; i < word.length(); i++) {
            char c = word.charAt(i);
            int idx = from.indexOf(c);
            sb.append(idx >= 0 ? to.charAt(idx) : c);
        }
        return sb.toString();
    }

    private static final Map<String, String> CURRENCY_ALIASES = new HashMap<>();
    private static final Map<String, String> CURRENCY_EMOJI = new HashMap<>();
    private static final List<String> CRYPTO_CODES = Arrays.asList(
            "ton", "btc", "eth", "not", "sol", "bnb", "doge", "ltc", "trx", "xrp", "ada", "dot");

    static {
        CURRENCY_ALIASES.put("ton", "ton");
        CURRENCY_ALIASES.put("тон", "ton");
        CURRENCY_ALIASES.put("тонкоин", "ton");
        CURRENCY_ALIASES.put("toncoin", "ton");
        CURRENCY_ALIASES.put("gram", "ton");
        CURRENCY_ALIASES.put("грам", "ton");
        CURRENCY_ALIASES.put("грамм", "ton");
        CURRENCY_ALIASES.put("граммы", "ton");
        CURRENCY_ALIASES.put("грамы", "ton");
        CURRENCY_ALIASES.put("грамов", "ton");
        CURRENCY_ALIASES.put("тона", "ton");
        CURRENCY_ALIASES.put("тонов", "ton");
        CURRENCY_ALIASES.put("usdt", "usdt");
        CURRENCY_ALIASES.put("юсдт", "usdt");
        CURRENCY_ALIASES.put("тезер", "usdt");
        CURRENCY_ALIASES.put("tether", "usdt");
        CURRENCY_ALIASES.put("тетер", "usdt");
        CURRENCY_ALIASES.put("usd", "usd");
        CURRENCY_ALIASES.put("$", "usd");
        CURRENCY_ALIASES.put("доллар", "usd");
        CURRENCY_ALIASES.put("доллара", "usd");
        CURRENCY_ALIASES.put("долларов", "usd");
        CURRENCY_ALIASES.put("бакс", "usd");
        CURRENCY_ALIASES.put("баксов", "usd");
        CURRENCY_ALIASES.put("баксы", "usd");
        CURRENCY_ALIASES.put("дол", "usd");
        CURRENCY_ALIASES.put("rub", "rub");
        CURRENCY_ALIASES.put("₽", "rub");
        CURRENCY_ALIASES.put("руб", "rub");
        CURRENCY_ALIASES.put("рубль", "rub");
        CURRENCY_ALIASES.put("рубля", "rub");
        CURRENCY_ALIASES.put("рублей", "rub");
        CURRENCY_ALIASES.put("р", "rub");
        CURRENCY_ALIASES.put("деревянных", "rub");
        CURRENCY_ALIASES.put("eur", "eur");
        CURRENCY_ALIASES.put("€", "eur");
        CURRENCY_ALIASES.put("евро", "eur");
        CURRENCY_ALIASES.put("btc", "btc");
        CURRENCY_ALIASES.put("биткоин", "btc");
        CURRENCY_ALIASES.put("биток", "btc");
        CURRENCY_ALIASES.put("eth", "eth");
        CURRENCY_ALIASES.put("эфир", "eth");
        CURRENCY_ALIASES.put("эфириум", "eth");
        CURRENCY_ALIASES.put("stars", "xtr");
        CURRENCY_ALIASES.put("star", "xtr");
        CURRENCY_ALIASES.put("xtr", "xtr");
        CURRENCY_ALIASES.put("звезд", "xtr");
        CURRENCY_ALIASES.put("звёзд", "xtr");
        CURRENCY_ALIASES.put("звезды", "xtr");
        CURRENCY_ALIASES.put("звёзды", "xtr");
        CURRENCY_ALIASES.put("звезда", "xtr");
        CURRENCY_ALIASES.put("звёзда", "xtr");
        CURRENCY_ALIASES.put("⭐", "xtr");
        CURRENCY_ALIASES.put("⭐️", "xtr");
        CURRENCY_ALIASES.put("★", "xtr");

        CURRENCY_EMOJI.put("ton", "💎");
        CURRENCY_EMOJI.put("usdt", "💵");
        CURRENCY_EMOJI.put("usd", "💵");
        CURRENCY_EMOJI.put("rub", "🇷🇺");
        CURRENCY_EMOJI.put("xtr", "⭐");
        CURRENCY_EMOJI.put("eur", "💶");
        CURRENCY_EMOJI.put("btc", "🟠");
        CURRENCY_EMOJI.put("eth", "🔷");
    }

    private static final Pattern LATIN_2_10_RE = Pattern.compile("^[a-z]{2,10}$");
    private static final Pattern ANY_LATIN_2_10_RE = Pattern.compile("^[a-zA-Z]{2,10}$");
    private static final Pattern DECIMAL_COMMA_RE = Pattern.compile("(?<=\\d),(?=\\d)");
    private static final Pattern SEP_RE = Pattern.compile("[,;]+|->|→|=|\\s+");
    private static final Pattern GLUED_RE = Pattern.compile("^(\\d+(?:\\.\\d+)?(?:kk|кк|k|к|m|м)?)([^\\d.].*)$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern AMOUNT_RE = Pattern.compile("^(\\d+(?:\\.\\d+)?)(kk|кк|k|к|m|м)?$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static String currencyCode(String raw, Map<String, Double> rates) {
        String low = raw.toLowerCase(Locale.ROOT);
        String[] candidates = new String[]{low, swapLayout(low, true), swapLayout(low, false)};
        for (String c : candidates) {
            String a = CURRENCY_ALIASES.get(c);
            if (a != null) {
                return a;
            }
            if (LATIN_2_10_RE.matcher(c).matches() && rates.containsKey(c)) {
                return c;
            }
        }
        return "";
    }

    private static String currencyLabel(String code) {
        if ("rub".equals(code)) return "₽";
        if ("xtr".equals(code)) return "⭐";
        return code.toUpperCase(Locale.ROOT);
    }

    private static String currencyName(String code) {
        return "xtr".equals(code) ? "STARS" : code.toUpperCase(Locale.ROOT);
    }

    private static String currencyEmoji(String code) {
        String e = CURRENCY_EMOJI.get(code);
        return e != null ? e : "🪙";
    }

    private static String insertThinSpaces(String integer) {
        StringBuilder sb = new StringBuilder(integer);
        for (int i = sb.length() - 3; i > 0; i -= 3) {
            sb.insert(i, '\u202F');
        }
        return sb.toString();
    }

    static String moneyNumber(double value) {
        double abs = Math.abs(value);
        int digits = (abs >= 100.0) ? 2 : (abs >= 1.0) ? 3 : (abs >= 0.01) ? 5 : 8;
        String text = String.format(Locale.US, "%." + digits + "f", value);
        int dot = text.indexOf('.');
        if (dot >= 0) {
            int end = text.length();
            while (end > dot && text.charAt(end - 1) == '0') {
                end--;
            }
            if (end == dot + 1) {
                end = dot;
            }
            text = text.substring(0, end);
            dot = text.indexOf('.');
        }
        String integer = dot < 0 ? text : text.substring(0, dot);
        String rest = dot < 0 ? "" : text.substring(dot);
        boolean neg = integer.startsWith("-");
        if (neg) {
            integer = integer.substring(1);
        }
        return (neg ? "-" : "") + insertThinSpaces(integer) + rest;
    }

    private static String moneyFor(String code, double value) {
        if ("xtr".equals(code) && Math.abs(value) >= 1.0) {
            return moneyNumber(Math.rint(value));
        }
        if (!CRYPTO_CODES.contains(code) && !"xtr".equals(code) && Math.abs(value) >= 0.01) {
            String text = String.format(Locale.US, "%.2f", Math.abs(value));
            int dot = text.indexOf('.');
            String integer = text.substring(0, dot);
            String rest = text.substring(dot);
            return (value < 0 ? "-" : "") + insertThinSpaces(integer) + rest;
        }
        return moneyNumber(value);
    }

    public static Conversion convertCurrencyCommand(String args, Map<String, Double> usdRates) {
        if (args == null || args.length() > 80 || args.indexOf('\n') >= 0) {
            return null;
        }
        String text = DECIMAL_COMMA_RE.matcher(args.trim()).replaceAll(".");
        List<String> tokens = new ArrayList<>();
        for (String part : SEP_RE.split(text)) {
            if (part == null || part.isEmpty()) {
                continue;
            }
            String low = part.toLowerCase(Locale.ROOT);
            if ("в".equals(low) || "to".equals(low) || "in".equals(low) || "на".equals(low) || "и".equals(low) || "and".equals(low)) {
                continue;
            }
            Matcher g = GLUED_RE.matcher(part);
            if (!AMOUNT_RE.matcher(part).matches() && g.matches()) {
                tokens.add(g.group(1));
                tokens.add(g.group(2));
            } else {
                tokens.add(part);
            }
        }
        if (tokens.isEmpty()) {
            return null;
        }
        double amount = 1.0;
        Matcher am = AMOUNT_RE.matcher(tokens.get(0));
        if (am.matches()) {
            amount = Double.parseDouble(am.group(1));
            String suf = am.group(2) != null ? am.group(2).toLowerCase(Locale.ROOT) : "";
            if ("k".equals(suf) || "к".equals(suf)) {
                amount *= 1e3;
            } else if ("kk".equals(suf) || "кк".equals(suf) || "m".equals(suf) || "м".equals(suf)) {
                amount *= 1e6;
            }
            tokens.remove(0);
        }
        if (tokens.isEmpty() || !Double.isFinite(amount)) {
            return null;
        }
        Map<String, Double> rates = usdRates != null ? new HashMap<>(usdRates) : new HashMap<>();
        if (!rates.isEmpty() && !rates.containsKey("xtr")) {
            rates.put("xtr", 1.0 / STAR_USD);
        }
        List<String> codes = new ArrayList<>();
        for (String token : tokens) {
            String code = currencyCode(token, rates);
            if (code.isEmpty()) {
                if (rates.isEmpty() && ANY_LATIN_2_10_RE.matcher(token).matches()) {
                    return new Conversion("", "", true);
                }
                continue;
            }
            codes.add(code);
        }
        if (codes.isEmpty()) {
            return null;
        }
        if (rates.isEmpty()) {
            return new Conversion("", "", true);
        }
        String source = codes.remove(0);
        Set<String> targets = new LinkedHashSet<>();
        for (String c : codes) {
            if (!c.equals(source)) {
                targets.add(c);
            }
        }
        if (targets.isEmpty()) {
            for (String def : new String[]{"usdt", "xtr", "rub"}) {
                if (!def.equals(source)) {
                    targets.add(def);
                }
            }
        }
        Double from = rates.get(source);
        if (from == null || from <= 0.0) {
            return null;
        }
        List<String> parts = new ArrayList<>();
        List<String> lines = new ArrayList<>();
        lines.add("🔄 " + moneyNumber(amount) + " " + currencyName(source));
        lines.add(currencyName(source) + " " + currencyEmoji(source) + ": " + moneyNumber(amount));
        for (String code : targets) {
            Double to = rates.get(code);
            if (to == null || to <= 0.0) {
                return null;
            }
            double value = amount / from * to;
            if (!Double.isFinite(value)) {
                return null;
            }
            parts.add(moneyFor(code, value) + " " + currencyLabel(code));
            lines.add(currencyName(code) + " " + currencyEmoji(code) + ": " + moneyFor(code, value));
        }
        StringBuilder linesSb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) linesSb.append('\n');
            linesSb.append(lines.get(i));
        }
        StringBuilder partsSb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) partsSb.append(" \u00b7 ");
            partsSb.append(parts.get(i));
        }
        return new Conversion(linesSb.toString(), partsSb.toString(), false);
    }
}
