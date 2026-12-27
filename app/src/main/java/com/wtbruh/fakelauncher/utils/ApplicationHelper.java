package com.wtbruh.fakelauncher.utils;

import android.app.Activity;
import android.app.Application;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import com.wtbruh.fakelauncher.ui.fragment.settings.SubSettingsFragment;

import java.util.ArrayList;
import java.util.List;

public class ApplicationHelper extends Application {

    public static String topActivity = "";
    // 最近一次停留的伪装页面：TCL 短按红键会先尝试跳系统桌面，Activity 可能瞬间 onPause 把 topActivity 清空，
    // 广播随后到达时用这个兜底判断刚才在哪个伪装页面（仅在刚暂停 1.5 秒内有效，避免离开伪装后误触发）。
    public static String lastFakeActivity = "";
    public static long lastFakePauseElapsed = 0L;
    private final static String TAG = ApplicationHelper.class.getSimpleName();

    // 伪装界面期间需要临时停用的无障碍服务（Button Mapper 的“双击 2 截图”走它自己的无障碍服务）。
    // 无 root 无法用 Xposed 拦截系统截图，只能在伪装界面前台时把该服务临时从系统无障碍列表移除，
    // 退出到真实界面后原样恢复，保证外面双击 2 截图仍可用。
    private static final String WATCHED_SERVICE_PREFIX = "flar2.homebutton/";
    private static final String PREF_SCREENSHOT_GUARD = "fakelauncher_screenshot_guard";
    private static final String KEY_SUSPENDED = "suspended_services";
    private static final long SUSPEND_DELAY_MS = 60L;
    private static final long RESTORE_DELAY_MS = 400L;

    // TCL PhoneWindowManager 读取这两个 Global 设置决定长按电源键行为：
    // 0 = 不响应（屏蔽关机/重启菜单），1 = 弹出系统电源菜单。
    private static final String KEY_POWER_LONG_PRESS = "power_button_long_press";
    private static final String KEY_POWER_VERY_LONG_PRESS = "power_button_very_long_press";

    private static ApplicationHelper sInstance;
    private static final Handler sGuardHandler = new Handler(Looper.getMainLooper());
    private static final Runnable sGuardRunnable = () -> {
        if (sInstance != null) {
            updateScreenshotGuard(sInstance);
            updatePowerMenuGuard(sInstance);
        }
    };

    /** 当前前台是否是功能机伪装界面（不含真实设置页）。 */
    public static boolean isFakeUiForeground() {
        String top = topActivity == null ? "" : topActivity;
        return top.contains("MainActivity")
                || top.contains("SubActivity")
                || top.contains("RealCallActivity")
                || top.contains("VolumeActivity");
    }

    private static boolean isFakeUiActivity(Activity activity) {
        if (activity == null) return false;
        String name = activity.getClass().getSimpleName();
        return "MainActivity".equals(name)
                || "SubActivity".equals(name)
                || "RealCallActivity".equals(name)
                || "VolumeActivity".equals(name);
    }

    private static void scheduleGuards() {
        sGuardHandler.removeCallbacks(sGuardRunnable);
        sGuardHandler.postDelayed(sGuardRunnable,
                isFakeUiForeground() ? SUSPEND_DELAY_MS : RESTORE_DELAY_MS);
    }

