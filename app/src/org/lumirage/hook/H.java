package org.lumirage.hook;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

public final class H {
    private H() {}
    public static final String TAG = "Lumirage: ";

    public static void log(String s) { XposedBridge.log(TAG + s); }
    public static void log(String s, Throwable t) { XposedBridge.log(TAG + s + " -> " + t); }

    public static Class<?> cls(String name, ClassLoader cl) {
        try { return Class.forName(name, false, cl); } catch (Throwable t) { return null; }
    }

    public static int hookAll(Class<?> c, String name, XC_MethodHook cb) {
        if (c == null) return 0;
        int n = 0;
        for (Method m : c.getDeclaredMethods()) {
            if (m.getName().equals(name) && !Modifier.isAbstract(m.getModifiers())) {
                try { XposedBridge.hookMethod(m, cb); n++; } catch (Throwable t) { log("hook " + name, t); }
            }
        }
        return n;
    }

    public static void hookAllConstructors(Class<?> c, XC_MethodHook cb) {
        if (c == null) return;
        try { XposedBridge.hookAllConstructors(c, cb); } catch (Throwable t) { log("hook ctor " + c.getName(), t); }
    }

    public static int hookInherited(Class<?> c, String name, XC_MethodHook cb) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            int n = hookAll(k, name, cb);
            if (n > 0) return n;
        }
        return 0;
    }

    public static int hookAll(String cls, ClassLoader cl, String name, XC_MethodHook cb) {
        Class<?> c = cls(cls, cl);
        int n = hookAll(c, name, cb);
        if (n == 0) log("not found: " + cls + "#" + name);
        return n;
    }

    public static Method method(Class<?> c, String name, Class<?>... types) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            try {
                Method m = k.getDeclaredMethod(name, types);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) { }
        }
        return null;
    }

    // cached, some of this runs every frame
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, java.util.concurrent.ConcurrentHashMap<String, Object>>
            METHODS = new java.util.concurrent.ConcurrentHashMap<>(), FIELDS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Object NONE = new Object();

    private static Method findMethod(Class<?> c, String name, int argc) {
        java.util.concurrent.ConcurrentHashMap<String, Object> m = METHODS.get(c);
        if (m == null) { m = new java.util.concurrent.ConcurrentHashMap<>(); METHODS.put(c, m); }
        String key = name + "/" + argc;
        Object hit = m.get(key);
        if (hit != null) return hit == NONE ? null : (Method) hit;
        Method found = null;
        outer:
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            for (Method x : k.getDeclaredMethods()) {
                if (x.getName().equals(name) && x.getParameterTypes().length == argc) {
                    x.setAccessible(true);
                    found = x;
                    break outer;
                }
            }
        }
        m.put(key, found == null ? NONE : found);
        return found;
    }

    public static Object call(Object o, String name, Object... args) {
        if (o == null) return null;
        try {
            Method m = findMethod(o.getClass(), name, args.length);
            return m == null ? null : m.invoke(o, args);
        } catch (Throwable t) { log("call " + name, t); }
        return null;
    }

    public static Object callStatic(Class<?> c, String name, Object... args) {
        try {
            for (Method m : c.getDeclaredMethods()) {
                if (m.getName().equals(name) && m.getParameterTypes().length == args.length) {
                    m.setAccessible(true);
                    return m.invoke(null, args);
                }
            }
        } catch (Throwable t) { log("callStatic " + name, t); }
        return null;
    }

    public static Field field(Class<?> c, String name) {
        if (c == null) return null;
        java.util.concurrent.ConcurrentHashMap<String, Object> m = FIELDS.get(c);
        if (m == null) { m = new java.util.concurrent.ConcurrentHashMap<>(); FIELDS.put(c, m); }
        Object hit = m.get(name);
        if (hit != null) return hit == NONE ? null : (Field) hit;
        Field found = null;
        for (Class<?> k = c; k != null && found == null; k = k.getSuperclass()) {
            try {
                found = k.getDeclaredField(name);
                found.setAccessible(true);
            } catch (NoSuchFieldException ignored) { }
        }
        m.put(name, found == null ? NONE : found);
        return found;
    }

    public static Object get(Object o, String name) {
        if (o == null) return null;
        try {
            Field f = field(o instanceof Class ? (Class<?>) o : o.getClass(), name);
            return f == null ? null : f.get(o instanceof Class ? null : o);
        } catch (Throwable t) { return null; }
    }

    public static boolean set(Object o, String name, Object v) {
        try {
            Field f = field(o.getClass(), name);
            if (f == null) return false;
            f.set(o, v);
            return true;
        } catch (Throwable t) { return false; }
    }

    public static android.app.Application app() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            return (android.app.Application) at.getMethod("currentApplication").invoke(null);
        } catch (Throwable t) { return null; }
    }
}
