package com.aucourant.insights;

import com.aucourant.insights.Budgets.Budget;
import com.aucourant.sorting.Json;
import com.aucourant.sorting.Model;
import com.aucourant.sorting.Model.PTx;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Test helper for scripts/test-insights.js: reads `{ calls: [...] }` from a UTF-8 JSON file, runs each call
 * through the Java insights code and prints the results as a JSON array, so the Node check can compare
 * them with src/lib/budgets.ts, src/lib/weekly.ts and format.ts. Calls:
 * `{ fn: 'spentIn' | 'limitIn', txs, budget, month }`, `{ fn: 'report', txs, budgets, monday }`, `{ fn: 'money', value }`.
 */
public final class InsightsDump {
    private InsightsDump() {
    }

    public static void main(String[] args) throws Exception {
        Map<String, Object> in = Model.asMap(Json.parse(new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8)));
        List<Object> out = new ArrayList<>();
        for (Object o : Model.list(in, "calls")) out.add(run(Model.asMap(o)));
        new PrintStream(System.out, true, "UTF-8").println(Json.write(out));
    }

    private static Object run(Map<String, Object> c) {
        String fn = Model.str(c, "fn");
        switch (fn) {
            case "spentIn": {
                List<PTx> txs = txs(c);
                return Budgets.spentIn(Budget.fromJson(Model.obj(c, "budget")), txs, Budgets.refundsByPayment(txs), Model.str(c, "month"));
            }
            case "limitIn": {
                List<PTx> txs = txs(c);
                return Budgets.limitIn(Budget.fromJson(Model.obj(c, "budget")), txs, Budgets.refundsByPayment(txs), Model.str(c, "month"));
            }
            case "report": {
                List<Budget> budgets = new ArrayList<>();
                for (Object b : Model.list(c, "budgets")) budgets.add(Budget.fromJson(Model.asMap(b)));
                return report(Weekly.report(txs(c), budgets, Model.str(c, "monday")));
            }
            case "money":
                return Cedis.money(Model.dbl(c, "value"));
            default:
                throw new IllegalArgumentException("Unknown fn " + fn);
        }
    }

    private static List<PTx> txs(Map<String, Object> c) {
        List<PTx> list = new ArrayList<>();
        for (Object o : Model.list(c, "txs")) list.add(PTx.fromJson(Model.asMap(o)));
        return list;
    }

    private static Map<String, Object> change(Weekly.Change c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("diff", c.diff);
        m.put("pct", c.isNew ? (Object) "new" : c.pct == null ? null : (Object) c.pct.doubleValue());
        return m;
    }

    /** The shape of the TypeScript WeeklyReport, with the largest payment and each budget reduced to their ids. */
    private static Map<String, Object> report(Weekly.Report r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("from", r.from);
        m.put("to", r.to);
        m.put("moneyIn", r.moneyIn);
        m.put("moneyOut", r.moneyOut);
        m.put("fees", r.fees);
        m.put("inChange", change(r.inChange));
        m.put("outChange", change(r.outChange));
        m.put("feesChange", change(r.feesChange));
        List<Object> top = new ArrayList<>();
        for (Weekly.Top t : r.top) {
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("categoryId", t.categoryId);
            e.put("out", t.out);
            e.put("change", change(t.change));
            top.add(e);
        }
        m.put("top", top);
        List<Object> budgets = new ArrayList<>();
        for (Weekly.BudgetLine l : r.budgets) {
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("budget", l.budget.id);
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("spent", l.state.spent);
            s.put("limit", l.state.limit);
            s.put("left", l.state.left);
            s.put("share", (double) l.state.share);
            s.put("daysLeft", (double) l.state.daysLeft);
            e.put("state", s);
            budgets.add(e);
        }
        m.put("budgets", budgets);
        m.put("largest", r.largest == null ? null : r.largest.id);
        m.put("waiting", (double) r.waiting);
        return m;
    }
}
