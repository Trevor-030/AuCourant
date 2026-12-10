package com.aucourant.insights;

import com.aucourant.insights.Budgets.Budget;
import com.aucourant.insights.Budgets.State;
import com.aucourant.sorting.Model.PTx;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The weekly report maths, the Java twin of src/lib/weekly.ts. Weeks run Monday to Sunday.
 * Pure Java: no Android imports. Change both together.
 */
public final class Weekly {
    private Weekly() {
    }

    /** `pct` is a whole percent; `isNew` when last week was 0 and this week is not; both empty when both are 0. */
    public static final class Change {
        public double diff;
        public Long pct;
        public boolean isNew;
    }

    public static final class Top {
        public String categoryId;
        public double out;
        public Change change;
    }

    public static final class BudgetLine {
        public Budget budget;
        public State state;
    }

    public static final class Report {
        public String from;
        public String to;
        public double moneyIn;
        public double moneyOut;
        public double fees;
        public Change inChange;
        public Change outChange;
        public Change feesChange;
        public List<Top> top = new ArrayList<>();
        public List<BudgetLine> budgets = new ArrayList<>();
        public PTx largest;
        public int waiting;
    }

    /** The Monday of the week a date falls in. */
    public static String weekStart(String iso) {
        return Days.addDays(iso, -((Days.weekday(iso) + 6) % 7));
    }

    public static Change change(double now, double before) {
        Change c = new Change();
        c.diff = now - before;
        if (before == 0) {
            c.isNew = now != 0;
        } else {
            c.pct = Math.round((c.diff * 100) / before);
        }
        return c;
    }

    private static List<PTx> within(List<PTx> txs, String from, String to) {
        List<PTx> out = new ArrayList<>();
        for (PTx t : txs) if (t.date.compareTo(from) >= 0 && t.date.compareTo(to) <= 0) out.add(t);
        return out;
    }

    private static String stamp(PTx t) {
        return t.date + " " + (t.time == null ? "" : t.time);
    }

    /** Largest money-out payment; ties go to the earliest date and time. */
    private static PTx largestOf(List<PTx> list) {
        PTx best = null;
        for (PTx t : list) {
            if (!"out".equals(t.direction)) continue;
            if (best == null || t.amount > best.amount) best = t;
            else if (t.amount == best.amount && stamp(t).compareTo(stamp(best)) < 0) best = t;
        }
        return best;
    }

    /** Money out per category (null is Uncategorised), refunds applied. */
    private static Map<String, Double> outByCategory(List<PTx> list, Map<String, Double> refunds) {
        Map<String, List<PTx>> groups = new LinkedHashMap<>();
        for (PTx t : list) {
            List<PTx> g = groups.get(t.categoryId);
            if (g == null) {
                g = new ArrayList<>();
                groups.put(t.categoryId, g);
            }
            g.add(t);
        }
        Map<String, Double> out = new LinkedHashMap<>();
        for (Map.Entry<String, List<PTx>> e : groups.entrySet()) out.put(e.getKey(), Budgets.totalsOf(e.getValue(), refunds).moneyOut);
        return out;
    }

    public static Report report(List<PTx> txs, List<Budget> budgets, String monday) {
        String sunday = Days.addDays(monday, 6);
        Map<String, Double> refunds = Budgets.refundsByPayment(txs);
        List<PTx> week = within(txs, monday, sunday);
        List<PTx> before = within(txs, Days.addDays(monday, -7), Days.addDays(monday, -1));
        Budgets.Totals now = Budgets.totalsOf(week, refunds);
        Budgets.Totals prev = Budgets.totalsOf(before, refunds);

        Map<String, Double> thisOut = outByCategory(week, refunds);
        Map<String, Double> prevOut = outByCategory(before, refunds);
        List<Map.Entry<String, Double>> entries = new ArrayList<>();
        for (Map.Entry<String, Double> e : thisOut.entrySet()) if (e.getValue() > 0) entries.add(e);
        // Biggest first; ties by category id ascending, Uncategorised (null) last.
        Collections.sort(entries, new Comparator<Map.Entry<String, Double>>() {
            @Override
            public int compare(Map.Entry<String, Double> a, Map.Entry<String, Double> b) {
                double d = b.getValue() - a.getValue();
                if (d != 0) return d < 0 ? -1 : 1;
                String ka = a.getKey();
                String kb = b.getKey();
                if (ka == null) return kb == null ? 0 : 1;
                if (kb == null) return -1;
                return ka.compareTo(kb);
            }
        });

        Report r = new Report();
        r.from = monday;
        r.to = sunday;
        r.moneyIn = now.moneyIn;
        r.moneyOut = now.moneyOut;
        r.fees = now.fees;
        r.inChange = change(now.moneyIn, prev.moneyIn);
        r.outChange = change(now.moneyOut, prev.moneyOut);
        r.feesChange = change(now.fees, prev.fees);
        for (int i = 0; i < entries.size() && i < 3; i++) {
            Top t = new Top();
            t.categoryId = entries.get(i).getKey();
            t.out = entries.get(i).getValue();
            Double p = prevOut.get(t.categoryId);
            t.change = change(t.out, p == null ? 0 : p);
            r.top.add(t);
        }
        for (Budget b : budgets) {
            BudgetLine line = new BudgetLine();
            line.budget = b;
            line.state = Budgets.state(b, txs, refunds, sunday);
            r.budgets.add(line);
        }
        r.largest = largestOf(week);
        for (PTx t : txs) if (t.categoryId == null) r.waiting++;
        return r;
    }
}
