package com.wtbruh.fakelauncher.ui.fragment.phone;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.ui.fragment.BaseFragment;
import com.wtbruh.fakelauncher.utils.PhoneUiMemory;
import com.wtbruh.fakelauncher.utils.UIHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * 伪装界面里的「设置」：功能机风格的多级设置菜单。
 * 首页列出 12 个设置分类（情景模式/声音/显示/通话/短信/网络/时间/安全/存储/应用/恢复出厂/关于手机），
 * 确定键进入二级页面，可切换开关项和选项项（状态保存在 fake_settings 里）。
 * 隐藏入口：设置首页按 MENU(菜单) 键 → 原来的安全密码页（退出伪装 / 进入真实 FakeL 设置）。
 */
public class FakeSettingsFragment extends BaseFragment {

    private final static String TAG = "FakeSettingsFragment";
    private final static String PREF_NAME = "fake_settings";

    private final static int KIND_HEADER = 0;
    private final static int KIND_PAGE = 1;
    private final static int KIND_INFO = 2;
    private final static int KIND_TOGGLE = 3;
    private final static int KIND_OPTION = 4;
    private final static String KEY_CURSOR_PREFIX = "settings_cursor_";
    private final static String KEY_OFFSET_PREFIX = "settings_offset_";

    /** 设置菜单的一行 */
    private static class Row {
        int kind;
        String icon;
        int color;
        String title;
        String value;
        String key;
        String defVal;
        String[] options;
        String page;
    }

    private static Row header(String title) {
        Row r = new Row();
        r.kind = KIND_HEADER;
        r.title = title;
        return r;
    }

    private static Row page(String icon, int color, String title, String page) {
        Row r = new Row();
        r.kind = KIND_PAGE;
        r.icon = icon;
        r.color = color;
        r.title = title;
        r.page = page;
        return r;
    }

    private static Row info(String title, String value) {
        Row r = new Row();
        r.kind = KIND_INFO;
        r.title = title;
        r.value = value;
        return r;
    }

    private static Row toggle(String key, String title, boolean def) {
        Row r = new Row();
        r.kind = KIND_TOGGLE;
        r.key = key;
        r.title = title;
        r.defVal = def ? "1" : "0";
        return r;
    }

    private static Row option(String key, String title, String def, String... options) {
        Row r = new Row();
        r.kind = KIND_OPTION;
        r.key = key;
        r.title = title;
        r.defVal = def;
        r.options = options;
        return r;
    }

    private SharedPreferences mSp;
    private String mPage = "main";
    private String mTitle = "";
    private List<Row> mRows = new ArrayList<>();
    private int mIndex = 0;
    private RecyclerView mList;
    private RowAdapter mAdapter;

    public FakeSettingsFragment() {
        // Required empty public constructor
    }

    public static FakeSettingsFragment newInstance() {
        return new FakeSettingsFragment();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mSp = requireContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        rootView = inflater.inflate(R.layout.fragment_fake_settings, container, false);
        mList = rootView.findViewById(R.id.fake_settings_list);
        mList.setLayoutManager(new LinearLayoutManager(requireContext()));
        mAdapter = new RowAdapter();
        mList.setAdapter(mAdapter);
        showPage("main");
        return rootView;
    }

    @Override
    public void onResume() {
        setFooterBar(L_DEFAULT, R_DEFAULT);
        super.onResume();
    }

    @Override
    public CharSequence getPageTitle() {
        if (!isAdded()) return null;
        return mTitle;
    }

    /**
     * 切换页面并刷新列表
     */
    private void showPage(String page) {
        if (mAdapter != null && mList != null && mPage != null && !mRows.isEmpty()) {
            PhoneUiMemory.saveSelectedOffset(mList, KEY_OFFSET_PREFIX + mPage, mIndex);
        }
        mPage = page;
        mTitle = titleOf(page);
        if ("profile".equals(page)) {
            // 兼容上一版为防截断临时缩写的存档值
            String rt = mSp.getString("prof_ring_type", "");
            if ("响铃+振动".equals(rt)) mSp.edit().putString("prof_ring_type", "响铃并振动").apply();
            else if ("先振后铃".equals(rt)) mSp.edit().putString("prof_ring_type", "先振动后响铃").apply();
        } else if ("datetime".equals(page)) {
            String tf = mSp.getString("dt_format", "");
            if ("24小时制".equals(tf)) mSp.edit().putString("dt_format", "24 小时制").apply();
            else if ("12小时制".equals(tf)) mSp.edit().putString("dt_format", "12 小时制").apply();
        }
        mRows.clear();
        mRows.addAll(buildRows(page));
        int saved = PhoneUiMemory.getInt(KEY_CURSOR_PREFIX + page, -1);
        if (saved >= 0 && saved < mRows.size() && mRows.get(saved).kind != KIND_HEADER) {
            mIndex = saved;
        } else {
            mIndex = firstSelectable();
        }
        if (mAdapter != null) {
            mAdapter.notifyDataSetChanged();
            if (!PhoneUiMemory.restoreSelectedOffset(mList, KEY_OFFSET_PREFIX + page, mIndex)) {
                mList.scrollToPosition(mIndex);
            }
        }
        rememberIndex();
        if (isAdded()) {
            requireSubActivity().updateTitleBar();
        }
    }

