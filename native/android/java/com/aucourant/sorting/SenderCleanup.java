package com.aucourant.sorting;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds saved rows that came from a sender the app no longer reads (Telecel Cash, until 2026-12-17).
 * Payments, church payments and "Not read" messages all keep the message text as `raw`, so a row
 * goes when its text is one of that sender's messages. Run once, by StoreModule.load.
 */
public final class SenderCleanup {
    private SenderCleanup() {
    }

    /**
     * @param saved  id to saved JSON, for one list
     * @param bodies the text of every inbox message from a sender no longer read
     * @return the ids to remove
     */
    public static List<String> idsToDrop(Map<String, String> saved, Set<String> bodies) {
        List<String> out = new ArrayList<>();
        if (bodies.isEmpty()) return out;
        for (Map.Entry<String, String> e : saved.entrySet()) {
            String raw = Model.str(Model.asMap(Json.parse(e.getValue())), "raw");
            if (raw != null && bodies.contains(raw)) out.add(e.getKey());
        }
        return out;
    }
}
