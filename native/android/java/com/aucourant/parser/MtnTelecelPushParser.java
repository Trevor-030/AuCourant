package com.aucourant.parser;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Money sent from MTN MoMo to a Telecel Cash number. Two real samples (2026-12-16 and 17):
 * "Your payment of GHS 1.00 to TELECEL PUSH has been completed at ... Reference: NAME,2335xxxxxxxx,Ref. ..."
 * Sometimes the network hides the person and the Reference only says "Your request". The payment
 * is still read; the other side is then a hidden Telecel number.
 */
final class MtnTelecelPushParser extends MtnTemplate {
    /** Shown as the other side when the message hides the name and number. */
    static final String HIDDEN = "Hidden Telecel number";
    /** "LAADI ANAFOAGENE,233504569364,Ref": the name, then the number. */
    private static final Pattern PERSON = Pattern.compile("^\\s*([A-Za-z][A-Za-z.' \\-]*?)\\s*,\\s*(\\+?\\d{9,13})\\s*,");

    MtnTelecelPushParser() {
        super(TxType.SENT, "\\bpayment of\\b.{0,40}?\\bto TELECEL PUSH\\b");
    }

    @Override
    void fill(ParsedSms.Builder b, String body) {
        b.amount = money(Pattern.compile("payment of\\s*" + AMT, Pattern.CASE_INSENSITIVE), body);
        Matcher m = b.rawReference == null ? null : PERSON.matcher(b.rawReference);
        if (m != null && m.find()) {
            b.counterpartyName = m.group(1).trim();
            b.counterpartyNumber = m.group(2);
        } else {
            b.counterpartyName = HIDDEN;
        }
    }
}
