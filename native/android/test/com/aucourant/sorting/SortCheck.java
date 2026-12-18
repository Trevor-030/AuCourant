package com.aucourant.sorting;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Plain-JDK checks for the sorting helpers (no JUnit, no Android). Run with `npm run test:parser`.
 * The same cases as the helper block of scripts/test-inbox.js, so Java and the old TypeScript agree.
 * The sorters themselves are checked end to end by `npm run test:inbox` through SortDump.
 */
public final class SortCheck {
    private static int passed;
    private static int failed;

    private SortCheck() {
    }

    public static void main(String[] args) {
        text();
        json();
        model();
        merges();
        paymentDate();
        senderCleanup();
        networkScope();
        speed();
        sameAsPlainDistance();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void text() {
        eq("titleCase capitals", "Kofi Boateng", Text.titleCase("KOFI BOATENG"));
        eq("titleCase hyphen", "Nana Oforiwaa-Boatemaa", Text.titleCase("NANA OFORIWAA-BOATEMAA"));
        eq("titleCase leaves mixed case", "Kasoa Fresh Mart", Text.titleCase("Kasoa Fresh Mart"));
        eq("formatPhone local", "024 123 4567", Text.formatPhone("0241234567"));
        eq("formatPhone 233", "024 123 4567", Text.formatPhone("233241234567"));
        eq("formatPhone +233", "024 123 4567", Text.formatPhone("+233241234567"));
        eq("formatPhone other shape kept", "12345", Text.formatPhone(" 12345 "));
        eq("matchKey case and full stop", "offering", Text.matchKey("OFFERING."));
        eq("matchKey spaces", "building fund", Text.matchKey("  Building   fund "));
        eq("similar spacing", true, Text.similarNames("Thanksgiving", "Thanks giving"));
        eq("similar spelling", true, Text.similarNames("Harvest", "Havest"));
        eq("not similar", false, Text.similarNames("Offering", "Welfare"));
        eq("short words are not suggested", false, Text.similarNames("Dues", "Due"));
        eq("normalize", "fresh mart", Text.normalize("  Fresh   MART "));
        // The same spaces as JavaScript's \s in format.ts, without a regex flag Android rejects.
        eq("normalize no-break and thin spaces", "fresh mart", Text.normalize("Fresh\u00A0\u2009MART"));
        eq("normalize byte order mark like JavaScript", "a b", Text.normalize("a\uFEFFb"));
        eq("matchKey no-break space", "building fund", Text.matchKey("Building\u00A0fund"));
        eq("personKey phone", "0545550172", Text.personKeyOf("054 555 0172", "Kofi"));
        eq("personKey name", "m:kasoa fresh mart", Text.personKeyOf(null, " Kasoa Fresh Mart "));
        long millis = new java.util.GregorianCalendar(2026, 9, 28, 9, 5).getTimeInMillis();
        eq("stamp date", "2026-10-28", Text.stamp(millis)[0]);
        eq("stamp time", "09:05", Text.stamp(millis)[1]);
    }

    private static void json() {
        String src = "{\"a\":[1.5,null,true,\"x\\\"y\"],\"b\":20,\"c\":{}}";
        eq("json round trip", src, Json.write(Json.parse(src)));
        eq("json whole number has no decimals", "[20,0.75,-3]", Json.write(Json.parse("[20.0, 0.75, -3]")));
        eq("json unicode escape", "\u00e9", ((List<?>) Json.parse("[\"\\u00e9\"]")).get(0));
        eq("json control characters escaped", "\"a\\nb\"", Json.write("a\nb"));
    }

    private static void model() {
        String tx = "{\"id\":\"t:1\",\"sender\":\"Esi Addo\",\"phone\":\"054 555 0108\",\"amount\":20,\"fee\":0,\"groupId\":\"noref\","
                + "\"reference\":null,\"date\":\"2026-10-28\",\"time\":\"09:00\",\"txId\":\"1\",\"raw\":\"r\"}";
        eq("tx round trip", tx, Json.write(Model.Tx.fromJson(map(tx)).toJson()));
        String group = "{\"id\":\"code-5\",\"name\":\"Code 5\",\"code\":\"5\"}";
        eq("group leaves out unset flags", group, Json.write(Model.Group.fromJson(map(group)).toJson()));
        String merge = "{\"id\":\"m:offertory\",\"sourceId\":\"g:offertory\",\"targetId\":\"g:offering\",\"txIds\":[\"t:1\"],\"date\":\"\",\"builtIn\":true}";
        eq("merge round trip", merge, Json.write(Model.Merge.fromJson(map(merge)).toJson()));
        String ptx = "{\"id\":\"t:2\",\"kind\":\"cash-in\",\"direction\":\"in\",\"amount\":100,\"fee\":1.75,\"balance\":null,\"name\":\"Ama\","
                + "\"phone\":null,\"personKey\":\"m:ama\",\"reference\":null,\"date\":\"2026-10-28\",\"time\":\"10:00\",\"txId\":\"2\",\"raw\":\"r\","
                + "\"categoryId\":null,\"catSource\":null,\"refundOf\":\"t:1\"}";
        eq("personal tx round trip, refundOf kept", ptx, Json.write(Model.PTx.fromJson(map(ptx)).toJson()));
        eq("lists", Arrays.asList("a", "b"), Model.strings(Json.parse("[\"a\",\"b\"]")));
    }

    /**
     * Final review, Important 3: sorting must stay fast with many different references, so the first
     * scan of a large inbox does not sit at 100%. 5,000 payments, about 1,700 references.
     */
    private static void speed() {
        List<Model.Row> rows = new java.util.ArrayList<>();
        String[] words = {"offering", "tithe", "welfare", "harvest", "building", "youth", "choir", "mission", "thanks", "dues"};
        for (int i = 0; i < 5000; i++) {
            Model.Sms sms = new Model.Sms();
            sms.id = String.valueOf(i);
            sms.body = "body " + i;
            sms.date = 1_700_000_000_000L + i * 60_000L;
            Model.Parsed p = new Model.Parsed();
            p.type = "RECEIVED";
            p.status = "PARSED";
            p.amount = 20.0;
            p.counterpartyName = "GIVER " + (i % 300);
            p.counterpartyNumber = "0245550" + String.format("%03d", i % 1000);
            p.referenceKind = "TYPED";
            p.reference = words[i % words.length] + " " + (char) ('a' + i % 26) + (char) ('a' + (i / 26) % 26) + (char) ('a' + (i / 676) % 3);
            p.txId = "9" + i;
            rows.add(new Model.Row(sms, p));
        }
        long start = System.nanoTime();
        Model.ChurchData out = ChurchSorter.addChurchRows(ChurchSorter.emptyChurch(new java.util.ArrayList<>()), rows, true);
        long ms = (System.nanoTime() - start) / 1_000_000;
        eq("speed: every payment sorted", 5000, out.added);
        eq("speed: 5,000 payments with ~1,700 references in under 2 s (took " + ms + " ms)", true, ms < 2000);
    }

    /** The fast similarity test must give the same answer as the plain edit distance it replaces. */
    private static void sameAsPlainDistance() {
        java.util.Random r = new java.util.Random(7);
        int differ = 0;
        for (int k = 0; k < 20000; k++) {
            String x = random(r);
            String y = r.nextInt(3) == 0 ? mutate(x, r) : random(r);
            boolean want;
            if (x.isEmpty() || y.isEmpty()) want = false;
            else if (x.equals(y)) want = true;
            else if (Math.min(x.length(), y.length()) < 4) want = false;
            else want = 1 - (double) plain(x, y) / Math.max(x.length(), y.length()) >= Text.SUGGEST_AT;
            if (want != Text.similarKeys(x, y)) differ++;
        }
        eq("similarity: banded distance agrees with the plain one on 20,000 pairs", 0, differ);
    }

    private static String random(java.util.Random r) {
        StringBuilder b = new StringBuilder();
        int n = 3 + r.nextInt(12);
        for (int i = 0; i < n; i++) b.append((char) ('a' + r.nextInt(4)));
        return b.toString();
    }

    private static String mutate(String x, java.util.Random r) {
        StringBuilder b = new StringBuilder(x);
        for (int e = r.nextInt(4); e > 0 && b.length() > 1; e--) {
            int at = r.nextInt(b.length());
            switch (r.nextInt(3)) {
                case 0: b.deleteCharAt(at); break;
                case 1: b.insert(at, (char) ('a' + r.nextInt(4))); break;
                default: b.setCharAt(at, (char) ('a' + r.nextInt(4)));
            }
        }
        return b.toString();
    }

    private static int plain(String a, String b) {
        int[] prev = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int[] row = new int[b.length() + 1];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) row[j] = Math.min(Math.min(prev[j] + 1, row[j - 1] + 1), prev[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            prev = row;
        }
        return prev[b.length()];
    }

    /** Person merges the scan follows, and reversals linked to the payment they give back (2026-11-24). */
    private static void merges() {
        List<Map<String, Object>> list = Arrays.asList(
                map("{\"id\":\"pm2\",\"fromKey\":\"A\",\"toKey\":\"C\",\"date\":\"2026-11-24\"}"),
                map("{\"id\":\"pm1\",\"fromKey\":\"B\",\"toKey\":\"A\",\"date\":\"2026-11-20\"}"));
        eq("merge resolves", "C", PersonMerges.resolve("A", list));
        eq("merge chain resolves to last", "C", PersonMerges.resolve("B", list));
        eq("unknown key unchanged", "X", PersonMerges.resolve("X", list));
        List<Map<String, Object>> loop = Arrays.asList(map("{\"fromKey\":\"A\",\"toKey\":\"B\"}"), map("{\"fromKey\":\"B\",\"toKey\":\"A\"}"));
        eq("merge loop stops", "B", PersonMerges.resolve("A", loop));

        Model.Row sent = row("1", "SENT", 100.0, "48200000001", "AMA OWUSU", "0205550118", 1_700_000_000_000L);
        Model.Row back = row("2", "REVERSAL", 100.0, "48200000001", null, null, 1_700_000_600_000L);
        List<Model.PTx> out = PersonalReader.toPersonalTxs(Arrays.asList(sent, back), new java.util.ArrayList<>());
        Model.PTx rev = out.stream().filter((t) -> "reversal".equals(t.kind)).findFirst().get();
        Model.PTx paid = out.stream().filter((t) -> "sent".equals(t.kind)).findFirst().get();
        eq("reversal links refundOf", paid.id, rev.refundOf);
        eq("payment has no refundOf", null, paid.refundOf);
        Model.PTx alone = PersonalReader.toPersonalTxs(Arrays.asList(back), new java.util.ArrayList<>()).get(0);
        eq("reversal of an unknown payment has no refundOf", null, alone.refundOf);
    }

    /** The payment date comes from the network's time (sent) when the phone knows it, else from the phone's clock (date). */
    private static void paymentDate() {
        long received = new java.util.GregorianCalendar(2026, 11, 31, 23, 58).getTimeInMillis();
        long sentAt = new java.util.GregorianCalendar(2027, 0, 1, 0, 1).getTimeInMillis();
        Model.Sms withSent = Model.Sms.fromJson(map("{\"id\":\"1\",\"body\":\"b\",\"date\":" + received + ",\"sent\":" + sentAt + "}"));
        eq("sent is read from JSON", sentAt, withSent.sent);
        eq("when is sent", sentAt, withSent.when());
        eq("date stays the phone's", received, withSent.date);
        Model.Sms noSent = Model.Sms.fromJson(map("{\"id\":\"2\",\"body\":\"b\",\"date\":" + received + ",\"sent\":0}"));
        eq("no sent: when is date", received, noSent.when());
        Model.Sms missing = Model.Sms.fromJson(map("{\"id\":\"3\",\"body\":\"b\",\"date\":" + received + "}"));
        eq("missing sent: when is date", received, missing.when());

        Model.Row a = row("1", "SENT", 10.0, "48200000010", "AMA OWUSU", "0205550118", received);
        a.sms.sent = sentAt;
        eq("payment dated by sent", "2027-01-01", PersonalReader.toPersonalTxs(Arrays.asList(a), new java.util.ArrayList<>()).get(0).date);
        Model.Row b = row("2", "SENT", 10.0, "48200000011", "AMA OWUSU", "0205550118", received);
        b.sms.sent = 0;
        eq("payment without sent dated by date", "2026-12-31", PersonalReader.toPersonalTxs(Arrays.asList(b), new java.util.ArrayList<>()).get(0).date);
    }

    private static Model.Row row(String id, String type, double amount, String txId, String name, String number, long date) {
        Model.Sms sms = new Model.Sms();
        sms.id = id;
        sms.body = type + " " + id;
        sms.date = date;
        Model.Parsed p = new Model.Parsed();
        p.type = type;
        p.status = "PARSED";
        p.amount = amount;
        p.txId = txId;
        p.counterpartyName = name;
        p.counterpartyNumber = number;
        p.referenceKind = "NONE";
        return new Model.Row(sms, p);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(String json) {
        return (Map<String, Object>) Json.parse(json);
    }

    private static void senderCleanup() {
        String telecel = "0000012345678901 Confirmed. You have received GHS1.00 from MTN MOBILE MONEY with transaction reference: Transfer From: 233545550172-ESI ADDO  on 2026-12-17 at 01:12:08.";
        String mtn = "Your payment of GHS 1.00 to TELECEL PUSH has been completed at 2026-12-17 01:13:11.";
        java.util.Map<String, String> saved = new java.util.LinkedHashMap<>();
        saved.put("t:0000012345678901", Json.write(java.util.Collections.singletonMap("raw", telecel)));
        saved.put("t:96200000001", Json.write(java.util.Collections.singletonMap("raw", mtn)));
        saved.put("x", "{\"id\":\"x\"}");
        java.util.Set<String> bodies = new java.util.HashSet<>(java.util.Collections.singletonList(telecel));
        eq("cleanup drops Telecel only", java.util.Collections.singletonList("t:0000012345678901"), SenderCleanup.idsToDrop(saved, bodies));
        eq("cleanup with no Telecel messages", java.util.Collections.emptyList(), SenderCleanup.idsToDrop(saved, new java.util.HashSet<>()));
    }

    private static void networkScope() {
        eq("mtn list unchanged", "personal_tx", NetworkScope.list("mtn", "personal_tx"));
        eq("telecel list prefixed", "telecel:personal_tx", NetworkScope.list("telecel", "personal_tx"));
        eq("settings never scoped as a list", "setting", NetworkScope.list("telecel", "setting"));
        eq("unknown network is mtn", "budget", NetworkScope.list("other", "budget"));
        eq("null network is mtn", "budget", NetworkScope.list(null, "budget"));
        eq("telecel newestSms scoped", "telecel:newestSms", NetworkScope.setting("telecel", "newestSms"));
        eq("telecel themePref shared", "themePref", NetworkScope.setting("telecel", "themePref"));
        eq("mtn newestSms unchanged", "newestSms", NetworkScope.setting("mtn", "newestSms"));
        for (String k : new String[] {"dataSource", "newestSms", "serviceId", "periodId", "firstRunCodes"})
            eq("per-network " + k, true, NetworkScope.perNetworkSetting(k));
        eq("useType shared", false, NetworkScope.perNetworkSetting("useType"));
        eq("mtn sees mtn list", "budget", NetworkScope.visibleList("mtn", "budget"));
        eq("mtn hides telecel list", null, NetworkScope.visibleList("mtn", "telecel:budget"));
        eq("telecel hides mtn list", null, NetworkScope.visibleList("telecel", "budget"));
        eq("telecel sees own list", "budget", NetworkScope.visibleList("telecel", "telecel:budget"));
        eq("telecel sees seen_sms prefixed", "seen_sms", NetworkScope.visibleList("telecel", "telecel:seen_sms"));
        eq("mtn sees seen_sms", "seen_sms", NetworkScope.visibleList("mtn", "seen_sms"));
        eq("setting list visible to both", "setting", NetworkScope.visibleList("telecel", "setting"));
        eq("telecel hides mtn dataSource", null, NetworkScope.visibleSetting("telecel", "dataSource"));
        eq("telecel sees own dataSource", "dataSource", NetworkScope.visibleSetting("telecel", "telecel:dataSource"));
        eq("telecel sees shared useType", "useType", NetworkScope.visibleSetting("telecel", "useType"));
        eq("mtn sees dataSource", "dataSource", NetworkScope.visibleSetting("mtn", "dataSource"));
        eq("mtn hides telecel serviceId", null, NetworkScope.visibleSetting("mtn", "telecel:serviceId"));
        eq("mtn sees shared useType", "useType", NetworkScope.visibleSetting("mtn", "useType"));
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
