package com.wtbruh.fakelauncher.ui.fragment.phone;

import android.os.Bundle;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.ui.fragment.BaseFragment;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 功能机/老人机风格计算器：
 * - 输入第一个数（0-9，* 是小数点，左软键 ± 切换正负）
 * - 按 ◀ ▶ 选择 ＋ － × ÷ 并自动进入第二个数输入（也可以先按「确定」再选运算符）
 * - 输入第二个数后按「确定」出结果
 * - 出结果后：直接按数字开始新计算；按 ◀ ▶ 用当前结果继续算；左软键 ± 翻转结果正负
 * - 任意时候按 # 清零；按「返回」退出
 */
public class CalculatorFragment extends BaseFragment {

    private final static String[] OP_SYMBOLS = {"＋", "－", "×", "÷"};
    private final static char[] OP_CHARS = {'+', '-', '*', '/'};
    private final static int MAX_LEN = 9;

    // 输入状态：0 输入第一个数，1 输入第二个数，2 显示结果，3 出错
    private final static int STAGE_FIRST = 0;
    private final static int STAGE_SECOND = 1;
    private final static int STAGE_RESULT = 2;
    private final static int STAGE_ERROR = 3;

    private TextView mDisplay, mOpView, mHintView;
    private int mOp = 0;
    private int mStage = STAGE_FIRST;
    private String mFirst = "", mSecond = "", mResult = "";
    private boolean mDotUsed = false;

    public CalculatorFragment() {
        // Required empty public constructor
    }

    public static CalculatorFragment newInstance() {
        return new CalculatorFragment();
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        rootView = inflater.inflate(R.layout.fragment_calculator, container, false);
        mDisplay = rootView.findViewById(R.id.calcDisplay);
        mOpView = rootView.findViewById(R.id.calcOp);
        mHintView = rootView.findViewById(R.id.calcHint);
        render();
        return rootView;
    }

