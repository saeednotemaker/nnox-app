package top.niunaijun.blackbox.app;

import android.content.ContentResolver;
import android.content.Context;
import android.util.Log;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;

/**
 * Applies the Nnox session profile (device model, brand, fingerprint, android_id...)
 * inside the virtual app process. It runs before the target app's Application is created.
 *
 * The host app writes  <host filesDir>/nnox_active/user_<userId>.json  before launching
 * (see ProfileStorage.publishProfileForEngine).
 */
public final class NnoxDeviceSpoof {
    private static final String TAG = "NnoxSpoof";
    private static boolean sApplied = false;

    private NnoxDeviceSpoof() {}

    public static synchronized void apply(Context hostContext, int userId, String packageName) {
        if (sApplied) return;
        JSONObject p = load(hostContext, userId);
        if (p == null) {
            Log.w(TAG, "no profile file for user " + userId + " -> nothing spoofed (pkg=" + packageName + ")");
            return;
        }
        sApplied = true;
        try { setBuildFields(p); } catch (Throwable t) { Log.e(TAG, "Build fields failed", t); }
        try { setExtraBuildFields(p); } catch (Throwable t) { Log.e(TAG, "extra Build fields failed", t); }
        // Pine aborts the whole process on Android 16+ ("Unexpected android version 36"),
        // and a native abort cannot be caught, so Pine-based hooks are skipped there.
        if (android.os.Build.VERSION.SDK_INT >= 36) {
            Log.w(TAG, "SDK " + android.os.Build.VERSION.SDK_INT + ": Pine hooks skipped, only Build.* fields spoofed");
        } else {
            try { hookSystemProperties(p); } catch (Throwable t) { Log.e(TAG, "SystemProperties hook failed", t); }
            try { hookAndroidId(p); } catch (Throwable t) { Log.e(TAG, "android_id hook failed", t); }
            try { hookMacAddresses(p); } catch (Throwable t) { Log.e(TAG, "MAC hook failed", t); }
        }
        Log.i(TAG, "applied profile: model=" + p.optString("model") + " user=" + userId + " pkg=" + packageName);
    }

    private static JSONObject load(Context ctx, int userId) {
        try {
            File f = new File(new File(ctx.getFilesDir(), "nnox_active"), "user_" + userId + ".json");
            if (!f.exists()) return null;
            byte[] buf = new byte[(int) f.length()];
            try (FileInputStream in = new FileInputStream(f)) {
                int off = 0;
                while (off < buf.length) {
                    int r = in.read(buf, off, buf.length - off);
                    if (r < 0) break;
                    off += r;
                }
            }
            return new JSONObject(new String(buf, StandardCharsets.UTF_8));
        } catch (Throwable t) {
            Log.e(TAG, "load failed", t);
            return null;
        }
    }

    private static void setStatic(Class<?> c, String name, String value) {
        if (value == null || value.isEmpty()) return;
        try {
            Field f = c.getDeclaredField(name);
            f.setAccessible(true);
            f.set(null, value);
        } catch (Throwable t) {
            Log.w(TAG, "cannot set " + c.getSimpleName() + "." + name + ": " + t);
        }
    }

    private static void setBuildFields(JSONObject p) {
        Class<?> b = android.os.Build.class;
        setStatic(b, "MODEL", p.optString("model"));
        setStatic(b, "BRAND", p.optString("brand"));
        setStatic(b, "MANUFACTURER", p.optString("manufacturer"));
        setStatic(b, "DEVICE", p.optString("device"));
        setStatic(b, "PRODUCT", p.optString("product"));
        setStatic(b, "FINGERPRINT", p.optString("fingerprint"));
        setStatic(b, "HARDWARE", p.optString("device"));
        setStatic(b, "BOARD", p.optString("device"));
        setStatic(b, "SOC_MODEL", p.optString("socModel"));
    }

