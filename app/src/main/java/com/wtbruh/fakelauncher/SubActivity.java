package com.wtbruh.fakelauncher;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.preference.PreferenceManager;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.wtbruh.fakelauncher.ui.fragment.phone.MenuFragment;
import com.wtbruh.fakelauncher.ui.fragment.BaseFragment;
import com.wtbruh.fakelauncher.ui.BaseAppCompatActivity;
import com.wtbruh.fakelauncher.ui.fragment.phone.OptionMenuFragment;
import com.wtbruh.fakelauncher.ui.fragment.settings.SubSettingsFragment;
import com.wtbruh.fakelauncher.utils.LockHelper;
import com.wtbruh.fakelauncher.utils.UIHelper;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * <h3>SubActivity</h3>
 * <h5>子界面Activity，管理子界面的Fragment</h5>
 * 可用intent传入字符串数组参数，第一个为Fragment名，后面的是想给Fragment传递的参数，
 * 具体接受哪些参数需要看对应Fragment的代码配置
 */

public class SubActivity extends BaseAppCompatActivity {

    public final static int
            LEFT_BUTTON = R.id.leftButton,
            CENTER_BUTTON = R.id.centerButton,
            RIGHT_BUTTON = R.id.rightButton;

    private long lastTriggerTime = 0;

    private long lastOptionMenuCloseTime = 0;
    private long launchGuardUntil = 0;
    private boolean optionFooterSaved = false;
    private CharSequence savedLeftText, savedCenterText, savedRightText;
    private int savedLeftVis, savedCenterVis, savedRightVis;

    private final static String TAG = SubActivity.class.getSimpleName();

    private Fragment mCurrentFragment;

    private android.content.res.Resources mScaledResources;

    /**
     * 接管 Resources：把 fontSizeScale（main_ui_height_scale，默认 1.5）注入 Configuration.fontScale，
     * 让伪装子界面所有 sp 字号都按用户设置的控件缩放比例放大（AppCompat 会覆盖 attachBaseContext 的配置，故走这里）
     */
    @Override
    public android.content.res.Resources getResources() {
        float s = 1.5f;
        try {
            s = PreferenceManager.getDefaultSharedPreferences(requireAppContext())
                    .getInt(SubSettingsFragment.PREF_MAIN_UI_HEIGHT_SCALE, 15) / 10f;
        } catch (Throwable ignored) { }
        if (s <= 0.5f || Math.abs(s - 1f) < 0.01f) return super.getResources();
        try {
            if (mScaledResources == null) {
                android.content.res.Resources base = super.getResources();
                android.content.res.Configuration cfg = new android.content.res.Configuration(base.getConfiguration());
                // 关键：显式带上原 densityDpi，否则 createConfigurationContext 会把 density 算成 0.6375，
                // 字号反而变成 0.956 倍（几乎没放大）
                cfg.densityDpi = base.getDisplayMetrics().densityDpi;
                // 机器基础 density 只有 0.6375（102dpi），直接设 fontScale=s 只放大到 22px 不明显；
                // 这里换算成 fontScale = s / density，使「1.5 倍」= 23sp 实际约 34.5px
                cfg.fontScale = s / base.getDisplayMetrics().density;
                mScaledResources = createConfigurationContext(cfg).getResources();
            }
                        return mScaledResources;
        } catch (Throwable t) {
            return super.getResources();
        }
    }