    @Override
    public void onResume() {
        setFooterBar(new String[]{LEFT_BTN, String.valueOf(R.string.calc_sign)}, R_DEFAULT);
        super.onResume();
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
            appendDigit(String.valueOf(keyCode - KeyEvent.KEYCODE_0));
            return true;
        }
        switch (keyCode) {
            case KeyEvent.KEYCODE_STAR:
                appendDot();
                return true;
            case KeyEvent.KEYCODE_POUND:
                resetAll();
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                selectOp(0); // ＋
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                selectOp(1); // －
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                selectOp(2); // ×
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                selectOp(3); // ÷
                return true;
            case KeyEvent.KEYCODE_SOFT_LEFT:
            case KeyEvent.KEYCODE_MENU:
                toggleSign(); // 左软键 ±：切换当前数字/结果的正负
                return true;
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_DPAD_CENTER:
                onConfirm();
                return true;
        }
        return false;
    }

    /** 切换当前输入数或当前结果的正负号；空输入时先放一个负号等待输入数字 */
    private void toggleSign() {
        if (mStage == STAGE_ERROR) {
            resetAll();
            return;
        }
        if (mStage == STAGE_RESULT) {
            if (!isNumber(mResult)) {
                resetAll();
                return;
            }
            if (mResult.startsWith("-")) mResult = mResult.substring(1);
            else if (!"0".equals(mResult)) mResult = "-" + mResult;
            render();
            return;
        }
        String cur = current();
        if (cur.startsWith("-")) cur = cur.substring(1);
        else cur = "-" + cur;
        setCurrent(cur);
        render();
    }

    private String current() {
        return mStage == STAGE_FIRST ? mFirst : mSecond;
    }

    private void setCurrent(String value) {
        if (mStage == STAGE_FIRST) mFirst = value;
        else mSecond = value;
    }

    private void appendDigit(String d) {
        // 结果/错误状态下直接按数字：开始一次全新的计算
        if (mStage == STAGE_RESULT || mStage == STAGE_ERROR) resetAll();
        String cur = current();
        if (cur.length() >= MAX_LEN) return;
        if (cur.equals("0")) cur = d;
        else if (cur.equals("-0")) cur = "-" + d;
        else cur = cur + d;
        setCurrent(cur);
        render();
    }

    private void appendDot() {
        if (mStage == STAGE_RESULT || mStage == STAGE_ERROR) resetAll();
        if (mDotUsed) return;
        String cur = current();
        if (cur.length() >= MAX_LEN) return;
        if (cur.isEmpty()) cur = "0.";
        else if (cur.equals("-")) cur = "-0.";
        else cur = cur + ".";
        mDotUsed = true;
        setCurrent(cur);
        render();
    }

    /**
     * 方向键直接选运算符：▲＋ ▼－ ◀× ▶÷
     * - 第一个数已输入时：选定运算符并自动进入第二个数输入
     * - 第二个数输入中：直接换运算符，不丢已输入的数字
     * - 已出结果时：以当前结果作为第一个数继续算（连续计算）
     */
    private void selectOp(int op) {
        if (mStage == STAGE_ERROR) {
            resetAll();
            return;
        }
        mOp = op;
        if (mStage == STAGE_RESULT) {
            if (!isNumber(mResult)) {
                resetAll();
                return;
            }
            mFirst = mResult;
            mSecond = "";
            mDotUsed = mFirst.contains(".");
            mResult = "";
            mStage = STAGE_SECOND;
        } else if (mStage == STAGE_FIRST) {
            if (!mFirst.isEmpty() && isNumber(mFirst)) {
                mStage = STAGE_SECOND;
                mSecond = "";
                mDotUsed = false;
            }
        }
        render();
    }

    private boolean isNumber(String s) {
        if (s == null || s.isEmpty()) return false;
        try {
            new BigDecimal(s);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void resetAll() {
        mStage = STAGE_FIRST;
        mFirst = "";
        mSecond = "";
        mResult = "";
        mDotUsed = false;
        render();
    }

    private void onConfirm() {
        switch (mStage) {
            case STAGE_FIRST:
                if (mFirst.isEmpty() || !isNumber(mFirst)) return;
                mStage = STAGE_SECOND;
                mSecond = "";
                mDotUsed = false;
                render();
                break;
            case STAGE_SECOND:
                if (mSecond.isEmpty() || !isNumber(mSecond)) return;
                compute();
                render();
                break;
            default:
                resetAll();
                break;
        }
    }

    private void compute() {
        try {
            BigDecimal a = new BigDecimal(mFirst);
            BigDecimal b = new BigDecimal(mSecond);
            BigDecimal r;
            switch (OP_CHARS[mOp]) {
                case '+': r = a.add(b); break;
                case '-': r = a.subtract(b); break;
                case '*': r = a.multiply(b); break;
                default:
                    if (b.compareTo(BigDecimal.ZERO) == 0) {
                        mResult = "不能除以0";
                        mStage = STAGE_ERROR;
                        return;
                    }
                    r = a.divide(b, 6, RoundingMode.HALF_UP).stripTrailingZeros();
                    break;
            }
            r = r.stripTrailingZeros();
            if (r.scale() < 0) r = r.setScale(0);
            mResult = r.toPlainString();
            mStage = STAGE_RESULT;
        } catch (Exception e) {
            mResult = "错误";
            mStage = STAGE_ERROR;
        }
    }

    private void render() {
        if (mDisplay == null) return;
        switch (mStage) {
            case STAGE_FIRST:
                mDisplay.setText(mFirst.isEmpty() ? "0" : mFirst);
                mOpView.setText("＋\n×　÷\n－");
                mHintView.setText("± 负号  * 小数点  # 清零");
                break;
            case STAGE_SECOND:
                mDisplay.setText(mSecond.isEmpty() ? "0" : mSecond);
                mOpView.setText(mFirst + " " + OP_SYMBOLS[mOp]);
                mHintView.setText("± 负号  * 小数点  # 清零");
                break;
            case STAGE_ERROR:
                mDisplay.setText(mResult);
                mOpView.setText(mFirst + " " + OP_SYMBOLS[mOp] + " " + mSecond + " =");
                mHintView.setText("# 清零");
                break;
            default:
                mDisplay.setText(mResult);
                mOpView.setText(mFirst + " " + OP_SYMBOLS[mOp] + " " + mSecond + " =");
                mHintView.setText("± 负号  * 小数点  # 清零");
                break;
        }
    }
}