package com.aucourant.sorting;

import com.aucourant.parser.MomoSenders;

/**
 * Which network a saved list or setting belongs to. MTN and Telecel Cash share one Room table, so Telecel's
 * rows get a "telecel:" prefix on their kind (lists) or key (settings); MTN's keep their plain names, so
 * data saved before Telecel existed stays MTN's. Kinds arrive as strings (the names in store/Kinds.java) so
 * this class needs no store or Android import.
 *
 * Every kind except "setting" is per-network. That is deliberate: a kind added later is scoped by default
 * rather than leaking between networks. Only the five settings below are per-network; all others are shared.
 */
public final class NetworkScope {
    public static final String PREFIX = "telecel:";
    private static final String SETTING_KIND = "setting";
    private static final String[] PER_NETWORK_SETTINGS = {"dataSource", "newestSms", "serviceId", "periodId", "firstRunCodes"};

    private NetworkScope() {
    }

    private static boolean telecel(String network) {
        return MomoSenders.TELECEL.equals(MomoSenders.network(network));
    }

    public static boolean perNetworkSetting(String key) {
        for (String k : PER_NETWORK_SETTINGS) if (k.equals(key)) return true;
        return false;
    }

    /** The stored kind for a list. */
    public static String list(String network, String kind) {
        return telecel(network) && !SETTING_KIND.equals(kind) ? PREFIX + kind : kind;
    }

    /** The stored key for a setting. */
    public static String setting(String network, String key) {
        return telecel(network) && perNetworkSetting(key) ? PREFIX + key : key;
    }

    /** The plain kind when this stored kind belongs to the network, else null. */
    public static String visibleList(String network, String storedKind) {
        if (storedKind == null) return null;
        if (SETTING_KIND.equals(storedKind)) return storedKind;
        boolean prefixed = storedKind.startsWith(PREFIX);
        if (telecel(network)) return prefixed ? storedKind.substring(PREFIX.length()) : null;
        return prefixed ? null : storedKind;
    }

    /** The plain key when this stored key is shared or belongs to the network, else null. */
    public static String visibleSetting(String network, String storedKey) {
        if (storedKey == null) return null;
        boolean prefixed = storedKey.startsWith(PREFIX);
        if (prefixed) return telecel(network) ? storedKey.substring(PREFIX.length()) : null;
        if (perNetworkSetting(storedKey)) return telecel(network) ? null : storedKey;
        return storedKey;
    }
}
