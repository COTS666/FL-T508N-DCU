package com.wtbruh.fakelauncher.ui.widget;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextPaint;
import android.util.AttributeSet;

import androidx.annotation.ColorInt;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import com.wtbruh.fakelauncher.R;
import com.wtbruh.fakelauncher.ui.fragment.settings.SubSettingsFragment;

public class StrokeTextView extends FitTextView implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final int[] STROKE_ATTRS = new int[]{R.attr.strokeTextColor, R.attr.strokeTextWidth};
    private @ColorInt int strokeColor = 0;
    private int strokeWidth = 3;

    public StrokeTextView(Context context) {
        this(context, null);
    }

    public StrokeTextView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, android.R.attr.textViewStyle);
    }

    public StrokeTextView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
        sp.registerOnSharedPreferenceChangeListener(this);

        TypedArray typedArray = context.obtainStyledAttributes(attrs, STROKE_ATTRS, defStyleAttr, 0);
        strokeColor = typedArray.getColor(0, 0);
        strokeWidth = sp.getInt(SubSettingsFragment.PREF_TEXT_STROKE_WIDTH, typedArray.getInt(1, 3));

        typedArray.recycle();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, @Nullable String key) {
        if (key != null && key.equals(SubSettingsFragment.PREF_TEXT_STROKE_WIDTH)) {
            setStrokeWidth(sp.getInt(key, strokeWidth));
        }
    }

    public void setStrokeColor(@ColorInt int color) {
        strokeColor = color;
        invalidate();
    }

    public void setStrokeWidth(int width) {
        strokeWidth = width;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        try {
            if (strokeWidth > 0 && getLayout() != null) {
                // 同一画布、同一平移、同一 layout 连续画描边层和填充层：
                // 坐标完全一致，不会出现描边和文字错位（重影）
                TextPaint paint = getLayout().getPaint();
                int preColor = paint.getColor();
                Paint.Style preStyle = paint.getStyle();
                float preStrokeWidth = paint.getStrokeWidth();
                canvas.save();
                canvas.translate(getTotalPaddingLeft(), getTotalPaddingTop());
                paint.setColor(strokeColor);
                paint.setStrokeWidth(strokeWidth);
                paint.setStyle(Paint.Style.STROKE);
                getLayout().draw(canvas);
                paint.setColor(getCurrentTextColor());
                paint.setStrokeWidth(preStrokeWidth);
                paint.setStyle(preStyle);
                getLayout().draw(canvas);
                canvas.restore();
                return;
            }
        } catch (Exception ignore) {}
        super.onDraw(canvas);
    }
}
