package com.wtbruh.fakelauncher.utils;

import android.view.View;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.HashMap;
import java.util.Map;

/**
 * 伪装界面进程内的轻量 UI 状态记忆。
 * 用于列表/菜单在「详情返回」「重新进入应用」「页面重建」时恢复光标，
 * 数据只在内存中，不写入系统设置，也不会暴露真实 Android 开关状态。
 */
public final class PhoneUiMemory {

    private static final Map<String, Integer> INT_VALUES = new HashMap<>();
    private static final Map<String, String> STRING_VALUES = new HashMap<>();

    private PhoneUiMemory() {
    }

    public static synchronized void putInt(String key, int value) {
        INT_VALUES.put(key, value);
    }

    public static synchronized int getInt(String key, int defaultValue) {
        Integer value = INT_VALUES.get(key);
        return value == null ? defaultValue : value;
    }

    public static synchronized void putString(String key, String value) {
        if (value == null) STRING_VALUES.remove(key);
        else STRING_VALUES.put(key, value);
    }

    public static synchronized String getString(String key, String defaultValue) {
        String value = STRING_VALUES.get(key);
        return value == null ? defaultValue : value;
    }

    public static synchronized void remove(String key) {
        INT_VALUES.remove(key);
        STRING_VALUES.remove(key);
    }

    /**
     * 记录选中项相对列表顶部的偏移，返回列表时连滚动位置一起还原。
     */
    public static void saveSelectedOffset(RecyclerView rv, String key, int selectedPosition) {
        if (rv == null || !(rv.getLayoutManager() instanceof LinearLayoutManager)) return;
        View selected = rv.getLayoutManager().findViewByPosition(selectedPosition);
        if (selected == null) return;
        putInt(key, selected.getTop() - rv.getPaddingTop());
    }

    /**
     * 按记录的偏移把选中项放回原来的视觉位置；没有记录则返回 false。
     */
    public static boolean restoreSelectedOffset(RecyclerView rv, String key, int selectedPosition) {
        if (rv == null || !(rv.getLayoutManager() instanceof LinearLayoutManager)) return false;
        int offset = getInt(key, Integer.MIN_VALUE);
        if (offset == Integer.MIN_VALUE) return false;
        ((LinearLayoutManager) rv.getLayoutManager())
                .scrollToPositionWithOffset(selectedPosition, offset);
        return true;
    }
}