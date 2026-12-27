package com.wtbruh.fakelauncher.service;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

import androidx.preference.PreferenceManager;

import com.wtbruh.fakelauncher.MainActivity;
import com.wtbruh.fakelauncher.ui.fragment.settings.SubSettingsFragment;
import com.wtbruh.fakelauncher.utils.AccessibilityUtils;

/**
 * 无障碍辅助服务（伪装锁屏辅助）<br>
 * 1. 伪装模式防穿帮：伪装主界面在前台时，如果被系统桌面 / 多任务（最近任务）顶掉
 *    （例如按键映射 App“双击 0 进多任务”），立即返回伪装界面<br>
 * 2. 提供无障碍全局动作熄屏（Android 9+ 的 GLOBAL_ACTION_LOCK_SCREEN），
 *    供未启用 Dhizuku / 设备所有者 / 设备管理员时的锁屏兜底使用
 */
public class LockScreenService extends AccessibilityService {
    private final static String TAG = LockScreenService.class.getSimpleName();
    private static volatile LockScreenService sInstance;
    // 伪装界面（本应用的主界面/子页面）是否在前台 Whether the fake UI is the foreground window
    private volatile boolean mFakeUiForeground = false;
    private final Handler mHandler = new Handler(Looper.getMainLooper());

    // 系统桌面 / 最近任务 的包名
    private static final String PKG_LAUNCHER = "com.android.launcher3";

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        sInstance = this;
        Log.d(TAG, "Accessibility lock service connected");
    }

    @Override
    public boolean onUnbind(Intent intent) {
        sInstance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        sInstance = null;
        mHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkg = event.getPackageName();
        CharSequence cls = event.getClassName();
        String clsName = cls == null ? "" : cls.toString();
        if (pkg != null && getPackageName().contentEquals(pkg)) {
            // 本应用窗口：主界面 / 子页面 算伪装界面；设置页不算；其它（自家弹窗等）保持原状态
            if (clsName.endsWith(".MainActivity") || clsName.endsWith(".SubActivity")) {
                if (!mFakeUiForeground) Log.d(TAG, "window changed: " + clsName + ", fakeUiForeground=true");
                mFakeUiForeground = true;
            } else if (clsName.endsWith(".SettingsActivity")) {
                if (mFakeUiForeground) Log.d(TAG, "window changed: " + clsName + ", fakeUiForeground=false");
                mFakeUiForeground = false;
            }
            return;
        }
        if (mFakeUiForeground && pkg != null && PKG_LAUNCHER.equals(pkg.toString())) {
            // 伪装界面被系统桌面 / 多任务界面顶掉了（穿帮）→ 立刻退回
            Log.d(TAG, "blocked launcher window in fake UI: " + clsName + ", go back");
            mFakeUiForeground = false;
            performGlobalAction(GLOBAL_ACTION_BACK);
            // 兜底：如果 400ms 后还不在伪装界面，尝试把主界面拉回来
            mHandler.postDelayed(() -> {
                if (mFakeUiForeground) return;
                try {
                    Log.d(TAG, "fallback: bring MainActivity back");
                    Intent intent = new Intent(LockScreenService.this, MainActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    startActivity(intent);
                } catch (Throwable t) {
                    Log.w(TAG, "fallback bring back failed", t);
                }
            }, 400);
            return;
        }
        // 其它应用窗口出现：不再认为伪装界面在前台
        if (mFakeUiForeground) {
            Log.d(TAG, "window changed: " + pkg + "/" + clsName + ", fakeUiForeground=false");
            mFakeUiForeground = false;
        }
    }

    @Override
    public boolean onKeyEvent(KeyEvent event) {
        if (event == null) return false;
        // Red (end call) key: single press locks the screen when fake UI is in foreground
        // 红键（挂机键）：伪装界面在前台时单击锁屏；不在伪装界面时不拦截，交回系统
        // 注：TCL T508N 的物理红键是电源键（由 MainActivity 的广播接收器处理），这里仅作其它机型兜底
        if (event.getKeyCode() == KeyEvent.KEYCODE_ENDCALL) {
            if (!mFakeUiForeground) return false;
            Log.d(TAG, "onKeyEvent ENDCALL action=" + event.getAction() + " repeat=" + event.getRepeatCount());
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                boolean ok = performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
                Log.d(TAG, "red key single press -> lock screen, result=" + ok);
            }
            // Swallow both down and up of the red key
            return true;
        }
        return false;
    }

    @Override
    public void onInterrupt() {}

    /**
     * 无障碍锁屏服务是否已连接（用户是否已在系统无障碍设置里开启）
     */
    public static boolean isRunning() {
        return sInstance != null;
    }

    /** 按真实设置里的开关启用/停用本无障碍服务（只增删本服务 token）。 */
    public static boolean setEnabled(Context context, boolean enable) {
        if (context == null) return false;
        return AccessibilityUtils.setServiceEnabled(context,
                new ComponentName(context, LockScreenService.class), enable);
    }

    public static boolean applyPreference(Context context) {
        if (context == null) return false;
        boolean enable = PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(SubSettingsFragment.PREF_LOCK_SCREEN_SERVICE, true);
        return setEnabled(context, enable);
    }

    /**
     * 通过无障碍全局动作熄屏
     *
     * @return true 表示已发起熄屏动作
     */
    public static boolean lockNow() {
        LockScreenService service = sInstance;
        if (service == null) return false;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false;
        try {
            return service.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
        } catch (Throwable t) {
            Log.e(TAG, "performGlobalAction failed", t);
            return false;
        }
    }
}