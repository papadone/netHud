package com.nethud.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

public class HudSwitch extends View {

    private final Paint paint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final AppTheme theme;

    private boolean checked;

    /*
     * Цвет включённого состояния: по умолчанию
     * синий accent, свитчу разрешения задаётся
     * зелёный статуса.
     */
    private int activeColor;

    public HudSwitch(
            Context context,
            AppTheme theme) {

        super(context);

        this.theme =
                theme != null
                        ? theme
                        : Themes.defaultTheme();
    }

    private int activeColorOr() {
        return activeColor != 0
                ? activeColor
                : theme.rx;
    }

    public void setActiveColor(int color) {
        activeColor = color;
        invalidate();
    }

    public void setChecked(boolean checked) {
        this.checked = checked;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float w = getWidth();
        float h = getHeight();

        if (w <= 0 || h <= 0) {
            return;
        }

        // Трек занимает почти всю высоту View.
        float outerInset = Math.max(1.0f, h * 0.04f);

        paint.setColor(
                checked
                        ? activeColorOr()
                        : theme.controlBorder);

        canvas.drawRoundRect(
                0,
                outerInset,
                w,
                h - outerInset,
                h / 2.0f,
                h / 2.0f,
                paint);

        // Геометрия бегунка считается от реальной высоты трека.
        // Поэтому слева и справа он садится одинаково,
        // а зазор до края трека остаётся минимальным.
        float trackRadius =
                h / 2.0f - outerInset;

        float radius =
                trackRadius;

        float x =
                checked
                        ? w - trackRadius
                        : trackRadius;

        paint.setColor(
                checked
                        ? theme.switchKnobOn
                        : theme.textSecondary);

        canvas.drawCircle(
                x,
                h / 2.0f,
                radius,
                paint);
    }
}
