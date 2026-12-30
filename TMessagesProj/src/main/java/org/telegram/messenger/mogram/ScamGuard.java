// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java anti-scam classifier and masked-link analyzer matching Desktop mogram_scam.cpp.
 * Zero Android imports so JVM unit tests run cleanly.
 */
public final class ScamGuard {
    public static final String REASON_OK = "";
    public static final String REASON_FAKE_OFFER = "fake_offer";
    public static final String REASON_ALARM_BAIT = "alarm_bait";
    public static final String REASON_BUYER_BAIT = "buyer_bait";
    public static final String REASON_GARANT = "garant";
    public static final String REASON_SPOOF_DOMAIN = "spoof_domain";
    public static final String REASON_IMPERSONATION = "impersonation";
    public static final String REASON_HIDDEN_MINIAPP = "hidden_miniapp";

    public static final class LinkEntity {
        public final String shownText;
        public final String url;

        public LinkEntity(String shownText, String url) {
            this.shownText = shownText != null ? shownText : "";
            this.url = url != null ? url : "";
        }
    }

    private static final Pattern BUYER_PHRASE = Pattern.compile(
        "(do you (still )?sell|are you (still )?selling|selling your|"
            + "want to buy your|wanna buy your|interested in (buying|your)|buy your|"
            + "(willing|open|ready|happy) (to|for) sell|sell (your |the |this )?user ?name|"
            + "what (amount|price) would you (accept|take)|how much (do you want|would you (take|accept))|"
            + "(offer|price) for your|your user ?name|"
            + "продаёшь|продаешь|продаете|продаёте|куплю (твой|ваш)|выкуплю|интересует (твой|ваш)|"
            + "готов продать|готовы продать|сколько хочешь за|за сколько продашь)",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern BUYER_SUBJECT = Pattern.compile(
        "(@\\w{4,}|user ?name|nft|gift|юзернейм|юзер|подарок|нфт)",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern GARANT_RE = Pattern.compile(
        "(@\\w*(garant|гарант|escrow|guarant)\\w*|"
            + "t\\.me/\\w*(garant|escrow|guarant)\\w*|"
            + "(playerok|funpay|plati|fanpay|player0k)\\W{0,3}(гарант|garant|escrow))",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern ALARM_RE = Pattern.compile(
        "(profile (has been|is|was) (blocked|restricted|frozen|suspended|limited)|"
            + "account (has been|is|was) (blocked|restricted|frozen|suspended|limited)|"
            + "unlock (your )?(profile|account|wallet)|"
            + "(profile|account|wallet|identity) verification|"
            + "verif(y|ication) (to|in order to) (confirm|unlock|restore|continue)|"
            + "account will be (deleted|removed|closed|banned)|"
            + "assets? will be (burned|lost|frozen|deleted)|"
            + "deposit error|pending limits|"
            + "(профиль|аккаунт) (был |была |будет )?(заблокирован|ограничен|заморожен|удал)|"
            + "разблокир\\w+ (профиль|аккаунт|кошел)|"
            + "пройдите верификацию|подтвердите (личность|профиль)|"
            + "активы будут (сожжены|утеряны|заморожены))",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern LOOKS_LIKE_URL = Pattern.compile(
        "^(https?://)?([\\w-]+\\.)+[a-z]{2,}(/\\S*)?$",
        Pattern.CASE_INSENSITIVE
    );

    private static final String[] BRAND_TOKENS = {
        "fragment", "getgems", "portals", "tonkeeper", "playerok", "funpay"
    };

    private static final String[] OFFICIAL_HOSTS = {
        "fragment.com", "getgems.io", "tonkeeper.com", "playerok.com", "funpay.com"
    };

    private ScamGuard() {
    }

    public static boolean isOfferText(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        String low = text.toLowerCase(Locale.ROOT);
        if (low.contains("предложение действует") || low.contains("offer is valid")) {
            return true;
        }
        if (low.contains("предлагает вам") || low.contains("offers you")) {
            return low.contains("за подарок")
                || low.contains("за коллекционный")
                || low.contains("for your gift")
                || low.contains("for your collectible")
                || low.contains(" gram");
        }
        return false;
    }

    public static boolean isBuyerBait(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        return BUYER_PHRASE.matcher(text).find() && BUYER_SUBJECT.matcher(text).find();
    }

    public static boolean isGarantMention(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        return GARANT_RE.matcher(text).find();
    }

    public static boolean isAlarmText(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        Matcher m = ALARM_RE.matcher(text);
        int count = 0;
        while (m.find()) {
            if (++count >= 2) {
                return true;
            }
        }
        return false;
    }

    public static String hostOf(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            return "";
        }
        String candidate = rawUrl.trim();
        if (!candidate.contains("://")) {
            candidate = "https://" + candidate;
        }
        try {
            URI u = new URI(candidate);
            String host = u.getHost();
            if (host == null) {
                int slash = candidate.indexOf("://");
                String rest = candidate.substring(slash + 3);
                int end = rest.indexOf('/');
                host = end >= 0 ? rest.substring(0, end) : rest;
            }
            host = host.toLowerCase(Locale.US);
            if (host.startsWith("www.")) {
                host = host.substring(4);
            }
            return host;
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static boolean isMiniAppLink(String url) {
        if (url == null || url.isEmpty()) {
            return false;
        }
        String low = url.toLowerCase(Locale.US);
        if (low.startsWith("tg://")) {
            return low.contains("startapp") || low.contains("appname") || low.contains("startattach");
        }
        String host = hostOf(url);
        if (!"t.me".equals(host) && !"telegram.me".equals(host) && !"telegram.dog".equals(host)) {
            return false;
        }
        if (low.contains("startapp=")) {
            return true;
        }
        try {
            URI u = new URI(url.contains("://") ? url : "https://" + url);
            String path = u.getPath() != null ? u.getPath() : "";
            String[] parts = path.split("/");
            int nonEmpty = 0;
            String first = "";
            String second = "";
            for (String p : parts) {
                if (p == null || p.isEmpty()) {
                    continue;
                }
                if (nonEmpty == 0) first = p;
                else if (nonEmpty == 1) second = p;
                nonEmpty++;
            }
            if (nonEmpty >= 2
                    && !"c".equals(first) && !"s".equals(first)
                    && !"addstickers".equals(first) && !"addemoji".equals(first)
                    && !"joinchat".equals(first) && !"nft".equals(first)
                    && !"m".equals(first) && !"addlist".equals(first)
                    && !second.isEmpty() && !Character.isDigit(second.charAt(0))) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static String linkReason(String shownText, String url) {
        String host = hostOf(url);
        String text = shownText != null ? shownText.trim() : "";

        if (!text.isEmpty() && LOOKS_LIKE_URL.matcher(text).matches()) {
            String shownHost = hostOf(text);
            if (!shownHost.isEmpty() && !host.isEmpty()
                    && !host.equals(shownHost)
                    && !host.endsWith("." + shownHost)
                    && !shownHost.endsWith("." + host)) {
                return REASON_SPOOF_DOMAIN;
            }
        }

        if (!text.isEmpty()) {
            String lowText = text.toLowerCase(Locale.ROOT);
            boolean mentionsBrand = false;
            for (String b : BRAND_TOKENS) {
                if (lowText.contains(b)) {
                    mentionsBrand = true;
                    break;
                }
            }
            if (mentionsBrand) {
                boolean isOfficial = false;
                for (String off : OFFICIAL_HOSTS) {
                    if (host.equals(off) || host.endsWith("." + off)) {
                        isOfficial = true;
                        break;
                    }
                }
                if (!isOfficial) {
                    return REASON_IMPERSONATION;
                }
            }
        }

        if (isMiniAppLink(url) && !text.isEmpty() && !text.equalsIgnoreCase(url.trim())) {
            return REASON_HIDDEN_MINIAPP;
        }

        if (isGarantMention(url)) {
            return REASON_GARANT;
        }

        return REASON_OK;
    }

    public static String inspectMessage(
            String text,
            List<LinkEntity> links,
            boolean isStranger,
            boolean isService,
            boolean isBot,
            boolean isVerified) {
        if (isService || isBot || isVerified) {
            return REASON_OK;
        }
        if (isOfferText(text)) {
            return REASON_FAKE_OFFER;
        }
        if (isAlarmText(text)) {
            return REASON_ALARM_BAIT;
        }
        if (links != null) {
            for (LinkEntity le : links) {
                if (le == null) continue;
                String lr = linkReason(le.shownText, le.url);
                if (!lr.isEmpty()) {
                    return lr;
                }
            }
        }
        if (isStranger) {
            if (isBuyerBait(text)) {
                return REASON_BUYER_BAIT;
            }
            if (isGarantMention(text)) {
                return REASON_GARANT;
            }
        }
        return REASON_OK;
    }
}

