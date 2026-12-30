// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
import org.telegram.messenger.mogram.StreamerPolicy;
import org.telegram.messenger.mogram.StreamerPolicy.Field;

public final class StreamerPolicyTest {
    private static void check(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("Assertion failed: " + msg);
        }
    }

    private static void checkEq(String actual, String expected, String msg) {
        if (!expected.equals(actual)) {
            throw new AssertionError(msg + ": expected <" + expected + "> but got <" + actual + ">");
        }
    }

    public static void main(String[] args) {
        String d = String.valueOf(StreamerPolicy.DOT);

        // Phone preserves formatting and replaces digits
        checkEq(StreamerPolicy.mask(Field.PHONE, "+7 912 345-67-89"),
            "+" + d + " " + d + d + d + " " + d + d + d + "-" + d + d + "-" + d + d,
            "maskPhone");

        // Username clamps 5..16 dots
        checkEq(StreamerPolicy.mask(Field.USERNAME, "@abc"), "@" + d + d + d + d + d, "short username");
        checkEq(StreamerPolicy.mask(Field.USERNAME, "@tuhss"), "@" + d + d + d + d + d, "normal username");
        checkEq(StreamerPolicy.mask(Field.USERNAME, "plainname"), d + d + d + d + d + d + d + d + d, "no at");

        // Links mask tail after first slash past host
        checkEq(StreamerPolicy.mask(Field.LINK, "https://t.me/mogram"), "https://t.me/" + d + d + d + d + d + d, "https link");
        checkEq(StreamerPolicy.mask(Field.LINK, "t.me/tuhss"), "t.me/" + d + d + d + d + d + d, "bare t.me link");
        checkEq(StreamerPolicy.mask(Field.LINK, "https://t.me"), "https://t.me", "domain only");

        // ID & Name
        checkEq(StreamerPolicy.mask(Field.ID, "6612638154"), StreamerPolicy.dots(9), "maskId");
        checkEq(StreamerPolicy.mask(Field.NAME, "Kierra"), "K" + d + d + d, "maskName");

        // Copy modes
        check(!StreamerPolicy.isCopyBlocked(false, StreamerPolicy.COPY_BLOCK), "inactive does not block");
        check(StreamerPolicy.isCopyBlocked(true, StreamerPolicy.COPY_BLOCK), "active blocks");
        checkEq(StreamerPolicy.forCopy(true, StreamerPolicy.COPY_REAL, Field.USERNAME, "@tuhss"), "@tuhss", "copy real");
        checkEq(StreamerPolicy.forCopy(true, StreamerPolicy.COPY_BLOCK, Field.USERNAME, "@tuhss"), "", "copy block");
        checkEq(StreamerPolicy.forCopy(true, StreamerPolicy.COPY_MASK, Field.USERNAME, "@tuhss"), "@" + d + d + d + d + d, "copy mask");

        System.out.println("StreamerPolicyTest OK");
    }
}
