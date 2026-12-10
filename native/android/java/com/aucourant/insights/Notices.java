package com.aucourant.insights;

import com.aucourant.insights.Budgets.Budget;
import com.aucourant.sorting.Json;
import com.aucourant.sorting.Model.Category;
import com.aucourant.sorting.Model.PTx;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decides which notifications are due: budget alerts and the waiting notice after a save, and the
 * weekly report. Pure Java (no Android imports); Task 4's Android code posts what this returns.
 */
public final class Notices {
    private Notices() {
    }

    private static final long WINDOW_MINUTES = 48 * 60;

    public static final class Input {
        public List<PTx> txs;
        public List<Category> categories;
        public List<Budget> budgets;
        /** Keys already posted (or written silently). */
        public Set<String> sent;
        /** The phone's date, `YYYY-MM-DD`, and minutes since midnight. */
        public String today;
        public int minutesNow;
        public boolean budgetsOn;
        public boolean waitingOn;
        public boolean weeklyOn;
        /** 1 = Monday .. 7 = Sunday. */
        public int weeklyDay;
        public int weeklyMinutes;
    }

    /** Due budget crossings (80 before 100) and the waiting notice; `!waiting` when the count fell to 0 and `waiting` is in `sent`. */
    public static List<Notice> afterSave(Input in) {
        List<Notice> out = new ArrayList<>();
        if (in.budgetsOn) budgetAlerts(in, out);
        if (in.waitingOn) waiting(in, out);
        return out;
    }

    /** The report for the latest finished week if its send time has passed and its key is not in `sent`, else null. */
    public static Notice weeklyDue(Input in) {
        if (!in.weeklyOn) return null;
        long now = Days.minutes(in.today, in.minutesNow);
        String monday = Days.addDays(Weekly.weekStart(in.today), -7);
        // The send moment is the weekly day of the following week; at most one week back when it has not come yet.
        for (int i = 0; i < 2; i++) {
            long send = Days.minutes(Days.addDays(monday, 6 + in.weeklyDay), in.weeklyMinutes);
            if (send <= now) break;
            monday = Days.addDays(monday, -7);
        }
        String key = "week:" + monday;
        if (in.sent.contains(key)) return null;

        Weekly.Report r = Weekly.report(in.txs, in.budgets, monday);
        StringBuilder text = new StringBuilder("Last week: ")
                .append(Cedis.money(r.moneyOut)).append(" out (").append(percent(r.outChange)).append("), ")
                .append(Cedis.money(r.moneyIn)).append(" in.");
        if (in.budgetsOn) {
            String name = null;
            long best = 79;
            for (Weekly.BudgetLine line : r.budgets) {
                String n = nameOf(line.budget, in.categories);
                if (n != null && line.state.share > best) {
                    best = line.state.share;
                    name = n;
                }
            }
            if (name != null) text.append(' ').append(name).append(" is at ").append(best).append("% of its budget.");
        }
        return new Notice(key, "reports", text.toString(), "Your weekly report is ready", key);
    }

    private static String percent(Weekly.Change c) {
        if (c.isNew) return "new";
        if (c.pct == null) return "0%";
        return (c.pct > 0 ? "+" : "") + c.pct + "%";
    }

    /** The name a budget is shown under, or null when its category is missing or hidden. */
    private static String nameOf(Budget b, List<Category> categories) {
        if (b.categoryId == null) return "All spending";
        for (Category c : categories) if (b.categoryId.equals(c.id)) return c.hidden ? null : c.name;
        return null;
    }

    private static void budgetAlerts(Input in, List<Notice> out) {
        Map<String, Double> refunds = Budgets.refundsByPayment(in.txs);
        String month = Budgets.monthOf(in.today);
        long now = Days.minutes(in.today, in.minutesNow);
        for (Budget b : in.budgets) {
            String name = nameOf(b, in.categories);
            if (name == null) continue;
            double spent = Budgets.spentIn(b, in.txs, refunds, month);
            double limit = Budgets.limitIn(b, in.txs, refunds, month);
            for (int threshold = 80; threshold <= 100; threshold += 20) {
                if (Math.floor((spent * 100) / limit) < threshold) continue;
                String key = "budget:" + b.id + ":" + month + ":" + Json.write(b.amount) + ":" + threshold;
                if (in.sent.contains(key)) continue;
                PTx crossing = crossing(b, in.txs, refunds, month, limit, threshold);
                if (crossing == null || Days.minutes(crossing.date, crossing.time) < now - WINDOW_MINUTES) continue;
                String text = threshold == 80
                        ? name + ": " + Cedis.money(spent) + " of " + Cedis.money(limit) + " used this month"
                        : name + " budget used up: " + Cedis.money(spent) + " of " + Cedis.money(limit);
                out.add(new Notice(key, "alerts", text, "A budget needs a look", "category:" + (b.categoryId == null ? "all" : b.categoryId)));
            }
        }
    }

    /**
     * The payment (in date and time order) at which the month's cumulative spent first reaches the threshold.
     * A payment counts what the budget counts: money out less refunds, plus its fee for the overall budget.
     */
    private static PTx crossing(Budget b, List<PTx> txs, Map<String, Double> refunds, String month, double limit, int threshold) {
        List<PTx> list = new ArrayList<>();
        for (PTx t : txs) {
            if (Budgets.monthOf(t.date).equals(month) && (b.categoryId == null || b.categoryId.equals(t.categoryId))) list.add(t);
        }
        Collections.sort(list, new Comparator<PTx>() {
            @Override
            public int compare(PTx a, PTx c) {
                int d = a.date.compareTo(c.date);
                if (d != 0) return d;
                return (a.time == null ? "" : a.time).compareTo(c.time == null ? "" : c.time);
            }
        });
        double cumulative = 0;
        for (PTx t : list) {
            if (!Budgets.isIn(t)) cumulative += Budgets.kept(t, refunds);
            if (b.categoryId == null) cumulative += t.fee;
            if (Math.floor((cumulative * 100) / limit) >= threshold) return t;
        }
        // Rounding in a different order can leave the total a hair short; the newest payment is then the one.
        return list.isEmpty() ? null : list.get(list.size() - 1);
    }

    private static void waiting(Input in, List<Notice> out) {
        int count = 0;
        for (PTx t : in.txs) if (t.categoryId == null) count++;
        if (count > 0 && !in.sent.contains("waiting")) {
            String text = count == 1 ? "1 payment needs a category" : count + " payments need a category";
            out.add(new Notice("waiting", "alerts", text, "Some payments need a category", "waiting"));
        } else if (count == 0 && in.sent.contains("waiting")) {
            out.add(new Notice("!waiting", "alerts", null, null, "waiting"));
        }
    }
}
