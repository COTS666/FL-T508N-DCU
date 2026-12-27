package com.wtbruh.fakelauncher.ui.fragment.phone;

import android.Manifest;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.telephony.SmsManager;
import android.telephony.SubscriptionManager;
import android.util.Log;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.ui.fragment.BaseFragment;
import com.wtbruh.fakelauncher.ui.view.T9CandidateBar;
import com.wtbruh.fakelauncher.utils.T9Input;
import com.wtbruh.fakelauncher.utils.UIHelper;

import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 写短信/回复短信（按 HTML 原型）：单页编辑器
 * 收信人（数字键，* # 可直接输入）+ 正文（T9 拼音/英文/数字/符号）+ 底部候选条；
 * 正文输入时方向键归输入法（拼音上下翻页、符号页移动高亮、中键确认），不再移动光标或切字段；
 * 收信人字段上下键进入正文，正文空闲时中键切回收信人；
 * 左软键发送（先校验再确认）；右软键删除一位/返回。
 */
public class SmsComposeFragment extends BaseFragment {
    private static final String TAG = SmsComposeFragment.class.getSimpleName();
    private static final String ARG_TO = "to";
    private static final String ARG_BODY_FOCUS = "body_focus";

    private static final String ACTION_SMS_SENT = "com.wtbruh.fakelauncher.SMS_SENT";
    private static final int FOCUS_TO = 0;
    private static final int FOCUS_BODY = 1;
    private static final int MAX_TO = 20;
    private BroadcastReceiver smsSentReceiver;

    private final StringBuilder toBuf = new StringBuilder();
    private final StringBuilder bodyBuf = new StringBuilder();
    private final T9Input t9 = new T9Input();
    private int focus = FOCUS_TO;

    private TextView toTv;
    private TextView bodyTv;
    private LinearLayout toRow;
    private LinearLayout bodyBox;
    private ScrollView bodyScroll;
    private TextView toBadge;
    private TextView bodyBadge;
    private TextView smsCounter;
    private T9CandidateBar bar;

    public SmsComposeFragment() {
    }

    public static SmsComposeFragment create(String to, boolean focusBody) {
        SmsComposeFragment fragment = new SmsComposeFragment();
        Bundle args = new Bundle();
        args.putString(ARG_TO, to == null ? "" : to);
        args.putBoolean(ARG_BODY_FOCUS, focusBody);
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String to = "";
        boolean bodyFirst = false;
        if (getArguments() != null) {
            to = getArguments().getString(ARG_TO, "");
            bodyFirst = getArguments().getBoolean(ARG_BODY_FOCUS, false);
        }
        if (to != null) toBuf.append(to.trim());
        focus = bodyFirst ? FOCUS_BODY : FOCUS_TO;
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        rootView = inflater.inflate(R.layout.fragment_sms_compose, container, false);
        toTv = rootView.findViewById(R.id.sms_to);
        bodyTv = rootView.findViewById(R.id.sms_body);
        toRow = rootView.findViewById(R.id.sms_to_row);
        bodyBox = rootView.findViewById(R.id.sms_body_box);
        bodyScroll = rootView.findViewById(R.id.sms_body_scroll);
        toBadge = rootView.findViewById(R.id.sms_to_badge);
        bodyBadge = rootView.findViewById(R.id.sms_body_badge);
        smsCounter = rootView.findViewById(R.id.sms_counter);
        bar = new T9CandidateBar(rootView);
        updateUi();
        return rootView;
    }

    @Override
    public void onDestroyView() {
        unregisterSmsReceiver();
        super.onDestroyView();
    }

    @Override
    public CharSequence getPageTitle() {
        return "写短信";
    }

    private void unregisterSmsReceiver() {
        BroadcastReceiver receiver = smsSentReceiver;
        smsSentReceiver = null;
        if (receiver == null) return;
        try {
            requireContext().getApplicationContext().unregisterReceiver(receiver);
        } catch (Throwable ignored) {
        }
    }

