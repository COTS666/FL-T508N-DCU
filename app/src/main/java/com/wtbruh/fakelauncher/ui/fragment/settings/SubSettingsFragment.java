package com.wtbruh.fakelauncher.ui.fragment.settings;


import static androidx.core.content.ContextCompat.getSystemService;
import static androidx.preference.PreferenceManager.getDefaultSharedPreferences;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.util.Log;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.preference.EditTextPreference;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SwitchPreference;

import com.wtbruh.fakelauncher.DialGateActivity;
import com.wtbruh.fakelauncher.MainActivity;
import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.SettingsActivity;
import com.wtbruh.fakelauncher.service.LockScreenService;
import com.wtbruh.fakelauncher.service.VolumeKeyFilterService;
import com.wtbruh.fakelauncher.ui.preference.SeekBarPreference;
import com.wtbruh.fakelauncher.ui.widget.StrokeTextView;
import com.wtbruh.fakelauncher.utils.ApplicationHelper;
import com.wtbruh.fakelauncher.utils.PrivilegeProvider;
import com.wtbruh.fakelauncher.utils.UIHelper;

import java.util.Arrays;
import java.util.Objects;

public class SubSettingsFragment extends PreferenceFragmentCompat implements SharedPreferences.OnSharedPreferenceChangeListener, Preference.OnPreferenceClickListener {

    private final static String TAG = SubSettingsFragment.class.getSimpleName();
    private final static String ARG_PAGE = "page";

    private ActivityResultLauncher<Intent> SAFlauncher = null;

    public final static String PREF_PRIVILEGE_PROVIDER = "privilege_provider";
    public final static String PREF_EXIT_FAKEUI_CONFIG_KEY = "exit_fakeui_config_key";
    public final static String PREF_EXIT_FAKEUI_CONFIG_PASSWD = "exit_fakeui_config_passwd";
    public final static String PREF_EXIT_FAKEUI_METHOD = "exit_fakeui_method";
    public final static String PREF_CHECK_PRIVILEGE = "check_privilege";
    public final static String PREF_CHECK_DEVICE_ADMIN = "check_device_admin";
    public final static String PREF_ENABLE_DHIZUKU = "enable_dhizuku";
    public final static String PREF_PERMISSION_GRANT_STATUS = "permission_grant_status";
    public final static String PREF_CHECK_XPOSED = "check_xposed";
    public final static String PREF_GRANT_ALL_PERMISSIONS = "grant_all_permissions";
    public final static String PREF_DEACTIVATE_DEVICE_OWNER = "deactivate_device_owner";
    public final static String PREF_DPAD_CENTER_OPEN_MENU = "dpad_center_open_menu";
    public final static String PREF_GALLERY_ACCESS = "gallery_access";
    public final static String PREF_VIBRATE_ON_START = "vibrate_on_start";
    public final static String PREF_GALLERY_ACCESS_URI = "gallery_access_uri";
    public final static String PREF_STYLE = "style";
    public final static String PREF_TIME_SHOW_SECOND = "time_show_second";
    public final static String PREF_SHOW_ACCURATE_BATTERY = "show_accurate_battery";
    public final static String PREF_MAIN_UI_HEIGHT_SCALE = "main_ui_height_scale";
    public final static String PREF_TEXT_STROKE_WIDTH = "text_stroke_width";
    public final static String PREF_ENHANCED_TOUCH_BLOCKING = "enhanced_touch_blocking";
    public final static String PREF_SELF_DESTROY = "self_destroy";
    public final static String PREF_SELF_DESTROY_CONFIG = "self_destroy_config";
    public final static String PREF_FAKEUI_ON_BOOT = "fakeui_on_boot";
    // 功能开关
    public final static String PREF_DIAL_GATE = "dial_gate_enabled";
    public final static String PREF_KEYPAD_DIAL = "keypad_dial_enabled";
    public final static String PREF_REDKEY_LOCK = "redkey_lock_enabled";
    public final static String PREF_POUND_LOCK = "pound_lock_enabled";
    public final static String PREF_SCREEN_OFF_HOME = "screen_off_home_enabled";
    // 系统级修改开关（关闭即恢复系统状态）
    public final static String PREF_SCREEN_PINNING = "screen_pinning_enabled";
    public final static String PREF_DISABLE_KEYGUARD = "disable_keyguard_enabled";
    public final static String PREF_VOLUME_KEY_FILTER = "volume_key_filter_enabled";
    public final static String PREF_POWER_MENU_GUARD = "power_menu_guard_enabled";
    public final static String PREF_SCREENSHOT_GUARD = "screenshot_guard_enabled";
    public final static String PREF_DISABLE_ANIMATIONS = "system_animation_disable_enabled";
    public final static String PREF_LOCK_SCREEN_SERVICE = "lock_screen_service_enabled";

