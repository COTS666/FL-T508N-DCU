package com.wtbruh.fakelauncher.ui.view;

import android.content.Context;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.utils.T9Input;

import java.util.List;

/**
 * 功能机固件风格的 T9 输入法界面（参照三星 E108、金立 V306 等按键机实机）：
 * - 空闲时面板完全收起，不占屏幕；模式由编辑行右侧的小方标（拼/英/123/符）提示；
 * - 拼音输入中从底部弹出候选区：
 *   第一排为绿色数字编码 + 青色拼音提示（如 94664 zhong），右侧为页码；
 *   第二排为 1-5 序号候选格，选中候选白底黑字反色；
 * - 符号模式显示 2×5 键位选择表（1-9 符号，0 空格）；
 * - 英文/数字模式直接上屏，不弹候选区。
 */
public class T9CandidateBar {
    private static final int COLS = 5;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int BLACK = 0xFF000000;
    private static final int CODE_GREEN = 0xFF7BE06A;
    private static final int PINYIN_CYAN = 0xFF8FD3FF;
    private static final int WARN_RED = 0xFFFF8A80;

    private static final int BADGE_COLOR_PINYIN = 0xFFB03A2E;
    private static final int BADGE_COLOR_LATIN = 0xFF2E6DA4;
    private static final int BADGE_COLOR_DIGIT = 0xFF1F7A6B;
    private static final int BADGE_COLOR_SYMBOL = 0xFF8A5A1F;

    private final Context context;
    private final View panel;
    private final TextView indicator;
    private final TextView pageTv;
    private final LinearLayout rows;
    private final LinearLayout row1;
    private final LinearLayout row2;
    private final float density;