    private void rememberIndex() {
        if (mPage != null && mIndex >= 0 && mIndex < mRows.size()) {
            PhoneUiMemory.putInt(KEY_CURSOR_PREFIX + mPage, mIndex);
        }
    }

    private String parentPage(String page) {
        return "profile_edit".equals(page) ? "profile" : "main";
    }

    private String titleOf(String page) {
        return switch (page) {
            case "main" -> "设置";
            case "profile" -> "情景模式";
            case "profile_edit" -> "模式设置";
            case "sound" -> "声音设置";
            case "display" -> "显示设置";
            case "call" -> "通话设置";
            case "sms" -> "短信设置";
            case "network" -> "网络设置";
            case "datetime" -> "时间与日期";
            case "security" -> "安全设置";
            case "storage" -> "存储";
            case "reset" -> "恢复出厂设置";
            case "about" -> "关于手机";
            default -> "设置";
        };
    }

    private int firstSelectable() {
        for (int i = 0; i < mRows.size(); i++) {
            if (mRows.get(i).kind != KIND_HEADER) return i;
        }
        return 0;
    }

    private List<Row> buildRows(String page) {
        List<Row> l = new ArrayList<>();
        switch (page) {
            case "main" -> {
                l.add(page("模", 0xFFE67E22, "情景模式", "profile"));
                l.add(page("声", 0xFF3498DB, "声音设置", "sound"));
                l.add(page("显", 0xFF9B59B6, "显示设置", "display"));
                l.add(page("通", 0xFF2ECC71, "通话设置", "call"));
                l.add(page("信", 0xFF1ABC9C, "短信设置", "sms"));
                l.add(page("网", 0xFF2980B9, "网络设置", "network"));
                l.add(page("时", 0xFF16A085, "时间与日期", "datetime"));
                l.add(page("安", 0xFFE74C3C, "安全设置", "security"));
                l.add(page("存", 0xFFF39C12, "存储", "storage"));
                l.add(page("厂", 0xFF7F8C8D, "恢复出厂设置", "reset"));
                l.add(page("关", 0xFF34495E, "关于手机", "about"));
            }
            case "profile" -> {
                l.add(header("模式"));
                l.add(option("prof_mode", "当前模式", "标准", "标准", "静音", "会议", "户外"));
                l.add(page("标", 0xFFE67E22, "模式设置", "profile_edit"));
                l.add(option("prof_ring_type", "响铃方式", "响铃并振动", "响铃并振动", "仅响铃", "仅振动", "先振动后响铃"));
                l.add(header("定时"));
                l.add(toggle("prof_timer", "定时切换", false));
                l.add(info("切换时段", "22:00 - 07:00"));
            }
            case "profile_edit" -> {
                l.add(header("标准模式"));
                l.add(option("pe_ring", "来电铃声", "铃声 1", "铃声 1", "铃声 2", "铃声 3", "经典铃声"));
                l.add(option("pe_msg", "短信提示", "提示音1", "提示音1", "提示音2", "静音"));
                l.add(option("pe_vol", "铃声音量", "3", "1", "2", "3", "4", "5"));
                l.add(toggle("pe_vibrate", "振动", true));
                l.add(toggle("pe_keypad", "按键音", true));
                l.add(info("提示", "选择后立即生效"));
            }
            case "sound" -> {
                l.add(header("铃声"));
                l.add(option("snd_ring", "来电铃声", "铃声 1", "铃声 1", "铃声 2", "铃声 3", "经典铃声"));
                l.add(option("snd_msg", "短信提示", "提示音1", "提示音1", "提示音2", "静音"));
                l.add(option("snd_alarm", "闹钟铃声", "经典闹钟", "经典闹钟", "鸟鸣", "轻音乐"));
                l.add(option("snd_volume", "铃声音量", "3", "1", "2", "3", "4", "5"));
                l.add(header("提示"));
                l.add(toggle("snd_keypad", "按键音", true));
                l.add(toggle("snd_dialtone", "拨号按键音", true));
                l.add(toggle("snd_vibrate", "振动", true));
                l.add(toggle("snd_boot", "开机铃声", true));
            }
            case "display" -> {
                l.add(header("屏幕"));
                l.add(option("dsp_wallpaper", "壁纸", "山景", "山景", "日出", "海洋", "简约"));
                l.add(option("dsp_timeout", "背光时间", "15 秒", "10 秒", "15 秒", "30 秒", "1 分钟"));
                l.add(option("dsp_bright", "亮度", "自动", "自动", "20%", "50%", "80%", "100%"));
                l.add(option("dsp_font", "字体大小", "大", "标准", "大", "特大"));
                l.add(header("显示"));
                l.add(toggle("dsp_dark", "按键灯", true));
                l.add(toggle("dsp_eye", "省电模式", false));
                l.add(toggle("dsp_statusbar", "显示运营商名称", true));
            }
            case "call" -> {
                l.add(header("通话"));
                l.add(toggle("call_waiting", "呼叫等待", false));
                l.add(toggle("call_forward", "呼叫转移", false));
                l.add(toggle("call_id", "来电显示", true));
                l.add(toggle("call_redial", "自动重拨", false));
                l.add(toggle("call_minute", "通话分钟提醒", false));
                l.add(header("本机"));
                l.add(info("本机号码", "未插入 SIM 卡"));
                l.add(info("语音信箱", "未设置"));
                l.add(info("IP 快捷拨号", "未设置"));
            }
            case "sms" -> {
                l.add(header("短信"));
                l.add(toggle("sms_tone", "短信提示音", true));
                l.add(toggle("sms_report", "状态报告", true));
                l.add(toggle("sms_sign", "短信签名", false));
                l.add(info("短信中心号码", "未设置"));
                l.add(header("高级"));
                l.add(toggle("sms_split", "长短信自动拆分", true));
                l.add(option("sms_store", "短信存储位置", "手机", "手机", "SIM 卡"));
            }
            case "network" -> {
                l.add(header("移动网络"));
                l.add(toggle("net_airplane", "飞行模式", false));
                l.add(info("移动网络", "无服务"));
                l.add(toggle("net_roam", "数据漫游", false));
                l.add(option("net_mode", "网络模式", "自动", "自动", "2G", "3G", "4G"));
                l.add(info("接入点名称 (APN)", "›"));
                l.add(header("无线连接"));
                l.add(toggle("net_data", "数据连接", false));
                l.add(toggle("net_bt", "蓝牙", false));
            }
            case "datetime" -> {
                l.add(header("时间与日期"));
                l.add(toggle("dt_auto", "自动确定时间", true));
                l.add(option("dt_format", "时间格式", "24 小时制", "24 小时制", "12 小时制"));
                l.add(option("dt_date", "日期格式", "年-月-日", "年-月-日", "月-日-年", "日-月-年"));
                l.add(info("时区", "GMT+08:00"));
                l.add(toggle("dt_lunar", "显示农历", true));
            }
            case "security" -> {
                l.add(header("安全"));
                l.add(option("sec_lock", "屏幕锁定", "无", "无", "滑动", "密码"));
                l.add(info("锁屏密码", "未设置"));
                l.add(toggle("sec_sim", "SIM 卡锁定", false));
                l.add(toggle("sec_privacy", "隐私保护", false));
                l.add(header("密码"));
                l.add(info("PIN 码", "未设置"));
                l.add(info("PUK 码", "未设置"));
                l.add(toggle("sec_unknown", "开机自动锁键盘", false));
            }
            case "storage" -> {
                l.add(header("手机存储"));
                l.add(info("总容量", "128 MB"));
                l.add(info("已用空间", "23.6 MB"));
                l.add(info("可用空间", "104.4 MB"));
                l.add(header("分类"));
                l.add(info("短信", "126 条"));
                l.add(info("联系人", "58 位"));
                l.add(info("通话记录", "42 条"));
                l.add(info("相册", "18 张"));
                l.add(info("音乐", "6 首"));
                l.add(header("存储清理"));
                Row clean = info("整理存储", "›");
                clean.key = "action_clean";
                l.add(clean);
            }
            case "reset" -> {
                l.add(header("恢复出厂设置"));
                Row r = info("恢复出厂设置", "›");
                r.key = "action_reset";
                l.add(r);
                Row d = info("恢复默认设置", "›");
                d.key = "action_default";
                l.add(d);
                l.add(info("说明", "清除手机内所有数据"));
            }
            case "about" -> {
                l.add(header("关于手机"));
                l.add(info("型号", "TCL 105"));
                l.add(info("制造商", "TCL"));
                l.add(info("网络", "GSM 900"));
                l.add(info("处理器", "312 MHz"));
                l.add(info("运行内存", "64 MB"));
                l.add(info("机身存储", "128 MB"));
                l.add(info("电池容量", "800 mAh"));
                l.add(header("系统"));
                l.add(info("软件版本", "V1.0.6"));
                l.add(info("硬件版本", "V1.0"));
                l.add(info("语言", "简体中文"));
                l.add(info("法律信息", "›"));
            }
        }
        return l;
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        // 与选项页一致：数字键 1-9 只把高亮跳到对应编号，不确认执行
        if (keyCode >= KeyEvent.KEYCODE_1 && keyCode <= KeyEvent.KEYCODE_9) {
            selectNthSelectable(keyCode - KeyEvent.KEYCODE_1);
            return true;
        }
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
                moveSelection(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                moveSelection(1);
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (!"main".equals(mPage)) {
                    rememberIndex();
                    showPage(parentPage(mPage));
                    return true;
                }
                return false;
            case KeyEvent.KEYCODE_MENU:
                if ("main".equals(mPage)) {
                    // 隐藏入口：设置首页按菜单键 → 原来的安全密码页（退出伪装 / 进真实设置）
                    requireSubActivity().fragmentStarter(PasswordFragment.newInstance());
                } else {
                    rememberIndex();
                    showPage("main");
                }
                return true;
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_DPAD_CENTER:
                activate(mIndex);
                return true;
        }
        return false;
    }

