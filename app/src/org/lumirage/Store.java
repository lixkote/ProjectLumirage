package org.lumirage;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;

public final class Store {
    private Store() {}

    public static String get(Context c, String k, String def) {
        return ConfigProvider.prefs(c).getString(k, def);
    }

    public static boolean bool(Context c, String k, boolean def) {
        String v = get(c, k, null);
        return v == null ? def : "1".equals(v);
    }

    public static float flt(Context c, String k, float def) {
        try { return Float.parseFloat(get(c, k, String.valueOf(def))); } catch (Exception e) { return def; }
    }

    public static void put(Context c, String... kv) {
        SharedPreferences.Editor e = ConfigProvider.prefs(c).edit();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            if (kv[i + 1] == null) e.remove(kv[i]); else e.putString(kv[i], kv[i + 1]);
        }
        e.commit();
        c.getContentResolver().notifyChange(Const.CONFIG_URI, null);
    }

    public static void command(Context c, String cmd, Bundle extras) {
        Intent i = new Intent(Const.ACTION_COMMAND);
        i.setPackage(Const.PKG_SYSTEMUI);
        i.putExtra(Const.CMD, cmd);
        if (extras != null) i.putExtras(extras);
        c.sendBroadcast(i, null);
    }

    public static boolean hookAlive(Context c, String key) {
        String v = get(c, key, null);
        if (v == null) return false;
        try {
            long t = Long.parseLong(v);
            long boot = System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime();
            return t >= boot - 5000;
        } catch (Exception e) { return false; }
    }
}
