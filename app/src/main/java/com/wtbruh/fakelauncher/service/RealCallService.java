package com.wtbruh.fakelauncher.service;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.role.RoleManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.PixelFormat;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.telecom.InCallService;
import android.telecom.PhoneAccount;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.telephony.TelephonyManager;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.ui.RealCallActivity;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 真实 SIM 通话服务（默认拨号器的 InCallService）：
 * 系统 Telecom 负责真实拨号/接听，界面优先用全屏 RealCallActivity（可盖锁屏），
 * 起不来时退回 WindowManager 悬浮窗；始终只显示功能机通话界面。
 */
public class RealCallService extends InCallService {
    private static final String TAG = "RealCallService";
    private static final String CALL_CHANNEL_ID = "fakelauncher_real_call";
    private static final int CALL_NOTIFICATION_ID = 9001;

    public static final int RESULT_OK = 0;
    public static final int RESULT_NO_SIM = 1;
    public static final int RESULT_NO_PERMISSION = 2;
    public static final int RESULT_NOT_DEFAULT_DIALER = 3;
    public static final int RESULT_FAILED = 4;

    private static volatile RealCallService sInstance;
    private static volatile String sPendingName = "";
    private static volatile String sPendingNumber = "";

    private final Set<Call> mCalls = new HashSet<>();
    private Call mActiveCall;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private WindowManager mWindowManager;
    private View mOverlay;
    private TextView mStateTv;
    private TextView mNameTv;
    private TextView mNumberTv;
    private TextView mTimerTv;
    private TextView mSpeakerTv;
    private TextView mVolumeTv;
    private TextView mLeftBtn;
    private TextView mRightBtn;

    private boolean mConnected = false;
    private long mConnectStart = 0;
    private boolean mSpeakerOn = false;
    private boolean mIncoming = false;
    private boolean mWasAnswered = false;
    private boolean mWasRejected = false;
    private boolean mCallLogged = false;
    private String mCurrentNumber = "";
    private String mDisplayName = "";

