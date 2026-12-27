package com.wtbruh.fakelauncher.ui.fragment.phone;

import android.os.Bundle;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.ui.fragment.BaseFragment;

/**
 * 伪装设置 -> 恢复出厂设置 的密码验证页。
 * 按需求：进入恢复出厂设置前必须验证密码，且任何输入均提示密码错误，始终不能打开恢复出厂设置页。
 */
public class FactoryResetPasswordFragment extends BaseFragment {

    private static final int MAX_PASSWORD_LEN = 10;

    private final StringBuilder mInput = new StringBuilder();
    private TextView mInputView;
    private TextView mErrorView;

    public FactoryResetPasswordFragment() {
    }

    public static FactoryResetPasswordFragment newInstance() {
        return new FactoryResetPasswordFragment();
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        rootView = inflater.inflate(R.layout.fragment_factory_reset_password, container, false);
        mInputView = rootView.findViewById(R.id.reset_pwd_input);
        mErrorView = rootView.findViewById(R.id.reset_pwd_error);
        updateUi();
        return rootView;
    }

    @Override
    public void onResume() {
        super.onResume();
        updateFooter();
    }

    @Override
    public CharSequence getPageTitle() {
        return "恢复出厂设置";
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
            if (mInput.length() < MAX_PASSWORD_LEN) {
                mInput.append((char) ('0' + (keyCode - KeyEvent.KEYCODE_0)));
                mErrorView.setVisibility(View.INVISIBLE);
                updateUi();
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_DEL) {
            if (mInput.length() > 0) {
                mInput.setLength(mInput.length() - 1);
                mErrorView.setVisibility(View.INVISIBLE);
                updateUi();
                return true;
            }
            return keyCode == KeyEvent.KEYCODE_DEL;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU
                || keyCode == KeyEvent.KEYCODE_SOFT_LEFT
                || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
            submit();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                || keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            return true;
        }
        return false;
    }

    private void submit() {
        if (mInput.length() == 0) {
            mErrorView.setText("请输入密码");
            mErrorView.setVisibility(View.VISIBLE);
            updateFooter();
            return;
        }
        // 按需求：无论输入什么密码都判定错误，永远不打开恢复出厂设置页
        mInput.setLength(0);
        mErrorView.setText("密码错误");
        mErrorView.setVisibility(View.VISIBLE);
        updateUi();
    }

    private void updateUi() {
        if (mInputView == null) return;
        if (mInput.length() == 0) {
            mInputView.setText("");
        } else {
            StringBuilder stars = new StringBuilder();
            for (int i = 0; i < mInput.length(); i++) stars.append('*');
            mInputView.setText(stars.toString());
        }
        updateFooter();
    }

    private void updateFooter() {
        setFooterBar(L_DEFAULT, mInput.length() > 0 ? R_EDITTEXT : R_DEFAULT);
    }
}