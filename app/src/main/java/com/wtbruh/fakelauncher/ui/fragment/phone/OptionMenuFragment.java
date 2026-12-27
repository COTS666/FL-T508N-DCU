package com.wtbruh.fakelauncher.ui.fragment.phone;

import android.os.Bundle;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.ui.fragment.BaseFragment;

import java.util.ArrayList;
import java.util.List;

/**
 * 全屏选项菜单：参照功能机固件的单列编号列表，视觉沿用当前 App 风格。
 * 左侧蓝色 1/2/3/4 数字方框、黑底白字、选中整行蓝色高亮，大字号不缩字。
 * 数字键 1-4 只跳转高亮、不确认；上下键移动；中键/确定/左软键执行；右软键/返回关闭。
 */
public class OptionMenuFragment extends BaseFragment {
    private final onKeyUpListener listener;
    private final List<String> selections;
    private final List<View> rows = new ArrayList<>();
    private final List<TextView> labels = new ArrayList<>();
    private LinearLayout optionList;
    private int selectedPosition = 0;

    public OptionMenuFragment(List<String> selections, onKeyUpListener listener) {
        this.listener = listener;
        this.selections = selections;
    }

    public interface onKeyUpListener {
        boolean onKeyUp(int keyCode, KeyEvent event, int position, TextView tv);
    }

    public interface onItemClickedListener {
        boolean onItemClicked(int position, TextView tv);
    }

    @Override
    public String getPageTitle() {
        return "选项";
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        rootView = inflater.inflate(R.layout.fragment_option, container, false);
        optionList = rootView.findViewById(R.id.optionList);
        buildList(inflater);
        selectPosition(0);
        return rootView;
    }

    private void buildList(LayoutInflater inflater) {
        rows.clear();
        labels.clear();
        optionList.removeAllViews();
        for (int i = 0; i < selections.size(); i++) {
            LinearLayout row = (LinearLayout) inflater.inflate(
                    R.layout.option_tile, optionList, false);
            TextView num = row.findViewById(R.id.optionNum);
            TextView label = row.findViewById(R.id.optionLabel);
            num.setText(String.valueOf(i + 1));
            label.setText(selections.get(i));
            optionList.addView(row);
            rows.add(row);
            labels.add(label);
        }
    }

    private void selectPosition(int position) {
        if (position < 0 || position >= rows.size()) return;
        selectedPosition = position;
        for (int i = 0; i < rows.size(); i++) {
            rows.get(i).setSelected(i == selectedPosition);
        }
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        int count = selections.size();
        if (count <= 0) {
            requireSubActivity().closeOptionMenu();
            return true;
        }
        // 数字键 1-9：只跳转高亮，绝不确认执行
        if (keyCode >= KeyEvent.KEYCODE_1 && keyCode <= KeyEvent.KEYCODE_9) {
            int index = keyCode - KeyEvent.KEYCODE_1;
            if (index < count) selectPosition(index);
            return true;
        }
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP -> {
                if (selectedPosition > 0) selectPosition(selectedPosition - 1);
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (selectedPosition < count - 1) selectPosition(selectedPosition + 1);
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_CENTER,
                 KeyEvent.KEYCODE_ENTER,
                 KeyEvent.KEYCODE_MENU,
                 KeyEvent.KEYCODE_SOFT_LEFT -> {
                // 统一按中键确认转发，兼容只认 CENTER/ENTER 的调用方
                listener.onKeyUp(KeyEvent.KEYCODE_DPAD_CENTER, event,
                        selectedPosition, labels.get(selectedPosition));
                return true;
            }
            case KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_SOFT_RIGHT -> {
                requireSubActivity().closeOptionMenu();
                return true;
            }
            default -> {
                // 选项页内吞掉其余按键，避免穿透到底层页面
                return true;
            }
        }
    }
}