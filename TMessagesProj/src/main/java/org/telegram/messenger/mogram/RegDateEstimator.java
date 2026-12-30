// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * Pure-Java offline Telegram registration date estimator (150 anchors from mogram desktop)
 * and DC city localization helper.
 */
public final class RegDateEstimator {
    private RegDateEstimator() {
    }

    public enum Bound {
        APPROX,
        NOT_BEFORE,
        NOT_AFTER
    }

    public static final class Estimate {
        public final long unixSeconds;
        public final Bound bound;

        public Estimate(long unixSeconds, Bound bound) {
            this.unixSeconds = unixSeconds;
            this.bound = bound;
        }
    }

    private static final long[] ANCHOR_IDS = {
        217509L, 2768400L, 2768409L, 6256671L,
        11538510L, 11538514L, 15835240L, 15835244L,
        23646070L, 23646077L, 38015510L, 44634660L,
        45641754L, 46145305L, 54845230L, 60457419L,
        63263518L, 72776425L, 95308423L, 103204956L,
        110306836L, 115831565L, 124872440L, 124872445L,
        127929226L, 133909600L, 133909606L, 139646974L,
        143445120L, 143445125L, 155983984L, 172144707L,
        188459175L, 222021230L, 222021233L, 225034350L,
        225034354L, 267103082L, 279333717L, 281973858L,
        285253070L, 285253072L, 294851030L, 294851037L,
        297621220L, 297621225L, 310042805L, 328122828L,
        339965214L, 369669040L, 369669043L, 399597034L,
        400169470L, 400169472L, 409518943L, 484976017L,
        501535268L, 554990133L, 573604341L, 601341900L,
        655730151L, 675879664L, 695531082L, 707751101L,
        717887953L, 774723749L, 820050353L, 871177218L,
        920778234L, 970269006L, 1020178246L, 1040151903L,
        1059845356L, 1081554131L, 1130489378L, 1145856008L,
        1170070589L, 1202891775L, 1232810985L, 1279382482L,
        1334421204L, 1382531194L, 1383895297L, 1415571066L,
        1439824385L, 1471194210L, 1485680298L, 1514538817L,
        1578805533L, 1649902679L, 1692464211L, 1735271901L,
        1788462219L, 1824157837L, 1881430862L, 1938921569L,
        1991158335L, 2030606431L, 2250645697L, 5017595749L,
        5035057026L, 5065900297L, 5124099423L, 5199399786L,
        5249255238L, 5290311052L, 5297354132L, 5318972588L,
        5362593868L, 5396575599L, 5402540458L, 5502182459L,
        5562600534L, 5584365163L, 5608562550L, 5644144970L,
        5731896020L, 5778063231L, 5821105646L, 5844821188L,
        5856660622L, 5903848700L, 5983654523L, 6025903944L,
        6115110768L, 6297860552L, 6373693377L, 6433264186L,
        6507968649L, 6609923725L, 6639644540L, 6845043276L,
        7043862629L, 7129689557L, 7191651807L, 7255466649L,
        7347120414L, 7424559477L, 7490725809L, 7509628470L,
        7519637470L, 7537361651L, 7552093513L, 7716779743L,
        7967849270L, 8096580061L, 8218310808L, 8379482677L,
        8541347308L, 8587904527L
    };

    private static final long[] ANCHOR_DATES = {
        1382662080L, 1383242400L, 1383264000L, 1390013486L,
        1391104800L, 1391212000L, 1392832800L, 1392940000L,
        1393351200L, 1393459000L, 1393632000L, 1396720800L,
        1398167867L, 1400198000L, 1403287200L, 1408075000L,
        1414454000L, 1427835600L, 1428238000L, 1433032767L,
        1434314267L, 1438524943L, 1439838000L, 1439856000L,
        1442623033L, 1444158000L, 1444176000L, 1444273680L,
        1448910000L, 1448928000L, 1449370973L, 1454045640L,
        1457850160L, 1465326000L, 1465344000L, 1466190000L,
        1466208000L, 1472677200L, 1473142920L, 1475301600L,
        1476817200L, 1476835000L, 1479582000L, 1479600000L,
        1481828400L, 1481846000L, 1487106000L, 1487205960L,
        1489772244L, 1490814000L, 1490918000L, 1496257200L,
        1501441200L, 1501459000L, 1506848400L, 1516084200L,
        1518638400L, 1521187200L, 1523822400L, 1531829829L,
        1537472400L, 1539510300L, 1541019600L, 1542304800L,
        1545429600L, 1550821640L, 1557302400L, 1561951200L,
        1568803164L, 1574693313L, 1576957200L, 1577817000L,
        1578848886L, 1580504400L, 1583002800L, 1586342040L,
        1588284000L, 1588310640L, 1590890220L, 1590934320L,
        1597360114L, 1600188120L, 1601492400L, 1604817900L,
        1606762800L, 1606813200L, 1609437600L, 1609441200L,
        1612119600L, 1612670965L, 1615402500L, 1618786994L,
        1622458800L, 1622576984L, 1623440640L, 1626933294L,
        1630556060L, 1631992680L, 1633515812L, 1638309600L,
        1640352847L, 1640977200L, 1643662800L, 1645002097L,
        1646383782L, 1647451401L, 1648760400L, 1651937341L,
        1652024520L, 1654553525L, 1656615600L, 1658314837L,
        1659301200L, 1659366750L, 1664012820L, 1664703130L,
        1667242122L, 1667477640L, 1671677863L, 1672506000L,
        1673991930L, 1675280531L, 1681223063L, 1681680600L,
        1683830609L, 1688115560L, 1692301478L, 1692763697L,
        1695301080L, 1696100400L, 1698760800L, 1704907301L,
        1711876800L, 1715623200L, 1721136600L, 1724214000L,
        1724655600L, 1727733600L, 1729065600L, 1732991400L,
        1734202800L, 1735686000L, 1738224000L, 1739042100L,
        1743318900L, 1745982867L, 1758394800L, 1759605750L,
        1763236800L, 1764543600L
    };

