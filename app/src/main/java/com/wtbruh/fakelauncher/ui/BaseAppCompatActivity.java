package com.wtbruh.fakelauncher.ui;

import android.annotation.SuppressLint;
import android.content.pm.ActivityInfo;
import android.os.Bundle;
import android.view.KeyEvent;

import androidx.appcompat.app.AppCompatActivity;

import com.wtbruh.fakelauncher.utils.UIHelper;

/**
 * 继承AppCompatActivity，添加自己的代码，并让其他Activity继承自己
 */
public class BaseAppCompatActivity extends AppCompatActivity {

    @SuppressLint("SourceLockedOrientationActivity")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Lock screen orientation to portrait
        // 锁定竖屏
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    }

    @Override
    protected void onPause() {
        // Disable transition anim
        // 去掉过渡动画
        overridePendingTransition(0, 0);
        super.onPause();
    }

    /**
 * 伪装界面统一全屏：隐藏状态栏 + 导航栏（上滑临时呼出），
 * 这样底部内容不会再被系统导航栏盖住，截图中也不会出现安卓系统栏。
 */
    protected void hideSystemBars() {
        try {
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
            androidx.core.view.WindowInsetsControllerCompat c =
                    androidx.core.view.WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
            c.setSystemBarsBehavior(
                    androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            c.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars());
            getWindow().setStatusBarColor(android.graphics.Color.BLACK);
            getWindow().setNavigationBarColor(android.graphics.Color.BLACK);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int keyCode = event.getKeyCode();
        // 兜底：任何继承本类的页面都不把绿键漏给系统，防止跳出原生拨号/通话界面
        if (keyCode == KeyEvent.KEYCODE_CALL) return true;
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (this instanceof VolumeActivity) {
                // 音量界面自己处理：按下调音量（原生步进一档），抬起也吞掉
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    ((VolumeActivity) this).handleVolumeKey(keyCode);
                }
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                android.content.Intent intent = new android.content.Intent(this, VolumeActivity.class);
                intent.putExtra(VolumeActivity.EXTRA_VOLUME_KEY, keyCode);
                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION
                        | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(intent);
                overridePendingTransition(0, 0);
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        return switch (keyCode) {
            // Volume key interruption
            // 音量键拦截（兜底：正常情况已在 dispatchKeyEvent 处理）
            case KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN -> {
                if (!(this instanceof VolumeActivity)) {
                    android.content.Intent intent = new android.content.Intent(this, VolumeActivity.class);
                    intent.putExtra(VolumeActivity.EXTRA_VOLUME_KEY, keyCode);
                    intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION
                            | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    startActivity(intent);
                    overridePendingTransition(0, 0);
                }
                // 阻止系统音量面板弹出
                yield true;
            }
            default -> super.onKeyDown(keyCode, event);
        };
    }


}
