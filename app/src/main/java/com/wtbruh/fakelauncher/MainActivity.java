package com.wtbruh.fakelauncher;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.app.admin.DevicePolicyManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.preference.PreferenceManager;

import com.rosan.dhizuku.api.Dhizuku;
import com.wtbruh.fakelauncher.receiver.DeviceAdminReceiver;
import com.wtbruh.fakelauncher.receiver.PowerConnectionReceiver;
import com.wtbruh.fakelauncher.service.LockScreenService;
import com.wtbruh.fakelauncher.service.VolumeKeyFilterService;
import com.wtbruh.fakelauncher.utils.LockHelper;
import com.wtbruh.fakelauncher.ui.fragment.phone.DialerFragment;
import com.wtbruh.fakelauncher.ui.fragment.settings.SubSettingsFragment;
import com.wtbruh.fakelauncher.ui.widget.FitTextView;
import com.wtbruh.fakelauncher.utils.ApplicationHelper;
import com.wtbruh.fakelauncher.utils.ContentProvider;
import com.wtbruh.fakelauncher.utils.LunarCalender;
import com.wtbruh.fakelauncher.ui.BaseAppCompatActivity;
import com.wtbruh.fakelauncher.utils.PrivilegeProvider;
import com.wtbruh.fakelauncher.utils.ScreenObserver;
import com.wtbruh.fakelauncher.utils.TelephonyHelper;
import com.wtbruh.fakelauncher.utils.UIHelper;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Timer;
import java.util.TimerTask;

public class MainActivity extends BaseAppCompatActivity implements PowerConnectionReceiver.getStat, ScreenObserver.ScreenStateListener {

    // extra args 额外参数
    public final static String
            EXTRA_PREVIEW = "preview",
            EXTRA_EXIT = "exit",
            EXTRA_FORCE_LOCK = "force_lock";

    // UI style
    public final static String
            STYLE_PHONE = "phone",
            STYLE_PLAYER = "player";
    private String mStyle;

    // UI scale
    private float mScale = 1;
    // Custom dialog
    private Dialog dialog;
    // date
    private final static int TIME = 0, DATE = 1, WEEK = 2;

    // battery
    private int mBatteryLevel = 4;
    private final static int[] batteryIcons = {
            R.drawable.ic_battery_1,
            R.drawable.ic_battery_2,
            R.drawable.ic_battery_3,
            R.drawable.ic_battery_4
    };
    private boolean mCharging = false, mShowAccurateBattery = false;
    private Timer mBatteryChargingAnimTimer;

    // 广播接收器 Broadcast receiver
    private final PowerConnectionReceiver mReceiver = new PowerConnectionReceiver();
    private boolean mReceiverRegistered = false;

