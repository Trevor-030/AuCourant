package com.aucourant.insights;

import com.aucourant.sorting.Model;
import com.aucourant.sorting.Model.PTx;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Personal budget maths, the Java twin of src/lib/budgets.ts (and the totals and refunds of
 * src/lib/personal-merge.ts). Pure Java: no Android imports. `npm run test:insights` checks it
 * against the TypeScript. Change both together.
 */
public final class Budgets {
    private Budgets() {
    }

    /** src/lib/personal-data.ts Budget. */
    public static final class Budget {
        public String id;
        /** Null is the overall budget. */
        public String categoryId;
        public double amount;
        public boolean carryOver;
        /** `YYYY-MM` carry-over was turned on; null while off. */
        public String carryFrom;

        public Budget() {
        }

        public Budget(String id, String categoryId, double amount, boolean carryOver, String carryFrom) {
            this.id = id;
            this.categoryId = categoryId;
            this.amount = amount;
            this.carryOver = carryOver;
            this.carryFrom = carryFrom;
        }

        public static Budget fromJson(Map<String, Object> m) {
            Budget b = new Budget();
            b.id = Model.str(m, "id");
            b.categoryId = Model.str(m, "categoryId");
            Double a = Model.dbl(m, "amount");
            b.amount = a == null ? 0 : a;
            b.carryOver = Boolean.TRUE.equals(Model.bool(m, "carryOver"));
            b.carryFrom = Model.str(m, "carryFrom");
            return b;
        }
    }

    public static final class Totals {
        public double moneyIn;
        public double moneyOut;
        public double fees;
        public int count;
    }

    public static final class State {
        public double spent;
        public double limit;
        public double left;
        /** Whole percent, rounded down. */
        public long share;
        /** Days left in the month, counting today. */
        public int daysLeft;
    }

    public static String monthOf(String iso) {
        return iso.substring(0, 7);
    }

    static String monthStart(String month) {
        return month + "-01";
    }

    static String monthEnd(String month) {
        int y = Integer.parseInt(month.substring(0, 4));
        int m = Integer.parseInt(month.substring(5, 7));
        return month + "-" + two(lastDay(y, m));
    }

    static int lastDay(int y, int m) {
        int[] days = {31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31};
        boolean leap = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0;
        return m == 2 && leap ? 29 : days[m - 1];
    }

    private static String two(int n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }

    static String nextMonth(String month) {
        return monthOf(Days.addDays(monthEnd(month), 1));
    }

    /** How much has been given back on each payment, by payment id. Refunds of a payment not in `all` are left out. */
    public static Map<String, Double> refundsByPayment(List<PTx> all) {
        Set<String> ids = new HashSet<>();
        for (PTx t : all) ids.add(t.id);
        Map<String, Double> out = new HashMap<>();
        for (PTx t : all) {
            if (t.refundOf != null && !t.refundOf.isEmpty() && ids.contains(t.refundOf)) {
                Double prev = out.get(t.refundOf);
                out.put(t.refundOf, (prev == null ? 0 : prev) + t.amount);
            }
        }
        return out;
    }

    /** What is left of a money-out payment after refunds, never below zero. */
    static double kept(PTx t, Map<String, Double> refunds) {
        Double r = refunds.get(t.id);
        return Math.max(0, t.amount - (r == null ? 0 : r));
    }

    static boolean isIn(PTx t) {
        return "in".equals(t.direction);
    }

    static boolean isRefund(PTx t) {
        return t.refundOf != null && !t.refundOf.isEmpty();
    }

    /** personal-merge.ts totalsOf: a refund never counts as money in; fees always count. */
    public static Totals totalsOf(List<PTx> list, Map<String, Double> refunds) {
        Totals t = new Totals();
        t.count = list.size();
        for (PTx x : list) {
            if (isIn(x)) {
                if (!isRefund(x)) t.moneyIn += x.amount;
            } else {
                t.moneyOut += kept(x, refunds);
            }
            t.fees += x.fee;
        }
        return t;
    }

    /**
     * What a budget has used in a month. A category budget counts the category's money out as totalsOf does;
     * the overall budget (categoryId null) counts all money out plus fees. `refunds` come from all payments.
     */
    public static double spentIn(Budget b, List<PTx> txs, Map<String, Double> refunds, String month) {
        List<PTx> list = new ArrayList<>();
        for (PTx t : txs) {
            if (monthOf(t.date).equals(month) && (b.categoryId == null || b.categoryId.equals(t.categoryId))) list.add(t);
        }
        Totals t = totalsOf(list, refunds);
        return b.categoryId == null ? t.moneyOut + t.fees : t.moneyOut;
    }

    /**
     * The limit for a month: `amount` without carry-over or before `carryFrom`; from there each month is
     * amount + max(0, last month's limit - last month's spent). Overspending never shrinks a month.
     */
    public static double limitIn(Budget b, List<PTx> txs, Map<String, Double> refunds, String month) {
        if (!b.carryOver || b.carryFrom == null || month.compareTo(b.carryFrom) <= 0) return b.amount;
        double limit = b.amount;
        for (String m = b.carryFrom; m.compareTo(month) < 0; m = nextMonth(m)) {
            limit = b.amount + Math.max(0, limit - spentIn(b, txs, refunds, m));
        }
        return limit;
    }

    /** Where a budget stands on `today`. */
    public static State state(Budget b, List<PTx> txs, Map<String, Double> refunds, String today) {
        String month = monthOf(today);
        State s = new State();
        s.spent = spentIn(b, txs, refunds, month);
        s.limit = limitIn(b, txs, refunds, month);
        s.left = s.limit - s.spent;
        s.share = (long) Math.floor((s.spent * 100) / s.limit);
        s.daysLeft = Integer.parseInt(monthEnd(month).substring(8, 10)) - Integer.parseInt(today.substring(8, 10)) + 1;
        return s;
    }
}
