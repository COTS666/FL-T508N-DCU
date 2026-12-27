package com.wtbruh.fakelauncher.ui.fragment.phone;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.ui.fragment.BaseFragment;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 功能机秒表：
 * 「确定」开始/暂停，「*」计次（记录到下方列表，最新在上，可滚动），「#」清零
 */
public class StopwatchFragment extends BaseFragment {

    private TextView mStatusView, mTimeView, mHintView;
    private ScrollView mLapScroll;
    private LinearLayout mLapsView;
    private boolean mRunning = false;
    private boolean mStarted = false;
    // 暂停前累计的毫秒数
    private long mAccumMs = 0;
    // 本次开始计时时的 elapsedRealtime
    private long mStartAt = 0;
    private final List<String> mLaps = new ArrayList<>();

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            if (!mRunning) return;
            updateTime();
            mHandler.postDelayed(this, 50);
        }
    };

    public StopwatchFragment() {
        // Required empty public constructor
    }

    public static StopwatchFragment newInstance() {
        return new StopwatchFragment();
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        rootView = inflater.inflate(R.layout.fragment_stopwatch, container, false);
        mStatusView = rootView.findViewById(R.id.stopwatchStatus);
        mTimeView = rootView.findViewById(R.id.stopwatchTime);
        mHintView = rootView.findViewById(R.id.stopwatchHint);
        mLapScroll = rootView.findViewById(R.id.stopwatchLapScroll);
        mLapsView = rootView.findViewById(R.id.stopwatchLaps);
        mHintView.setText(R.string.stopwatch_hint);
        mHintView.setVisibility(View.VISIBLE);
        return rootView;
    }

    @Override
    public void onResume() {
        super.onResume();
        updateSoftKey();
    }

    /** 功能机左软键随秒表状态变化：开始 / 暂停 / 继续 */
    private void updateSoftKey() {
        if (mRunning) setFooterBar(L_PAUSE, R_DEFAULT);
        else if (mStarted) setFooterBar(L_RESUME, R_DEFAULT);
        else setFooterBar(L_START, R_DEFAULT);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_MENU:
                toggle();
                return true;
            case KeyEvent.KEYCODE_STAR:
                addLap();
                return true;
            case KeyEvent.KEYCODE_POUND:
                reset();
                return true;
        }
        return false;
    }

    private long elapsed() {
        return mRunning ? mAccumMs + (SystemClock.elapsedRealtime() - mStartAt) : mAccumMs;
    }

    private String format(long ms) {
        long minutes = ms / 60000;
        long seconds = (ms / 1000) % 60;
        long centis = (ms / 10) % 100;
        return String.format(Locale.getDefault(), "%02d:%02d.%02d", minutes, seconds, centis);
    }

    private void updateTime() {
        mTimeView.setText(format(elapsed()));
    }

    private void toggle() {
        if (mRunning) {
            mAccumMs = elapsed();
            mRunning = false;
            mHandler.removeCallbacks(mTick);
            mStatusView.setText(R.string.stopwatch_paused);
            updateTime();
            updateSoftKey();
        } else {
            mStartAt = SystemClock.elapsedRealtime();
            mRunning = true;
            mStarted = true;
            mStatusView.setText(R.string.stopwatch_running);
            mHandler.removeCallbacks(mTick);
            mHandler.post(mTick);
            updateSoftKey();
        }
    }

    /** 计次：记录当前时间到列表，最新一次显示在最上面 */
    private void addLap() {
        long ms = elapsed();
        if (ms <= 0) return;
        mLaps.add(String.format(Locale.getDefault(), "计次 %02d   %s", mLaps.size() + 1, format(ms)));
        rebuildLaps();
    }

    private void rebuildLaps() {
        mLapsView.removeAllViews();
        for (int i = mLaps.size() - 1; i >= 0; i--) {
            TextView tv = new TextView(requireContext());
            tv.setText(mLaps.get(i));
            tv.setTextColor(0xFFDDDDDD);
            tv.setTextSize(17f);
            tv.setGravity(android.view.Gravity.CENTER);
            tv.setIncludeFontPadding(false);
            int py = (int) (4 * getResources().getDisplayMetrics().density);
            tv.setPadding(0, py, 0, py);
            mLapsView.addView(tv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        mLapScroll.post(() -> mLapScroll.fullScroll(View.FOCUS_UP));
    }

    private void reset() {
        mRunning = false;
        mStarted = false;
        mHandler.removeCallbacks(mTick);
        mAccumMs = 0;
        mLaps.clear();
        mLapsView.removeAllViews();
        mStatusView.setText(R.string.stopwatch_idle);
        mTimeView.setText("00:00.00");
        updateSoftKey();
    }

    @Override
    public void onDestroyView() {
        mHandler.removeCallbacks(mTick);
        super.onDestroyView();
    }
}