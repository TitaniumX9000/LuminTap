package net.stellafield.lumintap;

import java.time.ZonedDateTime;

public class NfcPlanTest {
    static void check(boolean value) {
        if (!value) throw new AssertionError();
    }

    static void next(NfcPlan plan, String start, String expected) {
        ZonedDateTime actual = plan.next(ZonedDateTime.parse(start));
        if (!ZonedDateTime.parse(expected).equals(actual)) throw new AssertionError(actual);
    }

    public static void main(String[] args) {
        NfcPlan legacy = NfcPlan.decode(null, 1380, 420);
        next(legacy, "2026-12-21T22:59:59+08:00", "2026-12-21T23:00+08:00");
        next(legacy, "2026-12-21T23:00+08:00", "2026-12-22T07:00+08:00");
        NfcPlan multi = NfcPlan.decode("1380,420;390,480;480,510;750,810;", 0, 0);
        next(multi, "2026-12-21T23:05Z", "2026-12-22T08:30Z");
        next(multi, "2026-12-22T08:30Z", "2026-12-22T12:30Z");
        next(multi, "2026-12-22T12:33Z", "2026-12-22T13:30Z");
        next(multi, "2026-12-22T14:00Z", "2026-12-22T23:00Z");
        check(multi.encode().equals(NfcPlan.decode(multi.encode(), 0, 0).encode()));
        check(!NfcPlan.decode("", 1380, 420).usable());
        check(!NfcPlan.decode("0,720;720,0;", 0, 0).usable());
        check(!NfcPlan.decode("1,1;bad;10,-1;0,1440;", 0, 0).usable());
        NfcPlan dst = NfcPlan.decode("90,150;", 0, 0);
        next(dst, "2026-03-08T01:50-05:00[America/New_York]", "2026-03-08T03:00-04:00[America/New_York]");
        next(dst, "2026-11-01T01:50-04:00[America/New_York]", "2026-11-01T01:00-05:00[America/New_York]");
        System.out.println("NFC schedule checks passed");
    }
}
