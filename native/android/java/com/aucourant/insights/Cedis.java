package com.aucourant.insights;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Money text, the Java twin of `money()` in src/lib/format.ts: "GHS 1,234.50", negatives "GHS -5.00".
 * Locale-free. (parser/Money.java is a different thing: it reads amounts out of messages.)
 */
public final class Cedis {
    private Cedis() {
    }

    /** 1234.5 -> "1,234.50"; like JavaScript's toFixed(2), the exact value of the double is rounded, halves up. */
    public static String amount2(double n) {
        String fixed = new BigDecimal(Math.abs(n)).setScale(2, RoundingMode.HALF_UP).toPlainString();
        int dot = fixed.indexOf('.');
        String whole = fixed.substring(0, dot);
        StringBuilder out = new StringBuilder(n < 0 ? "-" : "");
        for (int i = 0; i < whole.length(); i++) {
            if (i > 0 && (whole.length() - i) % 3 == 0) out.append(',');
            out.append(whole.charAt(i));
        }
        return out.append(fixed.substring(dot)).toString();
    }

    public static String money(double n) {
        return "GHS " + amount2(n);
    }
}
