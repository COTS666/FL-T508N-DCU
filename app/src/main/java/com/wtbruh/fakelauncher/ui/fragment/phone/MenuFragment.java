package com.wtbruh.fakelauncher.ui.fragment.phone;

import android.os.Bundle;

import androidx.fragment.app.Fragment;

import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.SubActivity;
import com.wtbruh.fakelauncher.ui.fragment.BaseFragment;

/**
 * 伪装界面主菜单：3×3 大格子
 * 第一行：电话 / 联系人 / 短信
 * 第二行：相机 / 相册 / 录音机
 * 第三行：计算器 / 秒表 / 设置
 * 方向键在九宫格里移动选择，确定键（或菜单键）进入对应功能
 */
public class MenuFragment extends BaseFragment {

    public final static int CALL = 0;
    public final static int CONTACT = 1;
    public final static int SMS = 2;
    public final static int CAMERA = 3;
    public final static int GALLERY = 4;
    public final static int CALLLOG = 5;
    public final static int CALCULATOR = 6;
    public final static int STOPWATCH = 7;
    public final static int SETTINGS = 8;

    private final static int COLS = 3;
    private final static int ROWS = 3;

    private final static int[] TILE_IDS = {
            R.id.tile0, R.id.tile1, R.id.tile2,
            R.id.tile3, R.id.tile4, R.id.tile5,
            R.id.tile6, R.id.tile7, R.id.tile8
    };

    private int mIndex = CALL;
    private View[] mTiles;

    public MenuFragment() {
        // Required empty public constructor
    }

    public static MenuFragment newInstance() {
        return new MenuFragment();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        rootView = inflater.inflate(R.layout.fragment_menu, container, false);
        init();
        return rootView;
    }

    @Override
    public void onResume() {
        setFooterBar(L_DEFAULT, R_DEFAULT);
        updateSelection();
        super.onResume();
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT: {
                int row = mIndex / COLS, col = mIndex % COLS;
                col = (col + COLS - 1) % COLS;
                mIndex = row * COLS + col;
                updateSelection();
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_RIGHT: {
                int row = mIndex / COLS, col = mIndex % COLS;
                col = (col + 1) % COLS;
                mIndex = row * COLS + col;
                updateSelection();
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_UP: {
                int row = mIndex / COLS, col = mIndex % COLS;
                row = (row + ROWS - 1) % ROWS;
                mIndex = row * COLS + col;
                updateSelection();
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_DOWN: {
                int row = mIndex / COLS, col = mIndex % COLS;
                row = (row + 1) % ROWS;
                mIndex = row * COLS + col;
                updateSelection();
                return true;
            }
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_DPAD_CENTER:
                startApp(mIndex);
                return true;
        }
        return false;
    }

    private void init() {
        mTiles = new View[TILE_IDS.length];
        for (int i = 0; i < TILE_IDS.length; i++) {
            mTiles[i] = rootView.findViewById(TILE_IDS[i]);
        }
        updateSelection();
        setFooterBar(L_DEFAULT, R_DEFAULT);
    }

    /**
     * 刷新选中高亮
     */
    private void updateSelection() {
        if (mTiles == null) return;
        for (int i = 0; i < mTiles.length; i++) {
            View tile = mTiles[i];
            if (tile == null) continue;
            boolean selected = (i == mIndex);
            tile.setSelected(selected);
        }
    }

    /**
     * Launch the corresponding fragment using the index<br>
     * 通过 index 启动对应的功能页面
     */
    private void startApp(int index) {
        if (index == CONTACT) ContactsFragment.resetEntryMemory();
        else if (index == SMS) MessageFragment.resetEntryMemory();
        else if (index == CALLLOG) CallLogFragment.resetEntryMemory();
        Fragment fragment = switch (index) {
            case CALL -> DialerFragment.newInstance();
            case CONTACT -> ContactsFragment.newInstance();
            case SMS -> MessageFragment.newInstance();
            case CAMERA -> CameraFragment.newInstance();
            case GALLERY -> GalleryFragment.newInstance();
            case CALLLOG -> CallLogFragment.newInstance();
            case CALCULATOR -> CalculatorFragment.newInstance();
            case STOPWATCH -> StopwatchFragment.newInstance();
            case SETTINGS -> FakeSettingsFragment.newInstance();
            default -> null;
        };
        if (fragment == null) {
            return;
        }
        ((SubActivity) requireActivity()).fragmentStarter(fragment);
    }

}