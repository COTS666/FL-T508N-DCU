package com.wtbruh.fakelauncher.service;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

import com.wtbruh.fakelauncher.ui.RealCallActivity;
import com.wtbruh.fakelauncher.ui.VolumeActivity;
import com.wtbruh.fakelauncher.ui.fragment.settings.SubSettingsFragment;
import com.wtbruh.fakelauncher.utils.AccessibilityUtils;
import com.wtbruh.fakelauncher.utils.ApplicationHelper;

import androidx.preference.PreferenceManager;

/**
 * 专用音量键过滤无障碍服务：
 * 物理音量键在 TCL 系统弹出原生音量条之前先在这里被拦下，彻底屏蔽系统音量条。
 * - 伪装界面（主界面/子页面/音量页）在前台：打开功能机音量页，按原生安卓档位一按一档；
 * - 其它应用在前台：静默调整系统媒体音量一档，同样吞掉按键，不让系统音量条闪现；
 * - 屏幕熄灭时不拦截。
 */
public class VolumeKeyFilterService extends AccessibilityService {
    private final static String TAG = "VolumeKeyFilter";
    private static volatile VolumeKeyFilterService sInstance;
    // 与 MainActivity 的 TCL 红键广播 action 保持一致；无障碍先拦下物理红键后，定向发给本应用主界面统一分流
    private static final String ACTION_POWER_KEY_SHORT_PRESS = "android.powerkey.short-press";
    private boolean mSwallowPowerUp = false;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        sInstance = this;
        Log.d(TAG, "VolumeKeyFilterService connected");
    }

    @Override
    public void onDestroy() {
        sInstance = null;
        super.onDestroy();
    }

    @Override
    public boolean onKeyEvent(KeyEvent event) {
        if (event == null) return false;
        int code = event.getKeyCode();
        // 物理红键（TCL 短按电源键）：在系统 PhoneWindowManager 处理之前由无障碍先拦下，
        // 避免系统在 keyguard showing=true 时直接熄屏、或在非主屏先跳系统桌面。
        // 伪装界面内统一交给 MainActivity 分流：非主屏回主屏不熄屏，主屏锁屏，九宫格只收菜单。
        if (code == KeyEvent.KEYCODE_POWER) {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null && !pm.isInteractive()) {
                // 熄屏状态下放行红键，保证能正常亮屏
                mSwallowPowerUp = false;
                return false;
            }
            boolean callActive = RealCallService.hasCall() || RealCallActivity.isShowing();
            boolean fakeUi = ApplicationHelper.isFakeUiForeground();
            if (!callActive && !fakeUi) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) {
                    mSwallowPowerUp = true;
                    if (callActive) {
                        if (RealCallService.hasCall()) RealCallService.handleRedKey();
                        else RealCallActivity.finishShowing();
                    } else {
                        try {
                            Intent intent = new Intent(ACTION_POWER_KEY_SHORT_PRESS);
                            intent.setPackage(getPackageName());
                            intent.putExtra("from_accessibility", true);
                            sendBroadcast(intent);
                        } catch (Throwable t) {
                            Log.w(TAG, "send red key broadcast failed", t);
                        }
                    }
                }
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_UP) {
                if (mSwallowPowerUp) {
                    mSwallowPowerUp = false;
                    return true;
                }
            }
            return true;
        }
        // 真实通话进行中（或通话界面正在显示）：红键只挂断/拒接/关闭通话页，不再让系统拿去熄屏
        if (code == KeyEvent.KEYCODE_ENDCALL) {
            if (RealCallService.hasCall() || RealCallActivity.isShowing()) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    if (RealCallService.hasCall()) RealCallService.handleRedKey();
                    else RealCallActivity.finishShowing();
                }
                return true;
            }
            return false;
        }
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return false;
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null && !pm.isInteractive()) return false;
        // 真实通话（拨号中/响铃/接通）或通话界面期间：音量键只服务通话，不弹系统音量条；
        // 按需求仅“接通后”才真正调整通话音量，未接通时按下和抬起都吞掉无效果。
        if (RealCallService.hasCall() || RealCallActivity.isShowing()) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0
                    && RealCallService.isCallConnected()) {
                RealCallService.adjustActiveCallVolumeByKey(this, code == KeyEvent.KEYCODE_VOLUME_UP);
            }
            return true;
        }
        boolean ourUiForeground = ApplicationHelper.topActivity != null
                && !ApplicationHelper.topActivity.isEmpty();
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            if (ourUiForeground) {
                try {
                    Intent intent = new Intent(this, VolumeActivity.class);
                    intent.putExtra(VolumeActivity.EXTRA_VOLUME_KEY, code);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP
                            | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                    startActivity(intent);
                } catch (Throwable t) {
                    Log.w(TAG, "forward volume key failed", t);
                }
            } else {
                // 不在伪装界面：静默调整系统媒体音量一档（不带系统 UI 标志），屏蔽系统音量条闪现
                try {
                    AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                    if (am != null) {
                        am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                                code == KeyEvent.KEYCODE_VOLUME_UP
                                        ? AudioManager.ADJUST_RAISE
                                        : AudioManager.ADJUST_LOWER,
                                0);
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "silent volume adjust failed", t);
                }
            }
        }
        // 按下和抬起都吞掉，系统收不到就不会弹原生音量条
        return true;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // 只做按键过滤，不需要处理无障碍事件
    }

    @Override
    public void onInterrupt() {}

    /**
     * 按真实设置里的开关启用/停用本无障碍服务（关闭时从系统无障碍列表移除本服务，不动其它服务）。
     */
    public static boolean setEnabled(Context context, boolean enable) {
        if (context == null) return false;
        return AccessibilityUtils.setServiceEnabled(context,
                new ComponentName(context, VolumeKeyFilterService.class), enable);
    }

    public static boolean applyPreference(Context context) {
        if (context == null) return false;
        boolean enable = PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(SubSettingsFragment.PREF_VOLUME_KEY_FILTER, true);
        return setEnabled(context, enable);
    }

    /**
     * 用 WRITE_SECURE_SETTINGS 把本服务加入系统无障碍按键过滤列表（保留其它已有服务）。
     */
    public static void ensureEnabled(Context context) {
        setEnabled(context, true);
    }
}