    /**
     * 伪装界面在前台：把 Button Mapper 的无障碍服务从 enabled_accessibility_services 里摘掉并记住原项；
     * 其它界面在前台：把之前摘掉的项补回去。保留列表中的其它无障碍服务不动。
     */
    public static synchronized void updateScreenshotGuard(Context context) {
        if (context == null) return;
        synchronized (AccessibilityUtils.LOCK) {
            try {
                ContentResolver cr = context.getContentResolver();
                SharedPreferences sp = context.getSharedPreferences(PREF_SCREENSHOT_GUARD, MODE_PRIVATE);
                boolean guardEnabled = PreferenceManager.getDefaultSharedPreferences(context)
                        .getBoolean(SubSettingsFragment.PREF_SCREENSHOT_GUARD, true);
                String enabled = Settings.Secure.getString(cr, "enabled_accessibility_services");
                if (enabled == null) enabled = "";
                if (guardEnabled && isFakeUiForeground()) {
                    List<String> kept = new ArrayList<>();
                    List<String> removed = new ArrayList<>();
                    for (String token : enabled.split(":")) {
                        if (token.isEmpty()) continue;
                        if (token.startsWith(WATCHED_SERVICE_PREFIX)) removed.add(token);
                        else kept.add(token);
                    }
                    if (!removed.isEmpty()) {
                        sp.edit().putString(KEY_SUSPENDED, TextUtils.join(":", removed)).commit();
                        String next = TextUtils.join(":", kept);
                        Settings.Secure.putString(cr, "enabled_accessibility_services", next);
                        Log.d(TAG, "screenshot guard: suspended " + removed);
                    }
                } else {
                    String removed = sp.getString(KEY_SUSPENDED, "");
                    if (!TextUtils.isEmpty(removed)) {
                        List<String> tokens = new ArrayList<>();
                        for (String token : enabled.split(":")) {
                            if (!token.isEmpty()) tokens.add(token);
                        }
                        for (String token : removed.split(":")) {
                            if (!token.isEmpty() && !tokens.contains(token)) tokens.add(token);
                        }
                        String next = TextUtils.join(":", tokens);
                        if (!next.equals(enabled)) {
                            Settings.Secure.putString(cr, "enabled_accessibility_services", next);
                            Log.d(TAG, "screenshot guard: restored " + removed);
                        }
                        sp.edit().remove(KEY_SUSPENDED).commit();
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "updateScreenshotGuard failed", t);
            }
        }
    }

    /**
     * 长按电源键（关机/重启菜单）只在伪装界面内屏蔽：
     * 伪装界面在前台把 power_button_long_press / power_button_very_long_press 设为 0（不响应），
     * 退出到真实设置页或其它真实界面后恢复为 1（正常弹出系统电源菜单）。
     */
    public static void updatePowerMenuGuard(Context context) {
        if (context == null) return;
        try {
            ContentResolver cr = context.getContentResolver();
            boolean guardEnabled = PreferenceManager.getDefaultSharedPreferences(context)
                    .getBoolean(SubSettingsFragment.PREF_POWER_MENU_GUARD, true);
            int target = (guardEnabled && isFakeUiForeground()) ? 0 : 1;
            int curLong = Settings.Global.getInt(cr, KEY_POWER_LONG_PRESS, 1);
            int curVery = Settings.Global.getInt(cr, KEY_POWER_VERY_LONG_PRESS, 1);
            boolean changed = false;
            if (curLong != target) {
                Settings.Global.putInt(cr, KEY_POWER_LONG_PRESS, target);
                changed = true;
            }
            if (curVery != target) {
                Settings.Global.putInt(cr, KEY_POWER_VERY_LONG_PRESS, target);
                changed = true;
            }
            if (changed) {
                Log.d(TAG, "power menu guard: " + KEY_POWER_LONG_PRESS + "/" + KEY_POWER_VERY_LONG_PRESS + " -> " + target);
            }
        } catch (Throwable t) {
            Log.w(TAG, "updatePowerMenuGuard failed", t);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = this;
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {

            }

            @Override
            public void onActivityStarted(@NonNull Activity activity) {

            }

            @Override
            public void onActivityResumed(@NonNull Activity activity) {
                topActivity = activity.toString();
                if (isFakeUiActivity(activity)) {
                    lastFakeActivity = topActivity;
                    lastFakePauseElapsed = 0L;
                }
                scheduleGuards();
            }

            @Override
            public void onActivityPaused(@NonNull Activity activity) {
                if (isFakeUiActivity(activity)) {
                    lastFakeActivity = activity.toString();
                    lastFakePauseElapsed = SystemClock.elapsedRealtime();
                }
                topActivity = "";
                scheduleGuards();
            }

            @Override
            public void onActivityStopped(@NonNull Activity activity) {

            }

            @Override
            public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {

            }

            @Override
            public void onActivityDestroyed(@NonNull Activity activity) {

            }
        });
        // 进程重建时也跑一次，防止上次在伪装界面异常退出导致 Button Mapper / 电源菜单设置没恢复
        scheduleGuards();
    }
}