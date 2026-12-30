// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
import org.telegram.messenger.mogram.ScamGuard;

import java.util.Collections;

/**
 * Pure-Java unit tests for ScamGuard anti-phishing & bait classification.
 */
public final class ScamGuardTest {
    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        assertTrue(ScamGuard.isOfferText("Предложение действует 24 часа"), "RU offer text");
        assertTrue(ScamGuard.isOfferText("User offers you 12 TON for your gift"), "EN offer text");
        assertTrue(ScamGuard.isBuyerBait("Hey, do you sell your @coolname username?"), "EN buyer bait");
        assertTrue(ScamGuard.isBuyerBait("Привет, продаешь юзернейм @abcde?"), "RU buyer bait");
        assertTrue(ScamGuard.isGarantMention("Deal via @super_garant_bot"), "garant bot mention");
        assertTrue(ScamGuard.isAlarmText("Your account has been blocked. Complete identity verification to confirm."), "alarm double phrase");
        assertTrue(!ScamGuard.isAlarmText("Can you pass verification later?"), "single verification phrase is benign");

        assertTrue(
            ScamGuard.REASON_SPOOF_DOMAIN.equals(ScamGuard.linkReason("https://fragment.com/username/abc", "https://fragrnent.xyz/login")),
            "spoofed domain link detected"
        );
        assertTrue(
            ScamGuard.REASON_HIDDEN_MINIAPP.equals(ScamGuard.linkReason("Confirm transaction", "https://t.me/somebot/app?startapp=123")),
            "hidden mini-app detected"
        );
        assertTrue(
            ScamGuard.REASON_OK.equals(ScamGuard.linkReason("fragment.com", "https://fragment.com/usernames")),
            "official fragment host allowed"
        );
        assertTrue(
            ScamGuard.REASON_IMPERSONATION.equals(
                ScamGuard.inspectMessage(
                    "Open Fragment",
                    Collections.singletonList(new ScamGuard.LinkEntity("Fragment Offer", "https://evil-gifts.ru")),
                    true, false, false, false
                )
            ),
            "inspectMessage detects brand impersonation"
        );

        System.out.println("ScamGuardTest OK");
    }
}