    /**
     * Fields that are safe to set via reflection regardless of Pine/Android version,
     * since they don't require any native hooking (unlike SystemProperties/android_id).
     */
    private static void setExtraBuildFields(JSONObject p) {
        Class<?> b = android.os.Build.class;
        setStatic(b, "ID", p.optString("buildId"));
        setStatic(b, "TYPE", p.optString("buildType"));
        setStatic(b, "TAGS", p.optString("buildTags"));
        setStatic(b, "BOOTLOADER", p.optString("buildBootloader"));
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            setStatic(b, "SOC_MANUFACTURER", p.optString("socManufacturer"));
        }
        String display = p.optString("buildDisplay");
        if (display == null || display.isEmpty()) {
            display = p.optString("buildId") + ".release-keys";
        }
        setStatic(b, "DISPLAY", display);
    }

    private static Map<String, String> propMap(JSONObject p) {
        Map<String, String> m = new HashMap<>();
        String model = p.optString("model"), brand = p.optString("brand"),
                man = p.optString("manufacturer"), dev = p.optString("device"),
                prod = p.optString("product"), fp = p.optString("fingerprint");
        for (String part : new String[]{"", "system.", "vendor.", "odm.", "product.", "system_ext.", "bootimage."}) {
            put(m, "ro.product." + part + "model", model);
            put(m, "ro.product." + part + "brand", brand);
            put(m, "ro.product." + part + "manufacturer", man);
            put(m, "ro.product." + part + "device", dev);
            put(m, "ro.product." + part + "name", prod);
            put(m, "ro.build." + part + "fingerprint", fp);
        }
        put(m, "ro.build.fingerprint", fp);
        put(m, "ro.product.board", dev);
        put(m, "ro.soc.model", p.optString("socModel"));
        return m;
    }

    private static void put(Map<String, String> m, String k, String v) {
        if (v != null && !v.isEmpty()) m.put(k, v);
    }

    private static void hookSystemProperties(JSONObject p) {
        final Map<String, String> map = propMap(p);
        Class<?> sp = XposedHelpers.findClassIfExists("android.os.SystemProperties", null);
        if (sp == null) return;
        XC_MethodHook hook = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof String)) return;
                String v = map.get((String) param.args[0]);
                if (v != null) param.setResult(v);
            }
        };
        try { XposedHelpers.findAndHookMethod(sp, "get", String.class, hook); } catch (Throwable t) { Log.w(TAG, "SP.get(1): " + t); }
        try { XposedHelpers.findAndHookMethod(sp, "get", String.class, String.class, hook); } catch (Throwable t) { Log.w(TAG, "SP.get(2): " + t); }
    }

    private static void hookAndroidId(JSONObject p) {
        String mode = p.optString("androidIdBehavior", "FIXED");
        final String id = "RESTRICTED".equals(mode) ? "" : p.optString("androidId");
        if (id == null) return;
        XC_MethodHook hook = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args.length >= 2 && "android_id".equals(param.args[1])) {
                    param.setResult(id);
                }
            }
        };
        Class<?> secure = android.provider.Settings.Secure.class;
        try { XposedHelpers.findAndHookMethod(secure, "getString", ContentResolver.class, String.class, hook); } catch (Throwable t) { Log.w(TAG, "Secure.getString: " + t); }
        try { XposedHelpers.findAndHookMethod(secure, "getStringForUser", ContentResolver.class, String.class, int.class, hook); } catch (Throwable t) { Log.w(TAG, "Secure.getStringForUser: " + t); }
    }

    /**
     * WiFi/Bluetooth MAC. RESTRICTED returns the real placeholder Android itself returns
     * ("02:00:00:00:00:00") when it blocks MAC access on modern Android, so the behavior
     * is indistinguishable from stock privacy restrictions.
     */
    private static void hookMacAddresses(JSONObject p) {
        String mode = p.optString("androidIdBehavior", "FIXED");
        final String mac = "RESTRICTED".equals(mode) ? "02:00:00:00:00:00" : p.optString("wifiMac");
        if (mac == null || mac.isEmpty()) return;

        Class<?> wifiInfo = XposedHelpers.findClassIfExists("android.net.wifi.WifiInfo", null);
        if (wifiInfo != null) {
            try {
                XposedHelpers.findAndHookMethod(wifiInfo, "getMacAddress", new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam param) { param.setResult(mac); }
                });
            } catch (Throwable t) { Log.w(TAG, "WifiInfo.getMacAddress: " + t); }
        }
        Class<?> btAdapter = XposedHelpers.findClassIfExists("android.bluetooth.BluetoothAdapter", null);
        if (btAdapter != null) {
            try {
                XposedHelpers.findAndHookMethod(btAdapter, "getAddress", new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam param) { param.setResult(mac); }
                });
            } catch (Throwable t) { Log.w(TAG, "BluetoothAdapter.getAddress: " + t); }
        }
    }
}
