package com.wtbruh.fakelauncher.ui.fragment;

import android.view.KeyEvent;
import android.view.View;

import androidx.fragment.app.Fragment;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.SubActivity;

public abstract class BaseFragment extends Fragment {

    public final static String LEFT_BTN = "l";
    public final static String RIGHT_BTN = "r";
    public final static String CENTER_BTN = "c";

    public final static String[] L_DEFAULT = {LEFT_BTN, String.valueOf(R.string.common_leftButton)};
    public final static String[] L_EMPTY = {LEFT_BTN, "-1"};
    public final static String[] L_OPTION = {LEFT_BTN, String.valueOf(R.string.option_leftButton)};
    public final static String[] L_SAVE = {LEFT_BTN, String.valueOf(R.string.save_leftButton)};
    public final static String[] L_SEND = {LEFT_BTN, String.valueOf(R.string.send_leftButton)};
    public final static String[] L_START = {LEFT_BTN, String.valueOf(R.string.stopwatch_start)};
    public final static String[] L_PAUSE = {LEFT_BTN, String.valueOf(R.string.stopwatch_pause)};
    public final static String[] L_RESUME = {LEFT_BTN, String.valueOf(R.string.stopwatch_resume)};
    public final static String[] R_DEFAULT = {RIGHT_BTN, String.valueOf(R.string.common_rightButton)};
    public final static String[] R_EDITTEXT = {RIGHT_BTN, String.valueOf(R.string.edittext_rightButton)};
    public final static String[] R_EMPTY = {RIGHT_BTN, "-1"};
    public final static String[] C_PLAY = {CENTER_BTN, String.valueOf(R.string.play_centerButton)};
    public final static String[] C_PAUSE = {CENTER_BTN, String.valueOf(R.string.pause_centerButton)};
    public final static String[] C_RESUME = {CENTER_BTN, String.valueOf(R.string.resume_centerButton)};
    public final static String[] C_STOP = {CENTER_BTN, String.valueOf(R.string.stop_centerButton)};
    public final static String[] C_SHOOT = {CENTER_BTN, String.valueOf(R.string.shoot_centerButton)};
    public final static String[] C_RECORD = {CENTER_BTN, String.valueOf(R.string.record_centerButton)};

    public View rootView;
    public abstract boolean onKeyUp(int keyCode, KeyEvent event);

    /**
     * 子页面顶部标题栏文字；返回 null 表示该页面不显示标题栏
     */
    public CharSequence getPageTitle() {
        if (!isAdded() || getContext() == null) return null;
        if (this instanceof com.wtbruh.fakelauncher.ui.fragment.phone.MenuFragment) {
            return "菜单";
        }
        if (this instanceof com.wtbruh.fakelauncher.ui.fragment.phone.ContactsFragment
                || this instanceof com.wtbruh.fakelauncher.ui.fragment.phone.ContactDetailFragment) {
            return getString(R.string.menu_contact);
        }
        if (this instanceof com.wtbruh.fakelauncher.ui.fragment.phone.MessageFragment
                || this instanceof com.wtbruh.fakelauncher.ui.fragment.phone.MessageDetailFragment) {
            return getString(R.string.menu_sms);
        }
        if (this instanceof com.wtbruh.fakelauncher.ui.fragment.phone.CallLogFragment) {
            return getString(R.string.menu_calllog);
        }
        if (this instanceof com.wtbruh.fakelauncher.ui.fragment.phone.CalculatorFragment) {
            return getString(R.string.menu_calculator);
        }
        if (this instanceof com.wtbruh.fakelauncher.ui.fragment.phone.StopwatchFragment) {
            return getString(R.string.menu_stopwatch);
        }
        if (this instanceof com.wtbruh.fakelauncher.ui.fragment.phone.DialerFragment) {
            return getString(R.string.menu_call);
        }
        if (this instanceof com.wtbruh.fakelauncher.ui.fragment.phone.CameraFragment) {
            return getString(R.string.menu_camera);
        }
        if (this instanceof com.wtbruh.fakelauncher.ui.fragment.phone.GalleryFragment) {
            return getString(R.string.menu_gallery);
        }
        return null;
    }

    /**
     * 子页面标题栏右上角的计数（如 1/12）；返回 null 表示不显示
     */
    public CharSequence getPageCount() {
        return null;
    }

    public void setFooterBar(String[]... texts) {
        requireSubActivity().setFooterBar(texts);
    }

    public SubActivity requireSubActivity() {
        return ((SubActivity) requireActivity());
    }

}
