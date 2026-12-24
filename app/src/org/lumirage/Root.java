package org.lumirage;

import java.io.DataOutputStream;

public final class Root {
    private Root() {}

    public static int run(String script) {
        try {
            java.lang.Process p = Runtime.getRuntime().exec("su");
            DataOutputStream os = new DataOutputStream(p.getOutputStream());
            os.writeBytes(script + "\nexit\n");
            os.flush();
            return p.waitFor();
        } catch (Throwable t) {
            return -1;
        }
    }

    public static String out(String script) {
        try {
            java.lang.Process p = Runtime.getRuntime().exec("su");
            DataOutputStream os = new DataOutputStream(p.getOutputStream());
            os.writeBytes(script + "\nexit\n");
            os.flush();
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            java.io.InputStream in = p.getInputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return p.waitFor() == 0 ? bo.toString("UTF-8") : null;
        } catch (Throwable t) {
            return null;
        }
    }

    public static void reboot() {
        run("svc power reboot || reboot");
    }

    public static String flagScript(String flag, Boolean value) {
        String full = "com.android.systemui." + flag;
        if (value == null) {
            return "aflags unset " + full + " 2>/dev/null || device_config delete systemui " + full;
        }
        String v = value ? "enable" : "disable";
        return "aflags " + v + " " + full + " 2>/dev/null || device_config override systemui " + full
                + " " + value;
    }
}
