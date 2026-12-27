package com.wtbruh.fakelauncher.ui.widget;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.TextView;

import com.wtbruh.fakelauncher.R;

/**
 * 功能机全屏假通话界面（绝不真实外呼）：
 * 呼叫阶段「正在呼叫…」→ 约 2.5 秒后进入「通话中 00:00」计时；
 * 左软键/MENU 切换免提，红键/BACK/右软键挂断。
 * 显示期间吞掉全部按键与触屏，SubActivity 也会在通话期间拒绝处理按键，
 * 防止红键挂断后又被 Activity 当锁屏键处理。
 */
public class FeatureCallDialog {

    private static Dialog sActive;

    public static boolean isShowing() {
        return sActive != null && sActive.isShowing();
    }

    public static Dialog show(Context context, String name, String number) {
        if (sActive != null && sActive.isShowing()) {
            return sActive;
        }
        final Dialog dialog = new Dialog(context, R.style.Theme_FakeLauncher_FullscreenCall);
        View root = LayoutInflater.from(context).inflate(R.layout.dialog_feature_call, null, false);
        final TextView stateTv = root.findViewById(R.id.callStateText);
        final TextView nameTv = root.findViewById(R.id.callNameText);
        final TextView numTv = root.findViewById(R.id.callNumberText);
        final TextView timerTv = root.findViewById(R.id.callTimerText);
        final TextView speakerTv = root.findViewById(R.id.callSpeakerText);
        final TextView volumeTv = root.findViewById(R.id.callVolumeText);
        final TextView leftBtn = root.findViewById(R.id.callLeftButton);
        final TextView rightBtn = root.findViewById(R.id.callRightButton);
        final TextView clockTv = root.findViewById(R.id.callClockText);
        final AudioManager audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);

        String nm = name == null ? "" : name.trim();
        String num = number == null ? "" : number.trim();
        if (!nm.isEmpty() && !nm.equals(num)) {
            nameTv.setText(nm);
            numTv.setText(num);
            numTv.setVisibility(View.VISIBLE);
        } else {
            nameTv.setText(num);
            numTv.setVisibility(View.GONE);
        }

        dialog.setContentView(root);
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);

        final Handler handler = new Handler(Looper.getMainLooper());
        final boolean[] connected = {false};
        final boolean[] speaker = {false};
        final long startWall = SystemClock.elapsedRealtime();
        final long[] callStart = {0};

        final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (clockTv != null) clockTv.setText(android.text.format.DateFormat.format("HH:mm", System.currentTimeMillis()));
                long now = SystemClock.elapsedRealtime();
                if (!connected[0]) {
                    if (now - startWall >= 2500) {
                        connected[0] = true;
                        callStart[0] = now;
                        stateTv.setText("通话中");
                        stateTv.setTextColor(Color.parseColor("#9BE6A8"));
                        timerTv.setVisibility(View.VISIBLE);
                        leftBtn.setVisibility(View.VISIBLE);
                    }
                } else {
                    long sec = (now - callStart[0]) / 1000;
                    timerTv.setText(String.format("%02d:%02d", sec / 60, sec % 60));
                }
                handler.postDelayed(this, 300);
            }
        };

        final Runnable finish = new Runnable() {
            @Override
            public void run() {
                handler.removeCallbacks(tick);
                if (dialog.isShowing()) dialog.dismiss();
                if (sActive == dialog) sActive = null;
            }
        };

        final Runnable hideVol = () -> {
            if (volumeTv != null) volumeTv.setVisibility(View.GONE);
        };

        dialog.setOnKeyListener((d, keyCode, event) -> {
            boolean isVolKey = keyCode == KeyEvent.KEYCODE_VOLUME_UP
                    || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                    || keyCode == KeyEvent.KEYCODE_DPAD_UP
                    || keyCode == KeyEvent.KEYCODE_DPAD_DOWN;
            if (isVolKey) {
                // 仅通话接通后允许调音量：上下键（或实体音量键）每次调整原生音量一档
                if (connected[0] && event.getAction() == KeyEvent.ACTION_DOWN && audioManager != null) {
                    try {
                        int stream = AudioManager.STREAM_MUSIC;
                        int max = Math.max(1, audioManager.getStreamMaxVolume(stream));
                        int cur = audioManager.getStreamVolume(stream);
                        boolean up = keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_DPAD_UP;
                        int next = Math.max(0, Math.min(max, cur + (up ? 1 : -1)));
                        if (next != cur) audioManager.setStreamVolume(stream, next, 0);
                        if (volumeTv != null) {
                            volumeTv.setText("音量 " + next + " / " + max);
                            volumeTv.setVisibility(View.VISIBLE);
                        }
                        handler.removeCallbacks(hideVol);
                        handler.postDelayed(hideVol, 1400);
                    } catch (Throwable ignored) {
                    }
                }
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_UP) {
                if (keyCode == KeyEvent.KEYCODE_ENDCALL || keyCode == KeyEvent.KEYCODE_BACK) {
                    finish.run();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SOFT_LEFT) {
                    if (connected[0]) {
                        speaker[0] = !speaker[0];
                        speakerTv.setVisibility(speaker[0] ? View.VISIBLE : View.GONE);
                    }
                    return true;
                }
            }
            // 其余按键（含绿键、数字、方向、中键）一律吞掉
            return true;
        });
        dialog.setOnDismissListener(d -> {
            handler.removeCallbacks(tick);
            handler.removeCallbacks(hideVol);
            if (sActive == d) sActive = null;
        });

        dialog.show();
        Window w = dialog.getWindow();
        if (w != null) {
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
            w.setWindowAnimations(0);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            w.getDecorView().setFitsSystemWindows(false);
            int flags = View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            w.getDecorView().setSystemUiVisibility(flags);
        }
        sActive = dialog;
        handler.post(tick);
        return dialog;
    }
}