package com.wtbruh.fakelauncher.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.preference.PreferenceManager;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.ui.fragment.settings.SubSettingsFragment;

/**
 * 功能机风格音量界面：
 * - 所有 Activity 的音量键在 BaseAppCompatActivity.dispatchKeyEvent 被拦截后打开这里，
 *   系统音量面板永远不会出现；
 * - 按音量上/下键实时调整媒体音量，分段音量条 + 档位数字同步刷新；
 * - 约 1.8 秒无操作自动返回，确定/返回键立即返回（硬切无动画）。
 */
public class VolumeActivity extends BaseAppCompatActivity {

    // 跟随原生安卓媒体音量档位（本机通常 0~15），不再强行固定十格
    private static final int AUTO_DISMISS_MS = 1800;
    /** 从其它页面按音量键打开本页时，把首次按键传进来，保证“按一下立刻动一档” */
    public static final String EXTRA_VOLUME_KEY = "volume_key";
    /** 当前系统媒体音量索引，与原生 AudioManager 保持同一套档位 */
    private int mLevel = 0;
    /** 记录静音前的一档音量（仅用于内部参考，取消静音时按音量上键即可） */
    private int mLastNonZeroVolume = -1;

    private AudioManager mAudioManager;
    private LinearLayout bar;
    private ImageView icon;
    private TextView text;
    private TextView percentView;
    private final int AUDIO_STREAM_TYPE = AudioManager.STREAM_MUSIC;
    private int mMaxVol = 1;
    private int mVolume = 0;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mAutoDismiss = this::finishVolume;

    private Resources mScaledResources;

