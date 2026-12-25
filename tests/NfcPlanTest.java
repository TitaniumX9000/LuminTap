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
        var late = ZonedDateTime.parse("2026-12-21T23:45+08:00");
        check(legacy.resumeAt(late,true,false).equals(ZonedDateTime.parse("2026-12-22T07:00+08:00")));
        check(legacy.resumeAt(late,false,false) == null);
        check(legacy.resumeAt(late,true,true) == null);
        check(legacy.resumeAt(late.plusHours(8),true,false) == null);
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
        NfcPlan friday = NfcPlan.decode("1380,420,16;", 0, 0);
        next(friday, "2026-12-25T23:45Z", "2026-12-26T07:00Z");
        next(friday, "2026-12-26T07:00Z", "2027-01-01T23:00Z");
        check(friday.conflict(new NfcPlan.Window(0, 20, 32), -1) == 0);
        check(friday.conflict(new NfcPlan.Window(420, 480, 32), -1) == -1);
        check(friday.conflict(new NfcPlan.Window(1380, 420, 16), 0) == -1);
        check(friday.conflict(new NfcPlan.Window(1380, 420, 8), -1) == -1);
        check(friday.conflict(new NfcPlan.Window(1300, 480, 16), -1) == 0);
        check(friday.conflict(new NfcPlan.Window(1380, 420, 16), -1) == 0);
        check(NfcPlan.decode("1380,60,64;0,20,1;", 0, 0).conflicts(1));
        check(!NfcPlan.decode("1380,60,64;60,100,1;", 0, 0).conflicts(0));
        check(!NfcPlan.decode("10,20,128;10,20,0;", 0, 0).usable());
        check(friday.encode().equals("1380,420,16;"));
        check(legacy.encode().equals("1380,420;"));
        NfcPlan sunday = NfcPlan.decode("125,130,64;", 0, 0);
        next(sunday, "2026-03-07T12:00-05:00[America/New_York]", "2026-03-15T02:05-04:00[America/New_York]");
        java.util.List<CardRule> rules = CardRule.Companion.decode("1380,420,16:a\n540,600,1:b");
        check(rules.size() == 2);
        check(!rules.get(0).getWarm());
        check(CardRule.Companion.nextChange(rules, ZonedDateTime.parse("2026-12-26T01:00Z")) == null);
        var warm = CardRule.Companion.decode("w1380,420,16:a\nw420,480,32:b");
        check(warm.get(0).getWarm() && warm.get(0).encode().equals("w1380,420,16:a"));
        var gap = CardRule.Companion.decode("w125,130,64:a");
        check(CardRule.Companion.nextChange(gap, ZonedDateTime.parse("2026-03-07T12:00-05:00[America/New_York]"))
            .equals(ZonedDateTime.parse("2026-03-15T02:05-04:00[America/New_York]")));
        var overnight = CardRule.Companion.decode("w1430,15,64:a");
        check(CardRule.Companion.nextChange(overnight, ZonedDateTime.parse("2026-12-27T23:55Z"))
            .equals(ZonedDateTime.parse("2026-12-28T00:15Z")));
        check(CardRule.Companion.nextChange(warm, ZonedDateTime.parse("2026-12-25T22:59:59Z")).equals(ZonedDateTime.parse("2026-12-25T23:00Z")));
        check(CardRule.Companion.nextChange(warm, ZonedDateTime.parse("2026-12-26T01:00Z")).equals(ZonedDateTime.parse("2026-12-26T07:00Z")));
        check(CardRule.Companion.nextChange(warm, ZonedDateTime.parse("2026-12-26T07:00Z")).equals(ZonedDateTime.parse("2026-12-26T08:00Z")));
        check("a".equals(CardRule.Companion.choose(rules, ZonedDateTime.parse("2026-12-26T01:00Z"), id -> true)));
        check(CardRule.Companion.choose(rules, ZonedDateTime.parse("2026-12-26T01:00Z"), id -> false) == null);
        check(CardRule.Companion.choose(rules, ZonedDateTime.parse("2026-12-26T07:00Z"), id -> true) == null);
        for (UidSession mode : UidSession.values()) {
            check(mode.mayStop(true) == (mode == UidSession.AUTO_WAKE));
            check(mode.mayStop(false) == (mode == UidSession.AUTO_WAKE || mode == UidSession.PREACTIVATED));
            check(mode.plan(false, false) == (mode == UidSession.PREACTIVATED ?
                UidSession.Change.STOP : UidSession.Change.KEEP));
        }
        check(UidSession.MANUAL.plan(true,false) == UidSession.Change.KEEP);
        check(UidSession.TEMPORARY.plan(true,true) == UidSession.Change.KEEP);
        check(UidSession.OFF.plan(true,false) == UidSession.Change.START);
        check(UidSession.AUTO_WAKE.plan(true,true) == UidSession.Change.PROMOTE);
        check(UidSession.PREACTIVATED.plan(true,false) == UidSession.Change.SWITCH);
        check(UidSession.PREACTIVATED.plan(true,true) == UidSession.Change.KEEP);
        System.out.println("NFC schedule checks passed");
    }
}
