package com.aucourant.parser;

import java.util.Locale;

/**
 * Which messages are read: sender IDs of MTN MoMo payment messages, for the inbox scan and the live
 * receiver. Only MTN is read ("MobileMoney", and "MoMo" in any spelling): a Telecel Cash message
 * about money sent from this MTN wallet is the other end of the same payment, so reading it counted
 * a payment sent as money in (founder, 2026-12-17).
 */
public final class MomoSenders {
    /** Lower case. A message counts when its sender contains one of these ("MTN MoMo", "MTNMOMO" and "VM-MobileMoney" too). */
    private static final String[] SENDERS = {"mobilemoney", "momo"};
    /** Telecel Cash, read until 2026-12-17. Only used to remove what was saved from it then. */
    private static final String FORMER_TELECEL = "t-cash";

    private MomoSenders() {
    }

    public static boolean matches(String address) {
        if (address == null) return false;
        String a = address.toLowerCase(Locale.ROOT);
        for (String s : SENDERS) if (a.contains(s)) return true;
        return false;
    }

    /** True for Telecel Cash, which earlier builds read. Its saved payments are removed once (SenderCleanup). */
    public static boolean formerlyRead(String address) {
        return address != null && !matches(address) && address.toLowerCase(Locale.ROOT).contains(FORMER_TELECEL);
    }
}
