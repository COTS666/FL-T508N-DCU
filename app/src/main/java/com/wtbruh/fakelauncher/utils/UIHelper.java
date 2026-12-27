package com.wtbruh.fakelauncher.utils;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.preference.PreferenceManager;

import com.wtbruh.fakelauncher.MainActivity;
import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.ui.fragment.settings.SubSettingsFragment;
import com.wtbruh.fakelauncher.ui.widget.FitTextView;

import java.io.File;

public class UIHelper {
    public final static int
            EXIT_METHOD_DPAD = 0,
            EXIT_METHOD_DIALER = 1;

    private static long activityLaunchLastTriggerTime = 0;
    private static final long DEBOUNCE_TIME = 300;

    /**
     * <h3>Text editor | 文本内容编辑器</h3>
     * <p>Custom input method for scenes that require input,<br>
     * accepts back key, star key, pound key, and 0~9.</p>
     * 为程序内需要输入文本的场景而自定义的小输入法，<br>
     * 接受Back键、*#键和0~9键</p>
     *
     * @param keyCode 输入的键值 | the keycode user input
     * @param content 输入前文本框里的文本内容 | current content in TextView
     * @return 最终文本内容 | final content
     */
    public static String textEditor(int keyCode, String content) {
        return switch (keyCode) {
            case KeyEvent.KEYCODE_BACK -> content.isEmpty() ? content : content.substring(0, content.length() - 1);
            case KeyEvent.KEYCODE_POUND -> content + "#";
            case KeyEvent.KEYCODE_STAR -> content + "*";
            default -> {
                int num = keyCode - KeyEvent.KEYCODE_0;
                yield content + num;
            }
        };
    }

    /**
     * 检查用户当前设置的退出方式
     *
     * @param context 上下文 | Context object
     * @param expected 预期的退出方式 | the exit method you expected
     * @return 如果与预期不符，返回false，否则返回true | If it does not match the expectations, return false, or return true
     */
    public static boolean checkExitMethod(Context context, int expected) {
        SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(context);
        String[] valueArray = context.getResources().getStringArray(R.array.pref_exit_fakeui_method);
        String exitMethod = pref.getString(SubSettingsFragment.PREF_EXIT_FAKEUI_METHOD, valueArray[0]);
        return exitMethod.equals(valueArray[expected]);
    }

    /**
     * 清理旧版安全密码退出配置：
     * - 已移除的 passwd 退出方式回退为 dpad；
     * - 拨号暗码配置从旧键迁移到 exit_fakeui_config_dialer；
     * - 删除旧退出密码键，不保留默认密码。
     */
    public static void migrateLegacyExitSettings(Context context) {
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
        SharedPreferences.Editor editor = sp.edit();
        boolean changed = false;
        String method = sp.getString(SubSettingsFragment.PREF_EXIT_FAKEUI_METHOD, "dpad");
        if (!"dpad".equals(method) && !"dialer".equals(method)) {
            editor.putString(SubSettingsFragment.PREF_EXIT_FAKEUI_METHOD, "dpad");
            method = "dpad";
            changed = true;
        }
        if (sp.contains("exit_fakeui_config_passwd")) {
            String legacyCode = sp.getString("exit_fakeui_config_passwd", "");
            if ("dialer".equals(method)
                    && !sp.contains(SubSettingsFragment.PREF_EXIT_FAKEUI_CONFIG_DIALER)
                    && legacyCode != null && !legacyCode.trim().isEmpty()) {
                editor.putString(SubSettingsFragment.PREF_EXIT_FAKEUI_CONFIG_DIALER, legacyCode);
            }
            editor.remove("exit_fakeui_config_passwd");
            changed = true;
        }
        if (changed) editor.apply();
    }

    /**
     * Simple intent maker | 简易Intent速成
     * @param activity 你的Activity对象 | the current activity
     * @param cls 要启动的Activity的class | the class object of the activity you wanna launch
     * @return intent
     */
    public static Intent makeIntent(Activity activity, Class<?> cls) {
        return new Intent().setClass(activity, cls).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }

