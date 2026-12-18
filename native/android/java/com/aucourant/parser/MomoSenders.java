package com.aucourant.parser;

import java.util.Locale;

/**
 * Which messages are read: the sender IDs of one network's MoMo payment messages, for the inbox scan and
 * the live receiver. The person chooses MTN or Telecel Cash, and only that network is read: a Telecel Cash
 * message about money sent from an MTN wallet is the other end of the same payment, so reading both
 * counted a payment sent as money in (founder, 2026-12-17).
 */
public final class MomoSenders {
    public static final String MTN = "mtn";
    public static final String TELECEL = "telecel";

    /** Lower case. MTN: a sender counts when it contains one of these ("MTN MoMo", "MTNMOMO" and "VM-MobileMoney" too). */
    private static final String[] MTN_SENDERS = {"mobilemoney", "momo"};
    /** Lower case. Telecel Cash's chat name is "T-CASH". */
    private static final String[] TELECEL_SENDERS = {"t-cash"};
    /** Telecel Cash was read until 2026-12-17, then dropped, then offered again as a choice. Only used to remove what was saved from it then. */
    private static final String FORMER_TELECEL = "t-cash";

    private MomoSenders() {
    }

    /** "telecel" only for exactly "telecel"; anything else, including a missing setting, is MTN. */
    public static String network(Object setting) {
        return TELECEL.equals(setting) ? TELECEL : MTN;
    }

    /** True when the sender belongs to the chosen network. */
    public static boolean matches(String network, String address) {
        if (address == null) return false;
        String a = address.toLowerCase(Locale.ROOT);
        for (String s : TELECEL.equals(network) ? TELECEL_SENDERS : MTN_SENDERS) if (a.contains(s)) return true;
        return false;
    }

    /** True for Telecel Cash, which earlier builds read. Its saved payments are removed once from MTN data (SenderCleanup). */
    public static boolean formerlyRead(String address) {
        return address != null && !matches(MTN, address) && address.toLowerCase(Locale.ROOT).contains(FORMER_TELECEL);
    }
}