    private String mPage = SettingsFragment.PAGE_PERMISSION;

    public SubSettingsFragment() {
    }

    public static SubSettingsFragment newInstance(String page) {
        SubSettingsFragment fragment = new SubSettingsFragment();
        Bundle args = new Bundle();
        args.putString(ARG_PAGE, page);
        fragment.setArguments(args);
        return fragment;
    }

    /**
     * Early init
     *
     * @param savedInstanceState If the fragment is being re-created from
     * a previous saved state, this is the state.
     */
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SAFlauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getData() != null && result.getResultCode() == Activity.RESULT_OK) {
                                final int takeFlags = (Intent.FLAG_GRANT_READ_URI_PERMISSION
                                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                                Uri uri = result.getData().getData();
                                SharedPreferences sp = getDefaultSharedPreferences(requireContext());
                                if (uri != null) {
                                    String oldUri = sp.getString(PREF_GALLERY_ACCESS_URI, "");
                                    if (!oldUri.isEmpty() && !oldUri.equals(String.valueOf(uri))) {
                                        Log.d(TAG, "User has granted another directory's access permission, revoking the old one...");
                                        requireActivity().revokeUriPermission(Uri.parse(oldUri), takeFlags);
                                    }
                                    // 获取权限
                                    requireActivity().getContentResolver().takePersistableUriPermission(uri, takeFlags);
                                    // 存入SharedPreferences
                                    sp.edit()
                                            .putString(PREF_GALLERY_ACCESS_URI, String.valueOf(uri))
                                            .apply();
                                }
                            }
                        }
                );
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        // If getArguments() is null, fallback to permission page
        // 尝试调用getArguments()获取将要打开的设置子页面，如果getArguments()为null就默认打开权限界面
        int xml = R.xml.preference_permission;
        String page = SettingsFragment.PAGE_PERMISSION;

        Bundle args = getArguments();
        if (args != null) {
            page = args.getString(ARG_PAGE, SettingsFragment.PAGE_PERMISSION);
            xml = switch (page) {
                case SettingsFragment.PAGE_BEHAVIOUR -> R.xml.preference_behaviour;
                case SettingsFragment.PAGE_VIEW -> R.xml.preference_view;
                case SettingsFragment.PAGE_FEATURES -> R.xml.preference_features;
                // If argument invalid, fallback to permission page
                // 如果乱传参数，默认也是打开权限页面
                default -> R.xml.preference_permission;
            };
        }
        mPage = page;
        setPreferencesFromResource(xml, rootKey);
        init(page);
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (getListView() != null) getListView().setOverScrollMode(View.OVER_SCROLL_NEVER);
    }

    @Override
    public void onResume() {
        super.onResume();
        // Register the listener that observe changes of SharedPreference
        // 注册检测SharedPreference变化的监听器
        Objects.requireNonNull(getPreferenceScreen().getSharedPreferences()).registerOnSharedPreferenceChangeListener(this);
    }

    @Override
    public void onPause() {
        super.onPause();
        // Unregister the listener that observe changes of SharedPreference
        // 注销检测SharedPreference变化的监听器
        Objects.requireNonNull(getPreferenceScreen().getSharedPreferences()).unregisterOnSharedPreferenceChangeListener(this);
    }

    /**
     * Initialize 初始化
     */
    private void init(String page) {
        Preference pref;
        // List of preferences need OnPreferenceClickListener
        String[] clickablePrefs = new String[0];
        // List of preferences need call prefSetup()
        String[] setupPrefs = new String[0];
        String[] requireRootAccessPrefs = new String[0];
        // Resource ID of title
        int titleResId = R.string.pref_page_permissions;

        switch (page) {
            case SettingsFragment.PAGE_PERMISSION:
                clickablePrefs = new String[]{
                        PREF_CHECK_PRIVILEGE,
                        PREF_CHECK_DEVICE_ADMIN,
                        PREF_GRANT_ALL_PERMISSIONS,
                        PREF_PERMISSION_GRANT_STATUS,
                        PREF_DEACTIVATE_DEVICE_OWNER,
                        PREF_GALLERY_ACCESS
                };
                setupPrefs = new String[]{
                        PREF_PRIVILEGE_PROVIDER,
                        PREF_CHECK_XPOSED,
                        PREF_CHECK_DEVICE_ADMIN
                };
                // titleResId = R.string.pref_page_permissions;
                break;
            case SettingsFragment.PAGE_FEATURES:
                titleResId = R.string.pref_page_features;
                break;
            case SettingsFragment.PAGE_VIEW:
                clickablePrefs = new String[]{
                        PREF_TEXT_STROKE_WIDTH,
                        PREF_MAIN_UI_HEIGHT_SCALE
                };
                setupPrefs = new String[]{
                        PREF_STYLE
                };
                titleResId = R.string.pref_page_view;
                break;
            case SettingsFragment.PAGE_BEHAVIOUR:
                clickablePrefs = new String[] {
                        PREF_EXIT_FAKEUI_CONFIG_KEY,
                        PREF_SELF_DESTROY_CONFIG
                };
                setupPrefs = new String[]{
                        PREF_EXIT_FAKEUI_CONFIG_KEY,
                        PREF_EXIT_FAKEUI_CONFIG_PASSWD,
                        PREF_EXIT_FAKEUI_METHOD,
                };
                requireRootAccessPrefs = new String[] {
                        PREF_ENHANCED_TOUCH_BLOCKING,
                        PREF_SELF_DESTROY
                };
                titleResId = R.string.pref_page_behaviour;
                break;
        }
        // Init of clickable preferences
        for (String key : clickablePrefs) {
            if ((pref = findPreference(key)) != null) pref.setOnPreferenceClickListener(this);
        }
        // Init of preferences need call prefSetup()
        for (String key : setupPrefs) {
            if ((pref = findPreference(key)) != null) prefSetup(pref);
        }
        for (String key : requireRootAccessPrefs) {
            if ((pref = findPreference(key)) != null) rootCheck(pref);
        }
        // Init of title
        SettingsActivity activity = (SettingsActivity)getActivity();
        if (activity != null) activity.setToolbarTitle(titleResId);
    }


    /**
     * Convert value of ListPreference to text description<br>
     * and set the description as the summary the List Preference<br>
     *
     * 将列表类首选项（ListPreference）的值转为文字介绍<br>
     * 然后将文字介绍设置成该ListPreference的小字简介
     *
     *
     * @param value ListPreference目前的值
     * @param pref 这个ListPreference的对象
     * @param valueArrayResId 该ListPreference的原始值，对应字符串数组的资源ID
     * @param valueToStringArrayResId 该ListPreference的值转换为文字介绍后，对应的字符串数组的资源ID
     */
    private void setListPrefSummary(String value, Preference pref, int valueArrayResId, int valueToStringArrayResId){
        String[] valueArray = getResources().getStringArray(valueArrayResId);
        String[] valueToStringArray = getResources().getStringArray(valueToStringArrayResId);
        int index = Arrays.asList(valueArray).indexOf(value);
        if (index == -1) return;
        pref.setSummary(valueToStringArray[index]);
    }

    /**
     * Disable preference if root access is not available<br>
     * 如果Root权限不可用，就禁用该首选项
     * @param pref Preference
     */
    private void rootCheck(Preference pref) {
        SharedPreferences sp = getDefaultSharedPreferences(requireContext());
        if (PrivilegeProvider.getCurrentPrivilegeProvider(requireContext()) != PrivilegeProvider.PRIVILEGE_ROOT) {
            pref.setEnabled(false);
            pref.setSummary(R.string.pref_use_root);
            // TODO: add switch preference check
            sp.edit().putBoolean(pref.getKey(), false).apply();
        }
    }

    /**
     * Preference setup code package<br>
     * Preference设置代码 封装
     * @param pref Preference
     */
    private void prefSetup(Preference pref) {
        SharedPreferences sp = getDefaultSharedPreferences(requireContext());
        switch (pref.getKey()) {
            case PREF_PRIVILEGE_PROVIDER -> {
                // Shizuku available on Android 6+
                boolean shizuku = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M;
                if (!shizuku) {
                    ListPreference p = (ListPreference) pref;
                    p.setEntryValues(R.array.pref_privilege_provider_old);
                    p.setEntries(R.array.pref_privilege_provider_old_string);
                }
                setListPrefSummary(
                        sp.getString(pref.getKey(), getString(R.string.pref_privilege_provider_default)),
                        pref,
                        R.array.pref_privilege_provider,
                        R.array.pref_privilege_provider_string
                );
            }
            case PREF_STYLE -> setListPrefSummary(
                    sp.getString(pref.getKey(), getString(R.string.pref_style_default)),
                    pref,
                    R.array.pref_style,
                    R.array.pref_style_string
            );
            case PREF_EXIT_FAKEUI_METHOD -> setListPrefSummary(
                    sp.getString(pref.getKey(), getString(R.string.pref_exit_fakeui_method_default)),
                    pref,
                    R.array.pref_exit_fakeui_method,
                    R.array.pref_exit_fakeui_method_string
            );
            case PREF_EXIT_FAKEUI_CONFIG_PASSWD -> {
                EditTextPreference p = (EditTextPreference) pref;
                String[] valueArray = getResources().getStringArray(R.array.pref_exit_fakeui_method);
                String value = sp.getString(PREF_EXIT_FAKEUI_METHOD, valueArray[0]);
                if (value.equals(valueArray[1])) {
                    p.setDialogTitle(R.string.dialog_title_exit_dialer);
                    p.setDialogMessage(R.string.dialog_message_exit_dialer);
                } else if (value.equals(valueArray[2])) {
                    p.setDialogTitle(R.string.dialog_title_exit_passwd);
                    p.setDialogMessage(null);
                } else if (value.equals(valueArray[0])) {
                    // Use EXIT_FAKEUI_CONFIG_KEY
                    p.setVisible(false);
                    break;
                }
                p.setVisible(true);
            }
            case PREF_EXIT_FAKEUI_CONFIG_KEY -> {
                String[] valueArray = getResources().getStringArray(R.array.pref_exit_fakeui_method);
                String value = sp.getString(PREF_EXIT_FAKEUI_METHOD, valueArray[0]);
                pref.setVisible(value.equals(valueArray[0]));
            }
            case PREF_CHECK_XPOSED -> {
                if (MainActivity.isXposedModuleActivated()) {
                    pref.setSummary(R.string.pref_xposed_activated);
                } else {
                    pref.setSummary(R.string.pref_xposed_not_activated);
                }
            }
            case PREF_CHECK_DEVICE_ADMIN -> {
                pref.setEnabled(true);
                Preference p = findPreference(PREF_DEACTIVATE_DEVICE_OWNER);
                if (p == null) break;
                switch (PrivilegeProvider.checkDeviceAdmin(requireContext())) {
                    case PrivilegeProvider.DHIZUKU -> {
                        pref.setSummary(R.string.pref_activated_dhizuku);
                        p.setVisible(false);
                    }
                    case PrivilegeProvider.DEVICE_OWNER -> {
                        pref.setSummary(R.string.pref_activated_device_owner);
                        p.setVisible(true);
                    }
                    case PrivilegeProvider.DEVICE_ADMIN -> {
                        pref.setSummary(R.string.pref_activated_device_admin);
                        p.setVisible(false);
                    }
                    default -> {
                        String provider;
                        boolean isPrivilegeProviderNone =
                                (provider = sp.getString(PREF_PRIVILEGE_PROVIDER, getString(R.string.pref_privilege_provider_default))).equals("None");
                        boolean isDhizukuEnabled =
                                sp.getBoolean(PREF_ENABLE_DHIZUKU, false);
                        int newSummary = isDhizukuEnabled? R.string.pref_deactivated :
                                isPrivilegeProviderNone? R.string.pref_command_activate: R.string.pref_click_to_activate;
                        if (!Objects.equals(pref.getSummary(), getString(newSummary)) || isDhizukuEnabled) pref.setSummary(newSummary);
                        else {
                            String deviceOwnerActiveCmd = "adb shell " + PrivilegeProvider.getDeviceOwnerActiveCmd(requireContext());
                            StringBuilder sb = new StringBuilder();
                            sb.append(getString(R.string.dialog_message_active_device_owner, isPrivilegeProviderNone? "adb shell" : provider));
                            if (isPrivilegeProviderNone) sb.append(": ")
                                    .append(deviceOwnerActiveCmd);
                            new AlertDialog.Builder(requireContext())
                                    .setTitle(R.string.dialog_title_active_device_owner)
                                    .setMessage(sb.toString())
                                    .setPositiveButton(isPrivilegeProviderNone? R.string.dialog_button_copy : android.R.string.yes, (dialogInterface, i) -> {
                                        if (isPrivilegeProviderNone) {
                                            ClipboardManager clipboardManager = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
                                            ClipData clipData = ClipData.newPlainText("sb", deviceOwnerActiveCmd);
                                            clipboardManager.setPrimaryClip(clipData);
                                        } else {
                                            PrivilegeProvider.requestDeviceOwner(requireContext(), PrivilegeProvider.privilegeToInt(provider));
                                            Preference p2 = findPreference(PREF_ENABLE_DHIZUKU);
                                            if (p2 == null) return;
                                            p2.setEnabled(false);
                                            pref.setSummary(R.string.pref_wait);
                                            pref.setEnabled(false);
                                            new Handler().postDelayed(() -> {
                                                p2.setEnabled(true);
                                                prefSetup(pref);
                                            }, 5000);
                                        }
                                    })
                                    .setNegativeButton(android.R.string.no, null)
                                    .show();
                        }
                        p.setVisible(false);
                    }
                }
            }
            case PREF_SELF_DESTROY_CONFIG -> {
                SwitchPreference p = findPreference(PREF_SELF_DESTROY);
                boolean v = p != null && p.isChecked();
                pref.setVisible(v);

            }
        }
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, @Nullable String key) {
        if (key == null) return;

        Log.d(TAG, "Shared preference changed! key:"+key);
        Preference pref = findPreference(key);

        if (pref == null) return;

        switch (key) {
            case PREF_PRIVILEGE_PROVIDER -> {
                prefSetup(pref);
                if ((pref = findPreference(PREF_CHECK_PRIVILEGE)) != null)
                    pref.setSummary(R.string.pref_tap_me);
                Preference p = findPreference(PREF_CHECK_DEVICE_ADMIN);
                if (p != null) p.setSummary(R.string.pref_tap_me);
            }
            case PREF_EXIT_FAKEUI_METHOD -> {
                String defaultMethod = getString(R.string.pref_exit_fakeui_method_default);
                String selectedMethod = sp.getString(key, defaultMethod);
                String currentPasswd = sp.getString(PREF_EXIT_FAKEUI_CONFIG_PASSWD, "");
                if (!defaultMethod.equals(selectedMethod)
                        && (currentPasswd == null || currentPasswd.trim().isEmpty())) {
                    if (pref instanceof ListPreference) {
                        ((ListPreference) pref).setValue(defaultMethod);
                    } else {
                        sp.edit().putString(key, defaultMethod).apply();
                    }
                    Toast.makeText(requireContext(), R.string.pref_exit_passwd_required, Toast.LENGTH_LONG).show();
                    prefSetup(pref);
                    break;
                }
                EditTextPreference exitFakeuiConfig = findPreference(PREF_EXIT_FAKEUI_CONFIG_PASSWD);
                Preference p = findPreference(PREF_EXIT_FAKEUI_CONFIG_KEY);
                prefSetup(pref);
                if (exitFakeuiConfig != null && p != null) {
                    prefSetup(exitFakeuiConfig);
                    prefSetup(p);
                }
            }
            case PREF_ENABLE_DHIZUKU -> {
                if ((pref = findPreference(PREF_CHECK_DEVICE_ADMIN)) != null) prefSetup(pref);
            }
            case PREF_STYLE -> prefSetup(pref);
            case PREF_MAIN_UI_HEIGHT_SCALE -> {
                SeekBarPreference p = findPreference(key);
                if (p != null && p.getValue() == 0) p.setValue(10);
            }
            case PREF_ENHANCED_TOUCH_BLOCKING -> {
                SwitchPreference p = (SwitchPreference) pref;
                if (sp.getBoolean(PREF_ENHANCED_TOUCH_BLOCKING, false)) {

                    new AlertDialog.Builder(requireContext())
                            .setTitle(R.string.dialog_title_warning)
                            .setMessage(R.string.dialog_message_enhance_touch_blocking)
                            .setPositiveButton(R.string.dialog_btn_understand, null)
                            .setNegativeButton(android.R.string.cancel, (dialogInterface, i) -> p.setChecked(false))
                            .show();
                }
            }
            case PREF_SELF_DESTROY -> {
                SwitchPreference p = (SwitchPreference) pref;
                if (sp.getBoolean(PREF_SELF_DESTROY, false)) {
                    new AlertDialog.Builder(requireContext())
                            .setTitle(R.string.dialog_title_warning)
                            .setMessage(R.string.dialog_message_self_destroy)
                            .setPositiveButton(R.string.dialog_btn_understand, null)
                            .setNegativeButton(android.R.string.cancel, (dialogInterface, i) -> p.setChecked(false))
                            .show();
                }
                prefSetup(Objects.requireNonNull(findPreference(PREF_SELF_DESTROY_CONFIG)));

            }
            case PREF_SCREEN_PINNING -> {
                // 开：写入锁任务白名单并在下次进入伪装界面时固定；关：清除白名单并解除固定
                boolean enable = sp.getBoolean(key, true);
                final Context appCtx = requireContext().getApplicationContext();
                final Activity act = getActivity();
                new Thread(() -> {
                    boolean ok = MainActivity.applyScreenPinningPolicy(appCtx, enable);
                    if (!ok && act != null) {
                        act.runOnUiThread(() -> Toast.makeText(appCtx,
                                R.string.pref_system_switch_fail, Toast.LENGTH_LONG).show());
                    } else if (enable && act != null) {
                        act.runOnUiThread(() -> Toast.makeText(appCtx,
                                R.string.pref_system_switch_later, Toast.LENGTH_SHORT).show());
                    }
                }).start();
            }
            case PREF_DISABLE_KEYGUARD -> {
                // 开：禁用系统锁屏（需 Dhizuku / 设备所有者）；关：恢复系统锁屏
                boolean disable = sp.getBoolean(key, true);
                final Context appCtx = requireContext().getApplicationContext();
                final Activity act = getActivity();
                new Thread(() -> {
                    boolean ok = MainActivity.applyKeyguardPolicy(appCtx, disable);
                    if (!ok && disable && act != null) {
                        act.runOnUiThread(() -> Toast.makeText(appCtx,
                                R.string.pref_system_switch_fail, Toast.LENGTH_LONG).show());
                    }
                }).start();
            }
            case PREF_VOLUME_KEY_FILTER -> {
                boolean enable = sp.getBoolean(key, true);
                final Context appCtx = requireContext().getApplicationContext();
                final Activity act = getActivity();
                new Thread(() -> {
                    boolean ok = VolumeKeyFilterService.setEnabled(appCtx, enable);
                    if (!ok && act != null) {
                        act.runOnUiThread(() -> Toast.makeText(appCtx,
                                R.string.pref_system_switch_fail, Toast.LENGTH_LONG).show());
                    }
                }).start();
            }
            case PREF_LOCK_SCREEN_SERVICE -> {
                boolean enable = sp.getBoolean(key, true);
                final Context appCtx = requireContext().getApplicationContext();
                final Activity act = getActivity();
                new Thread(() -> {
                    boolean ok = LockScreenService.setEnabled(appCtx, enable);
                    if (!ok && act != null) {
                        act.runOnUiThread(() -> Toast.makeText(appCtx,
                                R.string.pref_system_switch_fail, Toast.LENGTH_LONG).show());
                    }
                }).start();
            }
            case PREF_POWER_MENU_GUARD -> {
                final Context appCtx = requireContext().getApplicationContext();
                new Thread(() -> ApplicationHelper.updatePowerMenuGuard(appCtx)).start();
            }
            case PREF_SCREENSHOT_GUARD -> {
                final Context appCtx = requireContext().getApplicationContext();
                new Thread(() -> ApplicationHelper.updateScreenshotGuard(appCtx)).start();
            }
            case PREF_DISABLE_ANIMATIONS -> {
                final Context appCtx = requireContext().getApplicationContext();
                final Activity act = getActivity();
                new Thread(() -> {
                    boolean ok = UIHelper.applySystemAnimations(appCtx);
                    if (!ok && act != null) {
                        act.runOnUiThread(() -> Toast.makeText(appCtx,
                                R.string.pref_system_switch_fail, Toast.LENGTH_LONG).show());
                    }
                }).start();
            }
            case PREF_DIAL_GATE -> {
                // 开：注册拨号跳板（TCL 桌面只有按 1 进入伪装界面）；关：清除持久首选，恢复系统默认
                boolean enable = sp.getBoolean(key, true);
                final android.content.Context appCtx = requireContext().getApplicationContext();
                final Activity act = getActivity();
                new Thread(() -> {
                    boolean ok = enable
                            ? DialGateActivity.register(appCtx)
                            : DialGateActivity.unregister(appCtx);
                    if (!ok && act != null) {
                        act.runOnUiThread(() -> Toast.makeText(appCtx,
                                R.string.pref_dial_gate_fail, Toast.LENGTH_LONG).show());
                    }
                }).start();
            }
        }
    }

    @Override
    public boolean onPreferenceClick(Preference pref) {
        SharedPreferences sp = pref.getSharedPreferences();
        if (sp == null) return false;
        String key = pref.getKey();
        String value;
        switch (key) {
            case PREF_CHECK_PRIVILEGE -> {
                value = sp.getString(PREF_PRIVILEGE_PROVIDER, getString(R.string.pref_privilege_provider_default));
                Activity activity = getActivity();
                if (activity == null) break;
                new Thread(() -> {
                    int summaryRes;
                    if (!"None".equals(value)) {
                        boolean isGranted;
                        try {
                            isGranted = PrivilegeProvider.checkPrivilege(PrivilegeProvider.privilegeToInt(value));
                        } catch (Throwable t) {
                            Log.e(TAG, "checkPrivilege failed", t);
                            isGranted = false;
                        }
                        summaryRes = isGranted ? R.string.pref_check_privilege_granted : R.string.pref_check_privilege_denied;
                    } else {
                        summaryRes = R.string.pref_check_privilege_none;
                    }
                    activity.runOnUiThread(() -> pref.setSummary(summaryRes));
                }).start();
            }
            case PREF_CHECK_DEVICE_ADMIN -> prefSetup(pref);
            case PREF_PERMISSION_GRANT_STATUS ->
                    UIHelper.intentStarter(requireActivity(), SettingsActivity.PermissionStatus.class);
            case PREF_GRANT_ALL_PERMISSIONS -> {
                value = sp.getString(PREF_PRIVILEGE_PROVIDER, getString(R.string.pref_privilege_provider_default));
                Activity activity = getActivity();
                if (activity == null) break;
                new Thread(() -> {
                    try {
                        PrivilegeProvider.requestAllPermissions(activity, PrivilegeProvider.privilegeToInt(value));
                    } catch (Throwable t) {
                        Log.e(TAG, "requestAllPermissions failed", t);
                    }
                    activity.runOnUiThread(() -> {
                        pref.setSummary(R.string.pref_operation_completed);
                        new Handler().postDelayed(() -> pref.setSummary(""), 2000);
                    });

                }).start();

            }
            case PREF_DEACTIVATE_DEVICE_OWNER -> {
                DevicePolicyManager dpm = getSystemService(requireContext(), DevicePolicyManager.class);
                if (dpm == null) break;
                dpm.clearDeviceOwnerApp(requireActivity().getPackageName());

                Preference p;
                Preference p2;
                if ((p = findPreference(PREF_CHECK_DEVICE_ADMIN)) == null ||
                        (p2 = findPreference(PREF_ENABLE_DHIZUKU)) == null) break;
                p.setSummary(R.string.pref_wait);
                p.setEnabled(false);
                p2.setEnabled(false);
                pref.setEnabled(false);

                new Handler().postDelayed(() -> {
                    prefSetup(p);
                    pref.setEnabled(true);
                    p2.setEnabled(true);
                }, 1000);
            }
            case PREF_GALLERY_ACCESS ->
                    SAFlauncher.launch(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE));
            case PREF_TEXT_STROKE_WIDTH -> {
                View view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_stroke_text, null);
                StrokeTextView preview = view.findViewById(R.id.strokeTextPreview);
                SeekBar bar = view.findViewById(R.id.strokeSeekBar);

                androidx.appcompat.app.AlertDialog.Builder builder = new androidx.appcompat.app.AlertDialog.Builder(requireContext());
                builder.setTitle(R.string.pref_text_stroke_width)
                        .setView(view)
                        .setPositiveButton(android.R.string.ok, (dialog, which) -> sp.edit().putInt(key, bar.getProgress()).apply())
                        .setNegativeButton(android.R.string.cancel, null)
                        .create().show();

                bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar seekBar, int i, boolean b) {
                        preview.setStrokeWidth(i);
                    }
                    @Override
                    public void onStartTrackingTouch(SeekBar seekBar) {}
                    @Override
                    public void onStopTrackingTouch(SeekBar seekBar) {}
                });

                bar.setProgress(sp.getInt(key, 3));
            }
            case PREF_MAIN_UI_HEIGHT_SCALE -> requireActivity().startActivity(
                    UIHelper.makeIntent(requireActivity(), MainActivity.class)
                            .putExtra(MainActivity.EXTRA_PREVIEW, true)
            );
            case PREF_EXIT_FAKEUI_CONFIG_KEY -> {
                if (UIHelper.checkExitMethod(requireContext(), UIHelper.EXIT_METHOD_DPAD)) {
                    View dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.preference_dialog_edittext, null, false);
                    dialogView.findViewById(android.R.id.edit).setVisibility(View.GONE);
                    TextView tv = dialogView.findViewById(android.R.id.message);
                    tv.setText(R.string.dialog_message_exit_dpad);
                    androidx.appcompat.app.AlertDialog.Builder builder = new androidx.appcompat.app.AlertDialog.Builder(requireContext());
                    StringBuilder sb = new StringBuilder();
                    builder.setTitle(R.string.dialog_title_exit_dpad)
                            .setView(dialogView)
                            .setPositiveButton(android.R.string.ok, (dialog, which) -> sp.edit().putString(key, sb.toString()).apply())
                            .setNegativeButton(android.R.string.cancel, null)
                            .setOnKeyListener(new DialogInterface.OnKeyListener() {
                                final int keyLimit = 10;
                                int recordedKeys = 0;

                                @Override
                                public boolean onKey(DialogInterface dialogInterface, int keyCode, KeyEvent keyEvent) {
                                    if (keyEvent.getAction() != KeyEvent.ACTION_UP) return true;
                                    if (recordedKeys >= keyLimit || keyCode < 19 || keyCode > 22) return false;
                                    CharSequence tvText = tv.getText().equals(getString(R.string.dialog_message_exit_dpad))? "" : tv.getText();
                                    StringBuilder textViewSB = new StringBuilder(tvText);
                                    if (sb.length() > 0) {//Fuck that shit, sb.isEmpty() requires api 35?!?!
                                        sb.append(",");
                                        textViewSB.append(", ");
                                    }
                                    sb.append(keyCode);
                                    textViewSB.append(switch (keyCode) {
                                        case KeyEvent.KEYCODE_DPAD_UP -> getString(R.string.up);
                                        case KeyEvent.KEYCODE_DPAD_DOWN -> getString(R.string.down);
                                        case KeyEvent.KEYCODE_DPAD_LEFT -> getString(R.string.left);
                                        case KeyEvent.KEYCODE_DPAD_RIGHT -> getString(R.string.right);
                                        default -> "unknown";
                                    });
                                    tv.setText(textViewSB.toString());
                                    if (recordedKeys == 0) tv.setTextAlignment(TextView.TEXT_ALIGNMENT_CENTER);
                                    recordedKeys++;
                                    return true;
                                }
                            })
                            .create().show();
                }
            }
        }
        return false;
    }
}