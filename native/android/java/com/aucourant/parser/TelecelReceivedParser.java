package com.aucourant.parser;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Telecel Cash "You have received". Two real wordings (names, numbers and IDs made up here).
 * From an MTN wallet (2026-11-24): "0000012345678901 Confirmed. You have received GHS27.00 from MTN MOBILE MONEY with
 * transaction reference: Transfer From: 233545550172-ESI ADDO  on 2026-06-14 at 11:00:00. Your Telecel Cash balance is
 * GHS43.75." then "Ref: 1." on the next line. From another Telecel wallet (2026-12-17): "0000012345678901 Confirmed.
 * You have received GHS20.00 from 0205550456 - AMA OWUSU on 2026-12-17 at 09:15:00. Your Telecel Cash balance is
 * GHS31.20. Reference: 1." Another wording that starts the same way still counts as received, with whatever
 * name and number can be found.
 */
final class TelecelReceivedParser implements SmsParser {
    private static final Pattern RECOGNISE = Pattern.compile("^\\s*\\d{8,}\\s+Confirmed\\.\\s+You have received\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern AMOUNT = Pattern.compile("You have received\\s*" + MtnTemplate.AMT, Pattern.CASE_INSENSITIVE);
    private static final Pattern TX_ID = Pattern.compile("^\\s*(\\d{8,})\\s+Confirmed\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern BALANCE = Pattern.compile("balance is\\s*" + MtnTemplate.AMT, Pattern.CASE_INSENSITIVE);
    /**
     * "Transfer From: 233545550172-ESI ADDO  on 2026-06-14" (MTN origin) or "from 0205550456 - AMA OWUSU on 2026-12-17"
     * (Telecel origin): number, a hyphen, then the name up to the date.
     */
    private static final Pattern PARTY = Pattern.compile(
            "(?:Transfer From:|\\bfrom)\\s*(\\+?\\d{10,12})\\s*-\\s*(.+?)\\s+on\\s+\\d{4}-\\d{2}-\\d{2}", Pattern.CASE_INSENSITIVE);

    @Override
    public ParsedSms parse(String body) {
        if (body == null || !RECOGNISE.matcher(body).find()) return null;
        ParsedSms.Builder b = new ParsedSms.Builder(TxType.RECEIVED, body);
        b.amount = MtnTemplate.money(AMOUNT, body);
        b.txId = MtnTemplate.group(TX_ID, body);
        b.balance = MtnTemplate.money(BALANCE, body);
        b.rawReference = MtnTemplate.group(TelecelSentParser.REFERENCE, body);
        Matcher m = PARTY.matcher(body);
        if (m.find()) {
            b.counterpartyNumber = m.group(1);
            b.counterpartyName = m.group(2).trim();
        }
        return b.build();
    }
}
