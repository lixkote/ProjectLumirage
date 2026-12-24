package org.lumirage.common;

import java.util.Locale;

public final class L {
    private L() {}

    public static boolean pl() {
        return "pl".equals(Locale.getDefault().getLanguage());
    }

    public static String t(String pl, String en) {
        return pl() ? pl : en;
    }
}
