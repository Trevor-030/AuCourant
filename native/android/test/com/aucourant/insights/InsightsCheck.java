package com.aucourant.insights;

import com.aucourant.insights.Budgets.Budget;
import com.aucourant.sorting.Model.Category;
import com.aucourant.sorting.Model.PTx;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Plain-JDK checks for insights/ (no JUnit, no Android). Run with `npm run test:parser`.
 * The maths is checked against the TypeScript by `npm run test:insights` through InsightsDump.
 */
public final class InsightsCheck {
    private static int passed;
    private static int failed;
    private static int n;

    private InsightsCheck() {
    }

    public static void main(String[] args) {
        cedis();
        dates();
        budgets();
        budgetNotices();
        waitingNotices();
        weeklyNotices();
        clockGap();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // ---- helpers -------------------------------------------------------------------

    private static PTx tx(String categoryId, double amount, String date, String time, String direction) {
        n++;
        PTx t = new PTx();
        t.id = "p" + n;
        t.kind = "sent";
        t.direction = direction;
        t.amount = amount;
        t.name = "Person " + n;
        t.date = date;
        t.time = time;
        t.txId = String.valueOf(48200000000L + n);
        t.raw = "";
        t.categoryId = categoryId;
        return t;
    }

    private static PTx out(String categoryId, double amount, String date) {
        return tx(categoryId, amount, date, "10:00", "out");
    }

    private static Category cat(String id, String name, boolean hidden) {
        Category c = new Category();
        c.id = id;
        c.name = name;
        c.hidden = hidden;
        return c;
    }

    private static Notices.Input input(List<PTx> txs, Budget... budgets) {
        Notices.Input in = new Notices.Input();
        in.txs = txs;
        in.categories = Arrays.asList(cat("food", "Food", false), cat("fun", "Fun", true));
        in.budgets = Arrays.asList(budgets);
        in.sent = new HashSet<>();
        in.today = "2026-12-10";
        in.minutesNow = 12 * 60;
        in.budgetsOn = true;
        in.waitingOn = true;
        in.weeklyOn = true;
        in.weeklyDay = 1;
        in.weeklyMinutes = 8 * 60;
        return in;
    }

    private static Budget food() {
        return new Budget("b1", "food", 800, false, null);
    }

    private static List<PTx> list(PTx... txs) {
        return new ArrayList<>(Arrays.asList(txs));
    }

    private static List<String> keys(List<Notice> notices) {
        List<String> k = new ArrayList<>();
        for (Notice x : notices) k.add(x.key);
        return k;
    }

    private static Set<String> set(String... s) {
        return new HashSet<>(Arrays.asList(s));
    }

    // ---- Cedis, dates, budgets -------------------------------------------------------

    private static void cedis() {
        eq("money plain", "GHS 640.00", Cedis.money(640));
        eq("money thousands", "GHS 1,234.50", Cedis.money(1234.5));
        eq("money millions", "GHS 1,234,567.89", Cedis.money(1234567.891));
        eq("money negative", "GHS -5.00", Cedis.money(-5));
        eq("money zero", "GHS 0.00", Cedis.money(0));
        eq("money small negative", "GHS -0.00", Cedis.money(-0.001));
        eq("money exact binary value rounds like toFixed", "GHS 1.00", Cedis.money(1.005));
        eq("money half up", "GHS 0.13", Cedis.money(0.125));
        eq("money 999", "GHS 999.00", Cedis.money(999));
    }

    private static void dates() {
        eq("weekday Monday", 1, Days.weekday("2026-12-14"));
        eq("weekday Sunday", 0, Days.weekday("2026-12-13"));
        eq("addDays across month", "2027-01-02", Days.addDays("2026-12-30", 3));
        eq("addDays back across leap day", "2028-02-29", Days.addDays("2028-03-01", -1));
        eq("monthEnd leap", "2028-02-29", Budgets.monthEnd("2028-02"));
        eq("monthEnd December", "2026-12-31", Budgets.monthEnd("2026-12"));
        eq("nextMonth year", "2027-01", Budgets.nextMonth("2026-12"));
        eq("weekStart Sunday", "2026-12-07", Weekly.weekStart("2026-12-13"));
        eq("weekStart Monday", "2026-12-07", Weekly.weekStart("2026-12-07"));
    }

    private static void budgets() {
        List<PTx> txs = list(out("food", 500, "2026-12-02"), out("food", 200, "2026-12-09"), tx("fun", 40, "2026-12-09", "10:00", "in"));
        txs.get(0).fee = 5;
        txs.get(1).fee = 5;
        eq("category spent excludes fees", 700.0, Budgets.spentIn(food(), txs, Budgets.refundsByPayment(txs), "2026-12"));
        Budget overall = new Budget("b0", null, 2000, false, null);
        eq("overall spent adds fees", 710.0, Budgets.spentIn(overall, txs, Budgets.refundsByPayment(txs), "2026-12"));
        PTx back = tx(null, 200, "2027-01-03", "10:00", "in");
        back.refundOf = txs.get(1).id;
        txs.add(back);
        eq("later refund reduces December", 500.0, Budgets.spentIn(food(), txs, Budgets.refundsByPayment(txs), "2026-12"));

        List<PTx> nov = list(out("food", 600, "2026-11-15"), out("food", 300, "2026-12-15"));
        Budget carry = new Budget("b1", "food", 800, true, "2026-11");
        java.util.Map<String, Double> r = Budgets.refundsByPayment(nov);
        eq("carry unused", 1000.0, Budgets.limitIn(carry, nov, r, "2026-12"));
        eq("carry compounds", 1500.0, Budgets.limitIn(carry, nov, r, "2027-01"));
        eq("carry across years", 3100.0, Budgets.limitIn(carry, nov, r, "2027-03"));
        eq("carry first month is amount", 800.0, Budgets.limitIn(carry, nov, r, "2026-11"));
        eq("carry off", 800.0, Budgets.limitIn(food(), nov, r, "2026-12"));

        Budgets.State s = Budgets.state(food(), list(out("food", 640, "2026-12-05")), new java.util.HashMap<String, Double>(), "2026-12-20");
        eq("state share", 80L, s.share);
        eq("state daysLeft", 12, s.daysLeft);
        eq("state left", 160.0, s.left);
        eq("share floors", 99L, Budgets.state(food(), list(out("food", 799.99, "2026-12-05")), new java.util.HashMap<String, Double>(), "2026-12-06").share);

        Weekly.Change c = Weekly.change(640, 520);
        eq("change up", 23L, c.pct);
        eq("change down", -5L, Weekly.change(95, 100).pct);
        eq("change new", true, Weekly.change(120, 0).isNew);
        eq("change none", null, Weekly.change(0, 0).pct);
        eq("change none is not new", false, Weekly.change(0, 0).isNew);
    }

    // ---- Budget alerts -----------------------------------------------------------------

    private static void budgetNotices() {
        List<Notice> got = Notices.afterSave(input(list(out("food", 650, "2026-12-10")), food()));
        eq("80 only", Arrays.asList("budget:b1:2026-12:800:80"), keys(got));
        Notice a = got.get(0);
        eq("80 text", "Food: GHS 650.00 of GHS 800.00 used this month", a.text);
        eq("80 public", "A budget needs a look", a.publicText);
        eq("80 channel", "alerts", a.channel);
        eq("80 target", "category:food", a.target);

        Notices.Input in = input(list(out("food", 650, "2026-12-10"), out("food", 170, "2026-12-10")), food());
        in.sent = set("budget:b1:2026-12:800:80");
        got = Notices.afterSave(in);
        eq("100 only when 80 sent", Arrays.asList("budget:b1:2026-12:800:100"), keys(got));
        eq("100 text", "Food budget used up: GHS 820.00 of GHS 800.00", got.get(0).text);

        got = Notices.afterSave(input(list(out("food", 820, "2026-12-10")), food()));
        eq("both at once, 80 first", Arrays.asList("budget:b1:2026-12:800:80", "budget:b1:2026-12:800:100"), keys(got));

        eq("crossing 3 days ago posts nothing", 0, Notices.afterSave(input(list(out("food", 650, "2026-12-07")), food())).size());
        eq("old crossing, new small payment", 0, Notices.afterSave(input(list(out("food", 700, "2026-12-05"), out("food", 20, "2026-12-10")), food())).size());
        eq("crossing by a recent payment after old ones", 1, Notices.afterSave(input(list(out("food", 600, "2026-12-01"), out("food", 50, "2026-12-10")), food())).size());

        // now = 2026-12-10 12:00; 48 hours ago is 2026-12-08 12:00
        eq("exactly 48 hours counts", 1, Notices.afterSave(input(list(tx("food", 650, "2026-12-08", "12:00", "out")), food())).size());
        eq("one minute older does not", 0, Notices.afterSave(input(list(tx("food", 650, "2026-12-08", "11:59", "out")), food())).size());
        eq("crossing is by date and time, not list order", 1, Notices.afterSave(input(list(tx("food", 50, "2026-12-10", "09:00", "out"), tx("food", 600, "2026-12-01", "09:00", "out")), food())).size());

        in = input(list(out("food", 650, "2026-12-10")), food());
        in.sent = set("budget:b1:2026-12:800:80");
        eq("sent key is not posted again", 0, Notices.afterSave(in).size());
        in = input(list(out("food", 650, "2026-12-10")), food());
        in.budgetsOn = false;
        eq("budgetsOn false", 0, Notices.afterSave(in).size());
        eq("hidden category", 0, Notices.afterSave(input(list(out("fun", 650, "2026-12-10")), new Budget("b2", "fun", 800, false, null))).size());
        eq("missing category", 0, Notices.afterSave(input(list(out("gone", 650, "2026-12-10")), new Budget("b3", "gone", 800, false, null))).size());
        eq("another month's key differs", "budget:b1:2027-01:800:80", Notices.afterSave(withToday(input(list(out("food", 650, "2027-01-05")), food()), "2027-01-05")).get(0).key);

        got = Notices.afterSave(input(list(out("food", 1700, "2026-12-10")), new Budget("b4", null, 2000, false, null)));
        eq("overall name", "All spending: GHS 1,700.00 of GHS 2,000.00 used this month", got.get(0).text);
        eq("overall target", "category:all", got.get(0).target);
        eq("overall key", "budget:b4:2026-12:2000:80", got.get(0).key);

        got = Notices.afterSave(input(list(out("food", 650.5, "2026-12-10")), new Budget("b5", "food", 800.5, false, null)));
        eq("fractional amount in key", "budget:b5:2026-12:800.5:80", got.get(0).key);

        // Carry-over limit: Nov spent 600 of 800 -> December limit 1000, so 820 is 82% and no 100 alert.
        got = Notices.afterSave(input(list(out("food", 600, "2026-11-15"), out("food", 820, "2026-12-10")), new Budget("b6", "food", 800, true, "2026-11")));
        eq("carry-over limit used", Arrays.asList("budget:b6:2026-12:800:80"), keys(got));
    }

    private static Notices.Input withToday(Notices.Input in, String today) {
        in.today = today;
        return in;
    }

    // ---- Waiting -----------------------------------------------------------------------

    private static void waitingNotices() {
        List<PTx> three = list(out(null, 10, "2026-12-09"), out(null, 10, "2026-12-09"), tx(null, 10, "2026-12-09", "10:00", "in"));
        List<Notice> got = Notices.afterSave(input(three));
        eq("waiting one notice", Arrays.asList("waiting"), keys(got));
        eq("waiting text", "3 payments need a category", got.get(0).text);
        eq("waiting public", "Some payments need a category", got.get(0).publicText);
        eq("waiting channel", "alerts", got.get(0).channel);
        eq("waiting target", "waiting", got.get(0).target);
        eq("waiting singular", "1 payment needs a category", Notices.afterSave(input(list(out(null, 10, "2026-12-09")))).get(0).text);

        Notices.Input in = input(three);
        in.sent = set("waiting");
        eq("waiting already sent", 0, Notices.afterSave(in).size());

        in = input(list(out("food", 10, "2026-12-09")));
        in.sent = set("waiting");
        got = Notices.afterSave(in);
        eq("waiting removal key", Arrays.asList("!waiting"), keys(got));
        eq("waiting removal has no text", null, got.get(0).text);
        eq("waiting none and absent", 0, Notices.afterSave(input(list(out("food", 10, "2026-12-09")))).size());

        in = input(three);
        in.waitingOn = false;
        eq("waitingOn false", 0, Notices.afterSave(in).size());
    }

    // ---- Weekly ------------------------------------------------------------------------

    private static List<PTx> weekFixture() {
        // Week 2026-12-07..13: out 640, in 900. The week before (11-30..12-06): out 520, all in November.
        return list(
                out("food", 640, "2026-12-09"),
                tx("food", 900, "2026-12-10", "10:00", "in"),
                out("food", 520, "2026-11-30"));
    }

    private static void weeklyNotices() {
        Notices.Input in = input(weekFixture(), food());
        in.today = "2026-12-14";
        in.minutesNow = 7 * 60 + 59;
        in.sent = set("week:2026-11-30");
        eq("before 08:00 nothing", null, Notices.weeklyDue(in));

        in.minutesNow = 8 * 60;
        Notice w = Notices.weeklyDue(in);
        eq("at 08:00 key", "week:2026-12-07", w.key);
        eq("weekly text", "Last week: GHS 640.00 out (+23%), GHS 900.00 in. Food is at 80% of its budget.", w.text);
        eq("weekly public", "Your weekly report is ready", w.publicText);
        eq("weekly channel", "reports", w.channel);
        eq("weekly target", "week:2026-12-07", w.target);

        in.sent = set("week:2026-11-30", "week:2026-12-07");
        eq("key present", null, Notices.weeklyDue(in));

        in = input(weekFixture(), food());
        in.today = "2026-12-23";
        in.minutesNow = 9 * 60;
        eq("phone off: only the latest week", "week:2026-12-14", Notices.weeklyDue(in).key);

        in = input(weekFixture(), food());
        in.today = "2026-12-14";
        in.minutesNow = 8 * 60;
        in.weeklyOn = false;
        eq("weeklyOn false", null, Notices.weeklyDue(in));

        // Sunday 20:30 as the send time: this week's report is due on the Sunday after, so on Sunday 2026-12-20 it is for 12-07's week at 20:30
        in = input(weekFixture(), food());
        in.weeklyDay = 7;
        in.weeklyMinutes = 20 * 60 + 30;
        in.today = "2026-12-20";
        in.minutesNow = 20 * 60 + 29;
        eq("Sunday setting, one minute early", "week:2026-11-30", Notices.weeklyDue(in).key);
        in.minutesNow = 20 * 60 + 30;
        eq("Sunday setting, on time", "week:2026-12-07", Notices.weeklyDue(in).key);

        // No budget at 80%: no budget sentence. Down and flat changes, hidden category ignored.
        List<PTx> quiet = list(out("food", 95, "2026-12-08"), out("food", 100, "2026-12-01"));
        in = input(quiet, food());
        in.today = "2026-12-14";
        in.minutesNow = 9 * 60;
        eq("down five percent, no budget line", "Last week: GHS 95.00 out (-5%), GHS 0.00 in.", Notices.weeklyDue(in).text);

        List<PTx> fresh = list(out("food", 120, "2026-12-08"));
        in = input(fresh, food());
        in.today = "2026-12-14";
        in.minutesNow = 9 * 60;
        eq("new", "Last week: GHS 120.00 out (new), GHS 0.00 in.", Notices.weeklyDue(in).text);

        in = input(list(tx(null, 30, "2026-12-08", "10:00", "in")), food());
        in.today = "2026-12-14";
        in.minutesNow = 9 * 60;
        eq("nothing out", "Last week: GHS 0.00 out (0%), GHS 30.00 in.", Notices.weeklyDue(in).text);

        in = input(list(out("food", 640, "2026-12-09"), out("fun", 750, "2026-12-09")), food(), new Budget("b2", "fun", 800, false, null));
        in.today = "2026-12-14";
        in.minutesNow = 9 * 60;
        eq("hidden category budget is not named", "Last week: GHS 1,390.00 out (new), GHS 0.00 in. Food is at 80% of its budget.", Notices.weeklyDue(in).text);

        in = input(list(out("food", 1700, "2026-12-09")), new Budget("b4", null, 2000, false, null));
        in.today = "2026-12-14";
        in.minutesNow = 9 * 60;
        eq("overall budget named All spending", "Last week: GHS 1,700.00 out (new), GHS 0.00 in. All spending is at 85% of its budget.", Notices.weeklyDue(in).text);

        in = input(weekFixture(), food());
        in.today = "2026-12-14";
        in.minutesNow = 9 * 60;
        in.budgetsOn = false;
        eq("budgets off: no budget sentence", "Last week: GHS 640.00 out (+23%), GHS 900.00 in.", Notices.weeklyDue(in).text);
    }

    private static void clockGap() {
        long h = 3600_000L;
        long t = 1_700_000_000_000L;
        eq("no stamped message: no gap", null, ClockGap.gapMs(new long[] {t}, new long[] {0}));
        eq("correct clock", 0.0, ClockGap.gapMs(new long[] {t, t + h}, new long[] {t, t + h}));
        eq("one delayed message, clock correct", 0.0,
                ClockGap.gapMs(new long[] {t + 5 * h, t + 4 * h, t + 3 * h}, new long[] {t + 5 * h - 30 * h, t + 4 * h, t + 3 * h}));
        eq("wrong clock shifts all messages", (double) (2 * h),
                ClockGap.gapMs(new long[] {t + 3 * h, t + 2 * h, t + h}, new long[] {t + h, t, t - h}));
        // The sixth (oldest) message is the only one with no gap; it must not count.
        eq("only the newest five count", (double) h,
                ClockGap.gapMs(new long[] {t + 6 * h, t + 5 * h, t + 4 * h, t + 3 * h, t + 2 * h, t},
                        new long[] {t + 5 * h, t + 4 * h, t + 3 * h, t + 2 * h, t + h, t}));

        // A live scan reads one message at a time: earlier stamped messages are kept between scans.
        long[][] saved = ClockGap.keep(new long[0][], new long[] {t + 4 * h, t + 3 * h, t + 2 * h, t + h}, new long[] {t + 4 * h, t + 3 * h, t + 2 * h, t + h});
        eq("keep: four saved", 4, saved.length);
        long[][] later = ClockGap.keep(saved, new long[] {t + 5 * h}, new long[] {t + 5 * h - 30 * h});
        eq("keep: one late message added", 5, later.length);
        eq("live scan, one late message, clock correct", 0.0, ClockGap.gapMs(later));
        long[][] capped = ClockGap.keep(later, new long[] {t + 6 * h, t + 7 * h}, new long[] {t + 6 * h, t + 7 * h});
        eq("keep: at most five", ClockGap.NEWEST, capped.length);
        eq("keep: oldest dropped", t + 3 * h, capped[capped.length - 1][0]);
        eq("keep: newest first", t + 7 * h, capped[0][0]);
        eq("keep: same message twice counted once", 4, ClockGap.keep(saved, new long[] {t + h}, new long[] {t + h}).length);
        eq("keep: unstamped ignored", 4, ClockGap.keep(saved, new long[] {t + 9 * h}, new long[] {0}).length);
        eq("no pairs: no gap", null, ClockGap.gapMs(new long[0][]));
        eq("pairs round-trip", 5, ClockGap.fromJson(ClockGap.toJson(later)).length);
        eq("bad saved value: nothing", 0, ClockGap.fromJson("oops").length);
    }

    private static void eq(String name, Object want, Object got) {
        boolean ok = want == null ? got == null : want.equals(got);
        if (ok) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL " + name + ": want <" + want + "> got <" + got + ">");
        }
    }
}