    private void updateUi() {
        if (rootView == null) return;
        toTv.setText(toBuf.toString() + (focus == FOCUS_TO ? "|" : ""));
        bodyTv.setText(bodyBuf.toString() + (focus == FOCUS_BODY ? "|" : ""));
        toRow.setBackgroundColor(focus == FOCUS_TO ? 0xFF0A2633 : 0xFF000000);
        bodyBox.setBackgroundColor(focus == FOCUS_BODY ? 0xFF0A2633 : 0xFF000000);
        bar.showNumberBadge(toBadge);
        bar.updateBadge(bodyBadge, t9);
        if (toBadge != null) toBadge.setVisibility(focus == FOCUS_TO ? View.VISIBLE : View.GONE);
        if (bodyBadge != null) bodyBadge.setVisibility(focus == FOCUS_BODY ? View.VISIBLE : View.GONE);
        if (smsCounter != null) {
            int len = bodyBuf.length();
            int seg = len / 160 + 1;
            int rem = 160 - (len % 160);
            smsCounter.setText(rem + "/" + seg);
        }
        if (focus == FOCUS_TO) {
            bar.showNumberField(true);
        } else {
            bar.update(t9);
            if (bodyScroll != null) {
                bodyScroll.post(() -> bodyScroll.fullScroll(View.FOCUS_DOWN));
            }
        }
        boolean canDelete = focus == FOCUS_TO
                ? toBuf.length() > 0
                : (t9.isComposing() || bodyBuf.length() > 0);
        setFooterBar(L_SEND, canDelete ? R_EDITTEXT : R_DEFAULT);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SOFT_LEFT) {
            send();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (focus == FOCUS_TO) {
                if (toBuf.length() > 0) {
                    toBuf.deleteCharAt(toBuf.length() - 1);
                    updateUi();
                    return true;
                }
                return false; // 收信人为空：返回上一页
            } else {
                if (t9.handleKey(requireContext(), KeyEvent.KEYCODE_BACK, bodyBuf)) {
                    updateUi();
                    return true;
                }
                if (bodyBuf.length() > 0) {
                    bodyBuf.deleteCharAt(bodyBuf.length() - 1);
                    t9.onTextDeleted();
                    updateUi();
                    return true;
                }
                return false; // 正文为空：返回上一页
            }
        }
        if (focus == FOCUS_TO) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                focus = FOCUS_BODY;
                t9.clearComposition();
                t9.resetLatin();
                updateUi();
                return true;
            }
            if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
                if (toBuf.length() < MAX_TO) {
                    toBuf.append((char) ('0' + (keyCode - KeyEvent.KEYCODE_0)));
                }
                updateUi();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_STAR || keyCode == KeyEvent.KEYCODE_POUND) {
                if (toBuf.length() < MAX_TO) {
                    toBuf.append(keyCode == KeyEvent.KEYCODE_STAR ? '*' : '#');
                }
                updateUi();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                if (toBuf.length() == 0) {
                    UIHelper.showCustomDialog(requireContext(), "请先输入收件人号码", null, 1500);
                } else {
                    focus = FOCUS_BODY;
                    t9.clearComposition();
                    updateUi();
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                return true;
            }
            return false;
        }
        // 正文：输入法优先接管所有方向键；仅空闲时中键用于切回收信人
        if (t9.handleKey(requireContext(), keyCode, bodyBuf)) {
            updateUi();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            focus = FOCUS_TO;
            t9.clearComposition();
            t9.resetLatin();
            updateUi();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                || keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            return true;
        }
        return false;
    }

    private void send() {
        if (focus == FOCUS_BODY && t9.isComposing()) {
            t9.commitSelected(requireContext(), bodyBuf);
        }
        final String to = toBuf.toString().trim();
        final String body = bodyBuf.toString().trim();
        if (to.isEmpty()) {
            focus = FOCUS_TO;
            updateUi();
            UIHelper.showCustomDialog(requireContext(), "请先输入收件人号码", null, 1500);
            return;
        }
        if (body.isEmpty()) {
            focus = FOCUS_BODY;
            updateUi();
            UIHelper.showCustomDialog(requireContext(), "请输入短信内容", null, 1500);
            return;
        }
        updateUi();
        UIHelper.showConfirmDialog(requireContext(),
                "发送短信给 " + to + "？",
                () -> sendRealSms(to, body));
    }

    /**
     * 真实经 SIM 发送短信：按系统返回的发送结果提示成功/失败，成功后才写入已发送箱。
     * 支持长短信拆分，多段全部返回 RESULT_OK 才算发送成功。
     */
    private void sendRealSms(final String to, final String body) {
        Context ctx = requireContext();
        if (ctx.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            UIHelper.showCustomDialog(ctx, "未授予短信权限", null, 1500);
            return;
        }
        SmsManager sm = null;
        try {
            if (Build.VERSION.SDK_INT >= 22) {
                int subId = SubscriptionManager.getDefaultSmsSubscriptionId();
                if (subId >= 0) sm = SmsManager.getSmsManagerForSubscriptionId(subId);
            }
        } catch (Throwable t) {
            Log.w(TAG, "get default sms subscription failed", t);
        }
        if (sm == null) {
            try {
                if (Build.VERSION.SDK_INT >= 31) sm = ctx.getSystemService(SmsManager.class);
                if (sm == null) sm = SmsManager.getDefault();
            } catch (Throwable t) {
                Log.e(TAG, "get SmsManager failed", t);
                UIHelper.showCustomDialog(ctx, "发送失败，请重试", null, 1500);
                return;
            }
        }
        ArrayList<String> parts;
        try {
            parts = sm.divideMessage(body);
        } catch (Throwable t) {
            Log.w(TAG, "divideMessage failed", t);
            parts = null;
        }
        if (parts == null || parts.isEmpty()) {
            parts = new ArrayList<>();
            parts.add(body);
        }
        final int total = parts.size();
        final int reqBase = (int) (System.currentTimeMillis() & 0x3fffffff) + 1000;
        final Context appCtx = ctx.getApplicationContext();
        final AtomicInteger remaining = new AtomicInteger(total);
        final AtomicInteger failures = new AtomicInteger(0);
        unregisterSmsReceiver();
        final BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (getResultCode() != Activity.RESULT_OK) failures.incrementAndGet();
                if (remaining.decrementAndGet() > 0) return;
                try {
                    appCtx.unregisterReceiver(this);
                } catch (Throwable ignored) {
                }
                if (smsSentReceiver == this) smsSentReceiver = null;
                final boolean ok = failures.get() == 0;
                Log.d(TAG, "sendSms to=" + to + " ok=" + ok + " parts=" + total
                        + " failures=" + failures.get());
                if (ok) MessageFragment.insertSentSms(appCtx, to, body);
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (!isAdded()) return;
                    if (ok) {
                        UIHelper.showCustomDialog(requireContext(), "短信已发送", null, 1500);
                        try {
                            requireSubActivity().onBackPressed();
                        } catch (Throwable ignored) {
                        }
                    } else {
                        UIHelper.showCustomDialog(requireContext(), "发送失败，请重试", null, 1500);
                    }
                });
            }
        };
        smsSentReceiver = receiver;
        IntentFilter filter = new IntentFilter(ACTION_SMS_SENT);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                appCtx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                appCtx.registerReceiver(receiver, filter);
            }
        } catch (Throwable t) {
            Log.e(TAG, "register sms receiver failed", t);
            smsSentReceiver = null;
            UIHelper.showCustomDialog(ctx, "发送失败，请重试", null, 1500);
            return;
        }
        ArrayList<PendingIntent> sentIntents = new ArrayList<>();
        int piFlags = PendingIntent.FLAG_ONE_SHOT;
        if (Build.VERSION.SDK_INT >= 23) piFlags |= PendingIntent.FLAG_IMMUTABLE;
        for (int i = 0; i < total; i++) {
            Intent fi = new Intent(ACTION_SMS_SENT);
            fi.setPackage(appCtx.getPackageName());
            sentIntents.add(PendingIntent.getBroadcast(appCtx, reqBase + i, fi, piFlags));
        }
        try {
            if (total == 1) {
                sm.sendTextMessage(to, null, body, sentIntents.get(0), null);
            } else {
                sm.sendMultipartTextMessage(to, null, parts, sentIntents, null);
            }
        } catch (Throwable t) {
            Log.e(TAG, "sendSms failed to=" + to, t);
            unregisterSmsReceiver();
            UIHelper.showCustomDialog(ctx, "发送失败，请重试", null, 1500);
        }
    }
}