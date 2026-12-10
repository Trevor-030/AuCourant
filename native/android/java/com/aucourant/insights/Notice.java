package com.aucourant.insights;

/**
 * One notification the app should post (Task 4 posts it from Android code). Plain data.
 * A removal has key `!waiting` and no text: the caller deletes the `waiting` key from the sent log.
 */
public final class Notice {
    /** The sent-log key to write once posted: `week:<monday>`, `budget:<id>:<YYYY-MM>:<amount>:80|100`, `waiting`. */
    public String key;
    /** `reports` or `alerts`. */
    public String channel;
    /** Full text for the shade; null for a removal. */
    public String text;
    /** What the lock screen shows when a lock is set; null for a removal. */
    public String publicText;
    /** What tapping opens: `week:<monday>`, `category:<id|all>`, `waiting`. */
    public String target;

    public Notice(String key, String channel, String text, String publicText, String target) {
        this.key = key;
        this.channel = channel;
        this.text = text;
        this.publicText = publicText;
        this.target = target;
    }
}
