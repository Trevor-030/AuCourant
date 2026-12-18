package com.aucourant.parser;

/**
 * Plain-JDK checks for the parser package (no JUnit, no Android). Run with `npm run test:parser`.
 *
 * Samples marked PROVISIONAL are best-guess MTN wording, not real messages. Replace them with
 * real samples (names and numbers hidden) as they arrive and keep these checks green.
 */
public final class ParserCheck {
    private static int passed;
    private static int failed;

    private ParserCheck() {
    }

    public static void main(String[] args) {
        money();
        referenceCleaner();
        received();
        nameShapes();
        cashIn();
        sent();
        merchant();
        bill();
        cashOut();
        airtime();
        reversal();
        unread();
        senders();
        telecel();
        telecelSent();
        telecelPush();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // ---- Money -------------------------------------------------------------------

    private static void money() {
        eq("money plain", 50.0, Money.parse("50.00"));
        eq("money comma", 1234.5, Money.parse("1,234.50"));
        eq("money GHS prefix", 4360.0, Money.parse("GHS4,360.00"));
        eq("money GHS space", 12500.0, Money.parse("GHS 12,500.00"));
        eq("money garbage", null, Money.parse("abc"));
    }

    // ---- Reference cleaner (architecture.md, reference cleaning rules) -------------

    private static void referenceCleaner() {
        ref("typed purpose", "offering.", ReferenceCleaner.Kind.TYPED, "offering");
        ref("collapse spaces", "  Building   fund ", ReferenceCleaner.Kind.TYPED, "Building fund");
        ref("blank", "", ReferenceCleaner.Kind.NONE, null);
        ref("dot only", ".", ReferenceCleaner.Kind.NONE, null);
        ref("dash", "-", ReferenceCleaner.Kind.NONE, null);
        ref("null", null, ReferenceCleaner.Kind.NONE, null);
        ref("auto-fill", "KOFI BOATENG ,233545550172,tf from VODAFONE.", ReferenceCleaner.Kind.NONE, null);
        ref("code", "1", ReferenceCleaner.Kind.CODE, "1");
        ref("code leading zero", "01", ReferenceCleaner.Kind.CODE, "1");
        ref("code three digits", "105.", ReferenceCleaner.Kind.CODE, "105");
        ref("four digits can be a code", "1001", ReferenceCleaner.Kind.CODE, "1001");
        ref("six digits can be a code", "002024", ReferenceCleaner.Kind.CODE, "2024");
        ref("seven digits stay typed", "1234567", ReferenceCleaner.Kind.TYPED, "1234567");
        ref("phone number stays typed", "0241234567", ReferenceCleaner.Kind.TYPED, "0241234567");
        ref("words win over code", "1 offering", ReferenceCleaner.Kind.TYPED, "1 offering");
    }

    private static void ref(String name, String raw, ReferenceCleaner.Kind kind, String cleaned) {
        ReferenceCleaner.Result r = ReferenceCleaner.clean(raw);
        eq("ref " + name + " kind", kind, r.kind);
        eq("ref " + name + " value", cleaned, r.cleaned);
        eq("ref " + name + " raw kept", raw, r.raw);
    }

    // ---- One check per message type ------------------------------------------------

    private static void received() {
        // Shape from the sample data, built from the real "Payment received" samples.
        ParsedSms p = ParserRegistry.mtn().parse(
                "Payment received for GHS 150.00 from KOFI BOATENG 0545550172. Current Balance: GHS 3,240.50. "
                        + "Reference: offering. Transaction ID: 48212345678. Fee charged: GHS 0.00. TAX charged: GHS 0.00.");
        eq("received type", TxType.RECEIVED, p.type);
        eq("received direction", TxType.Direction.IN, p.type.direction);
        eq("received amount", 150.0, p.amount);
        eq("received name", "KOFI BOATENG", p.counterpartyName);
        eq("received number", "0545550172", p.counterpartyNumber);
        eq("received reference", "offering", p.reference);
        eq("received txId", "48212345678", p.txId);
        eq("received fee", 0.0, p.fee);
        eq("received balance", 3240.5, p.balance);
        eq("received status", ParsedSms.Status.PARSED, p.status);
    }

    /** The whole name, whatever follows it. On a phone only the first name was kept (2026-11-24). */
    private static void nameShapes() {
        String tail = " Current Balance: GHS 3,240.50. Transaction ID: 48212345678.";
        String[][] cases = {
                // after "from"                       name                       number
                {"KOFI BOATENG 0545550172.", "KOFI BOATENG", "0545550172"},
                {"KOFI BOATENG.", "KOFI BOATENG", null},
                {"KOFI BOATENG (0545550172).", "KOFI BOATENG", "0545550172"},
                {"KOFI BOATENG 054****172.", "KOFI BOATENG", null},
                {"Kofi Boateng 0545550172.", "Kofi Boateng", "0545550172"},
                {"NANA OFORIWAA-BOATEMAA 0545550172.", "NANA OFORIWAA-BOATEMAA", "0545550172"},
                {"KWAME O'NEIL ADDO.", "KWAME O'NEIL ADDO", null},
                {"KOFI BOATENG Current", "KOFI BOATENG", null},
                {"0545550172.", null, "0545550172"},
        };
        for (String[] c : cases) {
            String body = "Payment received for GHS 150.00 from " + c[0] + (c[0].endsWith("Current") ? " Balance: GHS 3,240.50." : tail);
            ParsedSms p = ParserRegistry.mtn().parse(body);
            eq("name from \"" + c[0] + "\"", c[1], p.counterpartyName);
            eq("number from \"" + c[0] + "\"", c[2], p.counterpartyNumber);
        }
        ParsedSms sent = ParserRegistry.mtn().parse("Payment made for GHS 120.00 to AMA SERWAA OWUSU. Current Balance: GHS 1,880.00.");
        eq("sent full name without number", "AMA SERWAA OWUSU", sent.counterpartyName);
    }

    private static void cashIn() {
        // Shape from a real Cash In sample (number changed).
        ParsedSms p = ParserRegistry.mtn().parse(
                "Y'ello. Cash In of GHS50.00 recd frm 0275550163 Ref Welfare. Trxn 7741-0293-88 Bal GHS4,360.00. Thank you for using MTN MoMo.");
        eq("cash in type", TxType.CASH_IN, p.type);
        eq("cash in direction", TxType.Direction.IN, p.type.direction);
        eq("cash in amount", 50.0, p.amount);
        eq("cash in number", "0275550163", p.counterpartyNumber);
        eq("cash in reference", "Welfare", p.reference);
        eq("cash in txId", "7741-0293-88", p.txId);
        eq("cash in balance", 4360.0, p.balance);
    }

    private static void sent() {
        // PROVISIONAL wording.
        ParsedSms p = ParserRegistry.mtn().parse(
                "Payment made for GHS 120.00 to AMA OWUSU 0205550118. Current Balance: GHS 1,880.00. Reference: -. "
                        + "Transaction ID: 48298765432. Fee charged: GHS 1.20. TAX charged: GHS 0.00.");
        eq("sent type", TxType.SENT, p.type);
        eq("sent direction", TxType.Direction.OUT, p.type.direction);
        eq("sent amount", 120.0, p.amount);
        eq("sent name", "AMA OWUSU", p.counterpartyName);
        eq("sent number", "0205550118", p.counterpartyNumber);
        eq("sent reference dash is none", null, p.reference);
        eq("sent raw reference kept", "-", p.rawReference);
        eq("sent fee", 1.2, p.fee);
        eq("sent balance", 1880.0, p.balance);
    }

    private static void merchant() {
        // PROVISIONAL wording.
        ParsedSms p = ParserRegistry.mtn().parse(
                "Payment of GHS 45.50 to merchant KASOA FRESH MART has been completed. Current Balance: GHS 1,834.50. "
                        + "Reference: groceries. Transaction ID: 48211112222. Fee charged: GHS 0.00.");
        eq("merchant type", TxType.MERCHANT, p.type);
        eq("merchant direction", TxType.Direction.OUT, p.type.direction);
        eq("merchant amount", 45.5, p.amount);
        eq("merchant name", "KASOA FRESH MART", p.merchant);
        eq("merchant reference", "groceries", p.reference);
    }

    private static void bill() {
        // PROVISIONAL wording.
        ParsedSms p = ParserRegistry.mtn().parse(
                "Your bill payment of GHS 150.00 to ECG PREPAID was successful. Current Balance: GHS 1,684.50. "
                        + "Transaction ID: 48233334444. Fee charged: GHS 0.00.");
        eq("bill type", TxType.BILL, p.type);
        eq("bill direction", TxType.Direction.OUT, p.type.direction);
        eq("bill amount", 150.0, p.amount);
        eq("bill merchant", "ECG PREPAID", p.merchant);
    }

    private static void cashOut() {
        // PROVISIONAL wording.
        ParsedSms p = ParserRegistry.mtn().parse(
                "Cash Out made for GHS 200.00 to KWAME ASANTE 0275550163. Current Balance: GHS 1,482.50. "
                        + "Transaction ID: 48255556666. Fee charged: GHS 2.00. TAX charged: GHS 0.00.");
        eq("cash out type", TxType.CASH_OUT, p.type);
        eq("cash out direction", TxType.Direction.OUT, p.type.direction);
        eq("cash out amount", 200.0, p.amount);
        eq("cash out fee", 2.0, p.fee);
        eq("cash out name", "KWAME ASANTE", p.counterpartyName);
    }

    private static void airtime() {
        // PROVISIONAL wording, airtime and data.
        ParsedSms a = ParserRegistry.mtn().parse(
                "You have bought GHS 10.00 airtime for 0245550134. Current Balance: GHS 1,472.50. Transaction ID: 48277778888.");
        eq("airtime type", TxType.AIRTIME, a.type);
        eq("airtime direction", TxType.Direction.OUT, a.type.direction);
        eq("airtime amount", 10.0, a.amount);
        eq("airtime number", "0245550134", a.counterpartyNumber);
        ParsedSms d = ParserRegistry.mtn().parse(
                "You have bought a data bundle of GHS 20.00 for 0245550134. Current Balance: GHS 1,452.50. Transaction ID: 48277779999.");
        eq("data type", TxType.AIRTIME, d.type);
        eq("data amount", 20.0, d.amount);
    }

    private static void reversal() {
        // PROVISIONAL wording. Money coming back counts as money in.
        ParsedSms p = ParserRegistry.mtn().parse(
                "Reversal of GHS 120.00 for Transaction ID 48298765432 has been credited to your wallet. Current Balance: GHS 1,572.50.");
        eq("reversal type", TxType.REVERSAL, p.type);
        eq("reversal direction", TxType.Direction.IN, p.type.direction);
        eq("reversal amount", 120.0, p.amount);
        eq("reversal txId", "48298765432", p.txId);
    }

    private static void unread() {
        ParsedSms p = ParserRegistry.mtn().parse("Dear customer, dial *170# to check your MoMo promotions.");
        eq("unknown goes to unread", TxType.UNREAD, p.type);
        eq("unknown keeps raw", "Dear customer, dial *170# to check your MoMo promotions.", p.raw);
        // Real MTN advert: it names airtime, bill payments, transfers and an amount, but it is not a receipt.
        String promo = "Y'ello Valued Customer! You qualify for up to GHS 1,800 with MoMo Boost. Enjoy the convenience of "
                + "staying connected and completing airtime purchases, bill payments and transfers, even when your wallet "
                + "balance is low. Simply dial *170# and select 5, 3, then 4 to activate today. You can also enjoy a faster, "
                + "easier experience on the MoMo App: https://mtnmymomo.onelink.me/XJOt/MBoost";
        ParsedSms ad = ParserRegistry.mtn().parse(promo);
        eq("advert is not a payment", TxType.UNREAD, ad.type);
        eq("advert has no amount", null, ad.amount);
        ParsedSms partial = ParserRegistry.mtn().parse("Payment received from KOFI BOATENG. Transaction ID: 48200000001.");
        eq("known type without amount is partial", ParsedSms.Status.PARTIAL, partial.status);
        ParsedSms empty = ParserRegistry.mtn().parse(null);
        eq("null body is unread", TxType.UNREAD, empty.type);
    }

    // ---- Sender IDs (inbox scan and live receiver) ----------------------------------

    private static void senders() {
        eq("mtn reads MobileMoney", true, MomoSenders.matches("mtn", "MobileMoney"));
        eq("mtn any case", true, MomoSenders.matches("mtn", "MOBILEMONEY"));
        eq("mtn with a space", true, MomoSenders.matches("mtn", "MTN MoMo"));
        eq("mtn inside a longer address", true, MomoSenders.matches("mtn", "VM-MobileMoney"));
        eq("mtn other", false, MomoSenders.matches("mtn", "MTN"));
        eq("mtn phone number", false, MomoSenders.matches("mtn", "+233241234567"));
        eq("mtn missing", false, MomoSenders.matches("mtn", null));
        eq("mtn reads MoMo", true, MomoSenders.matches("mtn", "MoMo"));
        eq("mtn reads MTNMOMO", true, MomoSenders.matches("mtn", "MTNMOMO"));
        eq("mtn ignores T-CASH", false, MomoSenders.matches("mtn", "T-CASH"));
        eq("telecel reads T-CASH", true, MomoSenders.matches("telecel", "T-CASH"));
        eq("telecel any case", true, MomoSenders.matches("telecel", "t-cash"));
        eq("telecel ignores MobileMoney", false, MomoSenders.matches("telecel", "MobileMoney"));
        eq("telecel missing", false, MomoSenders.matches("telecel", null));
        eq("missing network is mtn", "mtn", MomoSenders.network(null));
        eq("odd network is mtn", "mtn", MomoSenders.network("airtel"));
        eq("telecel network", "telecel", MomoSenders.network("telecel"));
        eq("Telecel with a capital is mtn", "mtn", MomoSenders.network("Telecel"));
        eq("Telecel Cash was read before", true, MomoSenders.formerlyRead("T-CASH"));
        eq("MTN was never dropped", false, MomoSenders.formerlyRead("MobileMoney"));
        eq("other sender was never read", false, MomoSenders.formerlyRead("MTN"));
    }

    // ---- MTN to Telecel ("TELECEL PUSH") ------------------------------------------------

    private static void telecelPush() {
        // Real wording (2026-12-17); name, number and IDs made up.
        String shown = "Your payment of GHS 1.00 to TELECEL PUSH has been completed at 2026-12-17 01:13:11. Your new balance: GHS 509.47. "
                + "Fee was GHS 0.38 Tax was GHS -. Reference: ESI ADDO,233545550172,Ref. Financial Transaction Id: 96200000001. "
                + "External Transaction Id: 96200000001.Download the MoMo App for a Faster & Easier Experience Click here: https://mtnmymomo.onelink.me/XJOt/MoMo";
        ParsedSms p = ParserRegistry.mtn().parse(shown);
        eq("push type", TxType.SENT, p.type);
        eq("push status", ParsedSms.Status.PARSED, p.status);
        eq("push amount", 1.0, p.amount);
        eq("push fee", 0.38, p.fee);
        eq("push tax dash is none", null, p.tax);
        eq("push balance", 509.47, p.balance);
        eq("push txId", "96200000001", p.txId);
        eq("push name from reference", "ESI ADDO", p.counterpartyName);
        eq("push number from reference", "233545550172", p.counterpartyNumber);
        eq("push auto-filled reference is none", ReferenceCleaner.Kind.NONE, p.referenceKind);

        // Real wording (2026-12-16): the network hid the person.
        String hidden = "Your payment of GHS 50.00 to TELECEL PUSH has been completed at 2026-12-16 18:30:02. Your new balance: GHS 252.16. "
                + "Fee was GHS 0.38 Tax was GHS -. Reference: Your request . Financial Transaction Id: 96200000002. "
                + "External Transaction Id: 96200000002.Download the MoMo App for a Faster & Easier Experience Click here: https://mtnmymomo.onelink.me/XJOt/MoMo";
        ParsedSms h = ParserRegistry.mtn().parse(hidden);
        eq("hidden push type", TxType.SENT, h.type);
        eq("hidden push amount", 50.0, h.amount);
        eq("hidden push name", MtnTelecelPushParser.HIDDEN, h.counterpartyName);
        eq("hidden push number", null, h.counterpartyNumber);
        eq("hidden push reference is none", ReferenceCleaner.Kind.NONE, h.referenceKind);
        eq("hidden push raw reference kept", "Your request ", h.rawReference);
    }

    // ---- Telecel Cash ------------------------------------------------------------

    private static void telecel() {
        // Money from an MTN wallet (real wording 2026-12-17; name, number and IDs made up).
        String nl = String.valueOf((char) 10);
        String body = "0000012345678901 Confirmed. You have received GHS1.00 from MTN MOBILE MONEY with transaction reference: "
                + "Transfer From: 233545550172-ESI ADDO  on 2026-12-17 at 01:12:08. Your Telecel Cash balance is GHS14.05." + nl
                + "Ref: Ref." + nl
                + "Stay alert. Never share your PIN or OTP with anyone or click unknown links. Protect your personal information.";
        ParsedSms p = ParserRegistry.telecel().parse(body);
        eq("telecel mtn-origin type", TxType.RECEIVED, p.type);
        eq("telecel mtn-origin amount", 1.0, p.amount);
        eq("telecel mtn-origin number", "233545550172", p.counterpartyNumber);
        eq("telecel mtn-origin name", "ESI ADDO", p.counterpartyName);
        eq("still unread by mtn", TxType.UNREAD, ParserRegistry.mtn().parse(body).type);
        ParsedSms mtn = ParserRegistry.mtn().parse("Payment received for GHS 150.00 from KOFI BOATENG 0545550172. Current Balance: GHS 3,240.50.");
        eq("MTN still reads MTN", TxType.RECEIVED, mtn.type);

        // Telecel to Telecel received (anonymised).
        String rec = "0000012345678901 Confirmed. You have received GHS20.00 from 0205550456 - AMA OWUSU on 2026-12-17 at 09:15:00. "
                + "Your Telecel Cash balance is GHS31.20. Reference: 1." + nl
                + "Stay alert. Never share your PIN or OTP with anyone or click unknown links. Protect your personal information";
        ParsedSms r = ParserRegistry.telecel().parse(rec);
        eq("telecel received type", TxType.RECEIVED, r.type);
        eq("telecel received amount", 20.0, r.amount);
        eq("telecel received txId", "0000012345678901", r.txId);
        eq("telecel received balance", 31.20, r.balance);
        eq("telecel received number", "0205550456", r.counterpartyNumber);
        eq("telecel received name", "AMA OWUSU", r.counterpartyName);
        eq("telecel received reference", "1", r.rawReference);

        eq("telecel cash out wording is not read", TxType.UNREAD, ParserRegistry.telecel().parse(
                "0000012345678901 Confirmed. You have withdrawn GHS50.00 from agent 0205550789 - KOFI AGENT on 2026-12-17 at 09:15:00. Your Telecel Cash balance is GHS10.00.").type);
        eq("telecel promo that says received is not money in", TxType.UNREAD, ParserRegistry.telecel().parse("You have received GHS5.00 bonus data. Enjoy!").type);
        eq("forNetwork telecel", ParserRegistry.telecel(), ParserRegistry.forNetwork("telecel"));
        eq("forNetwork default", ParserRegistry.mtn(), ParserRegistry.forNetwork(null));
    }

    private static void telecelSent() {
        String nl = String.valueOf((char) 10);
        String body = "0000012345678901 Confirmed. GHS20.00 sent to 233205550123 - KWAME MENSAH on 2026-12-17 at 09:15:00. "
                + "Your Telecel Cash balance is GHS12.40. You were charged GHS0.00. Your E-levy charge is GHS0.00. Do more with Telecel Cash! Reference: 1." + nl
                + "Sending money from Telecel Cash to Telecel Cash remains FREE on the Telecel Play App. Download the App https://telecel.me/TelecelPlayApp and continue to enjoy the convenience." + nl
                + "Sendi k3k3!";
        ParsedSms s = ParserRegistry.telecel().parse(body);
        eq("telecel sent type", TxType.SENT, s.type);
        eq("telecel sent amount", 20.0, s.amount);
        eq("telecel sent txId", "0000012345678901", s.txId);
        eq("telecel sent balance", 12.40, s.balance);
        eq("telecel sent fee", 0.0, s.fee);
        eq("telecel sent tax", 0.0, s.tax);
        eq("telecel sent number", "233205550123", s.counterpartyNumber);
        eq("telecel sent name", "KWAME MENSAH", s.counterpartyName);
        eq("telecel sent reference stops at promo", "1", s.rawReference);
        eq("telecel sent unread by mtn", TxType.UNREAD, ParserRegistry.mtn().parse(body).type);
        ParsedSms noRef = ParserRegistry.telecel().parse("0000012345678901 Confirmed. GHS5.00 sent to 233205550123 - KWAME MENSAH on 2026-12-17 at 09:15:00. Your Telecel Cash balance is GHS7.40. You were charged GHS0.00. Your E-levy charge is GHS0.00.");
        eq("telecel sent without reference", null, noRef.rawReference);
    }

    // ---- Assertions --------------------------------------------------------------

    private static void eq(String name, Object want, Object got) {
        boolean ok = want == null ? got == null
                : (want instanceof Double && got instanceof Double)
                        ? Math.abs((Double) want - (Double) got) < 0.001
                        : want.equals(got);
        if (ok) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL " + name + ": want <" + want + "> got <" + got + ">");
        }
    }
}