    private void selectNthSelectable(int ordinal) {
        int count = 0;
        for (int i = 0; i < mRows.size(); i++) {
            if (mRows.get(i).kind == KIND_HEADER) continue;
            if (count == ordinal) {
                int old = mIndex;
                mIndex = i;
                rememberIndex();
                mAdapter.notifyItemChanged(old);
                mAdapter.notifyItemChanged(mIndex);
                mList.scrollToPosition(mIndex);
                return;
            }
            count++;
        }
    }

    private void moveSelection(int dir) {
        if (mRows.isEmpty()) return;
        int i = mIndex;
        for (int step = 0; step < mRows.size(); step++) {
            i += dir;
            // 首尾循环：最顶上按上键跳到最下面，最底下按下键回到最上面
            if (i < 0) i = mRows.size() - 1;
            else if (i >= mRows.size()) i = 0;
            if (mRows.get(i).kind != KIND_HEADER) {
                int old = mIndex;
                mIndex = i;
                rememberIndex();
                mAdapter.notifyItemChanged(old);
                mAdapter.notifyItemChanged(mIndex);
                mList.scrollToPosition(mIndex);
                return;
            }
        }
    }

    private void activate(int index) {
        if (index < 0 || index >= mRows.size()) return;
        Row r = mRows.get(index);
        switch (r.kind) {
            case KIND_PAGE -> {
                if ("reset".equals(r.page)) {
                    // 恢复出厂设置需要密码验证（验证页内任何密码均提示错误，不会放行）
                    rememberIndex();
                    requireSubActivity().fragmentStarter(FactoryResetPasswordFragment.newInstance());
                } else {
                    showPage(r.page);
                }
            }
            case KIND_TOGGLE -> {
                boolean cur = mSp.getBoolean(r.key, "1".equals(r.defVal));
                mSp.edit().putBoolean(r.key, !cur).apply();
                mAdapter.notifyItemChanged(index);
                rememberIndex();
            }
            case KIND_OPTION -> {
                String cur = mSp.getString(r.key, r.defVal);
                int i = 0;
                for (; i < r.options.length; i++) {
                    if (r.options[i].equals(cur)) break;
                }
                String next = r.options[(i + 1) % r.options.length];
                mSp.edit().putString(r.key, next).apply();
                mAdapter.notifyItemChanged(index);
                rememberIndex();
            }
            case KIND_INFO -> {
                if ("action_reset".equals(r.key)) {
                    UIHelper.showCustomDialog(requireContext(),
                            "恢复出厂设置将清除手机内所有数据\n（演示模式，未执行）", null, 1500);
                } else if ("action_default".equals(r.key)) {
                    UIHelper.showCustomDialog(requireContext(),
                            "已恢复默认设置（演示模式）", null, 1500);
                } else if ("action_clean".equals(r.key)) {
                    UIHelper.showCustomDialog(requireContext(),
                            "存储空间已整理（演示模式）", null, 1500);
                }
            }
        }
    }

