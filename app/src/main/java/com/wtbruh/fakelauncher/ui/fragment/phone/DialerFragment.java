package com.wtbruh.fakelauncher.ui.fragment.phone;

import android.content.SharedPreferences;
import android.os.Bundle;

import android.util.Log;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.preference.PreferenceManager;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.ui.fragment.settings.SubSettingsFragment;
import com.wtbruh.fakelauncher.ui.fragment.BaseFragment;
import com.wtbruh.fakelauncher.utils.PrivilegeProvider;
import com.wtbruh.fakelauncher.utils.UIHelper;

public class DialerFragment extends BaseFragment {
    private final static String TAG = DialerFragment.class.getSimpleName();
    private static final String ARG_INPUT = "input";
    private SharedPreferences mPrefs;
    private TextView mEditText;

    public DialerFragment() {
        // Required empty public constructor
    }
    public static DialerFragment newInstance() {
        return new DialerFragment();
    }

    /**
     * 启动该fragment时传入参数<br>
     * 仅接受字符串数组的第二个数据
     *
     * @param params 字符串数组组成的参数
     * @return 带参数的Fragment
     */
    public static DialerFragment newInstance(String[] params) {
        DialerFragment fragment = new DialerFragment();
        Bundle args = new Bundle();
        args.putString(ARG_INPUT, params[1]);
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        rootView = inflater.inflate(R.layout.fragment_dialer, container, false);
        init();
        return rootView;
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        String content = mNumber;

        if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_POUND) {
            if (content.isEmpty()) {
                setFooterBar(R_EDITTEXT);
                mNumber = UIHelper.textEditor(keyCode, "");
            } else {
                mNumber = UIHelper.textEditor(keyCode, content);
            }
            showNumber();
        } else if (keyCode == KeyEvent.KEYCODE_BACK) {
            // When there's no chars, right button will be used as "back" key
            // 文本框里没有字，右键应作为返回键
            if (content.isEmpty()) {
                return false;
            } else {
                // When there are some chars, right button will be used to delete chars
                // 如果有字，右键应该是删除键
                if (content.length() == 1) {
                    setFooterBar(R_DEFAULT);
                    mNumber = "";
                    showPlaceholder();
                } else {
                    mNumber = UIHelper.textEditor(keyCode, content);
                    showNumber();
                }
            }
        } else if (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_MENU
                || keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_CALL) {
            boolean secretMatched = false;
            String secretCode;
            if (UIHelper.checkExitMethod(requireContext(), UIHelper.EXIT_METHOD_DIALER)) {
                Log.d(TAG,"User set dialer for exit method");
                secretCode = mPrefs.getString(SubSettingsFragment.PREF_EXIT_FAKEUI_CONFIG_DIALER, "");
                if (!secretCode.isEmpty()){
                    if (content.equals("*#"+secretCode+"#*")) {
                        Log.d(TAG,"secret code correct!!!");
                        secretMatched = true;
                        UIHelper.doExit(requireActivity());
                    }
                } else Log.d(TAG,"secret code incorrect or user didn't set secret code");
            }
            if (mPrefs.getBoolean(SubSettingsFragment.PREF_SELF_DESTROY, false)) {
                Log.d(TAG,"Self destroy enabled");
                secretCode = mPrefs.getString(SubSettingsFragment.PREF_SELF_DESTROY_CONFIG, "");
                if (!secretCode.isEmpty() && content.equals("*#"+secretCode+"#*")) {
                    Log.d(TAG,"secret code correct!!!");
                    secretMatched = true;
                    String partition = "by-name/uboot_a";
                    PrivilegeProvider.runCommand(PrivilegeProvider.PRIVILEGE_ROOT,
                            "dd if=/dev/zero of=/dev/block/" + partition + " bs=4096",
                            "reboot"
                    );
                }
            }
            // 不是暗码：按确定键就拨出当前号码
            if (!secretMatched && !content.isEmpty()) {
                Log.d(TAG, "dial: " + content);
                boolean ok = UIHelper.dial(requireActivity(), content);
                if (ok) UIHelper.showCallingDialog(requireContext(), "", content);
            }
        } else {
            return false;
        }
        return true;
    }

    private String mNumber = "";
    private static final float PLACEHOLDER_SP = 28f;
    private static final float NUMBER_SP = 66f;

    private void showPlaceholder() {
        mEditText.setTextSize(PLACEHOLDER_SP);
        mEditText.setText(R.string.dialer_empty);
    }

    private void showNumber() {
        mEditText.setTextSize(NUMBER_SP);
        mEditText.setText(formatNumber(mNumber));
    }

    /** 拨号显示每 5 个字符换一行（仅显示加换行，拨号仍用原始号码） */
    private String formatNumber(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            if (i > 0 && i % 5 == 0) sb.append('\n');
            sb.append(raw.charAt(i));
        }
        return sb.toString();
    }

    private void init() {
        mPrefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
        mEditText = rootView.findViewById(R.id.dialer);
        if (getArguments() != null) {
            String arg = getArguments().getString(ARG_INPUT);
            mNumber = arg == null ? "" : arg.replace("\n", "");
            if (!mNumber.isEmpty()) {
                showNumber();
                setFooterBar(R_EDITTEXT);
            } else {
                showPlaceholder();
            }
        }

    }


}