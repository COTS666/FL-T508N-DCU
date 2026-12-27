package com.wtbruh.fakelauncher.utils;

import android.app.admin.DevicePolicyManager;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.service.LockScreenService;

/**
 * 内置锁屏键（红键）熄屏工具<br>
 * MainActivity 和 SubActivity（任意子页面）统一调用
 */
public class LockHelper {
    private final static String TAG = "LockHelper";

    /**
     * 熄屏：优先 DevicePolicyManager.lockNow()（Dhizuku / 设备所有者 / 设备管理员），
     * 不行则退回无障碍全局动作熄屏，都没有则提示并跳转无障碍设置
     */
    public static void lockScreen(Context context) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        boolean dpmCalled = false;
        try {
            int type = PrivilegeProvider.checkDeviceAdmin(appContext);
            DevicePolicyManager dpm = switch (type) {
                // Dhizuku已激活
                case PrivilegeProvider.DHIZUKU -> PrivilegeProvider.binderWrapperDevicePolicyManager(appContext);
                // Device Owner / 普通设备管理员（device_admin.xml 已声明 force-lock）
                case PrivilegeProvider.DEVICE_OWNER, PrivilegeProvider.DEVICE_ADMIN ->
                        ContextCompat.getSystemService(appContext, DevicePolicyManager.class);
                default -> null;
            };
            if (dpm != null) {
                dpm.lockNow();
                dpmCalled = true;
                Log.d(TAG, "lockScreen: lockNow() called, adminType=" + type);
            }
        } catch (Throwable t) {
            Log.e(TAG, "lockScreen: lockNow() failed", t);
        }
        if (dpmCalled) {
            // 等屏幕真正熄掉确认 lockNow 生效；用 SCREEN_OFF 广播确认，避免用户锁屏后马上又按亮
            // 导致 1 秒后误判为失败而弹提示/跳无障碍设置。
            final Handler handler = new Handler(Looper.getMainLooper());
            final android.content.BroadcastReceiver[] receiverRef =
                    new android.content.BroadcastReceiver[1];
            final boolean[] sawScreenOff = {false};
            final Runnable verify = new Runnable() {
                @Override
                public void run() {
                    try {
                        if (receiverRef[0] != null) appContext.unregisterReceiver(receiverRef[0]);
                    } catch (Throwable ignored) {}
                    receiverRef[0] = null;
                    if (sawScreenOff[0]) return;
                    PowerManager pm = (PowerManager) appContext.getSystemService(Context.POWER_SERVICE);
                    if (pm != null && pm.isInteractive()) fallbackLockScreen(context);
                }
            };
            receiverRef[0] = new android.content.BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    if (i != null && Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                        sawScreenOff[0] = true;
                        handler.removeCallbacks(verify);
                        try {
                            if (receiverRef[0] != null) appContext.unregisterReceiver(receiverRef[0]);
                        } catch (Throwable ignored) {}
                        receiverRef[0] = null;
                    }
                }
            };
            try {
                if (android.os.Build.VERSION.SDK_INT >= 33)
                    appContext.registerReceiver(receiverRef[0],
                            new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF),
                            Context.RECEIVER_EXPORTED);
                else appContext.registerReceiver(receiverRef[0],
                        new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF));
            } catch (Throwable t) {
                Log.w(TAG, "register screen off verify failed", t);
                receiverRef[0] = null;
            }
            handler.postDelayed(verify, 1000);
        } else fallbackLockScreen(context);
    }

    /**
     * Fallback lock screen: accessibility global action; if the service is not enabled,
     * show a toast and open accessibility settings
     * 兜底锁屏：无障碍全局动作熄屏；未开启无障碍服务则提示并跳转无障碍设置
     */
    private static void fallbackLockScreen(Context context) {
        if (LockScreenService.lockNow()) {
            Log.d(TAG, "fallbackLockScreen: accessibility global action called");
            return;
        }
        Log.w(TAG, "fallbackLockScreen: no way to lock screen");
        Toast.makeText(context.getApplicationContext(), R.string.toast_lock_no_permission, Toast.LENGTH_LONG).show();
        try {
            Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Throwable t) {
            Log.e(TAG, "fallbackLockScreen: failed to open accessibility settings", t);
        }
    }
}