    /**
     * 与 MainActivity / SubActivity 共用同一套字号缩放（1sp = 1.5px），
     * 保证音量界面的字号和其它功能机页面一致。
     */
    @Override
    public Resources getResources() {
        float s;
        try {
            s = PreferenceManager.getDefaultSharedPreferences(getApplicationContext())
                    .getInt(SubSettingsFragment.PREF_MAIN_UI_HEIGHT_SCALE, 15) / 10f;
        } catch (Throwable t) {
            s = 1.5f;
        }
        if (s <= 0.5f || Math.abs(s - 1f) < 0.01f) return super.getResources();
        try {
            if (mScaledResources == null) {
                Resources base = super.getResources();
                Configuration cfg = new Configuration(base.getConfiguration());
                cfg.densityDpi = base.getDisplayMetrics().densityDpi;
                cfg.fontScale = s / base.getDisplayMetrics().density;
                mScaledResources = createConfigurationContext(cfg).getResources();
            }
            return mScaledResources;
        } catch (Throwable t) {
            return super.getResources();
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        hideSystemBars();
        setContentView(R.layout.activity_volume);
        // 底部软键栏与其它功能页一致：首次布局前放大，避免打开时抖一下
        float scale = PreferenceManager.getDefaultSharedPreferences(this)
                .getInt(SubSettingsFragment.PREF_MAIN_UI_HEIGHT_SCALE, 15) / 10f;
        if (scale > 0 && scale != 1.0f) {
            com.wtbruh.fakelauncher.utils.UIHelper.prescaleViewHeight(scale,
                    findViewById(R.id.volume_ActionBar));
        }
        init();
        // 首次按键（从主界面/子页按音量键唤起）直接计入档位，一次一格
        applyKeyFromIntent(getIntent());
        findViewById(R.id.volume_leftButton).setOnClickListener(v -> finishVolume());
        findViewById(R.id.volume_rightButton).setOnClickListener(v -> finishVolume());
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        applyKeyFromIntent(intent);
        updateVolumeUi();
        scheduleAutoDismiss();
    }

    private void applyKeyFromIntent(android.content.Intent intent) {
        if (intent == null) return;
        int key = intent.getIntExtra(EXTRA_VOLUME_KEY, 0);
        if (key == KeyEvent.KEYCODE_VOLUME_UP || key == KeyEvent.KEYCODE_VOLUME_DOWN) {
            handleVolumeKey(key);
            intent.removeExtra(EXTRA_VOLUME_KEY);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemBars();
        updateVolumeUi();
        scheduleAutoDismiss();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    @Override
    protected void onPause() {
        mHandler.removeCallbacks(mAutoDismiss);
        super.onPause();
        overridePendingTransition(0, 0);
    }

    /**
     * 初始化音频与界面控件
     */
    private void init() {
        mAudioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        bar = findViewById(R.id.volumeBar);
        icon = findViewById(R.id.volume_logo);
        text = findViewById(R.id.volumeLevel);
        percentView = findViewById(R.id.volumePercent);
        if (mAudioManager != null) {
            mMaxVol = Math.max(1, mAudioManager.getStreamMaxVolume(AUDIO_STREAM_TYPE));
            mVolume = mAudioManager.getStreamVolume(AUDIO_STREAM_TYPE);
            mLevel = mVolume;
        }
        buildSegments();
    }

    /**
     * 分段音量条：按系统音量上限动态分段（几档就几格）
     */
    private void buildSegments() {
        if (bar == null) return;
        bar.removeAllViews();
        int count = Math.max(1, mMaxVol);
        for (int i = 0; i < count; i++) {
            View seg = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            int margin = (int) (1.5f * getResources().getDisplayMetrics().density);
            lp.setMargins(margin, 0, margin, 0);
            seg.setLayoutParams(lp);
            bar.addView(seg);
        }
    }

    /**
     * 音量键处理：由 BaseAppCompatActivity.dispatchKeyEvent 调用
     */
    public void handleVolumeKey(int keyCode) {
        if (mAudioManager == null) return;
        int delta;
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_DPAD_UP) {
            delta = 1;
        } else if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            delta = -1;
        } else {
            return;
        }
        // 跟随原生安卓步进：每按一次音量键，系统媒体音量前进/后退一个原生档位（不再固定 10 格换算）
        mMaxVol = Math.max(1, mAudioManager.getStreamMaxVolume(AUDIO_STREAM_TYPE));
        int cur = mAudioManager.getStreamVolume(AUDIO_STREAM_TYPE);
        int next = Math.max(0, Math.min(mMaxVol, cur + delta));
        if (next != cur) {
            mAudioManager.setStreamVolume(AUDIO_STREAM_TYPE, next, 0);
        }
        mLevel = next;
        mVolume = next;
        updateVolumeUi();
        scheduleAutoDismiss();
    }

    /**
     * 音量页内单击 # 快速静音：直接把媒体音量归零，界面同步显示 0 格。
     */
    private void muteVolume() {
        if (mAudioManager == null) return;
        mMaxVol = Math.max(1, mAudioManager.getStreamMaxVolume(AUDIO_STREAM_TYPE));
        int cur = mAudioManager.getStreamVolume(AUDIO_STREAM_TYPE);
        if (cur > 0) mLastNonZeroVolume = cur;
        if (cur != 0) {
            mAudioManager.setStreamVolume(AUDIO_STREAM_TYPE, 0, 0);
        }
        mLevel = 0;
        mVolume = 0;
        updateVolumeUi();
        scheduleAutoDismiss();
    }

    private void updateVolumeUi() {
        if (mAudioManager == null || bar == null) return;
        mVolume = mAudioManager.getStreamVolume(AUDIO_STREAM_TYPE);
        mLevel = mVolume;
        int level = Math.max(0, Math.min(mMaxVol, mVolume));
        // 更新分段条：共 mMaxVol 格，亮起当前档位数
        for (int i = 0; i < bar.getChildCount(); i++) {
            View seg = bar.getChildAt(i);
            boolean on = i < level;
            seg.setBackgroundColor(on ? 0xFFFFFFFF : 0xFF444444);
        }
        // 喇叭图标：0 档为静音图标
        if (icon != null) {
            icon.setImageResource(mVolume == 0 ? R.drawable.ic_volume_fp_off : R.drawable.ic_volume_fp_on);
        }
        if (text != null) {
            text.setText(level + " / " + mMaxVol);
        }
        if (percentView != null) {
            percentView.setText(Math.round(level * 100f / Math.max(1, mMaxVol)) + "%");
        }
    }

    private void scheduleAutoDismiss() {
        mHandler.removeCallbacks(mAutoDismiss);
        mHandler.postDelayed(mAutoDismiss, AUTO_DISMISS_MS);
    }

    private void finishVolume() {
        mHandler.removeCallbacks(mAutoDismiss);
        finish();
        overridePendingTransition(0, 0);
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, 0);
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        // 假音量条也禁止触屏操作
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int keyCode = event.getKeyCode();
        int action = event.getAction();
        if (action == KeyEvent.ACTION_DOWN) {
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                    || keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                handleVolumeKey(keyCode);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_POUND) {
                // 单击 # 快速静音
                if (event.getRepeatCount() == 0) muteVolume();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_BACK
                    || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_MENU
                    || keyCode == KeyEvent.KEYCODE_SOFT_LEFT
                    || keyCode == KeyEvent.KEYCODE_SOFT_RIGHT) {
                // 确定/返回必须等按键抬起再关闭本页：
                // 以前在 ACTION_DOWN 就 finish，随后同一个 ACTION_UP 会落到下层界面触发它的确定，
                // 表现为“点音量页的确定变成点下层页面的确定”。
                return true;
            }
            // 其它按键直接吞掉，避免误触底层页面
            return true;
        }
        if (action == KeyEvent.ACTION_UP) {
            if (keyCode == KeyEvent.KEYCODE_BACK
                    || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_MENU
                    || keyCode == KeyEvent.KEYCODE_SOFT_LEFT
                    || keyCode == KeyEvent.KEYCODE_SOFT_RIGHT) {
                finishVolume();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }
}