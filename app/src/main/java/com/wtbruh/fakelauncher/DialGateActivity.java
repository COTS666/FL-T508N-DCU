package com.wtbruh.fakelauncher;

import android.app.Activity;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import com.rosan.dhizuku.api.Dhizuku;
import com.wtbruh.fakelauncher.receiver.DeviceAdminReceiver;
import com.wtbruh.fakelauncher.utils.PrivilegeProvider;

/**
 * 拨号跳板（配合 Dhizuku 设备所有者）<br>
 *
 * 背景：TCL 系统桌面 QuickstepLauncher.onKeyUp 硬编码了 0-9 / * / # 都打开系统拨号盘（launchDialer），
 * 没有任何开关可以关掉。需求是「TCL 原生桌面除了 1 之外，其它按键都不跳转拨号盘」。<br>
 *
 * 做法：用设备所有者权限把 ACTION_DIAL(tel:) 的「持久首选 Activity」指到本 Activity（透明、无动画）：
 * <ul>
 *   <li>TCL 桌面按 0、2-9、*、# 等非 1 键 → 直接 finish()，不跳转任何拨号界面</li>
 *   <li>按 1 → 显式打开 TCL 原厂拨号盘（com.android.dialer），不进入伪装界面</li>
 * </ul>
 */
public class DialGateActivity extends Activity {
    private final static String TAG = "DialGate";
    // TCL 原厂拨号器（显式组件，避免再次命中本 Activity 的持久首选造成死循环）
    private final static String PKG_TCL_DIALER = "com.android.dialer";
    private final static String CLS_TCL_DIALER = "com.android.dialer.app.DialerMainActivity";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent intent = getIntent();
        Uri data = intent == null ? null : intent.getData();
        String num = "";
        if (data != null) {
            String ssp = data.getSchemeSpecificPart();
            if (ssp != null) num = ssp;
        }
        boolean fromLauncher = intent != null && intent.getBooleanExtra("fromLauncher", false);
        // TCL 桌面按数字/星号/井号时可能传 tel:2、tel:*、tel:#，也可能只传 fromLauncher 标记；
        // 这里以「单个非 1 按键」作为兜底，不依赖 TCL 是否带 extra，确保 2-9、0、*、# 都不会跳拨号盘。
        boolean singleNonOneKey = num.length() == 1
                && "0123456789*#".indexOf(num.charAt(0)) >= 0
                && !"1".equals(num);
        // TCL PhoneWindowManager.PoundKeyRule：在桌面上短按 # 会由 system_server 直接发 ACTION_DIAL "tel:#"
        // （没有 fromLauncher 标记、没有 extras；"tel:#" 被 Uri 解析后号码和 fragment 都是空的）
        String frag = data == null ? null : data.getFragment();
        boolean poundKey = "#".equals(num) || "#".equals(frag)
                || (num.isEmpty() && (frag == null || frag.isEmpty()) && !fromLauncher
                    && (intent == null || intent.getExtras() == null || intent.getExtras().isEmpty()));
        Log.d(TAG, "dial gate: num=" + num + ", fragment=" + frag + ", fromLauncher=" + fromLauncher
                + ", singleNonOneKey=" + singleNonOneKey);

        if (poundKey || singleNonOneKey || (fromLauncher && !"1".equals(num))) {
            // TCL 原生桌面只保留按 1 打开原厂拨号盘：其它按键静默丢弃（不启动拨号盘，也不闪屏）
            Log.d(TAG, "dial gate: blocked non-1 key from TCL launcher");
            finish();
            overridePendingTransition(0, 0);
            return;
        }

        if ("1".equals(num)) {
            // TCL 原生桌面按 1：进入正常 TCL 原厂拨号盘（不是伪装界面）
            try {
                Intent target = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:1"));
                target.setComponent(new ComponentName(PKG_TCL_DIALER, CLS_TCL_DIALER));
                target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(target);
                Log.d(TAG, "dial gate: key 1 -> TCL stock dialer");
            } catch (Throwable t) {
                Log.e(TAG, "dial gate: open TCL stock dialer failed", t);
            }
            finish();
            return;
        }

        // 其它完整号码等 ACTION_DIAL 仍转发本应用功能机界面（已设为默认拨号器，绝不能把系统拨号盘露出来）
        try {
            Intent target = new Intent(this, MainActivity.class);
            target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            startActivity(target);
        } catch (Throwable t) {
            Log.e(TAG, "dial gate: open fake main failed", t);
        }
        finish();
        overridePendingTransition(0, 0);
    }

    /**
     * 用 Dhizuku（设备所有者）注册「持久首选 Activity」：ACTION_DIAL(tel:) → 本跳板
     *
     * @return true 注册成功
     */
    public static boolean register(Context context) {
        try {
            Object[] env = buildEnv(context);
            if (env == null) return false;
            DevicePolicyManager dpm = (DevicePolicyManager) env[0];
            ComponentName admin = (ComponentName) env[1];
            ComponentName gate = new ComponentName(context, DialGateActivity.class);
            dpm.addPersistentPreferredActivity(admin, makeFilter(), gate);
            Log.d(TAG, "register: persistent preferred activity -> " + gate);
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "register failed", t);
            return false;
        }
    }

    /**
     * 取消注册：清除持久首选 Activity，恢复系统默认（所有数字键都能打开拨号盘）
     *
     * @return true 清除成功
     */
    public static boolean unregister(Context context) {
        try {
            Object[] env = buildEnv(context);
            if (env == null) return false;
            DevicePolicyManager dpm = (DevicePolicyManager) env[0];
            ComponentName admin = (ComponentName) env[1];
            dpm.clearPackagePersistentPreferredActivities(admin, context.getPackageName());
            Log.d(TAG, "unregister: persistent preferred activity cleared");
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "unregister failed", t);
            return false;
        }
    }

    /**
     * @return [DevicePolicyManager, admin ComponentName]，没有设备所有者权限时返回 null
     */
    private static Object[] buildEnv(Context context) {
        int type = PrivilegeProvider.checkDeviceAdmin(context);
        if (type != PrivilegeProvider.DHIZUKU && type != PrivilegeProvider.DEVICE_OWNER) {
            Log.d(TAG, "not dhizuku/device owner (" + type + "), skip");
            return null;
        }
        DevicePolicyManager dpm = type == PrivilegeProvider.DHIZUKU
                ? PrivilegeProvider.binderWrapperDevicePolicyManager(context)
                : (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (dpm == null) return null;
        ComponentName admin = type == PrivilegeProvider.DHIZUKU
                ? Dhizuku.getOwnerComponent()
                : new ComponentName(context, DeviceAdminReceiver.class);
        return new Object[]{dpm, admin};
    }

    private static IntentFilter makeFilter() {
        IntentFilter filter = new IntentFilter(Intent.ACTION_DIAL);
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        filter.addDataScheme("tel");
        return filter;
    }
}