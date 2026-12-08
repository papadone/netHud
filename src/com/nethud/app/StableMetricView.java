package com.nethud.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.util.Log;
import android.widget.TextView;

/** A static metric: right-aligned number followed by a fixed, left-aligned unit slot. */
final class StableMetricView extends TextView {
    private final String[] suffixes;
    private String value = "";
    private int suffixStart;
    private boolean widthsDirty = true;
    private float numberWidth;
    private float reservedUnitWidth;
    private float oneDigitWidth;
    private TextPaint kpiUnitPaint;
    private float kpiUnitSizeRatio;
    private int kpiSlots;
    private String kpiDigits = "";
    private int kpiLeadingZeros;
    private TextPaint kpiZeroPaint;
    private int warnedKpiWidth = -1;
    private float warnedKpiTextSize;

    StableMetricView(Context context, String... suffixes) {
        super(context);
        this.suffixes = suffixes;
        setTypeface(Typeface.MONOSPACE);
        setSingleLine(true);
    }

    /** Opt in only the two speed values and the top network response. Sizes are sp. */
    void setLargeKpiTextSizes(float numberSp, float unitSp, int slots) {
        if (slots != 4 && slots != 5) throw new IllegalArgumentException("KPI slots");
        setTextSize(numberSp);
        setIncludeFontPadding(false);
        kpiUnitSizeRatio = unitSp / numberSp;
        kpiUnitPaint = new TextPaint();
        kpiZeroPaint = new TextPaint();
        kpiSlots = slots;
        widthsDirty = true;
        invalidate();
    }

    @Override
    protected void onTextChanged(CharSequence text, int start, int before, int count) {
        super.onTextChanged(text, start, before, count);
        value = text.toString();
        suffixStart = value.length();
        // TextView can call this override from its own constructor, before suffixes exist.
        if (suffixes != null) {
            for (String suffix : suffixes) {
                if (!suffix.isEmpty() && value.endsWith(suffix)) {
                    suffixStart = Math.min(suffixStart, value.length() - suffix.length());
                }
            }
        }
        widthsDirty = true;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        super.onMeasure(widthSpec, heightSpec);
        widthsDirty = true; // Includes typography changes, not just a changed observation.
    }

    @Override
    protected void onDraw(Canvas canvas) {
        TextPaint paint = getPaint();
        if (kpiUnitPaint != null) {
            drawLargeKpi(canvas, paint);
            return;
        }
        if (widthsDirty) {
            numberWidth = paint.measureText(value, 0, suffixStart);
            oneDigitWidth = paint.measureText("0");
            reservedUnitWidth = 0f;
            for (String suffix : suffixes) {
                reservedUnitWidth = Math.max(reservedUnitWidth, paint.measureText(suffix));
            }
            widthsDirty = false;
        }
        float left = getCompoundPaddingLeft();
        float right = getWidth() - getCompoundPaddingRight();
        float available = right - left;
        if (available <= 0f) return;
        paint.setColor(getCurrentTextColor());
        paint.drawableState = getDrawableState();
        float baseline = getBaseline();
        // Ordinary slots keep typography at 1:1. Even in a narrower-than-unit slot,
        // the unit reserve/anchor depends only on geometry and font, never the number.
        float unitScale = reservedUnitWidth > 0f
                ? Math.min(1f, available / (reservedUnitWidth + oneDigitWidth)) : 1f;
        float anchor = right - reservedUnitWidth * unitScale;
        float numericSpace = anchor - left;
        float numberScale = numberWidth > 0f ? Math.min(1f, numericSpace / numberWidth) : 1f;
        int save = canvas.save();
        // TextView's horizontal scrolling must not move either of our fixed slots.
        canvas.translate(getScrollX(), getScrollY());
        int numberSave = canvas.save();
        canvas.translate(anchor - numberWidth * numberScale, 0f);
        canvas.scale(numberScale, 1f);
        canvas.drawText(value, 0, suffixStart, 0f, baseline, paint);
        canvas.restoreToCount(numberSave);
        if (suffixStart < value.length()) {
            canvas.translate(anchor, 0f);
            canvas.scale(unitScale, 1f);
            canvas.drawText(value, suffixStart, value.length(), 0f, baseline, paint);
        }
        canvas.restoreToCount(save);
    }

    private void drawLargeKpi(Canvas canvas, TextPaint paint) {
        paint.setColor(getCurrentTextColor());
        paint.drawableState = getDrawableState();
        kpiUnitPaint.set(paint); // Preserve live color, family and style of the unit.
        kpiUnitPaint.drawableState = paint.drawableState;
        kpiUnitPaint.setTextSize(paint.getTextSize() * kpiUnitSizeRatio);
        kpiZeroPaint.set(paint);
        int color = getCurrentTextColor();
        int dimAlpha = Math.round((color >>> 24) * 0.18f);
        kpiZeroPaint.setColor((color & 0x00ffffff) | (dimAlpha << 24));
        if (widthsDirty) {
            String number = value.substring(0, suffixStart);
            boolean numeric = !number.isEmpty();
            int dots = 0;
            for (int i = 0; i < number.length(); i++) {
                char ch = number.charAt(i);
                if (ch == '.') dots++;
                else if (ch < '0' || ch > '9') numeric = false;
            }
            numeric &= dots <= 1;
            kpiLeadingZeros = numeric ? Math.max(0, kpiSlots - number.length()) : 0;
            if (number.length() > kpiSlots) number = "OVER";
            StringBuilder digits = new StringBuilder(kpiSlots);
            for (int i = 0; i < kpiLeadingZeros; i++) digits.append('0');
            kpiDigits = digits.append(number).toString();
            widthsDirty = false;
        }
        float left = getCompoundPaddingLeft();
        float right = getWidth() - getCompoundPaddingRight();
        float unitWidth = kpiUnitPaint.measureText(value, suffixStart, value.length());
        float cellWidth = paint.measureText("0");
        float required = kpiSlots * cellWidth + unitWidth;
        // Report insufficient space once per width/font size. Never fit, shrink,
        // ellipsize or rescale these three KPI values to hide insufficient width.
        if (required > right - left &&
                (warnedKpiWidth != getWidth() || warnedKpiTextSize != paint.getTextSize())) {
            Log.w("NetHUD", "Large KPI width insufficient: required=" + required +
                    "px, available=" + (right - left) + "px");
            warnedKpiWidth = getWidth();
            warnedKpiTextSize = paint.getTextSize();
        }
        float baseline = getBaseline();
        int save = canvas.save();
        canvas.translate(getScrollX(), getScrollY());
        // Keep full-size glyphs out of the unit area even on an undersized screen.
        // Clipping is a reported width limitation, never an automatic font fit.
        canvas.clipRect(left, 0f, Math.max(left, right), getHeight());
        int numberSave = canvas.save();
        canvas.clipRect(left, 0f, Math.max(left, right - unitWidth), getHeight());
        for (int i = 0; i < kpiDigits.length(); i++) {
            canvas.drawText(kpiDigits, i, i + 1, left + i * cellWidth, baseline,
                    i < kpiLeadingZeros ? kpiZeroPaint : paint);
        }
        canvas.restoreToCount(numberSave);
        if (suffixStart < value.length()) {
            canvas.drawText(value, suffixStart, value.length(), right - unitWidth,
                    baseline, kpiUnitPaint);
        }
        canvas.restoreToCount(save);
    }
}
