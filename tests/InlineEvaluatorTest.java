// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later

import org.telegram.messenger.mogram.InlineEvaluator;

import java.util.HashMap;
import java.util.Map;

public class InlineEvaluatorTest {
    public static void main(String[] args) {
        InlineEvaluator.Options opts = InlineEvaluator.Options.defaults();
        Map<String, Double> rates = new HashMap<>();
        rates.put("usd", 1.0);
        rates.put("eur", 0.9);
        rates.put("rub", 90.0);
        rates.put("ton", 0.2); // 1 ton = 5 usd => 1 usd = 0.2 ton
        rates.put("usdt", 1.0);

        // Math AST
        assertVal("2+2", opts, rates, "4");
        assertVal("(3 + 5) * 2 - 4/2 =", opts, rates, "14");
        assertVal("sqrt(81) + 2^3", opts, rates, "17");
        assertVal("200 * 15%", opts, rates, "30");
        assertNull(InlineEvaluator.evaluate("42", opts, rates));
        assertVal("42=", opts, rates, "42");

        // Degrees vs radians
        InlineEvaluator.Options degOpts = new InlineEvaluator.Options(true, true, true, true, true);
        assertVal("sin(90)", degOpts, rates, "1");

        // Units (EN + RU)
        assertVal("5 km in m", opts, rates, "5000 m");
        assertVal("100 c to f", opts, rates, "212 f");
        assertVal("2 кг в г", opts, rates, "2000 г");
        assertVal("10 kib to b", opts, rates, "10240 b");

        // Currency inline & .cr
        InlineEvaluator.Result cur = InlineEvaluator.evaluate("10 usd to rub", opts, rates);
        if (cur == null || !cur.value.contains("900") || !cur.value.contains("RUB")) {
            throw new AssertionError("Expected currency conversion for 10 usd to rub, got " + (cur == null ? "null" : cur.value));
        }

        InlineEvaluator.Conversion cr = InlineEvaluator.convertCurrencyCommand("2 ton usdt rub xtr", rates);
        if (cr == null || cr.needsRates || !cr.compact.contains("10.00 USDT") || !cr.compact.contains("900.00 ₽")) {
            throw new AssertionError("Unexpected .cr output: " + (cr == null ? "null" : cr.compact));
        }

        // Glued suffix + Russian layout typo ("2к ерг" / "1.5k rub to usd")
        InlineEvaluator.Conversion crGlued = InlineEvaluator.convertCurrencyCommand("2k stars rub", rates);
        if (crGlued == null || crGlued.needsRates || !crGlued.compact.contains("2\u202F700.00 ₽")) {
            throw new AssertionError("Unexpected glued .cr output: " + (crGlued == null ? "null" : crGlued.compact));
        }

        // Timezones
        InlineEvaluator.Result tz = InlineEvaluator.evaluate("12:00 msk in utc", opts, rates, 1700000000000L);
        if (tz == null || !tz.value.contains("09:00")) {
            throw new AssertionError("Expected 09:00 UTC for 12:00 msk, got " + (tz == null ? "null" : tz.value));
        }

        System.out.println("InlineEvaluatorTest: ALL PASSED");
    }

    private static void assertVal(String expr, InlineEvaluator.Options opts, Map<String, Double> rates, String expected) {
        InlineEvaluator.Result res = InlineEvaluator.evaluate(expr, opts, rates);
        if (res == null || !expected.equals(res.value)) {
            throw new AssertionError("For '" + expr + "' expected '" + expected + "' got '" + (res == null ? "null" : res.value) + "'");
        }
    }

    private static void assertNull(Object o) {
        if (o != null) {
            throw new AssertionError("Expected null, got " + o);
        }
    }
}