    private static final String[] RU_NOMINATIVE = {
        "январь", "февраль", "март", "апрель", "май", "июнь",
        "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь"
    };

    private static final String[] RU_GENITIVE = {
        "января", "февраля", "марта", "апреля", "мая", "июня",
        "июля", "августа", "сентября", "октября", "ноября", "декабря"
    };

    private static final String[] EN_MONTHS = {
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    };

    public static Estimate estimateByAnchors(long rawId) {
        long id = Math.abs(rawId);
        int lastIdx = ANCHOR_IDS.length - 1;
        if (id < ANCHOR_IDS[0]) {
            return new Estimate(ANCHOR_DATES[0], Bound.NOT_AFTER);
        }
        if (id > ANCHOR_IDS[lastIdx]) {
            return new Estimate(ANCHOR_DATES[lastIdx], Bound.NOT_BEFORE);
        }
        int lo = 0;
        int hi = lastIdx;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (ANCHOR_IDS[mid] < id) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        if (ANCHOR_IDS[lo] == id || lo == 0) {
            return new Estimate(ANCHOR_DATES[lo], Bound.APPROX);
        }
        long id0 = ANCHOR_IDS[lo - 1];
        long id1 = ANCHOR_IDS[lo];
        long d0 = ANCHOR_DATES[lo - 1];
        long d1 = ANCHOR_DATES[lo];
        double part = (double) (id - id0) / (double) (id1 - id0);
        return new Estimate((long) (d0 + part * (d1 - d0)), Bound.APPROX);
    }

    public static Estimate estimateUser(long userId, long earliestPhotoUnixSeconds) {
        Estimate est = estimateByAnchors(userId);
        if (earliestPhotoUnixSeconds > 0 && earliestPhotoUnixSeconds < est.unixSeconds) {
            return new Estimate(earliestPhotoUnixSeconds, Bound.NOT_AFTER);
        }
        return est;
    }

    public static Estimate estimateChatOrChannel(long rawId) {
        long id = Math.abs(rawId);
        for (int i = 0; i < ANCHOR_IDS.length; i++) {
            if (id < ANCHOR_IDS[i]) {
                return new Estimate(ANCHOR_DATES[i], Bound.APPROX);
            }
        }
        return new Estimate(ANCHOR_DATES[ANCHOR_DATES.length - 1], Bound.APPROX);
    }

    public static String formatEstimate(Estimate estimate, boolean russian) {
        if (estimate == null || estimate.unixSeconds <= 0) {
            return "";
        }
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        cal.setTimeInMillis(estimate.unixSeconds * 1000L);
        int month = cal.get(Calendar.MONTH);
        int year = cal.get(Calendar.YEAR);
        String monthName;
        if (russian) {
            boolean genitive = estimate.bound != Bound.APPROX;
            monthName = (genitive ? RU_GENITIVE : RU_NOMINATIVE)[month];
        } else {
            monthName = EN_MONTHS[month];
        }
        String my = monthName + " " + year;
        if (estimate.bound == Bound.NOT_BEFORE) {
            return (russian ? "не раньше " : "not before ") + my;
        }
        if (estimate.bound == Bound.NOT_AFTER) {
            return (russian ? "не позднее " : "not later than ") + my;
        }
        return (russian ? "примерно " : "approx. ") + my;
    }

    public static String dcCity(int dcId, boolean russian) {
        switch (dcId) {
            case 1:
                return russian ? "DC1 Майами" : "DC1 Miami";
            case 2:
                return russian ? "DC2 Амстердам" : "DC2 Amsterdam";
            case 3:
                return russian ? "DC3 Майами" : "DC3 Miami";
            case 4:
                return russian ? "DC4 Амстердам" : "DC4 Amsterdam";
            case 5:
                return russian ? "DC5 Сингапур" : "DC5 Singapore";
            default:
                return dcId > 0 ? ("DC" + dcId) : "";
        }
    }
}