    /**
     * <h3>Intent Starter | Intent启动器</h3>
     * <p>Simple package for starting intent<br>
     * 启动intent的简单封装</p>
     *
     * @param activity 你的Activity对象 | the current activity
     * @param cls 要启动的Activity的class | the class object of the activity you wanna launch
     */
    /**
     * 硬切模式：按真实设置开关把系统三项动画缩放置 0 / 恢复原值。
     */
    public static boolean applySystemAnimations(Context context) {
        if (context == null) return false;
        final String[] keys = {
                android.provider.Settings.Global.WINDOW_ANIMATION_SCALE,
                android.provider.Settings.Global.TRANSITION_ANIMATION_SCALE,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE
        };
        final String[] origKeys = {
                "sys_anim_orig_window_scale",
                "sys_anim_orig_transition_scale",
                "sys_anim_orig_animator_scale"
        };
        try {
            SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
            boolean disable = sp.getBoolean(SubSettingsFragment.PREF_DISABLE_ANIMATIONS, true);
            android.content.ContentResolver cr = context.getContentResolver();
            if (disable) {
                SharedPreferences.Editor editor = sp.edit();
                for (int i = 0; i < keys.length; i++) {
                    if (!sp.contains(origKeys[i])) {
                        float cur = android.provider.Settings.Global.getFloat(cr, keys[i], 1f);
                        // 旧版本可能已经把值写成 0 且没记过原值，此时按系统默认 1.0 记录
                        editor.putFloat(origKeys[i], cur > 0f ? cur : 1f);
                    }
                }
                editor.apply();
                for (String key : keys) {
                    android.provider.Settings.Global.putFloat(cr, key, 0f);
                }
            } else {
                SharedPreferences.Editor editor = sp.edit();
                for (int i = 0; i < keys.length; i++) {
                    float orig = sp.getFloat(origKeys[i], 1f);
                    android.provider.Settings.Global.putFloat(cr, keys[i], orig > 0f ? orig : 1f);
                    editor.remove(origKeys[i]);
                }
                editor.apply();
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 兼容旧调用：按开关应用系统动画设置。 */
    public static void disableSystemAnimations(Context context) {
        applySystemAnimations(context);
    }

    public static void intentStarter(Activity activity, Class<?> cls) {
        if (intentStarterDebounce(cls)) return;
        activity.startActivity(makeIntent(activity, cls));
        // Disable transition anim
        // 去掉过渡动画
        activity.overridePendingTransition(0, 0);
    }

    /**
     * Do exit now!!! | 现在给我退出软件！！！
     * @param activity 你的Activity对象 | the current activity
     */
    public static void doExit(Activity activity) {
        if (intentStarterDebounce(MainActivity.class)) return;
        activity.startActivity(
                makeIntent(activity, MainActivity.class)
                        .putExtra(MainActivity.EXTRA_EXIT, true)
        );
    }

    /**
     * Resize views with given scale<br>
     * 用所给比例缩放控件
     * @param scale 缩放比例 | zoom scale
     * @param view 需要调整的控件 | View that needs resize
     * @param fitWidthViews 需要在该控件完成缩放后适配宽度的TextView | TextViews that need fit its width after the view finished resizing
     */
    public static void resizeView(float scale, View view, FitTextView... fitWidthViews) {
        resizeViewWithCustomListener(scale, view,
                fitWidthViews.length >0? getFitWidthViewsListener(view, fitWidthViews): null);
    }

    /**
     * 首次布局前直接按比例放大控件高度：不改动已经 inflate 好的 dp 高度语义，
     * 避免“先按原尺寸画一帧、post 后再放大”导致打开页面抖一下。
     */
    public static void prescaleViewHeight(float scale, View... views) {
        if (views == null) return;
        for (View view : views) {
            if (view == null) continue;
            ViewGroup.LayoutParams lp = view.getLayoutParams();
            if (lp != null && lp.height > 0) {
                lp.height = (int) (lp.height * scale);
                view.setLayoutParams(lp);
            }
        }
    }

    /**
     * Do fitWidth() after resizing<br>
     * 用于在调整高度完毕后调用fitWidth()
     * @param view 需要调整的控件 | View that needs resize
     * @param fitWidthViews 需要在该控件完成缩放后适配宽度的TextView | TextViews that need fit its width after the view finished resizing
     */
    public static ViewTreeObserver.OnGlobalLayoutListener getFitWidthViewsListener(View view, FitTextView... fitWidthViews) {
        return new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                view.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                for (FitTextView fitWidthView : fitWidthViews) {
                    fitWidthView.fitWidth();
                }
            }
        };
    }

    /**
     * Resize views with given scale, custom listener will be triggered after finished resizing<br>
     * 用所给比例缩放控件，操作完成后会触发监听器
     * @param scale 缩放比例 | zoom scale
     * @param view 需要调整的控件 | View that needs resize
     * @param listener Listener | 监听器
     */
    public static void resizeViewWithCustomListener(float scale, View view, ViewTreeObserver.OnGlobalLayoutListener listener) {
        view.post(() -> {
            if (view.getLayoutParams().height > 0) {
                view.getLayoutParams().height = (int) (view.getHeight() * scale);
            }
            if (listener != null) view.getViewTreeObserver().addOnGlobalLayoutListener(listener);
            view.requestLayout();
        });
    }

    /**
     * <h3>Intent Starter Debounce<br>
     * Intent启动器 防抖机制</h3>
     * <p>Prevent calling intentStarter too frequently<br>
     * 防止过于频繁地调用intentStarter</p>
     *
     * @param cls 要启动的Activity的class | the class object of the activity you wanna launch
     * @return true为调用过于频繁，false为调用频率正常 | true means too frequently, false means normal
     */
    public static boolean intentStarterDebounce(Class<?> cls) {
        // Only trigger intent starter at regularly intervals
        // 只在一定间隔时间内触发代码执行
        long currentTime = System.currentTimeMillis();
        if (currentTime - activityLaunchLastTriggerTime <= DEBOUNCE_TIME) return true;
        activityLaunchLastTriggerTime = currentTime;
        // If the activity is already on top, do not launch
        return ApplicationHelper.topActivity.contains(cls.getSimpleName());
    }

    /**
     * <h3>Method Call Debounce<br>
     * 防抖机制</h3>
     * <p>Prevent calling method too frequently<br>
     * 防止过于频繁地调用showDialog</p>
     *
     * @return true为调用过于频繁，false为调用频率正常 | true means too frequently, false means normal
     */
    public static boolean debounce(long lastTriggerTime, long expectedGap) {
        long currentTime = System.currentTimeMillis();
        return currentTime - lastTriggerTime <= expectedGap;
    }

    /**
     * <h3>Custom dialog | 自定义弹窗</h3>
     * <p>Imitate the style of dialog in feature phone<br>
     * 模仿老人机的弹窗样式</p>
     * @param context 上下文 | Context object
     * @param msgResId 要显示的文本的资源id | the resources id of message texts
     * @param listener 按键监听器 | key listener
     */
    public static Dialog showCustomDialog(Context context, int msgResId, DialogInterface.OnKeyListener listener) {
        return showCustomDialog(context, context.getString(msgResId), listener, 1500);
    }

    /**
     * 自定义弹窗（可传入格式化后的文字；autoCloseMs<=0 表示不自动关闭，用于需要按键确认的弹窗）
     */
    public static Dialog showCustomDialog(Context context, CharSequence msg, DialogInterface.OnKeyListener listener, long autoCloseMs) {
        // Load custom layout
        // 加载自制布局
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_custom, null, false);
        // Set message
        // 设置消息文本
        TextView messageTv = view.findViewById(R.id.dialogMessage);
        // 弹窗在主界面（未放大字号）与子页（1.5 倍字体）下都要同一物理字号：
        // 统一 px 固定标题 30px；正文按每行实际宽度计算合适字号，避免“联系人已保存”这类短句被硬折行
        TextView titleTv = view.findViewById(R.id.dialogTitle);
        if (titleTv != null) titleTv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 30f);
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int msgLen = msg == null ? 0 : msg.length();
        float msgSizePx = 51f;
        if (msg != null && msgLen > 0) {
            int availPx = (int) (dm.widthPixels * 0.92f) - (int) (36f * dm.density) - 4;
            float maxUnits = 1f;
            for (String line : msg.toString().split("\n", -1)) {
                float units = 0f;
                for (int i = 0; i < line.length(); i++) {
                    char ch = line.charAt(i);
                    units += ch > 127 ? 1.0f : 0.56f;
                }
                if (units > maxUnits) maxUnits = units;
            }
            float fit = availPx / maxUnits;
            if (fit >= 26f) {
                msgSizePx = Math.min(51f, fit);
            } else if (msgLen <= 48) {
                msgSizePx = 34f;
            } else {
                msgSizePx = 30f;
            }
        }
        messageTv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, msgSizePx);
        messageTv.setText(msg);

        AlertDialog.Builder builder = new AlertDialog.Builder(context, R.style.Theme_FakeLauncher_Dialog);
        AlertDialog dialog = builder.setView(view).create();
        // Touch event is not allowed
        // 杜绝触屏操作，不然穿帮了
        dialog.setCanceledOnTouchOutside(false);
        dialog.setCancelable(false);
        dialog.show();
        // 提醒框/确认框显示期间，底层页面禁止一切操作：所有按键在这里统一吞掉，
        // 只把事件转交给需要的确认监听器（无监听器的提醒框直接忽略全部按键，等自动关闭）
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (listener == null) {
                // 纯提醒框：吞掉所有按键，等到自动关闭
                return true;
            }
            // 确认框：BACK 仅用于取消（关闭弹窗），其余按键交给确认监听器，绝不穿透底层
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.getAction() == KeyEvent.ACTION_UP) d.dismiss();
                return true;
            }
            try { listener.onKey(d, keyCode, event); } catch (Throwable ignored) { }
            return true;
        });

        Window window = dialog.getWindow();
        if (window != null) {
            // 彻底禁止触屏：Dialog 是独立 Window，Activity 的 dispatchTouchEvent 拦不到它；
            // 设为 NOT_TOUCHABLE 后触摸会穿透到底层 MainActivity/SubActivity，而它们也统一吞掉触摸
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
            // Disable transition anim
            // 去掉过渡动画
            window.setWindowAnimations(0);
            window.setLayout((int) (dm.widthPixels * 0.92f), WindowManager.LayoutParams.WRAP_CONTENT);
            window.setGravity(Gravity.CENTER);
        }

        // 默认展示 1.5 秒后关闭
        if (autoCloseMs > 0) {
            new Handler().postDelayed(() -> {
                if (dialog.isShowing()) dialog.dismiss();
            }, autoCloseMs);
        }
        return dialog;
    }

    /**
     * 拨打电话：没授权 CALL_PHONE 就先申请权限；有权限就发 ACTION_CALL 直接拨出
     *
     * @param activity Activity（用于申请权限）
     * @param number   电话号码
     * @return true 已发起拨号（或已发起权限申请）
    /**
     * 带输入框的弹窗（物理键盘输入，Enter 确定）
     * 自绘 Dialog（dialog_input.xml）：标题条 + 输入框 + 内置“确定/取消”按钮，
     * 不用系统 AlertDialog 底部按钮栏，避免底部软键“一下子出现一下子消失”。
     */
    public static void showInputDialog(android.content.Context context, CharSequence title, String initial, boolean digitsOnly, java.util.function.Consumer<String> onDone) {
        android.app.Dialog dialog = new android.app.Dialog(context, R.style.Theme_FakeLauncher_Dialog);
        View root = LayoutInflater.from(context).inflate(R.layout.dialog_input, null, false);
        android.widget.TextView titleTv = root.findViewById(R.id.dialogInputTitle);
        android.widget.EditText et = root.findViewById(R.id.dialogInput);
        android.widget.TextView positive = root.findViewById(R.id.dialogInputPositive);
        android.widget.TextView negative = root.findViewById(R.id.dialogInputNegative);
        if (title != null) titleTv.setText(title);
        // 与提醒框标题字号统一（固定 px，不随子页 1.5 倍字体放大而被裁字）
        titleTv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 30f);
        et.setHint(title == null ? "" : title);
        final StringBuilder value = new StringBuilder(initial == null ? "" : initial);
        et.setText(value.toString());
        // 关键：不再用系统 EditText 编辑/系统输入法（会弹安卓键盘穿帮），
        // 输入框只做显示，所有输入由下面的物理键盘 OnKeyListener 接管。
        et.setFocusable(false);
        et.setFocusableInTouchMode(false);
        et.setCursorVisible(false);
        et.setInputType(android.text.InputType.TYPE_NULL);
        et.setBackgroundResource(android.R.drawable.edit_text);
        dialog.setContentView(root);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setCancelable(false);
        final boolean[] done = {false};
        Runnable confirm = () -> {
            if (done[0]) return;
            done[0] = true;
            String v = value.toString().trim();
            dialog.dismiss();
            if (onDone != null) onDone.accept(v);
        };
        positive.setOnClickListener(v -> confirm.run());
        negative.setOnClickListener(v -> dialog.dismiss());
        final int[] lastKeyCode = {-1};
        final int[] cycleIndex = {0};
        final long[] lastTime = {0};
        // 输入弹窗显示期间底层禁止一切操作：所有按键由弹窗接管
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                // 长按连发直接吞掉，避免一次连发塞入一串字符
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                // 有内容先删一个字；删空后再按返回才取消弹窗
                if (value.length() > 0) {
                    value.deleteCharAt(value.length() - 1);
                    et.setText(value.toString());
                } else {
                    d.dismiss();
                }
                lastKeyCode[0] = -1;
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
                confirm.run();
                return true;
            }
            if (digitsOnly) {
                if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
                    if (value.length() < 24) value.append((char) ('0' + keyCode - KeyEvent.KEYCODE_0));
                } else if (keyCode == KeyEvent.KEYCODE_STAR) {
                    if (value.length() < 24) value.append('*');
                } else if (keyCode == KeyEvent.KEYCODE_POUND) {
                    if (value.length() < 24) value.append('#');
                }
                et.setText(value.toString());
                return true;
            }
            // 拼音/文字：老式九宫格连按选字母（2=abc, 3=def, ... 9=wxyz），同键 0.9 秒内连按轮换
            final String[] map = {" ", "1", "abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz"};
            long now = System.currentTimeMillis();
            boolean handled = false;
            if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
                int digit = keyCode - KeyEvent.KEYCODE_0;
                if (digit >= 2 && digit <= 9) {
                    String letters = map[digit];
                    if (lastKeyCode[0] == keyCode && now - lastTime[0] < 900 && value.length() > 0) {
                        cycleIndex[0] = (cycleIndex[0] + 1) % letters.length();
                        value.setCharAt(value.length() - 1, letters.charAt(cycleIndex[0]));
                    } else {
                        cycleIndex[0] = 0;
                        if (value.length() < 80) value.append(letters.charAt(0));
                    }
                    lastKeyCode[0] = keyCode;
                    lastTime[0] = now;
                    handled = true;
                } else if (digit == 0) {
                    if (value.length() < 80) value.append(' ');
                    lastKeyCode[0] = -1;
                    handled = true;
                } else {
                    if (value.length() < 80) value.append('1');
                    lastKeyCode[0] = -1;
                    handled = true;
                }
            } else if (keyCode == KeyEvent.KEYCODE_STAR) {
                if (value.length() < 80) value.append('*');
                lastKeyCode[0] = -1;
                handled = true;
            } else if (keyCode == KeyEvent.KEYCODE_POUND) {
                if (value.length() < 80) value.append(' ');
                lastKeyCode[0] = -1;
                handled = true;
            }
            if (handled) et.setText(value.toString());
            return true;
        });
        Window w = dialog.getWindow();
        if (w != null) {
            // 输入弹窗也彻底禁用触屏，只允许物理按键输入与操作
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            w.setWindowAnimations(0);
            DisplayMetrics dm = context.getResources().getDisplayMetrics();
            w.setLayout((int) (dm.widthPixels * 0.92f), WindowManager.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
        }
        dialog.show();
    }

    /**
     * 功能机确认框：底部左右软键显示“确认 / 返回”，中键/确定/左软键确认，返回键取消，其它按键全部吞掉
     * 弹窗显示期间把底层页面的底部软键临时替换为确认/返回，关闭后原样恢复
     */
    public static Dialog showConfirmDialog(Context context, CharSequence msg, Runnable onConfirm) {
        Activity act = findActivity(context);
        com.wtbruh.fakelauncher.SubActivity sub = act instanceof com.wtbruh.fakelauncher.SubActivity
                ? (com.wtbruh.fakelauncher.SubActivity) act : null;
        if (sub != null) {
            sub.beginConfirmFooter(context.getString(R.string.dialog_soft_confirm),
                    context.getString(R.string.common_rightButton));
        }
        Dialog dialog = showCustomDialog(context, msg, (d, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_UP
                    && (keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_MENU)) {
                d.dismiss();
                if (onConfirm != null) onConfirm.run();
            }
            return true;
        }, 0);
        if (sub != null) {
            dialog.setOnDismissListener(d -> {
                if (!sub.isFinishing() && !sub.isDestroyed()) sub.endConfirmFooter();
            });
        }
        return dialog;
    }

    /**
     * 两级确认删除框：第一次确认后再弹第二次确认，第二次确认通过才真正执行删除。
     * 底部软键用深度计数维持“确认 / 返回”，两级之间不会把软键提前还原成原页面。
     */
    public static void showDoubleConfirmDialog(Context context, CharSequence firstMsg,
                                               CharSequence secondMsg, Runnable onConfirm) {
        showConfirmDialog(context, firstMsg, () ->
                showConfirmDialog(context, secondMsg, onConfirm));
    }

    /** 从 Context 包装链里找到宿主 Activity */
    private static Activity findActivity(Context context) {
        Context c = context;
        while (c instanceof android.content.ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    /**
     * 真实拨号（通过 SIM 卡）：交给系统 Telecom 的真实通话服务，
     * 通话界面仍由功能机全屏覆盖层显示；无 SIM/无权限/未设默认拨号器时用功能机弹窗提示。
     */
    public static Dialog showCallingDialog(Context context, String name, String number) {
        String num = number == null ? "" : number.trim();
        String nm = name == null ? "" : name.trim();
        int result = com.wtbruh.fakelauncher.service.RealCallService.startOutgoingCall(context, nm, num);
        if (result == com.wtbruh.fakelauncher.service.RealCallService.RESULT_OK) {
            return null;
        }
        String msg;
        if (result == com.wtbruh.fakelauncher.service.RealCallService.RESULT_NO_SIM) {
            msg = "未插入SIM卡";
        } else if (result == com.wtbruh.fakelauncher.service.RealCallService.RESULT_NO_PERMISSION) {
            msg = "未授予拨号权限";
        } else if (result == com.wtbruh.fakelauncher.service.RealCallService.RESULT_NOT_DEFAULT_DIALER) {
            msg = "请先设为默认电话应用";
        } else {
            msg = "拨号失败";
        }
        return showCustomDialog(context, msg, null, 1500);
    }

    /**
     * 拨号前的基础校验：只检查号码非空；真实外呼由 showCallingDialog 交给 RealCallService 执行。
     */
    public static boolean dial(Activity activity, String number) {
        if (activity == null || number == null) return false;
        number = number.trim();
        if (number.isEmpty()) return false;
        return true;
    }

    /**
     * Disable touchscreen through moving files in /dev/input<br>
     * 通过变动/dev/input内的文件来实现禁用触控
     * @param state true为启用触控，false为禁用触控 | true means enable touch, false means disable touch
     * @param context 上下文对象 | Context object
     */
    public static void setTouchscreenState(boolean state, Context context) {
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
        File dir = context.getFilesDir().getAbsoluteFile();
        String dirPath = dir.getPath();
        boolean isInputExists = !getTouchscreenState(context);
        String[] disable_cmd = {
                "cp -pr /dev/input/ " + dirPath,
                "rm $(getevent -pl 2>&1 | sed -n '/^add/{h}/ABS_MT_TOUCH/{x;s/[^/]*//p}')"
        };
        String[] enable_cmd = {
                "cp -pr " + dirPath + "/input /dev",
                "rm -rf " + dirPath + "/input"
        };
        if (state && isInputExists) {
            PrivilegeProvider.runCommand(PrivilegeProvider.PRIVILEGE_ROOT, enable_cmd);
        } else if (!state && !isInputExists && sp.getBoolean(SubSettingsFragment.PREF_ENHANCED_TOUCH_BLOCKING, false)) {
            PrivilegeProvider.runCommand(PrivilegeProvider.PRIVILEGE_ROOT, disable_cmd);
        }
    }

    /**
     * Get touchscreen state by checking if dir "input" exists in app private dir
     * 通过检查应用私有目录内是否存在目录"input"来判断触控禁用状态
     * @param context 上下文 | Context
     * @return true为工作中，false为已禁用 | true refers to working, false refers to disabled
     */
    public static boolean getTouchscreenState(Context context) {
        return !new File(context.getFilesDir().getAbsoluteFile(), "input").exists();
    }

}