    private final Runnable mOverlayFallback = () -> {
        if (mActiveCall != null && !RealCallActivity.isShowing()) {
            Log.w(TAG, "call activity not showing, fallback to overlay");
            showOverlay();
            if (mActiveCall != null) renderState(mActiveCall, mActiveCall.getState());
        }
    };

    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            if (mOverlay == null) return;
            if (mConnected && mTimerTv != null) {
                long sec = (SystemClock.elapsedRealtime() - mConnectStart) / 1000;
                mTimerTv.setText(String.format("%02d:%02d", sec / 60, sec % 60));
            }
            updateOverlayIndicators();
            mHandler.postDelayed(this, 500);
        }
    };

    private final Call.Callback mCallCallback = new Call.Callback() {
        @Override
        public void onStateChanged(Call call, int newState) {
            if (call != mActiveCall) return;
            renderState(call, newState);
        }

        @Override
        public void onDetailsChanged(Call call, Call.Details details) {
            if (call != mActiveCall || details == null) return;
            updateNumberFromCall();
            if (mOverlay != null) renderState(call, call.getState());
        }
    };

    // ---------------- 静态入口：给拨号界面调用 ----------------

    public static int startOutgoingCall(Context context, String name, String number) {
        if (context == null || number == null) return RESULT_FAILED;
        String dial = number.replaceAll("[\\s\\-()]", "");
        if (dial.isEmpty()) return RESULT_FAILED;
        if (Build.VERSION.SDK_INT >= 23
                && context.checkSelfPermission(Manifest.permission.CALL_PHONE)
                != PackageManager.PERMISSION_GRANTED) {
            return RESULT_NO_PERMISSION;
        }
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager rm = (RoleManager) context.getSystemService(Context.ROLE_SERVICE);
            if (rm != null && !rm.isRoleHeld(RoleManager.ROLE_DIALER)) {
                return RESULT_NOT_DEFAULT_DIALER;
            }
        }
        try {
            TelephonyManager tm = (TelephonyManager) context.getSystemService(Context.TELEPHONY_SERVICE);
            if (!hasReadySim(tm)) return RESULT_NO_SIM;
        } catch (Throwable t) {
            Log.w(TAG, "sim state check failed", t);
            return RESULT_NO_SIM;
        }
        try {
            TelecomManager telecom = (TelecomManager) context.getSystemService(Context.TELECOM_SERVICE);
            if (telecom == null) return RESULT_FAILED;
            sPendingName = name == null ? "" : name.trim();
            sPendingNumber = dial;
            Bundle extras = new Bundle();
            extras.putBoolean(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, false);
            PhoneAccountHandle account = pickOutgoingPhoneAccount(telecom);
            if (account != null) {
                extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, account);
            }
            telecom.placeCall(Uri.fromParts("tel", dial, null), extras);
            Log.d(TAG, "placeCall: " + dial);
            return RESULT_OK;
        } catch (Throwable t) {
            Log.w(TAG, "placeCall failed", t);
            sPendingName = "";
            sPendingNumber = "";
            return RESULT_FAILED;
        }
    }

    /** 双卡机自动挑一个可用语音 SIM：优先系统默认语音卡，其次第一个已启用的语音卡 */
    private static PhoneAccountHandle pickOutgoingPhoneAccount(TelecomManager telecom) {
        if (telecom == null || Build.VERSION.SDK_INT < 23) return null;
        try {
            PhoneAccountHandle def = telecom.getDefaultOutgoingPhoneAccount("tel");
            if (def != null) return def;
            List<PhoneAccountHandle> accounts = telecom.getCallCapablePhoneAccounts();
            if (accounts != null) {
                for (PhoneAccountHandle h : accounts) {
                    PhoneAccount pa = telecom.getPhoneAccount(h);
                    if (pa != null && pa.isEnabled()) return h;
                }
                if (!accounts.isEmpty()) return accounts.get(0);
            }
        } catch (Throwable t) {
            Log.w(TAG, "pick phone account failed", t);
        }
        return null;
    }

    private static boolean hasReadySim(TelephonyManager tm) {
        if (tm == null) return false;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                int count = Math.max(1, tm.getActiveModemCount());
                for (int i = 0; i < count; i++) {
                    if (tm.getSimState(i) == TelephonyManager.SIM_STATE_READY) return true;
                }
                return false;
            }
            return tm.getSimState() == TelephonyManager.SIM_STATE_READY;
        } catch (Throwable t) {
            try { return tm.getSimState() == TelephonyManager.SIM_STATE_READY; } catch (Throwable ignored) { return false; }
        }
    }

    public static boolean hasCall() {
        RealCallService s = sInstance;
        return s != null && (s.mActiveCall != null || !s.mCalls.isEmpty());
    }

    public static boolean hasActiveCallObject() {
        RealCallService s = sInstance;
        return s != null && s.mActiveCall != null;
    }

    public static boolean isCallConnected() {
        RealCallService s = sInstance;
        return s != null && s.mConnected && s.mActiveCall != null;
    }

    public static int getCurrentCallState() {
        RealCallService s = sInstance;
        if (s == null || s.mActiveCall == null) return Call.STATE_DISCONNECTED;
        try { return s.mActiveCall.getState(); } catch (Throwable t) { return Call.STATE_DISCONNECTED; }
    }

    public static String getCurrentDisplayName() {
        RealCallService s = sInstance;
        return s == null ? "" : s.mDisplayName;
    }

    public static String getCurrentDisplayNumber() {
        RealCallService s = sInstance;
        return s == null ? "" : s.mCurrentNumber;
    }

    public static boolean isSpeakerOn() {
        RealCallService s = sInstance;
        return s != null && s.mSpeakerOn;
    }

    public static long getConnectStart() {
        RealCallService s = sInstance;
        return s == null ? 0 : s.mConnectStart;
    }

    public static void answerCurrentCall() {
        RealCallService s = sInstance;
        if (s != null) s.answerActiveCall();
    }

    public static void endCurrentCall() {
        RealCallService s = sInstance;
        if (s != null) s.endOrRejectActiveCall();
    }

    public static void toggleCurrentSpeaker() {
        RealCallService s = sInstance;
        if (s != null) s.toggleSpeaker();
    }

    /** 物理音量键过滤服务在通话期间调用：只有接通后才允许调整通话音量 */
    public static boolean adjustActiveCallVolumeByKey(Context context, boolean up) {
        RealCallService s = sInstance;
        if (s == null || !s.mConnected || s.mActiveCall == null) return false;
        return s.adjustCallVolume(up);
    }

    /** 物理红键在通话期间直接结束当前通话（挂断/拒接） */
    public static boolean handleRedKey() {
        RealCallService s = sInstance;
        if (s == null || s.mActiveCall == null) return false;
        s.endOrRejectActiveCall();
        return true;
    }

    /** RealCallActivity 显示后调用，撤掉可能已经加上的兜底悬浮窗 */
    public static void onCallActivityShown() {
        RealCallService s = sInstance;
        if (s != null) {
            s.mHandler.removeCallbacks(s.mOverlayFallback);
            s.removeOverlay();
        }
    }

    // ---------------- InCallService 生命周期 ----------------

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = this;
        mWindowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        // 按用户要求来电不响铃：不主动修改 STREAM_RING，保持静音状态，只亮屏显示接听界面
    }

    @Override
    public void onDestroy() {
        mHandler.removeCallbacks(mOverlayFallback);
        for (Call c : mCalls) {
            try { c.unregisterCallback(mCallCallback); } catch (Throwable ignored) { }
        }
        mCalls.clear();
        mActiveCall = null;
        cancelCallNotification();
        removeOverlay();
        sInstance = null;
        super.onDestroy();
    }

    @Override
    public void onCallAdded(Call call) {
        super.onCallAdded(call);
        Log.d(TAG, "onCallAdded state=" + call.getState());
        mCalls.add(call);
        if (mActiveCall == null) {
            attachCall(call);
        }
    }

    @Override
    public void onCallRemoved(Call call) {
        super.onCallRemoved(call);
        Log.d(TAG, "onCallRemoved state=" + call.getState());
        try { call.unregisterCallback(mCallCallback); } catch (Throwable ignored) { }
        mCalls.remove(call);
        if (call == mActiveCall) {
            writeCallLogOnce();
            mActiveCall = null;
            mConnected = false;
            cancelCallNotification();
            mHandler.removeCallbacks(mOverlayFallback);
            if (!mCalls.isEmpty()) {
                attachCall(mCalls.iterator().next());
            } else {
                removeOverlay();
                RealCallActivity.finishShowing();
            }
        }
    }

    private void attachCall(Call call) {
        mActiveCall = call;
        mConnected = false;
        mSpeakerOn = false;
        mWasAnswered = false;
        mWasRejected = false;
        mCallLogged = false;
        mConnectStart = 0;
        mIncoming = call.getState() == Call.STATE_RINGING;
        mDisplayName = "";
        if (mIncoming) {
            mCurrentNumber = extractNumber(call);
        } else {
            mCurrentNumber = !TextUtils.isEmpty(sPendingNumber)
                    ? sPendingNumber : extractNumber(call);
            mDisplayName = sPendingName == null ? "" : sPendingName;
            sPendingName = "";
            sPendingNumber = "";
        }
        updateNumberFromCall();
        try { call.registerCallback(mCallCallback); } catch (Throwable ignored) { }
        if (mIncoming) {
            showCallNotification();
        }
        showCallUi();
        renderState(call, call.getState());
    }

    /** 全屏来电通知：作为系统级兜底，锁屏/其他页面时也能把接听界面拉到最前 */
    private void showCallNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                Log.w(TAG, "POST_NOTIFICATIONS not granted, skip full-screen notification");
                return;
            }
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = new NotificationChannel(CALL_CHANNEL_ID,
                        "来电", NotificationManager.IMPORTANCE_HIGH);
                ch.setSound(null, null);
                ch.enableVibration(false);
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
            Intent intent = new Intent(this, RealCallActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_NO_ANIMATION
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) piFlags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getActivity(this, 9001, intent, piFlags);
            String title = TextUtils.isEmpty(mDisplayName) || mDisplayName.equals(mCurrentNumber)
                    ? (TextUtils.isEmpty(mCurrentNumber) ? "来电" : mCurrentNumber) : mDisplayName;
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(this, CALL_CHANNEL_ID)
                    : new Notification.Builder(this);
            b.setSmallIcon(R.drawable.ic_call_phone)
                    .setContentTitle("来电")
                    .setContentText(title)
                    .setCategory(Notification.CATEGORY_CALL)
                    .setOngoing(true)
                    .setAutoCancel(false)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setFullScreenIntent(pi, true)
                    .setContentIntent(pi);
            nm.notify(CALL_NOTIFICATION_ID, b.build());
        } catch (Throwable t) {
            Log.w(TAG, "showCallNotification failed", t);
        }
    }

    private void cancelCallNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(CALL_NOTIFICATION_ID);
        } catch (Throwable ignored) {
        }
    }

    private void showCallUi() {
        try {
            Intent intent = new Intent(this, RealCallActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_NO_ANIMATION
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(intent);
        } catch (Throwable t) {
            Log.w(TAG, "start RealCallActivity failed", t);
        }
        mHandler.removeCallbacks(mOverlayFallback);
        mHandler.postDelayed(mOverlayFallback, 800);
    }

    private String extractNumber(Call call) {
        try {
            Call.Details d = call.getDetails();
            if (d != null && d.getHandle() != null) {
                String ssp = d.getHandle().getSchemeSpecificPart();
                return ssp == null ? "" : ssp;
            }
        } catch (Throwable ignored) { }
        return "";
    }

    private void updateNumberFromCall() {
        if (TextUtils.isEmpty(mCurrentNumber)) {
            try {
                if (mActiveCall != null) mCurrentNumber = extractNumber(mActiveCall);
            } catch (Throwable ignored) { }
        }
        if (TextUtils.isEmpty(mDisplayName) && !TextUtils.isEmpty(mCurrentNumber)) {
            String nm = lookupContactName(getApplicationContext(), mCurrentNumber);
            if (!TextUtils.isEmpty(nm)) mDisplayName = nm;
        }
        if (mNumberTv != null) {
            boolean hasRealName = !TextUtils.isEmpty(mDisplayName)
                    && !mDisplayName.equals(mCurrentNumber);
            mNumberTv.setText(mCurrentNumber == null ? "" : mCurrentNumber);
            mNumberTv.setVisibility(hasRealName && !TextUtils.isEmpty(mCurrentNumber)
                    ? View.VISIBLE : View.GONE);
        }
        if (mNameTv != null) {
            if (!TextUtils.isEmpty(mDisplayName) && !mDisplayName.equals(mCurrentNumber)) {
                mNameTv.setText(mDisplayName);
            } else if (!TextUtils.isEmpty(mCurrentNumber)) {
                mNameTv.setText(mCurrentNumber);
            } else {
                mNameTv.setText("未知号码");
            }
        }
    }

    private void renderState(Call call, int state) {
        if (state == Call.STATE_DISCONNECTED) {
            writeCallLogOnce();
            mConnected = false;
            cancelCallNotification();
            mHandler.removeCallbacks(mOverlayFallback);
            removeOverlay();
            RealCallActivity.finishShowing();
            return;
        }
        if (state != Call.STATE_RINGING) {
            // 来电接听后撤掉全屏来电通知，避免通话中残留“来电”通知
            cancelCallNotification();
        }
        if (state == Call.STATE_ACTIVE) {
            if (!mWasAnswered) {
                mWasAnswered = true;
                mConnectStart = SystemClock.elapsedRealtime();
            }
            mConnected = true;
        } else {
            if (state == Call.STATE_RINGING) {
                mIncoming = true;
            }
            mConnected = false;
        }
        updateNumberFromCall();
        // 双卡时系统可能要求选 SIM：自动选默认语音卡继续，不弹系统选择界面
        if (Build.VERSION.SDK_INT >= 23 && state == Call.STATE_SELECT_PHONE_ACCOUNT && call != null) {
            try {
                TelecomManager telecom = (TelecomManager) getSystemService(Context.TELECOM_SERVICE);
                PhoneAccountHandle account = pickOutgoingPhoneAccount(telecom);
                if (account != null) call.phoneAccountSelected(account, false);
            } catch (Throwable t) {
                Log.w(TAG, "auto select phone account failed", t);
            }
        }
        if (mOverlay == null) {
            return;
        }
        boolean ringing = state == Call.STATE_RINGING;
        boolean active = state == Call.STATE_ACTIVE;
        if (ringing) {
            mIncoming = true;
            mConnected = false;
            if (mStateTv != null) mStateTv.setText("来电");
            if (mTimerTv != null) mTimerTv.setVisibility(View.GONE);
            if (mLeftBtn != null) {
                mLeftBtn.setText("接听");
                mLeftBtn.setVisibility(View.VISIBLE);
            }
            if (mRightBtn != null) mRightBtn.setText("拒接");
        } else if (active) {
            if (mStateTv != null) mStateTv.setText("通话中");
            if (mTimerTv != null) {
                mTimerTv.setVisibility(View.VISIBLE);
                long sec = (SystemClock.elapsedRealtime() - mConnectStart) / 1000;
                mTimerTv.setText(String.format("%02d:%02d", sec / 60, sec % 60));
            }
            if (mLeftBtn != null) {
                mLeftBtn.setText("免提");
                mLeftBtn.setVisibility(View.VISIBLE);
            }
            if (mRightBtn != null) mRightBtn.setText("挂断");
        } else {
            if (mStateTv != null) mStateTv.setText(mIncoming ? "来电" : "正在呼叫…");
            if (mTimerTv != null) mTimerTv.setVisibility(View.GONE);
            if (mLeftBtn != null) mLeftBtn.setVisibility(View.INVISIBLE);
            if (mRightBtn != null) mRightBtn.setText("挂断");
        }
        updateOverlayIndicators();
    }

    /** 兜底悬浮窗上的免提与音量也常驻实时显示 */
    private void updateOverlayIndicators() {
        if (mOverlay == null) return;
        if (mSpeakerTv != null) {
            mSpeakerTv.setText(mSpeakerOn ? "免提：开" : "免提：关");
            mSpeakerTv.setVisibility(View.VISIBLE);
        }
        if (mVolumeTv != null) {
            try {
                AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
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

    // ---------------- 兜底悬浮窗窗口 ----------------

    private String lookupContactName(Context ctx, String number) {
        if (TextUtils.isEmpty(number)) return "";
        Cursor c = null;
        try {
            Uri uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(number));
            c = ctx.getContentResolver().query(uri,
                    new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) {
                String nm = c.getString(0);
                return nm == null ? "" : nm;
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) try { c.close(); } catch (Throwable ignored) { }
        }
        return "";
    }

    private void showOverlay() {
        if (mOverlay != null || mWindowManager == null) return;
        try {
            View root = LayoutInflater.from(this).inflate(R.layout.dialog_feature_call, null, false);
            mStateTv = root.findViewById(R.id.callStateText);
            mNameTv = root.findViewById(R.id.callNameText);
            mNumberTv = root.findViewById(R.id.callNumberText);
            mTimerTv = root.findViewById(R.id.callTimerText);
            mSpeakerTv = root.findViewById(R.id.callSpeakerText);
            mVolumeTv = root.findViewById(R.id.callVolumeText);
            mLeftBtn = root.findViewById(R.id.callLeftButton);
            mRightBtn = root.findViewById(R.id.callRightButton);

            root.setBackgroundColor(0xFF000000);
            root.setFocusable(true);
            root.setFocusableInTouchMode(true);
            root.setOnTouchListener((v, event) -> true);
            root.setOnKeyListener(this::handleOverlayKey);
            root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> root.requestFocus());
            root.setOnClickListener(v -> { });

            int flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                    | WindowManager.LayoutParams.FLAG_FULLSCREEN
                    | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                    | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    flags,
                    PixelFormat.OPAQUE);
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.x = 0;
            lp.y = 0;
            lp.windowAnimations = 0;
            lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN;

            mWindowManager.addView(root, lp);
            mOverlay = root;
            root.requestFocus();
            root.post(root::requestFocus);
            mHandler.removeCallbacks(mTick);
            mHandler.post(mTick);
        } catch (Throwable t) {
            Log.e(TAG, "showOverlay failed", t);
            mOverlay = null;
        }
    }

    private void removeOverlay() {
        mHandler.removeCallbacks(mTick);
        if (mOverlay != null) {
            try { mWindowManager.removeView(mOverlay); } catch (Throwable ignored) { }
            mOverlay = null;
        }
        mStateTv = null;
        mNameTv = null;
        mNumberTv = null;
        mTimerTv = null;
        mSpeakerTv = null;
        mVolumeTv = null;
        mLeftBtn = null;
        mRightBtn = null;
    }

    private boolean handleOverlayKey(View v, int keyCode, KeyEvent event) {
        boolean isVol = keyCode == KeyEvent.KEYCODE_VOLUME_UP
                || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                || keyCode == KeyEvent.KEYCODE_DPAD_UP
                || keyCode == KeyEvent.KEYCODE_DPAD_DOWN;
        if (isVol) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && mConnected) {
                boolean up = keyCode == KeyEvent.KEYCODE_VOLUME_UP
                        || keyCode == KeyEvent.KEYCODE_DPAD_UP;
                adjustCallVolume(up);
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_ENDCALL || keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_UP) endOrRejectActiveCall();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_CALL) {
            if (event.getAction() == KeyEvent.ACTION_UP && mActiveCall != null
                    && mActiveCall.getState() == Call.STATE_RINGING) {
                answerActiveCall();
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SOFT_LEFT) {
            if (event.getAction() == KeyEvent.ACTION_UP && mActiveCall != null) {
                int st = mActiveCall.getState();
                if (st == Call.STATE_RINGING) {
                    answerActiveCall();
                } else if (st == Call.STATE_ACTIVE) {
                    toggleSpeaker();
                }
            }
            return true;
        }
        return true;
    }

    private void answerActiveCall() {
        if (mActiveCall == null) return;
        try {
            mActiveCall.answer(0);
            mIncoming = false;
        } catch (Throwable t) {
            Log.w(TAG, "answer failed", t);
        }
    }

    private void endOrRejectActiveCall() {
        if (mActiveCall == null) return;
        try {
            if (mActiveCall.getState() == Call.STATE_RINGING) {
                mWasRejected = true;
                mActiveCall.reject(false, null);
            } else {
                mActiveCall.disconnect();
            }
        } catch (Throwable t) {
            Log.w(TAG, "disconnect/reject failed", t);
        }
    }

    /** 默认拨号器需要自己写通话记录，真实通话结束后补一条到系统通话记录 */
    private void writeCallLogOnce() {
        if (mCallLogged) return;
        mCallLogged = true;
        String number = mCurrentNumber == null ? "" : mCurrentNumber.trim();
        if (number.isEmpty()) return;
        try {
            int type;
            if (mIncoming) {
                if (mWasAnswered) type = CallLog.Calls.INCOMING_TYPE;
                else if (mWasRejected) type = CallLog.Calls.REJECTED_TYPE;
                else type = CallLog.Calls.MISSED_TYPE;
            } else {
                type = CallLog.Calls.OUTGOING_TYPE;
            }
            long durationSec = 0;
            if (mWasAnswered && mConnectStart > 0) {
                durationSec = Math.max(0, (SystemClock.elapsedRealtime() - mConnectStart) / 1000);
            }
            ContentValues cv = new ContentValues();
            cv.put(CallLog.Calls.NUMBER, number);
            cv.put(CallLog.Calls.DATE, System.currentTimeMillis());
            cv.put(CallLog.Calls.DURATION, durationSec);
            cv.put(CallLog.Calls.TYPE, type);
            cv.put(CallLog.Calls.NEW, 1);
            if (!TextUtils.isEmpty(mDisplayName) && !mDisplayName.equals(number)) {
                cv.put(CallLog.Calls.CACHED_NAME, mDisplayName);
            }
            getContentResolver().insert(CallLog.Calls.CONTENT_URI, cv);
        } catch (Throwable t) {
            Log.w(TAG, "write call log failed", t);
        }
    }

    private void toggleSpeaker() {
        mSpeakerOn = !mSpeakerOn;
        try {
            setAudioRoute(mSpeakerOn ? CallAudioState.ROUTE_SPEAKER : CallAudioState.ROUTE_EARPIECE);
        } catch (Throwable t) {
            Log.w(TAG, "setAudioRoute failed", t);
        }
        if (mSpeakerTv != null) {
            mSpeakerTv.setText(mSpeakerOn ? "免提：开" : "免提：关");
            mSpeakerTv.setVisibility(View.VISIBLE);
        }
        updateOverlayIndicators();
    }

    private boolean adjustCallVolume(boolean up) {
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return false;
        try {
            int stream = AudioManager.STREAM_VOICE_CALL;
            int max = Math.max(1, am.getStreamMaxVolume(stream));
            int cur = am.getStreamVolume(stream);
            int next = Math.max(0, Math.min(max, cur + (up ? 1 : -1)));
            if (next != cur) am.setStreamVolume(stream, next, 0);
            // 如果全屏 Activity 正在显示，让 Activity 显示音量提示
            if (RealCallActivity.showVolumeHint(next, max)) {
                return true;
            }
            if (mVolumeTv != null) {
                mVolumeTv.setText("音量 " + next + " / " + max);
                mVolumeTv.setVisibility(View.VISIBLE);
            }
            updateOverlayIndicators();
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "adjustCallVolume failed", t);
            return false;
        }
    }
}