    private android.content.Context requireAppContext() {
        android.content.Context c = getApplicationContext();
        if (c == null) throw new IllegalStateException("app context not ready");
        return c;
    }
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 从主菜单覆盖层打开功能页时，吞掉启动瞬间残留的确认键，防止直接拨号/误触
        if (getIntent() != null && getIntent().getBooleanExtra("fromOverlay", false)) {
            launchGuardUntil = System.currentTimeMillis() + 600;
        }
        // 双保险：窗口动画全部置空，打开 3×3 菜单不再有系统缩放动画
        getWindow().setWindowAnimations(R.style.NoWindowAnimation);
        hideSystemBars();
        setContentView(R.layout.activity_fragment);
        if (savedInstanceState == null) {
            init();
            if (mCurrentFragment == null) mCurrentFragment = MenuFragment.newInstance();
            getSupportFragmentManager().beginTransaction()
                    .add(R.id.container, mCurrentFragment)
                    .commitNow();
        }
        updateTitleBar();
    }

    /**
     * 刷新顶部标题栏（功能机风格）：当前页面有标题则显示，没有就隐藏
     */
    public void updateTitleBar() {
        View bar = findViewById(R.id.titleBar);
        TextView tv = findViewById(R.id.titleText);
        TextView countTv = findViewById(R.id.titleCount);
        if (bar == null || tv == null) return;
        CharSequence title = null;
        CharSequence count = null;
        if (mCurrentFragment instanceof BaseFragment) {
            title = ((BaseFragment) mCurrentFragment).getPageTitle();
            count = ((BaseFragment) mCurrentFragment).getPageCount();
        }
        if (title == null || title.length() == 0) {
            bar.setVisibility(View.GONE);
        } else {
            bar.setVisibility(View.VISIBLE);
            tv.setText(title);
            if (countTv != null) {
                if (count != null && count.length() > 0) {
                    countTv.setText(count);
                    countTv.setVisibility(View.VISIBLE);
                } else {
                    countTv.setVisibility(View.GONE);
                }
            }
        }
    }

    /**
     * SubActivity 初始化
     */
    private void init() {
        // 自动调整大小
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(this);
        float scale = (float) sp.getInt(SubSettingsFragment.PREF_MAIN_UI_HEIGHT_SCALE, 15) / 10;
        if (scale > 0 && scale != 1.0) {
            View view = findViewById(R.id.actionBar);
            // 首次布局前同步放大软键栏高度，避免先画正常高度再跳大造成打开抖动
            UIHelper.prescaleViewHeight(scale, view);
        }
        // 设置状态栏颜色为黑色
        getWindow().setStatusBarColor(Color.BLACK);
        // 设置底部状态栏为默认状态
        setFooterBar(BaseFragment.L_DEFAULT, BaseFragment.R_DEFAULT);
        // 获取附加数据
        Intent intent = getIntent();
        String[] args = intent.getStringArrayExtra("args");
        // 通过反射找到对应Fragment
        String fragmentName;
        Class<?> fragmentClass = null;
        if (args != null && ! (fragmentName = args[0]).isEmpty()) {
            try {
                fragmentClass = Class.forName(fragmentName);
                if (Fragment.class.isAssignableFrom(fragmentClass)) {
                    // 只有带额外参数（args.length > 1）才走 newInstance(String[])，
                    // 否则直接无参构造；避免 DialerFragment.newInstance(String[]) 取 params[1] 越界后被吞掉
                    if (args.length > 1) {
                        try {
                            Method newInstance = fragmentClass.getMethod("newInstance", String[].class);
                            newInstance.setAccessible(true);
                            mCurrentFragment = (Fragment) newInstance.invoke(fragmentClass, (Object) args);
                        } catch (NoSuchMethodException e) {
                            Log.d(TAG, "No newInstance(String[]) on " + fragmentClass.getSimpleName() + ", use no-arg ctor");
                        }
                    }
                    if (mCurrentFragment == null) {
                        try {
                            java.lang.reflect.Constructor<?> ctor = fragmentClass.getDeclaredConstructor();
                            ctor.setAccessible(true);
                            mCurrentFragment = (Fragment) ctor.newInstance();
                        } catch (Exception e) {
                            Log.e(TAG, "Create fragment failed: " + fragmentName + " " + e);
                        }
                    }
                }
            } catch (ClassNotFoundException e) {
                Log.e(TAG, "Got a non-existent class: "+e);
            } catch (Exception e) {
                Log.e(TAG, "Got error: "+e);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemBars();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    /**
     * No touch event | 禁用触控
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        return true;
    }

    /**
     * 绿键（KEYCODE_CALL）在伪装界面内绝不能漏给系统：
     * 以前计算器/设置/新建联系人/写短信等页面不处理绿键，事件落到系统后会被
     * TCL 系统电话接管，跳出 com.android.dialer 的原生拨号/通话界面（可触屏，直接穿帮）。
     * 这里统一截住：按下直接吞掉，抬起只交给当前伪装 Fragment 处理（有号码的页面自己弹假拨打框），
     * 任何页面都不再调用 super，确保系统永远收不到绿键。
     */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        // 假通话界面显示期间，按键只能由通话弹窗自己处理（挂断/免提），绝不能落到 Activity 触发锁屏或其它操作
        if (com.wtbruh.fakelauncher.ui.widget.FeatureCallDialog.isShowing()) {
            return true;
        }
        if (event.getKeyCode() == KeyEvent.KEYCODE_CALL) {
            if (event.getAction() == KeyEvent.ACTION_UP
                    && mCurrentFragment instanceof BaseFragment) {
                ((BaseFragment) mCurrentFragment).onKeyUp(event.getKeyCode(), event);
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    /**
     * Built-in lock screen key: single press the red (end call) key to turn off the screen
     * 内置锁屏键：单击红键（挂机键）熄屏（所有子页面通用）
     */
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (com.wtbruh.fakelauncher.ui.widget.FeatureCallDialog.isShowing()) return true;
        if (keyCode == KeyEvent.KEYCODE_ENDCALL && event.getRepeatCount() == 0) {
            // 红键在非主屏幕：回到伪装主屏幕（不锁屏）
            Intent intent = new Intent(this, com.wtbruh.fakelauncher.MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(intent);
            overridePendingTransition(0, 0);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void finish() {
        super.finish();
        // 关闭子界面时禁用系统默认的缩放关闭动画
        overridePendingTransition(0, 0);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (com.wtbruh.fakelauncher.ui.widget.FeatureCallDialog.isShowing()) return true;
        // Red key is handled in onKeyDown, consume its key up
        // 红键在 onKeyDown 已处理，吞掉抬起事件
        if (keyCode == KeyEvent.KEYCODE_ENDCALL) return true;
        long now = System.currentTimeMillis();
        if (!(mCurrentFragment instanceof OptionMenuFragment)) {
            // 从主菜单刚进入功能页的瞬间：只拦确认类按键，防止启动键穿透到底层触发拨号
            if (now < launchGuardUntil && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_CALL)) {
                return true;
            }
            // 关闭选项页后的短暂窗口：吞掉所有残留按键，严禁确认键穿透到下层页面
            if (now - lastOptionMenuCloseTime < 300) return true;
        }
        if (UIHelper.debounce(lastTriggerTime, 50)) return true;
        lastTriggerTime = System.currentTimeMillis();
        if (mCurrentFragment instanceof BaseFragment
                && ((BaseFragment) mCurrentFragment).onKeyUp(keyCode, event)) return true;
        return super.onKeyUp(keyCode, event);
    }

    /**
     * 处理fragment的退出，再处理activity的退出
     */
    @Override
    public void onBackPressed() {
        // 选项浮层打开时，系统返回键只关闭浮层，不能把下层短信/联系人页面一起弹栈
        if (mCurrentFragment instanceof OptionMenuFragment) {
            closeOptionMenu();
            return;
        }
        FragmentManager fm = getSupportFragmentManager();
        if (fm.getBackStackEntryCount() <= 0) {
            // 从主界面覆盖层菜单进入的功能页：按返回直接退出子界面，并通知主界面
            // 重新显示同一套纯 3×3 覆盖层菜单（硬切、无标题栏、无底部软键）
            if (getIntent().getBooleanExtra("fromOverlay", false)
                    && !(mCurrentFragment instanceof MenuFragment)) {
                Intent data = new Intent();
                data.putExtra("showMenu", true);
                setResult(RESULT_OK, data);
                finish();
                overridePendingTransition(0, 0);
                return;
            }
            Log.d(TAG, "do back action");
            super.onBackPressed();
        }
        else {
            fm.popBackStackImmediate();
            mCurrentFragment = fm.findFragmentById(R.id.container);
            if (mCurrentFragment instanceof OptionMenuFragment) {
                mCurrentFragment = fm.findFragmentById(R.id.container);
            }
        }
        updateTitleBar();
    }

    /**
     * Fragment 启动封装
     * @param fragment Fragment对象
     */
    public void fragmentStarter(Fragment fragment) {
        FragmentTransaction ft = getSupportFragmentManager().beginTransaction();
        ft.replace(R.id.container, fragment);
        ft.addToBackStack(null);
        ft.commit();
        mCurrentFragment = fragment;
        // Fragment 要等事务执行后才 attach，post 到容器上再刷新标题栏，避免 getString 时未附加崩溃
        View container = findViewById(R.id.container);
        if (container != null) container.post(this::updateTitleBar);
    }

    public void showOptionMenu(String[] strings, OptionMenuFragment.onKeyUpListener listener) {
        List<String> data = new ArrayList<>(Arrays.asList(strings));
        showOptionMenu(data, listener);
    }

    public void showOptionMenu(List<String> items, OptionMenuFragment.onKeyUpListener listener) {
        OptionMenuFragment f = new OptionMenuFragment(items, listener);
        // 沿用当前页面框架：保留现有标题栏/软键栏，仅把选项列表铺满内容区（黑底蓝高亮）
        View titleBar = findViewById(R.id.titleBar);
        if (titleBar != null) titleBar.setVisibility(View.VISIBLE);
        TextView titleText = findViewById(R.id.titleText);
        if (titleText != null) titleText.setText("选项");
        TextView titleCount = findViewById(R.id.titleCount);
        if (titleCount != null) titleCount.setVisibility(View.GONE);
        saveFooterForOptionMenu();
        applyOptionMenuFooter();
        View optionMenu = findViewById(R.id.optionMenu);
        if (optionMenu != null) {
            ViewGroup.LayoutParams lp = optionMenu.getLayoutParams();
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            if (lp instanceof android.widget.FrameLayout.LayoutParams) {
                ((android.widget.FrameLayout.LayoutParams) lp).gravity =
                        android.view.Gravity.TOP | android.view.Gravity.START;
            }
            optionMenu.setLayoutParams(lp);
            optionMenu.setVisibility(View.VISIBLE);
        }
        FragmentTransaction ft = getSupportFragmentManager().beginTransaction();
        ft.replace(R.id.optionMenu, f);
        ft.commit();
        mCurrentFragment = f;
    }

    private void saveFooterForOptionMenu() {
        if (optionFooterSaved) return;
        TextView left = findViewById(LEFT_BUTTON);
        TextView center = findViewById(CENTER_BUTTON);
        TextView right = findViewById(RIGHT_BUTTON);
        if (left == null || center == null || right == null) return;
        savedLeftText = left.getText();
        savedCenterText = center.getText();
        savedRightText = right.getText();
        savedLeftVis = left.getVisibility();
        savedCenterVis = center.getVisibility();
        savedRightVis = right.getVisibility();
        optionFooterSaved = true;
    }

    private void applyOptionMenuFooter() {
        TextView left = findViewById(LEFT_BUTTON);
        TextView center = findViewById(CENTER_BUTTON);
        TextView right = findViewById(RIGHT_BUTTON);
        if (left != null) {
            left.setText("确定");
            left.setVisibility(View.VISIBLE);
        }
        if (center != null) center.setVisibility(View.INVISIBLE);
        if (right != null) {
            right.setText("返回");
            right.setVisibility(View.VISIBLE);
        }
    }

    private void restoreFooterAfterOptionMenu() {
        if (!optionFooterSaved) return;
        TextView left = findViewById(LEFT_BUTTON);
        TextView center = findViewById(CENTER_BUTTON);
        TextView right = findViewById(RIGHT_BUTTON);
        if (left != null) {
            left.setText(savedLeftText);
            left.setVisibility(savedLeftVis);
        }
        if (center != null) {
            center.setText(savedCenterText);
            center.setVisibility(savedCenterVis);
        }
        if (right != null) {
            right.setText(savedRightText);
            right.setVisibility(savedRightVis);
        }
        optionFooterSaved = false;
    }

    public void closeOptionMenu() {
        if (mCurrentFragment instanceof OptionMenuFragment) {
            FragmentManager fm = getSupportFragmentManager();
            FragmentTransaction ft = fm.beginTransaction();
            ft.remove(mCurrentFragment);
            ft.commit();
            mCurrentFragment = fm.findFragmentById(R.id.container);
            lastOptionMenuCloseTime = System.currentTimeMillis();
            restoreFooterAfterOptionMenu();
            updateTitleBar();
        }
    }

    /**
     * Footer customization<br>
     * 界面底部自定义
     * @param texts 按键提示语
     */
    public void setFooterBar(String[]... texts) {
        TextView view;
        boolean showCenterButton = false;
        for (String[] text : texts) {
            // 先判断是给哪个键设置的
            view = switch (text[0]) {
                case BaseFragment.LEFT_BTN -> findViewById(LEFT_BUTTON);
                case BaseFragment.RIGHT_BTN -> findViewById(RIGHT_BUTTON);
                case BaseFragment.CENTER_BTN -> findViewById(CENTER_BUTTON);
                default -> null;
            };
            if (view == null) return;
            // Check if center button need to show. If showCenterButton is already true, don't do duplicate check
            // 检查中键是否需要显示。如果showCenterButton在先前的循环中已被设置为true则不要重复检查
            if (!showCenterButton) showCenterButton = BaseFragment.CENTER_BTN.equals(text[0]);
            // 获取资源id | get resource id
            int resId = Integer.parseInt(text[1]);
            if (resId == -1) view.setVisibility(TextView.INVISIBLE);
            else {
                view.setText(resId);
                view.setVisibility(TextView.VISIBLE);
            }
        }
        view = findViewById(CENTER_BUTTON);
        if (!showCenterButton) {
            view.setVisibility(TextView.INVISIBLE);
        }
    }

    /** 保存底部左右软键当前文案（null 表示不可见），供确认弹窗临时替换后原样恢复 */
    public CharSequence[] saveFooterBar() {
        TextView left = findViewById(LEFT_BUTTON);
        TextView right = findViewById(RIGHT_BUTTON);
        return new CharSequence[]{
                left.getVisibility() == View.VISIBLE ? left.getText() : null,
                right.getVisibility() == View.VISIBLE ? right.getText() : null
        };
    }

    /** 确认弹窗显示期间把底部左右软键换成“确认 / 返回” */
    public void setConfirmFooterBar(CharSequence leftText, CharSequence rightText) {
        TextView left = findViewById(LEFT_BUTTON);
        TextView right = findViewById(RIGHT_BUTTON);
        left.setText(leftText);
        left.setVisibility(View.VISIBLE);
        right.setText(rightText);
        right.setVisibility(View.VISIBLE);
    }

    private int confirmFooterDepth = 0;
    private CharSequence[] confirmFooterSaved = null;

    /** 进入一层确认弹窗：只在最外层保存原软键，嵌套二级确认期间保持“确认/返回”不被中途还原 */
    public void beginConfirmFooter(CharSequence leftText, CharSequence rightText) {
        if (confirmFooterDepth == 0) {
            confirmFooterSaved = saveFooterBar();
        }
        confirmFooterDepth++;
        setConfirmFooterBar(leftText, rightText);
    }

    /** 退出一层确认弹窗：全部确认层都关闭后才恢复原软键 */
    public void endConfirmFooter() {
        if (confirmFooterDepth <= 0) return;
        confirmFooterDepth--;
        if (confirmFooterDepth == 0) {
            restoreFooterBar(confirmFooterSaved);
            confirmFooterSaved = null;
        }
    }

    /** 恢复确认弹窗弹出前的底部左右软键文案与可见性 */
    public void restoreFooterBar(CharSequence[] saved) {
        if (saved == null || saved.length < 2) return;
        TextView left = findViewById(LEFT_BUTTON);
        TextView right = findViewById(RIGHT_BUTTON);
        if (saved[0] == null) {
            left.setVisibility(View.INVISIBLE);
        } else {
            left.setText(saved[0]);
            left.setVisibility(View.VISIBLE);
        }
        if (saved[1] == null) {
            right.setVisibility(View.INVISIBLE);
        } else {
            right.setText(saved[1]);
            right.setVisibility(View.VISIBLE);
        }
    }

}