    public T9CandidateBar(View root) {
        context = root.getContext();
        panel = root.findViewById(R.id.t9Panel);
        indicator = root.findViewById(R.id.t9Indicator);
        pageTv = root.findViewById(R.id.t9Page);
        rows = root.findViewById(R.id.t9Rows);
        density = context.getResources().getDisplayMetrics().density;
        row1 = new LinearLayout(context);
        row2 = new LinearLayout(context);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        row1.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(62)));
        row2.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(62)));
        rows.removeAllViews();
        rows.addView(row1);
        rows.addView(row2);
        hidePanel();
    }

    /** 在编辑行右侧的小方标上显示当前输入模式，与按键机固件一致 */
    public void updateBadge(TextView badge, T9Input t9) {
        if (badge == null) return;
        int color;
        String text;
        switch (t9.getMode()) {
            case T9Input.MODE_LATIN -> { text = "英"; color = BADGE_COLOR_LATIN; }
            case T9Input.MODE_DIGIT -> { text = "123"; color = BADGE_COLOR_DIGIT; }
            case T9Input.MODE_SYMBOL -> { text = "符"; color = BADGE_COLOR_SYMBOL; }
            default -> { text = "拼"; color = BADGE_COLOR_PINYIN; }
        }
        badge.setText(text);
        badge.setBackgroundColor(color);
    }

    /** 电话号码/收信人字段的小方标 */
    public void showNumberBadge(TextView badge) {
        if (badge == null) return;
        badge.setText("123");
        badge.setBackgroundColor(BADGE_COLOR_DIGIT);
    }

    /** 数字输入（电话号码/收信人）：候选面板收起，仅保留编号小方标 */
    public void showNumberField(boolean smsTo) {
        hidePanel();
    }

    public void update(T9Input t9) {
        int mode = t9.getMode();
        if (mode == T9Input.MODE_PINYIN) {
            String digits = t9.getDigits();
            if (digits.isEmpty()) {
                hidePanel();
                return;
            }
            String hint = t9.pinyinHint(context);
            List<String> list = t9.candidates(context);
            panel.setVisibility(View.VISIBLE);
            pageTv.setVisibility(View.VISIBLE);
            SpannableStringBuilder sb = new SpannableStringBuilder();
            appendColored(sb, digits, CODE_GREEN);
            if (!hint.isEmpty()) {
                sb.append("  ");
                appendColored(sb, hint, PINYIN_CYAN);
            }
            indicator.setText(sb);
            clearRows();
            if (list.isEmpty()) {
                rows.setVisibility(View.GONE);
                setPage("无候选", WARN_RED);
            } else {
                rows.setVisibility(View.VISIBLE);
                int total = list.size();
                int page = t9.getCandIndex() / COLS;
                int pages = (total + COLS - 1) / COLS;
                setPage((page + 1) + "/" + pages, PINYIN_CYAN);
                row1.setVisibility(View.VISIBLE);
                row2.setVisibility(View.GONE);
                fillCandidateRow(row1, list, t9.getCandIndex(), page * COLS);
            }
        } else if (mode == T9Input.MODE_SYMBOL) {
            panel.setVisibility(View.VISIBLE);
            pageTv.setVisibility(View.VISIBLE);
            SpannableStringBuilder sb = new SpannableStringBuilder();
            appendColored(sb, "符号", PINYIN_CYAN);
            indicator.setText(sb);
            setPage("上下选 中键", PINYIN_CYAN);
            clearRows();
            rows.setVisibility(View.VISIBLE);
            row1.setVisibility(View.VISIBLE);
            row2.setVisibility(View.VISIBLE);
            int sel = t9.getSymIndex();
            fillSymbolRow(row1, 0, sel);
            fillSymbolRow(row2, COLS, sel);
        } else {
            // 英文 / 数字模式直接上屏，不保留候选区，只在编辑行显示模式小方标
            hidePanel();
        }
    }

    private void hidePanel() {
        panel.setVisibility(View.GONE);
        clearRows();
    }

    private void setPage(String text, int color) {
        pageTv.setText(text == null ? "" : text);
        pageTv.setTextColor(color);
    }

    private void appendColored(SpannableStringBuilder sb, String text, int color) {
        int start = sb.length();
        sb.append(text);
        sb.setSpan(new ForegroundColorSpan(color), start, sb.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void clearRows() {
        row1.removeAllViews();
        row2.removeAllViews();
    }

    /** 单排候选：每格“序号 + 候选字”，选中项整格白底黑字反色 */
    private void fillCandidateRow(LinearLayout row, List<String> list, int selected, int startIndex) {
        row.removeAllViews();
        for (int i = 0; i < COLS; i++) {
            int index = startIndex + i;
            boolean has = index >= 0 && index < list.size();
            boolean isSelected = has && index == selected;
            TextView tv = new TextView(context);
            tv.setSingleLine(true);
            tv.setGravity(Gravity.CENTER);
            tv.setIncludeFontPadding(false);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setPadding(0, 0, 0, 0);
            if (has) {
                SpannableStringBuilder cell = new SpannableStringBuilder();
                String num = String.valueOf(i + 1);
                int ns = cell.length();
                cell.append(num);
                cell.setSpan(new ForegroundColorSpan(isSelected ? BLACK : CODE_GREEN),
                        ns, cell.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                cell.setSpan(new RelativeSizeSpan(0.64f), ns, cell.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                cell.append(' ');
                int cs = cell.length();
                cell.append(list.get(index));
                cell.setSpan(new ForegroundColorSpan(isSelected ? BLACK : WHITE),
                        cs, cell.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                tv.setText(cell);
                tv.setBackgroundColor(isSelected ? WHITE : BLACK);
            } else {
                tv.setText("");
                tv.setBackgroundColor(BLACK);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            lp.setMargins(dp(1), 0, dp(1), 0);
            tv.setLayoutParams(lp);
            row.addView(tv);
        }
    }

    /** 符号选择表：每格“数字键位 + 符号”，编号用绿色小字，符号用白色；当前高亮格反色 */
    private void fillSymbolRow(LinearLayout row, int startIndex, int selected) {
        row.removeAllViews();
        for (int i = 0; i < COLS; i++) {
            int index = startIndex + i;
            boolean isSelected = index == selected;
            String key = index == 9 ? "0" : String.valueOf(index + 1);
            String sym = index == 9 ? "空" : T9Input.SYMBOLS[index];
            SpannableStringBuilder cell = new SpannableStringBuilder();
            int ns = cell.length();
            cell.append(key);
            cell.setSpan(new ForegroundColorSpan(isSelected ? BLACK : CODE_GREEN), ns, cell.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            cell.setSpan(new RelativeSizeSpan(0.68f), ns, cell.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            cell.append(' ');
            int ss = cell.length();
            cell.append(sym);
            cell.setSpan(new ForegroundColorSpan(isSelected ? BLACK : WHITE), ss, cell.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            TextView tv = new TextView(context);
            tv.setSingleLine(true);
            tv.setGravity(Gravity.CENTER);
            tv.setIncludeFontPadding(false);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setText(cell);
            tv.setBackgroundColor(isSelected ? WHITE : BLACK);
            tv.setPadding(0, 0, 0, 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            lp.setMargins(dp(1), 0, dp(1), 0);
            tv.setLayoutParams(lp);
            row.addView(tv);
        }
    }

    private int dp(int value) {
        return Math.max(1, (int) (value * density + 0.5f));
    }
}