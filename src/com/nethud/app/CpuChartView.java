package com.nethud.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

/*
 * График загрузки CPU для шторки ресурсов.
 *
 * Две линии без цветового деления: весь SoC —
 * приглушённая, самое горячее ядро — светлая.
 * Разметка и стиль — как у остальных графиков:
 * пунктирная сетка MAX / CENTER / MIN, вертикаль
 * середины окна, подписи слева и метки времени.
 */
final class CpuChartView extends View {

    private final AppTheme palette;
    private final float density;

    private final Paint corePaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint socPaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint gridPaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint labelPaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final float[] seriesBatch =
            new float[4 * 64];

    private long[] times = new long[0];
    private float[] socPercent = new float[0];
    private float[] corePercent = new float[0];
    private int count;

    CpuChartView(Context context, AppTheme theme) {
        super(context);

        this.palette =
                theme != null
                        ? theme
                        : Themes.defaultTheme();

        density =
                context.getResources()
                        .getDisplayMetrics()
                        .density;

        corePaint.setColor(palette.textPrimary);
        corePaint.setAlpha(225);
        corePaint.setStyle(Paint.Style.STROKE);
        corePaint.setStrokeWidth(1.4f * density);
        corePaint.setStrokeCap(Paint.Cap.ROUND);
        corePaint.setStrokeJoin(Paint.Join.ROUND);

        socPaint.setColor(palette.textSecondary);
        socPaint.setAlpha(150);
        socPaint.setStyle(Paint.Style.STROKE);
        socPaint.setStrokeWidth(1.2f * density);
        socPaint.setStrokeCap(Paint.Cap.ROUND);
        socPaint.setStrokeJoin(Paint.Join.ROUND);

        boolean amoledBackground =
                palette.background == 0xFF000000;

        gridPaint.setColor(palette.textSecondary);
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(density);
        gridPaint.setStrokeCap(Paint.Cap.ROUND);
        gridPaint.setAlpha(
                amoledBackground ? 60 : 84);
        gridPaint.setPathEffect(
                new DashPathEffect(
                        new float[] {
                                2f * density,
                                4f * density
                        },
                        0f));

        labelPaint.setColor(palette.textSecondary);
        labelPaint.setTextSize(9f * density);
        labelPaint.setTypeface(Typeface.MONOSPACE);
        labelPaint.setAlpha(170);
    }

    void setData(
            long[] newTimes,
            float[] newSoc,
            float[] newCore,
            int newCount) {

        times = newTimes;
        socPercent = newSoc;
        corePercent = newCore;
        count = newCount;

        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float labelWidth = 34f * density;
        float bottomBand = 14f * density;

        float left = labelWidth;
        float right = getWidth() - 4f * density;
        float top = 4f * density;
        float bottom = getHeight() - bottomBand;

        if (right <= left || bottom <= top) {
            return;
        }

        // Сетка: три уровня и вертикаль середины.
        for (int i = 0; i < 3; i++) {
            float y =
                    top +
                    (bottom - top) * i / 2.0f;

            canvas.drawLine(
                    left, y, right, y, gridPaint);
        }

        canvas.drawLine(
                (left + right) / 2f,
                top,
                (left + right) / 2f,
                bottom,
                gridPaint);

        float maxValue = 5f;

        for (int i = 0; i < count; i++) {
            if (corePercent[i] > maxValue) {
                maxValue = corePercent[i];
            }

            if (socPercent[i] > maxValue) {
                maxValue = socPercent[i];
            }
        }

        maxValue = (float) Math.ceil(maxValue * 1.15f);

        // Подписи шкалы слева: MAX / середина / 0.
        canvas.drawText(
                Math.round(maxValue) + "%",
                2f * density,
                top + 8f * density,
                labelPaint);

        canvas.drawText(
                Math.round(maxValue / 2f) + "%",
                2f * density,
                (top + bottom) / 2f + 3f * density,
                labelPaint);

        canvas.drawText(
                "0",
                2f * density,
                bottom,
                labelPaint);

        if (count >= 2) {
            long newest = times[count - 1];
            long oldest = newest - 60_000L;

            drawSeries(
                    canvas,
                    socPercent,
                    oldest,
                    newest,
                    left,
                    right,
                    top,
                    bottom,
                    maxValue,
                    socPaint);

            drawSeries(
                    canvas,
                    corePercent,
                    oldest,
                    newest,
                    left,
                    right,
                    top,
                    bottom,
                    maxValue,
                    corePaint);
        }

        // Метки времени, как у остальных графиков.
        float labelY = getHeight() - 3f * density;

        canvas.drawText(
                "-60 с",
                left,
                labelY,
                labelPaint);

        String middleLabel = "-30 с";

        canvas.drawText(
                middleLabel,
                (left + right) / 2f -
                        labelPaint.measureText(
                                middleLabel) / 2f,
                labelY,
                labelPaint);

        String nowLabel = "сейчас";

        canvas.drawText(
                nowLabel,
                right -
                        labelPaint.measureText(nowLabel),
                labelY,
                labelPaint);
    }

    private void drawSeries(
            Canvas canvas,
            float[] values,
            long oldest,
            long newest,
            float left,
            float right,
            float top,
            float bottom,
            float maxValue,
            Paint paint) {

        float previousX = Float.NaN;
        float previousY = Float.NaN;

        int at = 0;

        for (int i = 0; i < count; i++) {
            long time = times[i];

            if (time < oldest) {
                continue;
            }

            float x =
                    left +
                    (right - left) *
                    (time - oldest) /
                    (float) (newest - oldest);

            float ratio =
                    Math.min(
                            1f,
                            values[i] / maxValue);

            float y =
                    bottom -
                    (bottom - top) * ratio;

            if (!Float.isNaN(previousX) &&
                at + 4 <= seriesBatch.length) {

                seriesBatch[at] = previousX;
                seriesBatch[at + 1] = previousY;
                seriesBatch[at + 2] = x;
                seriesBatch[at + 3] = y;
                at += 4;
            }

            previousX = x;
            previousY = y;
        }

        if (at > 0) {
            canvas.drawLines(
                    seriesBatch, 0, at, paint);
        }
    }
}