    // 红键（TCL 把物理红键当电源键）单击锁屏
    // TCL 的 PhoneWindowManager 在每次短按电源/红键后都会发一条全局广播
    // "android.powerkey.short-press"（且应用收不到 KEYCODE_POWER），
    // 伪装界面在前台时收到它就直接锁屏
    public final static String ACTION_POWER_KEY_SHORT_PRESS = "android.powerkey.short-press";
    private boolean mPowerKeyReceiverRegistered = false;
    private final BroadcastReceiver mPowerKeyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !ACTION_POWER_KEY_SHORT_PRESS.equals(intent.getAction())) return;
            onPowerKeyShortPress();
        }
    };

    // is screen off 是否熄屏
    private boolean mLocked = false;

    // ===== 红键熄屏后回主屏的兜底状态 =====
    // TCL 在系统 keyguard showing=true 时会先把屏幕熄掉，然后再发红键广播；
    // 因此熄屏后延迟 300ms 再执行“子页面熄屏回主屏锁定”，若期间收到红键广播则取消并点亮回解锁主屏。
    private final Handler mScreenOffHandler = new Handler(Looper.getMainLooper());
    private Runnable mScreenOffPendingTask;
    private String mTopAtScreenOff = "";
    private boolean mMenuShowingAtScreenOff = false;
    // 红键回主屏保护时间窗：到此前不自动套锁（防 TCL 熄屏事件晚到导致上锁）
    private long mRedKeyHomeGuardUntil = 0L;
    // 同一次红键可能收到重复广播，300ms 内去重，避免第二次广播落到主屏后又锁屏
    private long mLastRedKeyHandledAt = 0L;

    // key long press check 按键长按检查
    private boolean mKeyLongPressed = false;

    // ===== 解锁逻辑（重写）=====
    // 锁定状态下只保留长按 * 键约 0.7 秒解锁；任何其它按键只提示“长按 * 键解锁”
    // 用 Handler 计时而不是靠 repeatCount，避免受按键连发速度/弹窗焦点切换影响
    private final static long UNLOCK_LONG_PRESS_MS = 700;
    private final Handler mUnlockHandler = new Handler(Looper.getMainLooper());
    private boolean mUnlockLongPressed = false;   // 本次长按已触发解锁
    private boolean mSwallowStarKeyUp = false;    // 解锁后吞掉 * 的连发/抬起事件
    private boolean mPromptDialogShowing = false; // 解锁提示/已解锁弹窗显示中（期间任何按键无反应）
    private final Runnable mUnlockLongPressTask = new Runnable() {
        @Override
        public void run() {
            if (!mLocked || mUnlockLongPressed) return;
            Log.d(TAG, "unlock: long press *");
            mUnlockLongPressed = true;
            mSwallowStarKeyUp = true;
            onUnlocked();
        }
    };

    // preview mode 预览模式
    private boolean mPreviewMode = false;

    // Regularly refresh data
    // 计时任务
    private String mPreviousDate, previousTime;
    private int mPreviousBattery;
    private Timer mTimer;

    // key detection 按键检测相关
    private int mKeyCount = 0;
    private int[] mKeyAction = {
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT
    };

    // Device owner
    private int mDeviceAdminType = PrivilegeProvider.DEACTIVATED;
    private DevicePolicyManager mDpm;

    private final static String TAG = MainActivity.class.getSimpleName();

    private android.content.res.Resources mScaledResources;

    /**
     * 与 SubActivity 相同的字体缩放规则：主界面、覆盖层菜单、应用内页面统一用同一套 sp 阶梯
     * （fontScale = 用户控件缩放 s / 屏幕基础 density，s 默认 1.5）
     */
    @Override
    public android.content.res.Resources getResources() {
        // 主界面本身已通过 PREF_MAIN_UI_HEIGHT_SCALE（默认 1.5）对控件做高度缩放，
        // 这里不能再叠加 fontScale 1.5，否则时钟/日期/未插入/菜单被放大两次导致溢出裁切。
        return super.getResources();
    }
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 按真实设置里的开关（设置 → 功能开关）决定是否启用无障碍服务、关闭系统动画；关闭即恢复系统状态
        VolumeKeyFilterService.applyPreference(this);
        LockScreenService.applyPreference(this);
        UIHelper.applySystemAnimations(this);
        applyAutoScreenTimeout();
        EdgeToEdge.enable(this);

        // Switch UI style
        SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(this);
        String mDefaultStyle = getResources().getString(R.string.pref_style_default);
        mStyle = pref.getString(SubSettingsFragment.PREF_STYLE, mDefaultStyle);
        if (mStyle.equals(STYLE_PLAYER)) {
            setContentView(R.layout.activity_main_player);
        } else {
            setContentView(R.layout.activity_main_phone);
        }

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.Main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });
        // If expected preview, only initialize UI
        // 如果只需要预览，就只做UI初始化
        if (getIntent().getBooleanExtra(EXTRA_PREVIEW, false)) {
            mPreviewMode = true;
            initUI();
        } else init();
    }

    /**
     * 自动锁屏时间固定为 1 分钟：启动伪装界面时同步写入系统 SCREEN_OFF_TIMEOUT，
     * 避免之前系统里残留的 15 秒/30 秒/永久亮屏等设置导致体验不一致。
     */
    private void applyAutoScreenTimeout() {
        final int timeoutMs = 60_000;
        try {
            int current = android.provider.Settings.System.getInt(
                    getContentResolver(), android.provider.Settings.System.SCREEN_OFF_TIMEOUT, -1);
            if (current != timeoutMs) {
                android.provider.Settings.System.putInt(
                        getContentResolver(), android.provider.Settings.System.SCREEN_OFF_TIMEOUT, timeoutMs);
            }
            PreferenceManager.getDefaultSharedPreferences(this).edit()
                    .putString("pref_elderly_screen_timeout", String.valueOf(timeoutMs)).apply();
        } catch (Throwable t) {
            Log.w(TAG, "applyAutoScreenTimeout failed", t);
        }
    }

    /**
     * Init of MainActivity | MainActivity初始化
     */
    private void init() {
        Log.d(TAG, "Now start init, UI style: " + mStyle);
        UIHelper.migrateLegacyExitSettings(this);
        // Common init 通用初始化代码
        // UI init
        initUI();
        // Manually get battery 手动获取电池电量
        setBattery();
        // Register the receiver 注册接收器
        receiverRegister(true);
        // 注册红键单击广播接收器（仅正常模式，预览模式不注册）
        if (STYLE_PHONE.equals(mStyle)) registerPowerKeyReceiver(true);
        // Manually get connection status 手动获取连接状态
        getConnectionStatus();
        if (mStyle.equals(STYLE_PLAYER)) {
            // todo: mp3 ui init
        } else { // Default/Fallback: feature phone UI
            ScreenObserver screenObserver = new ScreenObserver(this);
            screenObserver.startScreenObserver(this);
            // Device owner init
            initDeviceOwner();
            // TCL 系统桌面只保留按 1 打开拨号盘：按开关决定注册 / 取消注册拨号跳板（Dhizuku 持久首选 Activity）
            new Thread(() -> {
                SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(MainActivity.this);
                if (sp.getBoolean(SubSettingsFragment.PREF_DIAL_GATE, true)) {
                    DialGateActivity.register(MainActivity.this);
                } else {
                    DialGateActivity.unregister(MainActivity.this);
                }
            }).start();
            // Start pin mode 启用屏幕固定
            setLockApp(MainActivity.this, getTaskId());

            // key action init
            if (UIHelper.checkExitMethod(this, UIHelper.EXIT_METHOD_DPAD)) {
                SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(this);
                String keyActionStr = sp.getString(SubSettingsFragment.PREF_EXIT_FAKEUI_CONFIG_KEY, "");
                if (!keyActionStr.isEmpty()) {
                    String[] array = keyActionStr.split(",");
                    mKeyAction = new int[array.length];
                    int index = 0;
                    for (String keyCode : array) {
                        mKeyAction[index] = Integer.parseInt(keyCode);
                        index++;
                    }
                }
            }

        }
        // Start timer 启动计时任务
        updateInfo();
    }

    /**
     * Init of MainActivity user interface | MainActivity 用户界面初始化
     */
    private void initUI() {
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(this);
        mScale = (float) sp.getInt(SubSettingsFragment.PREF_MAIN_UI_HEIGHT_SCALE, 10) / 10;
        batteryAccurate();
        if (mStyle.equals(STYLE_PLAYER)) {
            // todo: mp3 ui init
        } else { // Default/Fallback: feature phone UI
            // 恢复旧版主界面的 1.5 倍控件缩放（主界面外观保持原样）
            int[] simpleResizableView = {
                    R.id.date,
                    R.id.lunarDate,
                    R.id.simCard
            };
            if (mScale > 0 && mScale != 1.0) {
                // 首次布局前同步按比例放大，避免先画正常尺寸再跳大（打开时抖一下）
                UIHelper.prescaleViewHeight(mScale,
                        findViewById(R.id.date),
                        findViewById(R.id.lunarDate),
                        findViewById(R.id.simCard));
            }

            TelephonyHelper mTelHelper = new TelephonyHelper(this);
            FitTextView
                    card1 = findViewById(R.id.card1_provider),
                    card2 = findViewById(R.id.card2_provider);
            View cardProvider = findViewById(R.id.cardProvider);
            card1.setText(mTelHelper.getProvidersName(0));
            card2.setText(mTelHelper.getProvidersName(1));

            cardProvider.post(() -> {
                cardProvider.getLayoutParams().width = WRAP_CONTENT;
                cardProvider.getViewTreeObserver().addOnGlobalLayoutListener(UIHelper.getFitWidthViewsListener(cardProvider, card1, card2));
                cardProvider.requestLayout();
            });

            UIHelper.prescaleViewHeight(mScale,
                    findViewById(R.id.statusBar),
                    findViewById(R.id.connection),
                    findViewById(R.id.battery));
            // 底部“菜单”软键字号放大到与主界面“未插入”等文字同量级
            View actionBar = findViewById(R.id.main_ActionBar);
            if (actionBar != null) {
                actionBar.getLayoutParams().height = 66;
                actionBar.requestLayout();
                // 底部软键统一字号：左下「菜单」/右下「联系人」与各页「确定/返回」同为 31sp（子页 1.5 倍字体下=46.5px）
                View menuBtn = findViewById(R.id.main_leftButton);
                if (menuBtn instanceof TextView) {
                    TextView mtv = (TextView) menuBtn;
                    androidx.core.widget.TextViewCompat.setAutoSizeTextTypeWithDefaults(
                            mtv, androidx.core.widget.TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE);
                    mtv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 46.5f);
                }
                View contactBtn = findViewById(R.id.main_rightButton);
                if (contactBtn instanceof TextView) {
                    TextView ctv = (TextView) contactBtn;
                    androidx.core.widget.TextViewCompat.setAutoSizeTextTypeWithDefaults(
                            ctv, androidx.core.widget.TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE);
                    ctv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 46.5f);
                }
            }
        }
        // Common init 通用初始化代码
        // 时间字体大小自适应适配（保持旧版两遍排版结果，不能直接改单次测量，否则自动字号会被越算越小）
        FitTextView time = findViewById(R.id.time);
        time.post(() -> {
            boolean pref = sp.getBoolean(SubSettingsFragment.PREF_TIME_SHOW_SECOND, false);
            if (mPreviewMode) time.setText(pref ? "11:45:14" : "19:19");
            // 时钟高度仍按 144dp×控件缩放（1.5）自适应，宽度会限制字号，得到旧版的大号时钟
            time.getLayoutParams().height = (int) (time.getHeight() * mScale);
            time.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                @Override
                public void onGlobalLayout() {
                    time.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                    time.fitHeight();
                }
            });
            time.requestLayout();
        });
    }

    /**
     * 当想要退出App时，重复启动MainActivity可触发退出
     */
    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        boolean isExit = intent.getBooleanExtra(EXTRA_EXIT, false);
        if (isExit) exit();
        // 熄屏后亮屏回到主界面：强制进入解锁状态
        if (intent.getBooleanExtra(EXTRA_FORCE_LOCK, false)) onLocked(true);
    }

    /**
     * do necessary codes before calling onDestroy()<br>
     * 调用onDestroy()之前需要执行的代码
     */
    private void exit() {
        if (mTimer != null) mTimer.cancel();
        // Disable pin mode
        // 关闭屏幕固定
        setLockApp(this, -1);
        // Wait for pin mode disabled, or finishAffinity() won't work
        // 等待屏幕固定被关闭，不然finishAffinity()没用
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            Log.e(TAG, "An error was occurred while waiting screen pinning to close: ", e);
        }
        // kill myself
        finishAffinity();
    }

    private void setDialog(Dialog dialog) {
        if (this.dialog != null && this.dialog.isShowing()) this.dialog.dismiss();
        this.dialog = dialog;
    }

    @Override
    protected void onDestroy() {
        if (getLockApp(MainActivity.this) != -1) setLockApp(MainActivity.this, -1);
        // Unregister the receiver on destroy
        // 关掉app时注销掉接收器
        receiverRegister(false);
        registerPowerKeyReceiver(false);
        // 停掉解锁计时
        mUnlockHandler.removeCallbacksAndMessages(null);
        // 停止计时任务 Stop timer
        if (mTimer != null) mTimer.cancel();
        super.onDestroy();
        // Enable touch screen
        UIHelper.setTouchscreenState(true, this);
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        // 伪装界面彻底禁止触屏：主界面、九宫格覆盖层一律只接受物理按键
        return true;
    }

    @Override
    public void onResume() {
        super.onResume();
        batteryAccurate();
    }


    // ==================== 3×3 主菜单：同窗口覆盖层（硬切，无任何过渡动画） ====================
    private View mMenuOverlay;
    private View[] mMenuTiles;
    private int mMenuIndex = 0;
    private final static int[] MENU_TILE_IDS = {
            R.id.tile0, R.id.tile1, R.id.tile2,
            R.id.tile3, R.id.tile4, R.id.tile5,
            R.id.tile6, R.id.tile7, R.id.tile8
    };
    private final static String[] MENU_FRAGMENTS = {
            "com.wtbruh.fakelauncher.ui.fragment.phone.DialerFragment",
            "com.wtbruh.fakelauncher.ui.fragment.phone.ContactsFragment",
            "com.wtbruh.fakelauncher.ui.fragment.phone.MessageFragment",
            "com.wtbruh.fakelauncher.ui.fragment.phone.CameraFragment",
            "com.wtbruh.fakelauncher.ui.fragment.phone.GalleryFragment",
            "com.wtbruh.fakelauncher.ui.fragment.phone.CallLogFragment",
            "com.wtbruh.fakelauncher.ui.fragment.phone.CalculatorFragment",
            "com.wtbruh.fakelauncher.ui.fragment.phone.StopwatchFragment",
            "com.wtbruh.fakelauncher.ui.fragment.phone.FakeSettingsFragment"
    };

    private boolean isMenuShowing() {
        return mMenuOverlay != null && mMenuOverlay.getVisibility() == View.VISIBLE;
    }

    /**
     * 打开 3×3 菜单：直接在主界面同一个窗口内把覆盖层设成 VISIBLE，
     * 不启动任何 Activity、不经过 WindowManager 过渡 → 生硬硬切，零动画
     */
    private void showMenuOverlay() {
        if (mMenuOverlay == null) {
            android.view.ViewGroup content = findViewById(android.R.id.content);
            View overlay = android.view.LayoutInflater.from(this).inflate(R.layout.fragment_menu, content, false);
            content.addView(overlay, new android.widget.FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT));
            mMenuOverlay = overlay;
            mMenuTiles = new View[MENU_TILE_IDS.length];
            for (int i = 0; i < MENU_TILE_IDS.length; i++) {
                mMenuTiles[i] = overlay.findViewById(MENU_TILE_IDS[i]);
            }
            // 九宫格文字向主界面看齐：白字黑描边，34~44px 自适应，高度 44px
            for (int ti = 0; ti < mMenuTiles.length; ti++) {
                View tile = mMenuTiles[ti];
                if (tile == null) continue;
                TextView tv = tile.findViewById(R.id.tile_name);
                if (tv == null) continue;
                if (ti == 5) tv.setText("通话记录");
                // 为美观统一：所有九宫格标签都用与「通话记录」相同的字号（24px，四字刚好完整放下）
                tv.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
                tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 24f);
                android.view.ViewGroup.LayoutParams lp = tv.getLayoutParams();
                lp.height = 34;
                tv.setLayoutParams(lp);
            }
        }
        mMenuIndex = 0;
        updateMenuSelection();
        mMenuOverlay.setVisibility(View.VISIBLE);
    }

    private void hideMenuOverlay() {
        if (mMenuOverlay != null) mMenuOverlay.setVisibility(View.GONE);
    }

    private void updateMenuSelection() {
        if (mMenuTiles == null) return;
        for (int i = 0; i < mMenuTiles.length; i++) {
            if (mMenuTiles[i] != null) mMenuTiles[i].setSelected(i == mMenuIndex);
        }
    }

    // 返回时“回到纯 3×3 菜单覆盖层”用的请求码
    private static final int REQ_SUB_ACTIVITY = 1001;

    private void launchMenuIndex(int index) {
        // 从九宫格新进入联系人/短信/通话记录：清空上次光标和滚动记忆，进入默认停在最上面；
        // 进入详情/选项再返回仍走页面自己的光标/滚动记忆，不受影响。
        if (index == 1) {
            com.wtbruh.fakelauncher.ui.fragment.phone.ContactsFragment.resetEntryMemory();
        } else if (index == 2) {
            com.wtbruh.fakelauncher.ui.fragment.phone.MessageFragment.resetEntryMemory();
        } else if (index == 5) {
            com.wtbruh.fakelauncher.ui.fragment.phone.CallLogFragment.resetEntryMemory();
        }
        // 保持九宫格覆盖层可见：子页冷启动期间由覆盖层挡在前面，
        // 不再先隐藏封面露出主界面（否则打开子页会闪一下主界面）
        Intent intent = new Intent(this, SubActivity.class);
        intent.putExtra("args", new String[]{MENU_FRAGMENTS[index]});
        intent.putExtra("fromOverlay", true);
        intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
        // 用 startActivityForResult：从功能页一路按返回退出时，SubActivity 回传 showMenu，
        // 由主界面重新展示同一套纯 3×3 覆盖层（不再进入带标题/软键的 MenuFragment）
        startActivityForResult(intent, REQ_SUB_ACTIVITY);
        overridePendingTransition(0, 0);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SUB_ACTIVITY) {
            if (resultCode == RESULT_OK && data != null && data.getBooleanExtra("showMenu", false)) {
                int lastIndex = mMenuIndex;
                showMenuOverlay();
                // 返回菜单时保持在刚才进入的那个格子上
                mMenuIndex = lastIndex;
                updateMenuSelection();
            } else {
                // 子页不是正常返回到菜单（直接退出等），才收起覆盖层回主界面
                hideMenuOverlay();
            }
        }
    }

    private boolean handleMenuKeyDown(int keyCode, KeyEvent event) {
        // 菜单打开时：红键只收起菜单回主屏幕（不锁屏）；长按#仍可熄屏；其余按键 down 全吞，交由 onKeyUp 处理
        if (keyCode == KeyEvent.KEYCODE_ENDCALL && event.getRepeatCount() == 0) {
            mKeyLongPressed = true;
            hideMenuOverlay();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_POUND && event.getRepeatCount() >= 2) {
            mKeyLongPressed = true;
            if (!PreferenceManager.getDefaultSharedPreferences(this)
                    .getBoolean(SubSettingsFragment.PREF_POUND_LOCK, true)) return true;
            hideMenuOverlay();
            lockFakeUi();
            return true;
        }
        return true;
    }

    private boolean handleMenuKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_ENDCALL) return true;
        if (mKeyLongPressed) {
            mKeyLongPressed = false;
            return true;
        }
        final int COLS = 3, ROWS = 3;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT: {
                int row = mMenuIndex / COLS, col = mMenuIndex % COLS;
                col = (col + COLS - 1) % COLS;
                mMenuIndex = row * COLS + col;
                updateMenuSelection();
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_RIGHT: {
                int row = mMenuIndex / COLS, col = mMenuIndex % COLS;
                col = (col + 1) % COLS;
                mMenuIndex = row * COLS + col;
                updateMenuSelection();
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_UP: {
                int row = mMenuIndex / COLS, col = mMenuIndex % COLS;
                row = (row + ROWS - 1) % ROWS;
                mMenuIndex = row * COLS + col;
                updateMenuSelection();
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_DOWN: {
                int row = mMenuIndex / COLS, col = mMenuIndex % COLS;
                row = (row + 1) % ROWS;
                mMenuIndex = row * COLS + col;
                updateMenuSelection();
                return true;
            }
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_DPAD_CENTER: {
                launchMenuIndex(mMenuIndex);
                return true;
            }
            case KeyEvent.KEYCODE_BACK: {
                hideMenuOverlay();
                return true;
            }
        }
        return true;
    }
    /**
     * 绿键（KEYCODE_CALL）全局兜底：锁定/菜单/主界面都不允许事件落到系统，
     * 否则 TCL 会启动 com.android.dialer 原生拨号界面导致可触屏穿帮。
     * 主界面解锁态按绿键=在伪装界面内打开拨号页；锁屏态仍走解锁提示。
     */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int keyCode = event.getKeyCode();
        // 解锁提示 / 已解锁弹窗显示期间，屏蔽其它按键（不重复弹窗、不闪烁、不穿透）；
        // 但锁定态的提示弹窗必须放行 * 键（长按解锁）和红键（允许正常熄屏）
        if (isPromptDialogShowing()) {
            boolean allowWhileLockedPrompt = mLocked
                    && (keyCode == KeyEvent.KEYCODE_STAR || keyCode == KeyEvent.KEYCODE_ENDCALL);
            if (!allowWhileLockedPrompt) return true;
        }
        // 主界面/九宫格也必须拦截音量键，兜底防止系统音量条闪现（接住后进功能机音量页，按原生档位步进）
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                Intent intent = new Intent(this, com.wtbruh.fakelauncher.ui.VolumeActivity.class);
                intent.putExtra(com.wtbruh.fakelauncher.ui.VolumeActivity.EXTRA_VOLUME_KEY, keyCode);
                intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(intent);
                overridePendingTransition(0, 0);
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_CALL) {
            if (mPreviewMode) return super.dispatchKeyEvent(event);
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0 && STYLE_PHONE.equals(mStyle)
                        && !isMenuShowing() && mLocked) {
                    handleLockedKey(event.getKeyCode(), event);
                }
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_UP) {
                if (STYLE_PHONE.equals(mStyle) && !mLocked && !isMenuShowing()) {
                    if (!UIHelper.intentStarterDebounce(SubActivity.class)) {
                        startActivity(new Intent().setClass(MainActivity.this, SubActivity.class)
                                .putExtra("args", new String[]{DialerFragment.class.getName()}));
                        overridePendingTransition(0, 0);
                    }
                }
                return true;
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (mPreviewMode) return super.onKeyDown(keyCode, event);
        if (mStyle.equals(STYLE_PHONE)) {
            // 3×3 菜单覆盖层显示中：按键交给菜单处理
            if (isMenuShowing()) return handleMenuKeyDown(keyCode, event);
            // 解锁后按住 * 的剩余连发事件：吞掉
            if (mSwallowStarKeyUp && keyCode == KeyEvent.KEYCODE_STAR) return true;
            // 锁定状态：所有按键交给解锁状态机处理并吞掉
            if (mLocked) return handleLockedKey(keyCode, event);
            // TEST build: long press "#" to lock the screen (kept for testing)
            // 测试版保留：长按 # 键熄屏
            if (keyCode == KeyEvent.KEYCODE_POUND && event.getRepeatCount() >= 2) {
                mKeyLongPressed = true;
                if (!PreferenceManager.getDefaultSharedPreferences(this)
                        .getBoolean(SubSettingsFragment.PREF_POUND_LOCK, true)) return true;
                Log.d(TAG, "long press # -> lock screen");
                lockFakeUi();
                return true;
            }
            // Built-in lock screen key: single press the red (end call) key to turn off the screen
            // 内置锁屏键：单击红键（挂机键）熄屏（应用内兜底；红键主要由系统广播处理）
            if (keyCode == KeyEvent.KEYCODE_ENDCALL && event.getRepeatCount() == 0) {
                mKeyLongPressed = true;
                if (!PreferenceManager.getDefaultSharedPreferences(this)
                        .getBoolean(SubSettingsFragment.PREF_REDKEY_LOCK, true)) return true;
                Log.d(TAG, "activity onKeyDown ENDCALL -> lock screen");
                lockFakeUi();
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    /**
     * 锁定状态下的按键统一处理（重写）
     * - 长按 * 约 0.7 秒 → 解锁（Handler 计时）
     * - 按 MENU → 提示“再按 * 键解锁”，随后轻点 * 即可解锁
     * - 按其它键 → 提示“长按 * 键解锁”
     * @return 锁定状态下恒返回 true（吞掉按键）
     */
    private boolean handleLockedKey(int keyCode, KeyEvent event) {
        if (!mLocked || mPreviewMode || !STYLE_PHONE.equals(mStyle)) return false;
        // 注意：提示弹窗显示期间 * 键（长按解锁）和红键会放行到这里；
        // 其它按键已在 dispatchKeyEvent 被吞掉，这里不会重建弹窗
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (event.getRepeatCount() > 0) {
                // 按住 ~0.5s 后系统会发连发事件：* 的连发直接视为长按解锁（对计时器兜底）
                if (keyCode == KeyEvent.KEYCODE_STAR && !mUnlockLongPressed) {
                    Log.d(TAG, "unlock: long press * (repeat " + event.getRepeatCount() + ")");
                    mUnlockHandler.removeCallbacks(mUnlockLongPressTask);
                    mUnlockLongPressed = true;
                    mSwallowStarKeyUp = true;
                    onUnlocked();
                }
                return true;
            }
            if (event.getRepeatCount() == 0) {
                if (keyCode == KeyEvent.KEYCODE_STAR) {
                    // 开始计时：长按 * 约 0.7 秒解锁（唯一解锁方式）
                    mUnlockLongPressed = false;
                    mUnlockHandler.removeCallbacks(mUnlockLongPressTask);
                    mUnlockHandler.postDelayed(mUnlockLongPressTask, UNLOCK_LONG_PRESS_MS);
                } else {
                    // 任意其它按键（含 MENU）：只提示长按 * 键解锁
                    mUnlockHandler.removeCallbacks(mUnlockLongPressTask);
                    showUnlockDialog(R.string.dialog_long_press_star_unlock);
                }
            }
            return true;
        }
        if (event.getAction() == KeyEvent.ACTION_UP) {
            mUnlockHandler.removeCallbacks(mUnlockLongPressTask);
            if (keyCode == KeyEvent.KEYCODE_STAR) {
                if (!mUnlockLongPressed) {
                    // 只是轻点了一下 *，没按够长 → 提示要长按
                    showUnlockDialog(R.string.dialog_long_press_star_unlock);
                }
                mUnlockLongPressed = false;
            }
            return true;
        }
        return true;
    }

    /** 解锁提示 / 已解锁弹窗是否正在显示 */
    private boolean isPromptDialogShowing() {
        return mPromptDialogShowing && dialog != null && dialog.isShowing();
    }

    /**
     * 解锁相关提示弹窗：
     * - 锁定态提示（长按 *）需要让按键回到 MainActivity 的解锁状态机，不能抢焦点，
     *   由 isPromptDialogShowing() 在 dispatchKeyEvent 里统一吞掉全部按键（不闪、不穿透）；
     * - “已解锁”普通提醒必须保持可聚焦模态，弹窗显示期间所有按键被弹窗吞掉，
     *   绝不能穿透到底层去打开九宫格或拨号盘（否则相当于没弹窗）。
     */
    private void showUnlockDialog(int msgResId) {
        // 已有弹窗显示时，新的提示请求直接忽略，绝不重建/闪烁
        if (isPromptDialogShowing()) return;
        Dialog d = UIHelper.showCustomDialog(this, msgResId, null);
        Window w = d.getWindow();
        boolean isLockedPrompt = (msgResId == R.string.dialog_long_press_star_unlock);
        if (w != null) {
            if (isLockedPrompt) {
                w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            } else {
                w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            }
        }
        mPromptDialogShowing = true;
        d.setOnDismissListener(dismissed -> {
            if (dialog == dismissed) {
                mPromptDialogShowing = false;
                dialog = null;
            }
        });
        setDialog(d);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (mPreviewMode) {
            return super.onKeyUp(keyCode, event);
        }
        if (mStyle.equals(STYLE_PHONE)) {
            // 3×3 菜单覆盖层显示中：按键交给菜单处理
            if (isMenuShowing()) return handleMenuKeyUp(keyCode, event);
            // 锁定状态：所有按键交给解锁状态机处理并吞掉
            if (mLocked) return handleLockedKey(keyCode, event);
            // 解锁时用的 * 键：吞掉它的连发/抬起事件，避免穿帮（打开拨号盘等）
            if (mSwallowStarKeyUp && keyCode == KeyEvent.KEYCODE_STAR) {
                mSwallowStarKeyUp = false;
                return true;
            }
            if (mKeyLongPressed) {
                mKeyLongPressed = false;
                return true;
            }
            // Red key is handled in onKeyDown, consume its key up
            // 红键在 onKeyDown 已处理，吞掉抬起事件
            if (keyCode == KeyEvent.KEYCODE_ENDCALL) return true;
            // 主界面右软键（BACK）：默认打开联系人列表
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                if (!UIHelper.intentStarterDebounce(SubActivity.class)) {
                    com.wtbruh.fakelauncher.ui.fragment.phone.ContactsFragment.resetEntryMemory();
                    startActivity(new Intent().setClass(MainActivity.this, SubActivity.class)
                            .putExtra("args", new String[]{"com.wtbruh.fakelauncher.ui.fragment.phone.ContactsFragment"}));
                    overridePendingTransition(0, 0);
                }
                return true;
            }
            // Unlocked 已解锁后
            counter(keyCode);
            if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
                    if (!PreferenceManager.getDefaultSharedPreferences(this)
                            .getBoolean(SubSettingsFragment.PREF_DPAD_CENTER_OPEN_MENU, false)
                    ) return super.onKeyUp(keyCode, event);
                }
                // 打开 3×3 菜单：同窗口覆盖层硬切（无任何过渡/缩放动画）
                showMenuOverlay();

            } else if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_POUND) {
                // 伪装界面数字键拨号开关（设置 → 功能开关）
                if (!PreferenceManager.getDefaultSharedPreferences(this)
                        .getBoolean(SubSettingsFragment.PREF_KEYPAD_DIAL, true)) {
                    return super.onKeyUp(keyCode, event);
                }
                // Simulate the logic of the elders' phone: pressing any number key (0-9, *, #) on the main UI opens the dialer
                // 模拟老人机逻辑：主界面按 0-9 / * / # 任意键都打开拨号盘并带入该键
                String key = switch (keyCode) {
                    case KeyEvent.KEYCODE_POUND -> "#";
                    case KeyEvent.KEYCODE_STAR -> "*";
                    default -> String.valueOf(keyCode - KeyEvent.KEYCODE_0);
                };
                String[] extra = {DialerFragment.class.getName(), key};
                if (!UIHelper.intentStarterDebounce(SubActivity.class)) {
                    startActivity(
                            new Intent().setClass(MainActivity.this, SubActivity.class)
                                    .putExtra("args", extra)
                    );
                    // Disable transition anim
                    // 去掉过渡动画
                    overridePendingTransition(0, 0);
                }
            }
        }
        return super.onKeyUp(keyCode, event);
    }

    @Override
    public void onScreenOn() {
        mScreenOffHandler.removeCallbacks(mScreenOffPendingTask);
        if (android.os.SystemClock.elapsedRealtime() < mRedKeyHomeGuardUntil) {
            // 红键“非主屏回主屏”保护时间窗内亮屏：保持解锁主屏，不套锁定态
            mMenuShowingAtScreenOff = false;
            Log.d(TAG, "screen on within red-key-home guard: skip lock");
            return;
        }
        mMenuShowingAtScreenOff = false;
        String topActivity = ApplicationHelper.topActivity;
        if (topActivity != null && topActivity.contains(SubActivity.class.getSimpleName())
                && PreferenceManager.getDefaultSharedPreferences(this)
                .getBoolean(SubSettingsFragment.PREF_SCREEN_OFF_HOME, true)) {
            // Elderly phone logic: if the screen was turned off while in a sub page,
            // wake up back to the main screen (locked), not the page before locking
            // 老人机逻辑：熄屏前停留在子页面时，亮屏后回到主界面并进入解锁状态，而不是留在锁屏前的页面
            Intent intent = new Intent(this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            intent.putExtra(EXTRA_FORCE_LOCK, true);
            startActivity(intent);
            overridePendingTransition(0, 0);
        }
        onLocked();
    }
    @Override
    public void onScreenOff() {
        long nowElapsed = android.os.SystemClock.elapsedRealtime();
        // TCL 红键在系统层先熄屏再发广播：解锁/已解锁提示弹窗显示期间要求按键完全无反应，
        // 因此立即重新点亮并保留原弹窗（不 dismiss、不重建，避免闪烁或熄屏）
        if (isPromptDialogShowing()) {
            Log.d(TAG, "screen off while unlock prompt showing -> re-wake and keep prompt");
            mRedKeyHomeGuardUntil = nowElapsed + 1200L;
            mMenuShowingAtScreenOff = false;
            mScreenOffHandler.removeCallbacks(mScreenOffPendingTask);
            wakeScreenForRedKeyHome();
            return;
        }
        if (nowElapsed < mRedKeyHomeGuardUntil) {
            // 系统熄屏流程晚于红键广播完成：保护窗内立即重新点亮并回解锁主屏
            Log.d(TAG, "screen off within red-key-home guard -> re-wake and go home unlocked");
            wakeScreenForRedKeyHome();
            goHomeUnlocked();
            return;
        }
        String topActivity = ApplicationHelper.topActivity;
        if (topActivity == null || topActivity.isEmpty()) topActivity = ApplicationHelper.lastFakeActivity;
        mTopAtScreenOff = topActivity == null ? "" : topActivity;
        mMenuShowingAtScreenOff = isMenuShowing();
        // 熄屏时收起 3×3 菜单覆盖层，亮屏回主界面
        hideMenuOverlay();
        // Clear dialog on screen off
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
        dialog = null;
        mPromptDialogShowing = false;
        mKeyLongPressed = false;
        // 重置解锁状态机
        mUnlockHandler.removeCallbacks(mUnlockLongPressTask);
        mUnlockLongPressed = false;
        mSwallowStarKeyUp = false;
        // 延迟 300ms 执行“熄屏前在子页面 → 回主界面锁定”：
        // 给 TCL 红键熄屏后紧跟的 powerkey.short-press 广播留出取消机会，避免红键误变成锁屏。
        if (mScreenOffPendingTask != null) mScreenOffHandler.removeCallbacks(mScreenOffPendingTask);
        final String topAtOff = mTopAtScreenOff;
        mScreenOffPendingTask = new Runnable() {
            @Override
            public void run() {
                if (topAtOff.contains(SubActivity.class.getSimpleName())
                        && PreferenceManager.getDefaultSharedPreferences(MainActivity.this)
                        .getBoolean(SubSettingsFragment.PREF_SCREEN_OFF_HOME, true)) {
                    Intent intent = new Intent(MainActivity.this, MainActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    intent.putExtra(EXTRA_FORCE_LOCK, true);
                    startActivity(intent);
                    overridePendingTransition(0, 0);
                    Log.d(TAG, "screen off: back to main screen (locked)");
                }
            }
        };
        mScreenOffHandler.postDelayed(mScreenOffPendingTask, 300L);
    }
    @Override
    public void onUserPresent() {}

    /**
     * init of DeviceOwner | DeviceOwner 初始化
     */
    private void initDeviceOwner() {
        // Check privilege level
        // 检查权限等级
        mDeviceAdminType = PrivilegeProvider.checkDeviceAdmin(this);
        mDpm = switch (mDeviceAdminType) {
            // Dhizuku已激活
            case PrivilegeProvider.DHIZUKU -> PrivilegeProvider.binderWrapperDevicePolicyManager(this);
            // Device Owner已激活
            case PrivilegeProvider.DEVICE_OWNER -> ContextCompat.getSystemService(this, DevicePolicyManager.class);
            // 普通设备管理员已激活（device_admin.xml 已声明 force-lock 策略）
            case PrivilegeProvider.DEVICE_ADMIN -> ContextCompat.getSystemService(this, DevicePolicyManager.class);
            default -> null;
        };
    }

    /**
     * Xposed 模块自检测
     * @return 如果已激活，返回结果会被hook修改为true
     */
    public static boolean isXposedModuleActivated() {
        return false;
    }

    /**
     * Footer customization<br>
     * 界面底部自定义
     * @param resId 文字的资源id
     */
    private void setFooterBar(int resId) {
        TextView leftButtonTv = findViewById(R.id.main_leftButton);
        leftButtonTv.setText(resId);
    }

    private void setRightFooterVisible(boolean visible) {
        View rightButton = findViewById(R.id.main_rightButton);
        if (rightButton != null) rightButton.setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
    }

    private void onLocked() {
        onLocked(false);
    }

    private void onLocked(boolean force) {
        if (!force) {
            String topActivity = ApplicationHelper.topActivity;
            if (topActivity != null) if (!topActivity.contains(MainActivity.class.getSimpleName())) return;
        }
        mLocked = true;
        // 重置解锁状态机
        mUnlockHandler.removeCallbacks(mUnlockLongPressTask);
        mUnlockLongPressed = false;
        mSwallowStarKeyUp = false;
        setFooterBar(R.string.unlock_leftButton);
        // 锁屏态右软键不显示「联系人」，避免误导（此时按键只用于解锁提示）
        setRightFooterVisible(false);
    }

    private void onUnlocked() {
        mUnlockHandler.removeCallbacks(mUnlockLongPressTask);
        mLocked = false;
        mUnlockLongPressed = false;
        mKeyLongPressed = false;
        setFooterBar(R.string.main_leftButton);
        setRightFooterVisible(true);
        // 解锁时可能还显示着“长按 * 键解锁”提示：先关掉旧提示，再弹“已解锁”
        if (dialog != null && dialog.isShowing()) {
            Dialog old = dialog;
            dialog = null;
            mPromptDialogShowing = false;
            old.dismiss();
        }
        // “已解锁”提示：窗口保持可聚焦模态，1.5 秒内吞掉全部按键，避免穿透到底层
        showUnlockDialog(R.string.dialog_unlocked);
    }

    /**
     * Get time info 获取时间信息
     * @param target true为获取时间，false为获取日期
     * @return 返回时间/日期信息
     */
    private String getTime(int target){
        long rawTime = System.currentTimeMillis();
        Date d = new Date(rawTime);
        SimpleDateFormat format = null;
        SharedPreferences defaultPref = PreferenceManager.getDefaultSharedPreferences(this);
        switch (target) {
            case TIME: {
                // Check if showing seconds
                boolean showSecond = defaultPref.getBoolean(SubSettingsFragment.PREF_TIME_SHOW_SECOND, false);
                String pattern = showSecond ? "HH:mm:ss" : "HH:mm";
                format = new SimpleDateFormat(pattern, Locale.getDefault());
                break;
            }
            case DATE: {
                String pattern = STYLE_PLAYER.equals(mStyle) ? "yyyy-MM-dd" : getResources().getString(R.string.date_format);
                format = new SimpleDateFormat(pattern, Locale.getDefault());
                break;
            }
            case WEEK: {
                format = new SimpleDateFormat("E", Locale.getDefault());
                break;
            }
        }
        return format == null ? "" : format.format(d) ;
    }

    /**
     * Automatically update data 定时更新数据
     */
    private void updateInfo() {
        mTimer = new Timer();
        mTimer.schedule(new TimerTask() {
            @SuppressLint("SetTextI18n")
            @Override
            public void run() {
                new Handler(Looper.getMainLooper()).post(() -> {
                    TextView timeView = findViewById(R.id.time), 
                            dateView = findViewById(R.id.date),
                            lunarView = findViewById(R.id.lunarDate),
                            weekView = STYLE_PLAYER.equals(mStyle) ? findViewById(R.id.week) : null;
                    String time = getTime(TIME),
                            date = getTime(DATE);
                    int battery = getBattery();
                    if (!time.equals(previousTime)) {
                        timeView.setText(time);
                        previousTime = time;
                    }
                    if (!date.equals(mPreviousDate)) {
                        if (weekView != null) weekView.setText(getTime(WEEK));
                        if (lunarView != null) lunarView.setText(LunarCalender.getLunarString(LunarCalender.getDateArray()));
                        dateView.setText(date);
                        mPreviousDate = date;
                    }
                    if (battery != mPreviousBattery) {
                        setBattery(battery);
                    }
                });
            }
        }, 0, 1000);
    }
    @SuppressLint("SetTextI18n")
    private void setBattery(int battery) {
        if (mStyle.equals(STYLE_PLAYER)) {
            TextView battery_view = findViewById(R.id.battery);
            battery_view.setText(battery+"%");
        }
        else if (mStyle.equals(STYLE_PHONE)) {
            if (mShowAccurateBattery) {
                TextView battery_view = findViewById(R.id.battery);
                battery_view.setText(battery+"%");
            } else {
                if (battery >= 75) mBatteryLevel = 3;
                else if (battery >= 50) mBatteryLevel = 2;
                else if (battery >= 25) mBatteryLevel = 1;
                else mBatteryLevel = 0;
                setBatteryIcons(mBatteryLevel);
            }
        }
        mPreviousBattery = battery;
    }

    private void setBattery() {
        setBattery(getBattery());
    }

    /**
     * Get battery percent 获取电量百分比
     * @return 返回电量百分比
     */
    private int getBattery() {

        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        Intent batteryStatus = registerReceiver(null, filter);

        int defaultValue = -1, level = defaultValue, scale = defaultValue;

        if (batteryStatus != null) {
            level = batteryStatus.getIntExtra(BatteryManager.EXTRA_LEVEL, defaultValue);
            scale = batteryStatus.getIntExtra(BatteryManager.EXTRA_SCALE, defaultValue);
        }

        float batteryPct = level * 100 / (float) scale;
        return (int) batteryPct;
    }

    /**
     * Get connection status manually<br>
     * 手动获取连接状态
     */
    private void getConnectionStatus() {
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        Intent batteryStatus = registerReceiver(null, filter);
        int defaultValue = -1, status = defaultValue;

        if (batteryStatus != null) {
            status = batteryStatus.getIntExtra(BatteryManager.EXTRA_STATUS, defaultValue);
        }
        mCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL;
        setConnectionStatus();
    }

    /**
     * Get connection status from PowerConnectionReceiver<br>
     * 从PowerConnectionReceiver里获取连接状态
     * @param status PowerConnectionReceiver返回的充电状态
     */
    @Override
    public void getConnectionStatus(String status) {
        if (status.equals(Intent.ACTION_POWER_CONNECTED)) {
            mCharging = true;
        } else if (status.equals(Intent.ACTION_POWER_DISCONNECTED)) {
            mCharging = false;
        }
        setConnectionStatus();
    }

    private void setConnectionStatus() {
        if (mStyle.equals(STYLE_PLAYER)) {
            View connection_view = findViewById(R.id.connection);
            if (mCharging) {
                connection_view.setVisibility(View.VISIBLE);
            } else {
                connection_view.setVisibility(View.GONE);
            }

        } else {
            TextView connection_view = findViewById(R.id.connection);
            if (mCharging) {
                if (mShowAccurateBattery) connection_view.setText(R.string.charging);
                else {
                    mBatteryChargingAnimTimer = new Timer();
                    mBatteryChargingAnimTimer.schedule(new TimerTask() {
                        int i = mBatteryLevel;
                        @Override
                        public void run() {
                            if (i < batteryIcons.length - 1) {
                                i += 1;
                            } else {
                                i = mBatteryLevel;
                            }
                            setBatteryIcons(i);
                        }
                    },0,1000);
                }

            } else {
                if (mShowAccurateBattery) connection_view.setText(R.string.not_charging);
                else {
                    if (mBatteryChargingAnimTimer != null) mBatteryChargingAnimTimer.cancel();
                    mBatteryChargingAnimTimer = null;
                    setBatteryIcons(mBatteryLevel);
                }
            }
        }
    }

    private void setBatteryIcons(int level) {
        View main = findViewById(R.id.Main);
        main.post( () -> {
            Drawable overlay;
            try {
                overlay = ContextCompat.getDrawable(this, batteryIcons[level]);
            } catch (IndexOutOfBoundsException e) {
                overlay = null;
            }
            if (overlay != null) {
                int screenWidth = main.getWidth(), margin = 10, scale = (int) (4 / mScale);
                overlay.setBounds(screenWidth - margin - overlay.getIntrinsicWidth() / scale, margin, screenWidth - margin, margin + overlay.getIntrinsicHeight() / scale);
                main.getOverlay().clear();
                main.getOverlay().add(overlay);
            }
        });
    }

    /**
     * Check if user needs to show accurate battery.<br>
     * If so, lunar calendar should be hidden<br>
     * 检查用户是否需要显示精确电量，<br>
     * 如果是，则需隐藏农历显示
     */
    private void batteryAccurate() {
        View statusBarView = findViewById(R.id.statusBar),
                dateView = switch (mStyle) {
                    case STYLE_PLAYER -> findViewById(R.id.week);
                    default -> findViewById(R.id.lunarDate); // case STYLE_PHONE
                };
        SharedPreferences sharedPrefs = PreferenceManager.getDefaultSharedPreferences(this);
        mShowAccurateBattery = sharedPrefs.getBoolean(SubSettingsFragment.PREF_SHOW_ACCURATE_BATTERY, false);
        statusBarView.setVisibility(mShowAccurateBattery? View.VISIBLE : View.INVISIBLE);
        if (mStyle.equals(STYLE_PHONE)) dateView.setVisibility(mShowAccurateBattery? View.INVISIBLE : View.VISIBLE);

    }

    /**
     * <h3>Receiver Register | 接收器动态注册</h3>
     * Implement of dynamically register the PowerConnectionReceiver<br>
     * 为PowerConnectionReceiver实现动态注册
     * @param operation 操作类型，true为注册，false为注销
     */
    private void receiverRegister(boolean operation) {
        IntentFilter ifilter = new IntentFilter();
        ifilter.addAction(Intent.ACTION_POWER_CONNECTED);
        ifilter.addAction(Intent.ACTION_POWER_DISCONNECTED);
        if (operation) {
            if (! mReceiverRegistered) {
                registerReceiver(mReceiver, ifilter);
                mReceiver.setStat(this);
                mReceiverRegistered = true;
                Log.d(TAG, "Receiver registered!");
            } else Log.w(TAG, "Receiver has already registered!");
        } else {
            if (mReceiverRegistered) {
                unregisterReceiver(mReceiver);
                mReceiverRegistered = false;
                Log.d(TAG, "Receiver unregistered!");
            } else Log.w(TAG, "Receiver was not registered yet!");
        }
    }

    /**
     * <h3>Power key receiver | 红键广播接收器注册</h3>
     * 动态注册 "android.powerkey.short-press"（TCL 短按红键/电源键后由系统发出的广播）
     * @param operation true 注册，false 注销
     */
    private void registerPowerKeyReceiver(boolean operation) {
        if (operation) {
            if (!mPowerKeyReceiverRegistered) {
                IntentFilter filter = new IntentFilter(ACTION_POWER_KEY_SHORT_PRESS);
                // 系统（uid 1000）发出的广播，Target 33+ 需要显式指定导出标记
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                    registerReceiver(mPowerKeyReceiver, filter, Context.RECEIVER_EXPORTED);
                else registerReceiver(mPowerKeyReceiver, filter);
                mPowerKeyReceiverRegistered = true;
                Log.d(TAG, "power key receiver registered");
            }
        } else {
            if (mPowerKeyReceiverRegistered) {
                try {
                    unregisterReceiver(mPowerKeyReceiver);
                } catch (Throwable t) {
                    Log.w(TAG, "unregister power key receiver failed", t);
                }
                mPowerKeyReceiverRegistered = false;
                Log.d(TAG, "power key receiver unregistered");
            }
        }
    }

    /**
     * <h3>Red key single press | 红键单击</h3>
     * - 非主屏幕（子页面、九宫格菜单、音量页、真实设置页）：回到主屏幕（不锁屏）<br>
     * - 主屏幕：按下红键锁屏（受“红键单击锁屏”开关控制）<br>
     * - 已锁定：只弹解锁提示，不重复锁屏
     */
    private void onPowerKeyShortPress() {
        if (mPreviewMode || !STYLE_PHONE.equals(mStyle)) return;
        // 解锁提示 / 已解锁弹窗显示期间吞掉红键（不重复弹窗、不锁屏）
        if (isPromptDialogShowing()) return;
        long nowHandled = android.os.SystemClock.elapsedRealtime();
        if (mLastRedKeyHandledAt != 0L && nowHandled - mLastRedKeyHandledAt < 350L) {
            Log.d(TAG, "power key short press: duplicate broadcast ignored");
            return;
        }
        mLastRedKeyHandledAt = nowHandled;
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        boolean interactive = pm == null || pm.isInteractive();
        String top = ApplicationHelper.topActivity == null ? "" : ApplicationHelper.topActivity;
        Log.d(TAG, "power key short press: interactive=" + interactive + ", top=" + top
                + ", lastFake=" + ApplicationHelper.lastFakeActivity);
        boolean mainTop = top.contains(MainActivity.class.getSimpleName());
        boolean subTop = top.contains(SubActivity.class.getSimpleName());
        boolean volumeTop = top.contains("VolumeActivity");
        boolean settingsTop = top.contains("SettingsActivity");
        // 熄屏瞬间或 TCL 短按红键尝试跳系统桌面会让本应用 onPause、topActivity 被清空：
        // 只要刚刚（1.5 秒内）还在伪装页面，就用 lastFakeActivity 兜底继续分流（无论屏幕是否已灭）。
        if (!(mainTop || subTop || volumeTop || settingsTop)) {
            long sincePause = ApplicationHelper.lastFakePauseElapsed == 0L ? Long.MAX_VALUE
                    : android.os.SystemClock.elapsedRealtime() - ApplicationHelper.lastFakePauseElapsed;
            String lastFake = ApplicationHelper.lastFakeActivity == null ? "" : ApplicationHelper.lastFakeActivity;
            boolean recentlyInFake = top.isEmpty() && sincePause <= 1500L && !lastFake.isEmpty();
            if (recentlyInFake) {
                top = lastFake;
                mainTop = top.contains(MainActivity.class.getSimpleName());
                subTop = top.contains(SubActivity.class.getSimpleName());
                volumeTop = top.contains("VolumeActivity");
                settingsTop = top.contains("SettingsActivity");
                Log.d(TAG, "power key short press: top cleared by system, fallback to " + top);
            }
        }
        if (!(mainTop || subTop || volumeTop || settingsTop)) {
            Log.d(TAG, "power key short press: not in our UI, ignored");
            return;
        }
        if (!interactive) {
            // 系统 keyguard showing=true 时 TCL 会先熄屏再发红键广播：
            // 非主屏（子页面/音量页）或九宫格打开时，立即点亮并回解锁主屏；
            // 主屏幕则保持熄屏（红键锁屏），等亮屏时 onScreenOn 进入锁定态。
            boolean wasSub = subTop || volumeTop;
            boolean wasMenu = mMenuShowingAtScreenOff || isMenuShowing();
            if (wasSub || wasMenu) {
                Log.d(TAG, "red key while screen off in non-home -> wake screen and go home unlocked");
                handleRedKeyGoHome();
            } else {
                mRedKeyHomeGuardUntil = 0L;
                Log.d(TAG, "red key while screen off on home -> remain locked (screen off)");
            }
            return;
        }
        boolean mainActuallyForeground = ApplicationHelper.topActivity != null
                && ApplicationHelper.topActivity.contains(MainActivity.class.getSimpleName());
        if (mLocked && (mainTop || subTop)) {
            // 解锁提示态（刚亮屏未解锁 / 解锁弹窗显示中）：红键不锁屏，只弹解锁提示
            Log.d(TAG, "power key short press: locked state, do not lock again");
            if (!mainActuallyForeground) goHomeUnlocked();
            showUnlockHintDialog();
            return;
        }
        if (!mainTop) {
            // 非主屏幕：红键回主屏幕（不锁屏），同时进入保护窗防止 TCL 延迟熄屏把屏关掉
            Log.d(TAG, "power key short press on non-home -> go home: " + top);
            handleRedKeyGoHome();
            return;
        }
        if (isMenuShowing()) {
            // 九宫格菜单属于非主屏：收起菜单回主屏幕；同样加保护窗避免系统延迟熄屏
            Log.d(TAG, "power key short press with menu open -> close menu to home");
            handleRedKeyGoHome();
            return;
        }
        // 红键单击锁屏开关（设置 → 功能开关）
        if (!PreferenceManager.getDefaultSharedPreferences(this)
                .getBoolean(SubSettingsFragment.PREF_REDKEY_LOCK, true)) return;
        Log.d(TAG, "power key short press on home -> lock screen");
        lockFakeUi();
    }

    /** 红键“非主屏回主屏”：进入 1.8 秒保护窗，持亮屏锁并回解锁主屏；期间晚到的熄屏/亮屏事件不再套锁 */
    private void handleRedKeyGoHome() {
        long now = android.os.SystemClock.elapsedRealtime();
        mRedKeyHomeGuardUntil = now + 1800L;
        mMenuShowingAtScreenOff = false;
        mScreenOffHandler.removeCallbacks(mScreenOffPendingTask);
        mLocked = false;
        wakeScreenForRedKeyHome();
        goHomeUnlocked();
    }

    /** 红键“非主屏回主屏”被系统先熄屏时，用带 ACQUIRE_CAUSES_WAKEUP 的亮屏锁立刻点亮屏幕 */
    private void wakeScreenForRedKeyHome() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm == null) return;
            PowerManager.WakeLock wl = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                            | PowerManager.ACQUIRE_CAUSES_WAKEUP
                            | PowerManager.ON_AFTER_RELEASE,
                    "fakelauncher:redkeyhome");
            wl.setReferenceCounted(false);
            wl.acquire(1200L);
            Log.d(TAG, "wakeScreenForRedKeyHome: wake lock acquired");
        } catch (Throwable t) {
            Log.w(TAG, "wakeScreenForRedKeyHome failed", t);
        }
    }

    /** 从任意非主屏页面回到伪装主屏幕（不锁屏、无动画） */
    private void goHomeUnlocked() {
        hideMenuOverlay();
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        overridePendingTransition(0, 0);
        Log.d(TAG, "goHomeUnlocked");
    }

    /**
     * 主动锁屏（红键 / 长按 #）：如果当前在子页面（拨号、菜单等），
     * 先切回主界面并进入锁定态，然后再熄屏 —— 这样亮屏时直接就是主界面，不会闪一下子页面。
     * （不能等 ACTION_SCREEN_OFF 广播：熄屏后进程会被系统冻结，广播回调要等亮屏才执行）
     */
    private void lockFakeUi() {
        // 用户明确在主屏/长按#锁屏：取消红键回主屏保护窗，亮屏时必须进入锁定态
        mRedKeyHomeGuardUntil = 0L;
        String top = ApplicationHelper.topActivity;
        if (top != null && top.contains(SubActivity.class.getSimpleName())) {
            Intent intent = new Intent(this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            intent.putExtra(EXTRA_FORCE_LOCK, true);
            startActivity(intent);
            overridePendingTransition(0, 0);
            Log.d(TAG, "lock: back to main screen (locked) first");
        }
        LockHelper.lockScreen(this);
    }

    /**
     * 锁定状态下显示解锁提示弹窗（和按任意键弹出的“长按 * 键解锁”一致）
     */
    private void showUnlockHintDialog() {
        // 锁定态下红键不重复锁屏，只弹“长按 * 键解锁”提示（不可聚焦，按键仍由 handleLockedKey 处理）
        if (mUnlockLongPressed) return;
        showUnlockDialog(R.string.dialog_long_press_star_unlock);
    }

    /**
     * <h3>Key counter | 按键计数器</h3>
     * Expected key operation: up, up, down, down, left, right, left, right<br>
     * 预计的按键操作：上上下下左右左右
     *
     * @param keycode 键值
     */
    private void counter(int keycode) {
        if (! UIHelper.checkExitMethod(this, UIHelper.EXIT_METHOD_DPAD)) return;
        if (mKeyCount < 0 || mKeyCount > mKeyAction.length - 1) mKeyCount = 0;

        if (keycode != mKeyAction[mKeyCount]) mKeyCount = 0;
        else if (mKeyCount < mKeyAction.length - 1) mKeyCount++;
        else if (mKeyCount == mKeyAction.length - 1) {
            mKeyCount = 0;
            exit();
        }
        Log.d(TAG,"counter(): validKeyCount="+ mKeyCount);
    }

    /**
     * 屏幕固定（锁任务白名单）：按真实设置开关启用或清除。
     * 只改 DevicePolicyManager 的锁任务白名单，不动系统锁屏。
     */
    public static boolean applyScreenPinningPolicy(Context context, boolean enable) {
        try {
            int type = PrivilegeProvider.checkDeviceAdmin(context);
            if (type == PrivilegeProvider.DEACTIVATED) return !enable;
            DevicePolicyManager dpm = type == PrivilegeProvider.DHIZUKU
                    ? PrivilegeProvider.binderWrapperDevicePolicyManager(context)
                    : (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
            if (dpm == null) return !enable;
            ComponentName receiver = type == PrivilegeProvider.DHIZUKU
                    ? Dhizuku.getOwnerComponent()
                    : new ComponentName(context, DeviceAdminReceiver.class);
            dpm.setLockTaskPackages(receiver, enable
                    ? new String[]{context.getPackageName(), "com.android.server.telecom", "com.android.dialer"}
                    : new String[0]);
            Log.d(TAG, "screen pinning policy -> " + enable);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "applyScreenPinningPolicy failed", t);
            return false;
        }
    }

    /**
     * 系统锁屏开关：仅 Dhizuku / 设备所有者可禁用/恢复系统 keyguard。
     */
    public static boolean applyKeyguardPolicy(Context context, boolean disableKeyguard) {
        try {
            int type = PrivilegeProvider.checkDeviceAdmin(context);
            if (type != PrivilegeProvider.DHIZUKU && type != PrivilegeProvider.DEVICE_OWNER) {
                return !disableKeyguard;
            }
            DevicePolicyManager dpm = type == PrivilegeProvider.DHIZUKU
                    ? PrivilegeProvider.binderWrapperDevicePolicyManager(context)
                    : (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
            if (dpm == null) return !disableKeyguard;
            ComponentName receiver = type == PrivilegeProvider.DHIZUKU
                    ? Dhizuku.getOwnerComponent()
                    : new ComponentName(context, DeviceAdminReceiver.class);
            dpm.setKeyguardDisabled(receiver, disableKeyguard);
            Log.d(TAG, "keyguard policy disabled=" + disableKeyguard);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "applyKeyguardPolicy failed", t);
            return false;
        }
    }

    /**
     * Trigger screen pinning<br>
     * 启用屏幕固定
     * @param activity 应用Activity对象
     * @param id 当前TaskId（-1为关闭屏幕固定）
     */
    public void setLockApp(Activity activity, int id) {
        // 新方案，用ContentProvider存储taskId，无需操作Settings数据库
        if (isXposedModuleActivated()) {
            Log.d(TAG, "Xposed module enabled, putting taskId into ContentProvider");
            ContentProvider.setTaskId(activity, id);
            return;
        }
        if (id == -1) {
            new Thread(() -> {
                try {
                    activity.stopLockTask();
                } catch (Throwable t) {
                    Log.w(TAG, "stopLockTask failed", t);
                }
            }).start();
            return;
        }
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(this);
        boolean pinEnabled = sp.getBoolean(SubSettingsFragment.PREF_SCREEN_PINNING, true);
        boolean keyguardDisabled = sp.getBoolean(SubSettingsFragment.PREF_DISABLE_KEYGUARD, true);
        new Thread(() -> {
            applyScreenPinningPolicy(this, pinEnabled);
            applyKeyguardPolicy(this, keyguardDisabled);
            try {
                if (pinEnabled) {
                    activity.startLockTask();
                } else {
                    activity.stopLockTask();
                }
            } catch (Throwable t) {
                Log.w(TAG, "lock task toggle failed, pinEnabled=" + pinEnabled, t);
            }
        }).start();
    }

    /**
     * Read TaskId from settings database to confirm if pin mode is triggered<br>
     * 读取设置数据库中的TaskId以确定屏幕固定状态
     */
    public static int getLockApp(Context context) {
        return ContentProvider.getTaskId(context);
    }

}