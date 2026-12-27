package com.wtbruh.fakelauncher.ui;

import android.app.Activity;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.telecom.Call;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.service.RealCallService;

/**
 * 真实通话的功能机全屏界面：
 * 由 RealCallService 在系统绑定通话时拉起；支持 showWhenLocked（来电锁屏也能显示）、
 * 禁触屏、接通后上下键/音量键调通话音量、返回/挂断键挂断、来电时左软键接听/右软键拒接。
 */
public class RealCallActivity extends Activity {
    private static volatile RealCallActivity sInstance;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private TextView mStateTv;
    private TextView mNameTv;
    private TextView mNumberTv;
    private TextView mTimerTv;
    private TextView mSpeakerTv;
    private TextView mVolumeTv;
    private TextView mLeftBtn;
    private TextView mRightBtn;
    private TextView mClockTv;
    private ImageView mCallIcon;
    private final SimpleDateFormat mClockFormat = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private boolean mShown = false;

    private final Runnable mPoll = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || isDestroyed()) return;
            if (!RealCallService.hasActiveCallObject()) {
                finish();
                return;
            }
            int state = RealCallService.getCurrentCallState();
            if (state == Call.STATE_DISCONNECTED) {
                finish();
                return;
            }
            render(state);
            mHandler.postDelayed(this, 300);
        }
    };

    public static boolean isShowing() {
        RealCallActivity a = sInstance;
        return a != null && !a.isFinishing() && a.mShown;
    }

    public static void finishShowing() {
        RealCallActivity a = sInstance;
        if (a != null) {
            a.runOnUiThread(() -> {
                if (!a.isFinishing()) a.finish();
            });
        }
    }

    /** RealCallService 调整通话音量后调用，立即刷新常驻音量显示 */
    public static boolean showVolumeHint(int level, int max) {
        RealCallActivity a = sInstance;
        if (a == null || !a.mShown) return false;
        a.runOnUiThread(() -> {
            if (a.mVolumeTv != null) {
                a.mVolumeTv.setText("音量 " + level + " / " + max);
                a.mVolumeTv.setVisibility(View.VISIBLE);
            }
        });
        return true;
    }

    /** 通话期间常驻刷新免提开/关与通话音量，不再短暂闪现后隐藏 */
    private void updateCallIndicators() {
        if (mSpeakerTv != null) {
            mSpeakerTv.setText(RealCallService.isSpeakerOn() ? "免提：开" : "免提：关");
            mSpeakerTv.setVisibility(View.VISIBLE);
        }
        if (mVolumeTv != null) {
            try {
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null) {
                    int stream = AudioManager.STREAM_VOICE_CALL;
                    int max = Math.max(1, am.getStreamMaxVolume(stream));
                    int cur = am.getStreamVolume(stream);
                    mVolumeTv.setText("音量 " + cur + " / " + max);
                }
            } catch (Throwable ignored) {
            }
            mVolumeTv.setVisibility(View.VISIBLE);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sInstance = this;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        Window window = getWindow();
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN
                    | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                    | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
            window.getDecorView().setFitsSystemWindows(false);
        }
        View root = LayoutInflater.from(this).inflate(R.layout.dialog_feature_call, null, false);
        mStateTv = root.findViewById(R.id.callStateText);
        mNameTv = root.findViewById(R.id.callNameText);
        mNumberTv = root.findViewById(R.id.callNumberText);
        mTimerTv = root.findViewById(R.id.callTimerText);
        mSpeakerTv = root.findViewById(R.id.callSpeakerText);
        mVolumeTv = root.findViewById(R.id.callVolumeText);
        mLeftBtn = root.findViewById(R.id.callLeftButton);
        mRightBtn = root.findViewById(R.id.callRightButton);
        mClockTv = root.findViewById(R.id.callClockText);
        mCallIcon = root.findViewById(R.id.callIcon);

        root.setFocusable(true);
        root.setFocusableInTouchMode(true);
        setContentView(root);
        root.requestFocus();
        root.post(root::requestFocus);
        applyImmersive();
    }

    /** 来电界面完全忽略触屏：任何点击/滑动都不接听、不拒接，只认实体按键 */
    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        return true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        mShown = true;
        sInstance = this;
        RealCallService.onCallActivityShown();
        applyImmersive();
        mHandler.removeCallbacks(mPoll);
        mHandler.post(mPoll);
    }

    @Override
    protected void onPause() {
        super.onPause();
        mShown = false;
        mHandler.removeCallbacks(mPoll);
    }

    @Override
    protected void onDestroy() {
        mHandler.removeCallbacks(mPoll);
        mShown = false;
        if (sInstance == this) sInstance = null;
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        // 响铃时忽略系统返回/手势返回，避免误拒接；实体右软键在 dispatchKeyEvent 里单独处理
        if (RealCallService.getCurrentCallState() == Call.STATE_RINGING) return;
        RealCallService.endCurrentCall();
    }

    /**
     * 所有按键统一在 Activity 层处理，避免焦点丢失时漏到系统；
     * 另外：系统手势/虚拟返回（非实体键盘）一律忽略，防止触屏边缘误拒接。
     */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event == null) return true;
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_BACK && event.getDevice() == null) {
            // 非实体按键的 BACK（手势导航/系统虚拟返回）：来电界面一律不当作拒接
            return true;
        }
        handleCallKey(code, event);
        return true;
    }

    private void handleCallKey(int keyCode, KeyEvent event) {
        boolean isVol = keyCode == KeyEvent.KEYCODE_VOLUME_UP
                || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                || keyCode == KeyEvent.KEYCODE_DPAD_UP
                || keyCode == KeyEvent.KEYCODE_DPAD_DOWN;
        int action = event.getAction();
        if (isVol) {
            // 仅通话接通后允许调整音量，未接通按下无效果
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0
                    && RealCallService.isCallConnected()) {
                boolean up = keyCode == KeyEvent.KEYCODE_VOLUME_UP
                        || keyCode == KeyEvent.KEYCODE_DPAD_UP;
                RealCallService.adjustActiveCallVolumeByKey(this, up);
            }
            return;
        }
        if (keyCode == KeyEvent.KEYCODE_ENDCALL || keyCode == KeyEvent.KEYCODE_SOFT_RIGHT) {
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                RealCallService.endCurrentCall();
            }
            return;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (action == KeyEvent.ACTION_UP) RealCallService.endCurrentCall();
            return;
        }
        if (keyCode == KeyEvent.KEYCODE_CALL) {
            if (action == KeyEvent.ACTION_UP
                    && RealCallService.getCurrentCallState() == Call.STATE_RINGING) {
                RealCallService.answerCurrentCall();
            }
            return;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SOFT_LEFT
                || keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            if (action == KeyEvent.ACTION_UP) {
                int st = RealCallService.getCurrentCallState();
                if (st == Call.STATE_RINGING) {
                    RealCallService.answerCurrentCall();
                } else if (st == Call.STATE_ACTIVE
                        && keyCode != KeyEvent.KEYCODE_DPAD_CENTER && keyCode != KeyEvent.KEYCODE_ENTER) {
                    RealCallService.toggleCurrentSpeaker();
                }
            }
        }
    }

    private void applyImmersive() {
        Window w = getWindow();
        if (w == null) return;
        View decor = w.getDecorView();
        decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    private boolean handleKey(View v, int keyCode, KeyEvent event) {
        boolean isVol = keyCode == KeyEvent.KEYCODE_VOLUME_UP
                || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                || keyCode == KeyEvent.KEYCODE_DPAD_UP
                || keyCode == KeyEvent.KEYCODE_DPAD_DOWN;
        if (isVol) {
            // 仅通话接通后允许调整音量，未接通按下无效果
            if (event.getAction() == KeyEvent.ACTION_DOWN && RealCallService.isCallConnected()) {
                boolean up = keyCode == KeyEvent.KEYCODE_VOLUME_UP
                        || keyCode == KeyEvent.KEYCODE_DPAD_UP;
                RealCallService.adjustActiveCallVolumeByKey(this, up);
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_ENDCALL || keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_UP) RealCallService.endCurrentCall();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_CALL) {
            if (event.getAction() == KeyEvent.ACTION_UP
                    && RealCallService.getCurrentCallState() == Call.STATE_RINGING) {
                RealCallService.answerCurrentCall();
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SOFT_LEFT) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                int st = RealCallService.getCurrentCallState();
                if (st == Call.STATE_RINGING) {
                    RealCallService.answerCurrentCall();
                } else if (st == Call.STATE_ACTIVE) {
                    RealCallService.toggleCurrentSpeaker();
                }
            }
            return true;
        }
        // 其余按键一律吞掉，避免穿透到拨号界面或系统
        return true;
    }

    private void render(int state) {
        if (mClockTv != null) mClockTv.setText(mClockFormat.format(new Date()));
        String number = RealCallService.getCurrentDisplayNumber();
        String name = RealCallService.getCurrentDisplayName();
        boolean hasName = !TextUtils.isEmpty(name) && !name.equals(number);
        if (mNameTv != null) {
            if (hasName) {
                mNameTv.setText(name);
            } else if (!TextUtils.isEmpty(number)) {
                mNameTv.setText(number);
            } else {
                mNameTv.setText("未知号码");
            }
        }
        if (mNumberTv != null) {
            if (hasName && !TextUtils.isEmpty(number)) {
                mNumberTv.setText(number);
                mNumberTv.setVisibility(View.VISIBLE);
            } else {
                mNumberTv.setVisibility(View.GONE);
            }
        }
        boolean ringing = state == Call.STATE_RINGING;
        boolean active = state == Call.STATE_ACTIVE;
        if (ringing) {
            if (mStateTv != null) {
                mStateTv.setText("来电");
                mStateTv.setTextColor(0xFFFFD24A);
            }
            if (mCallIcon != null) {
                // 来电时绿色听筒图标呼吸闪烁，像老功能机的来电指示
                float alpha = (SystemClock.elapsedRealtime() / 450) % 2 == 0 ? 1f : 0.35f;
                mCallIcon.setAlpha(alpha);
            }
            if (mTimerTv != null) mTimerTv.setVisibility(View.GONE);
            if (mLeftBtn != null) {
                mLeftBtn.setText("接听");
                mLeftBtn.setVisibility(View.VISIBLE);
            }
            if (mRightBtn != null) mRightBtn.setText("拒接");
        } else if (active) {
            if (mStateTv != null) {
                mStateTv.setText("通话中");
                mStateTv.setTextColor(0xFF9BE6A8);
            }
            if (mCallIcon != null) mCallIcon.setAlpha(1f);
            if (mTimerTv != null) {
                mTimerTv.setVisibility(View.VISIBLE);
                long start = RealCallService.getConnectStart();
                long sec = start > 0 ? (SystemClock.elapsedRealtime() - start) / 1000 : 0;
                mTimerTv.setText(String.format("%02d:%02d", sec / 60, sec % 60));
            }
            if (mLeftBtn != null) {
                mLeftBtn.setText("免提");
                mLeftBtn.setVisibility(View.VISIBLE);
            }
            if (mRightBtn != null) mRightBtn.setText("挂断");
        } else {
            if (mStateTv != null) {
                mStateTv.setText("正在呼叫…");
                mStateTv.setTextColor(0xFFFFD24A);
            }
            if (mCallIcon != null) mCallIcon.setAlpha(1f);
            if (mTimerTv != null) mTimerTv.setVisibility(View.GONE);
            if (mLeftBtn != null) mLeftBtn.setVisibility(View.INVISIBLE);
            if (mRightBtn != null) mRightBtn.setText("挂断");
        }
        updateCallIndicators();
    }
}