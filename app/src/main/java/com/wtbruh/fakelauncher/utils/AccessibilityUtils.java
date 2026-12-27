package com.wtbruh.fakelauncher.utils;

import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * 安全地开关本应用自己的无障碍服务：只增删本服务的 token，不动其它无障碍服务。
 */
public final class AccessibilityUtils {

    private final static String TAG = "AccessibilityUtils";
    /** 与 ApplicationHelper 的截屏保护共用，避免同时改写 enabled_accessibility_services 丢项 */
    public final static Object LOCK = new Object();

    private AccessibilityUtils() {}

    public static List<String> getEnabledServices(Context context) {
        List<String> tokens = new ArrayList<>();
        try {
            String enabled = Settings.Secure.getString(context.getContentResolver(), "enabled_accessibility_services");
            if (enabled != null) {
                for (String token : enabled.split(":")) {
                    if (!token.isEmpty()) tokens.add(token);
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "getEnabledServices failed", t);
        }
        return tokens;
    }

    public static boolean isServiceEnabled(Context context, ComponentName component) {
        return getEnabledServices(context).contains(component.flattenToString());
    }

    /**
     * @return true 表示写入成功（或无需改动）
     */
    public static boolean setServiceEnabled(Context context, ComponentName component, boolean enable) {
        if (context == null || component == null) return false;
        synchronized (LOCK) {
            try {
                ContentResolver cr = context.getContentResolver();
                String ours = component.flattenToString();
                List<String> tokens = getEnabledServices(context);
                boolean changed = false;
                if (enable) {
                    if (!tokens.contains(ours)) {
                        tokens.add(ours);
                        changed = true;
                    }
                    if (Settings.Secure.getInt(cr, "accessibility_enabled", 0) != 1) {
                        Settings.Secure.putInt(cr, "accessibility_enabled", 1);
                        changed = true;
                    }
                } else {
                    if (tokens.remove(ours)) changed = true;
                    if (tokens.isEmpty() && Settings.Secure.getInt(cr, "accessibility_enabled", 0) != 0) {
                        Settings.Secure.putInt(cr, "accessibility_enabled", 0);
                        changed = true;
                    }
                }
                if (changed) {
                    Settings.Secure.putString(cr, "enabled_accessibility_services", TextUtils.join(":", tokens));
                    Log.d(TAG, (enable ? "enabled " : "disabled ") + ours);
                }
                return true;
            } catch (Throwable t) {
                Log.w(TAG, "setServiceEnabled failed: " + component.flattenToShortString(), t);
                return false;
            }
        }
    }
}