    private String displayValue(Row r) {
        switch (r.kind) {
            case KIND_PAGE:
                return "›";
            case KIND_TOGGLE:
                return mSp.getBoolean(r.key, "1".equals(r.defVal)) ? "开" : "关";
            case KIND_OPTION:
                return mSp.getString(r.key, r.defVal);
            case KIND_INFO:
            default:
                return r.value;
        }
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private class RowAdapter extends RecyclerView.Adapter<RowAdapter.VH> {

        class VH extends RecyclerView.ViewHolder {
            TextView icon, title, value;

            VH(@NonNull View itemView) {
                super(itemView);
                icon = itemView.findViewById(R.id.set_icon);
                title = itemView.findViewById(R.id.set_title);
                value = itemView.findViewById(R.id.set_value);
            }
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.fake_setting_item, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            Row r = mRows.get(position);
            if (r.kind == KIND_HEADER) {
                h.icon.setVisibility(View.GONE);
                h.title.setText(r.title);
                h.title.setTextColor(Color.parseColor("#7FB3E8"));
                h.title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f);
                h.title.setTypeface(null, android.graphics.Typeface.NORMAL);
                h.value.setVisibility(View.GONE);
                h.itemView.setSelected(false);
                h.itemView.setBackgroundColor(Color.BLACK);
                h.itemView.setMinimumHeight(dp(38));
                h.itemView.setPadding(dp(14), dp(12), dp(12), dp(2));
                applyMarquee(h.title, false);
                applyMarquee(h.value, false);
            } else {
                int itemNo = 1;
                for (int i = 0; i < position; i++) {
                    if (mRows.get(i).kind != KIND_HEADER) itemNo++;
                }
                // 与“选项”页一致：统一蓝色数字方框、白色粗体 22sp
                h.icon.setVisibility(View.VISIBLE);
                h.icon.setText(String.valueOf(itemNo));
                h.icon.setBackgroundResource(R.drawable.option_num_bg);
                h.icon.setBackgroundTintList(null);
                android.view.ViewGroup.LayoutParams lp = h.icon.getLayoutParams();
                if (lp != null) { lp.width = dp(68); lp.height = dp(68); h.icon.setLayoutParams(lp); }
                h.icon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f);
                h.title.setText(r.title);
                h.title.setTextColor(Color.WHITE);
                h.title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 25f);
                h.title.setTypeface(null, android.graphics.Typeface.BOLD);
                h.itemView.setBackgroundResource(R.drawable.bg_selector);
                h.itemView.setMinimumHeight(dp(92));
                h.itemView.setPadding(dp(12), dp(7), dp(12), dp(7));
                String v = displayValue(r);
                h.value.setVisibility(v == null ? View.GONE : View.VISIBLE);
                h.value.setText(v);
                h.value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f);
                if (r.kind == KIND_TOGGLE) {
                    h.value.setTextColor(Color.parseColor("开".equals(v) ? "#7BD88F" : "#9AA5B1"));
                } else {
                    h.value.setTextColor(Color.parseColor("#A8C8E8"));
                }
                boolean selected = position == mIndex;
                h.itemView.setSelected(selected);
                applyMarquee(h.title, selected);
                applyMarquee(h.value, selected && v != null);
            }
        }

        @Override
        public int getItemCount() {
            return mRows.size();
        }
    }

    /**
     * 只有选中行的 TextView 才保持 selected 并滚动；未选中行取消 selected 并回到行首，
     * 与联系人/短信/通话记录列表的跑马灯规则保持一致。
     */
    private static void applyMarquee(TextView tv, boolean selected) {
        if (tv == null) return;
        tv.setSelected(false);
        tv.scrollTo(0, 0);
        if (selected) tv.setSelected(true);
    }
}