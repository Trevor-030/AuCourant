package com.aucourant.parser;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Telecel Cash "sent to". Built from one real message (2026-12-17; name, number and IDs made up here):
 * "0000012345678901 Confirmed. GHS20.00 sent to 233205550123 - KWAME MENSAH on 2026-12-17 at 09:15:00.
 * Your Telecel Cash balance is GHS12.40. You were charged GHS0.00. Your E-levy charge is GHS0.00.
 * Do more with Telecel Cash! Reference: 1." Promo lines follow on later lines and are not part of the reference.
 */
final class TelecelSentParser implements SmsParser {
    private static final Pattern RECOGNISE = Pattern.compile(
            "^\\s*\\d{8,}\\s+Confirmed\\.\\s+(?:GHS|GHC)\\s*[\\d,]+(?:\\.\\d+)?\\s+sent to\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern AMOUNT = Pattern.compile("Confirmed\\.\\s*" + MtnTemplate.AMT, Pattern.CASE_INSENSITIVE);
    private static final Pattern TX_ID = Pattern.compile("^\\s*(\\d{8,})\\s+Confirmed\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern BALANCE = Pattern.compile("balance is\\s*" + MtnTemplate.AMT, Pattern.CASE_INSENSITIVE);
    private static final Pattern FEE = Pattern.compile("You were charged\\s*" + MtnTemplate.AMT, Pattern.CASE_INSENSITIVE);
    private static final Pattern TAX = Pattern.compile("E-levy charge is\\s*" + MtnTemplate.AMT, Pattern.CASE_INSENSITIVE);
    /** "233205550123 - KWAME MENSAH on 2026-12-17": number, a hyphen, then the name up to the date. */
    private static final Pattern PARTY = Pattern.compile(
            "(\\+?\\d{10,12})\\s*-\\s*(.+?)\\s+on\\s+\\d{4}-\\d{2}-\\d{2}", Pattern.CASE_INSENSITIVE);
    /**
     * "Reference: 1." or "Ref: Ref." (capital R and a colon, so "transaction reference:" is not it). The text
     * stops at the first full stop followed by white space or the end, or at the end of the line.
     */
    static final Pattern REFERENCE = Pattern.compile("\\b(?:Reference|Ref):[ \\t]*(.*?)(?:\\.(?=\\s|$)|(?=\\n)|$)");

    @Override
    public ParsedSms parse(String body) {
        if (body == null || !RECOGNISE.matcher(body).find()) return null;
        ParsedSms.Builder b = new ParsedSms.Builder(TxType.SENT, body);
        b.amount = MtnTemplate.money(AMOUNT, body);
        b.txId = MtnTemplate.group(TX_ID, body);
        b.balance = MtnTemplate.money(BALANCE, body);
        b.fee = MtnTemplate.money(FEE, body);
        b.tax = MtnTemplate.money(TAX, body);
        b.rawReference = MtnTemplate.group(REFERENCE, body);
        Matcher m = PARTY.matcher(body);
        if (m.find()) {
            b.counterpartyNumber = m.group(1);
            b.counterpartyName = m.group(2).trim();
        }
        return b.build();
    }
}
