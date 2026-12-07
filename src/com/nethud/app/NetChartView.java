package com.nethud.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.util.TypedValue;

public final class NetChartView extends View {

    public static final int MODE_SPEED = 1;
    public static final int MODE_PING = 2;

    private static final long WINDOW_MS = 60_000L;

    /*
     * Зоны нижнего графика относительно Среднего:
     *
     *   ниже Среднего и до +25%  — синяя (рабочий коридор);
     *   от +25% до +75%          — жёлтая (деградация);
     *   выше +75%                — красная;
     *   проба молчит             — серая полка по Средней;
     *   связи нет                — золотая полка по нулю.
     *
     * Средняя не меняет цвет зоны, но пересечение
     * с ней всегда отбивается синим маркером.
     */
    private static final float TTFB_YELLOW_MIN_RATIO = 1.25f;
    private static final float TTFB_RED_MIN_RATIO = 1.75f;

    private static final class ChartRange {

        final float min;
        final float center;
        final float max;
        final int validCount;

        ChartRange(
                float min,
                float center,
                float max,
                int validCount) {

            this.min = min;
            this.center = center;
            this.max = max;
            this.validCount = validCount;
        }

        float span() {
            return Math.max(1.0f, max - min);
        }
    }

    private final int mode;
    private final float density;
    private final Context uiContext;

    private final Paint gridPaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint labelPaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint labelBackgroundPaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint primaryPaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint secondaryPaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint infoPaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint stabilityUnstablePaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint stabilityFreezePaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint noResponsePaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint noInternetPaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint stripStablePaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint stripUnstablePaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint stripFreezePaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint stripUnknownPaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint stripNoInternetPaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint medianLinePaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint averageLabelPaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint noDataPaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint ttfbYellowPaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint ttfbRedPaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint qualityFreezeMarkerPaint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path speedPath =
            new Path();

    private final String timeMinus60;
    private final String timeMinus30;
    private final String timeNow;
    private final String noProbeDataText;
    private final String probeSensorsDisabledText;

    private boolean probeSensorsEnabled = true;

    /*
     * Показ серий верхнего графика: тумблеры секции
     * ГРАФИКИ. Датчики и кольца живут независимо.
     */
    private boolean showRxSeries = true;
    private boolean showTxSeries = true;

    private NetHistorySnapshot history =
            NetHistorySnapshot.EMPTY;

    /*
     * Скретч цепочки узлов нижнего графика:
     * реальные пробы и серые узлы несостоявшихся.
     * Ёмкость с запасом над кольцом истории.
     */
    /*
     * Батчи примитивов цепочки: линии и узлы копятся
     * по цветовым классам и уходят на канву парой
     * вызовов drawLines/drawPoints вместо сотен
     * одиночных. Классы: 0 синий, 1 жёлтый, 2 красный,
     * 3 серый (нет ответа), 4 золотой (нет сети).
     */
    private static final int BATCH_CLASSES = 5;

    private final float[][] segmentBatch =
            new float[BATCH_CLASSES][4 * 480];

    private final int[] segmentCount =
            new int[BATCH_CLASSES];

    private final float[][] dotBatch =
            new float[BATCH_CLASSES][2 * 220];

    private final int[] dotCount =
            new int[BATCH_CLASSES];

    private final Paint[] dotPaints =
            new Paint[BATCH_CLASSES];

    private Paint[] classLinePaints;

    private int paintClass(Paint paint) {
        if (paint == infoPaint) {
            return 0;
        }

        if (paint == ttfbYellowPaint) {
            return 1;
        }

        if (paint == ttfbRedPaint) {
            return 2;
        }

        if (paint == noResponsePaint) {
            return 3;
        }

        if (paint == noInternetPaint) {
            return 4;
        }

        return -1;
    }

    private void batchLine(
            Canvas canvas,
            float x1,
            float y1,
            float x2,
            float y2,
            Paint paint) {

        int cls = paintClass(paint);

        if (cls < 0 ||
            segmentCount[cls] + 4 >
                    segmentBatch[cls].length) {

            canvas.drawLine(x1, y1, x2, y2, paint);
            return;
        }

        float[] batch = segmentBatch[cls];
        int at = segmentCount[cls];

        batch[at] = x1;
        batch[at + 1] = y1;
        batch[at + 2] = x2;
        batch[at + 3] = y2;

        segmentCount[cls] = at + 4;
    }

    private void batchDot(
            Canvas canvas,
            float x,
            float y,
            Paint paint) {

        int cls = paintClass(paint);

        if (cls < 0 ||
            dotCount[cls] + 2 >
                    dotBatch[cls].length) {

            drawFilledPoint(
                    canvas,
                    x,
                    y,
                    1.72f * density,
                    paint);
            return;
        }

        float[] batch = dotBatch[cls];
        int at = dotCount[cls];

        batch[at] = x;
        batch[at + 1] = y;

        dotCount[cls] = at + 2;
    }

    private void flushBatches(Canvas canvas) {
        if (classLinePaints == null) {
            classLinePaints = new Paint[] {
                    infoPaint,
                    ttfbYellowPaint,
                    ttfbRedPaint,
                    noResponsePaint,
                    noInternetPaint
            };

            for (int i = 0;
                 i < BATCH_CLASSES;
                 i++) {

                Paint dot =
                        new Paint(
                                classLinePaints[i]);

                dot.setStyle(Paint.Style.STROKE);
                dot.setStrokeCap(Paint.Cap.ROUND);
                dot.setStrokeWidth(
                        2f * 1.72f * density);

                dotPaints[i] = dot;
            }
        }

        for (int i = 0; i < BATCH_CLASSES; i++) {
            if (segmentCount[i] > 0) {
                canvas.drawLines(
                        segmentBatch[i],
                        0,
                        segmentCount[i],
                        classLinePaints[i]);

                segmentCount[i] = 0;
            }
        }

        for (int i = 0; i < BATCH_CLASSES; i++) {
            if (dotCount[i] > 0) {
                dotPaints[i].setAlpha(
                        classLinePaints[i]
                                .getAlpha());

                canvas.drawPoints(
                        dotBatch[i],
                        0,
                        dotCount[i],
                        dotPaints[i]);

                dotCount[i] = 0;
            }
        }
    }

    /*
     * Скретч зонного ребра: onDraw не аллоцирует.
     */
    private final long[] edgeBounds = new long[3];
    private final float[] edgeT = new float[3];
    private final float[] edgeValue = new float[3];
    private final Paint[] edgeMarker = new Paint[3];
    private final Paint[] edgeCrossMarker = new Paint[3];

    /*
     * Сетка с пунктиром — в кэш-слой: dashed-линии
     * Skia тесселирует силами CPU, и делать это на
     * каждом кадре при неизменной геометрии — мусорная
     * работа. Слой пересобирается только при ресайзе.
     */
    private Bitmap gridLayer;
    private int gridLayerW;
    private int gridLayerH;

    private final float[] nodeXs = new float[160];
    private final double[] nodeValues = new double[160];
    private final boolean[] nodeUnknown = new boolean[160];

    /*
     * Прогоны «нет сети» между узлами: [x1, x2] и число
     * узлов слева. Золото рисуется внутри цепочки —
     * без разрывов и диагональных мостов.
     */
    private final float[] goldX1 = new float[16];
    private final float[] goldX2 = new float[16];
    private final int[] goldBefore = new int[16];

    public NetChartView(
            Context context,
            int mode,
            AppTheme theme,
            Context uiContext) {

        super(context);

        this.mode = mode;
        this.uiContext =
                uiContext != null
                        ? uiContext
                        : context;

        AppTheme palette =
                theme != null
                        ? theme
                        : Themes.defaultTheme();

        density =
                getResources()
                        .getDisplayMetrics()
                        .density;

        gridPaint.setColor(palette.textSecondary);
        gridPaint.setStyle(Paint.Style.STROKE);

        boolean amoledBackground =
                palette.background == 0xFF000000;

        gridPaint.setAlpha(
                amoledBackground ? 60 : 84);
        gridPaint.setStrokeWidth(
                Math.max(0.7f, 0.75f * density));
        gridPaint.setStrokeCap(Paint.Cap.ROUND);
        gridPaint.setPathEffect(
                new DashPathEffect(
                        new float[]{
                                0.8f * density,
                                5.5f * density
                        },
                        0));

        labelPaint.setColor(palette.textSecondary);
        labelPaint.setTextSize(
                TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_SP,
                        8.0f,
                        getResources().getDisplayMetrics()));
        labelPaint.setAlpha(120);

        labelBackgroundPaint.setStyle(Paint.Style.FILL);
        labelBackgroundPaint.setColor(palette.background);
        labelBackgroundPaint.setAlpha(225);

        primaryPaint.setColor(palette.rx);
        primaryPaint.setStyle(Paint.Style.STROKE);
        primaryPaint.setStrokeWidth(1.65f * density);
        primaryPaint.setStrokeCap(Paint.Cap.ROUND);
        primaryPaint.setStrokeJoin(Paint.Join.ROUND);

        secondaryPaint.setColor(palette.tx);
        secondaryPaint.setStyle(Paint.Style.STROKE);
        secondaryPaint.setStrokeWidth(1.30f * density);
        secondaryPaint.setStrokeCap(Paint.Cap.ROUND);
        secondaryPaint.setStrokeJoin(Paint.Join.ROUND);

        infoPaint.setColor(palette.semanticInfo);
        infoPaint.setStyle(Paint.Style.STROKE);
        infoPaint.setStrokeWidth(1.65f * density);
        infoPaint.setStrokeCap(Paint.Cap.ROUND);
        infoPaint.setStrokeJoin(Paint.Join.ROUND);

        stabilityUnstablePaint.setColor(
                palette.semanticWarning);
        stabilityUnstablePaint.setStyle(Paint.Style.STROKE);
        stabilityUnstablePaint.setStrokeWidth(2.15f * density);
        stabilityUnstablePaint.setStrokeCap(Paint.Cap.ROUND);
        stabilityUnstablePaint.setStrokeJoin(Paint.Join.ROUND);

        stabilityFreezePaint.setColor(
                palette.semanticError);
        stabilityFreezePaint.setStyle(Paint.Style.STROKE);
        stabilityFreezePaint.setStrokeWidth(2.35f * density);
        stabilityFreezePaint.setStrokeCap(Paint.Cap.ROUND);
        stabilityFreezePaint.setStrokeJoin(Paint.Join.ROUND);

        /*
         * Проба молчит — серая полка по Средней,
         * нет сети — золотая по нулю.
         */
        noResponsePaint.setColor(
                palette.semanticNoSignal);
        noResponsePaint.setStyle(Paint.Style.STROKE);
        noResponsePaint.setStrokeWidth(1.65f * density);
        noResponsePaint.setStrokeCap(Paint.Cap.ROUND);
        noResponsePaint.setStrokeJoin(Paint.Join.ROUND);

        noInternetPaint.setColor(
                palette.semanticWarning);
        noInternetPaint.setStyle(Paint.Style.STROKE);
        noInternetPaint.setStrokeWidth(2.15f * density);
        noInternetPaint.setStrokeCap(Paint.Cap.ROUND);
        noInternetPaint.setStrokeJoin(Paint.Join.ROUND);

        stripStablePaint.setColor(
                palette.semanticOk);
        stripStablePaint.setStyle(Paint.Style.FILL);
        stripStablePaint.setAlpha(255);

        stripUnstablePaint.setColor(
                palette.semanticWarning);
        stripUnstablePaint.setStyle(Paint.Style.FILL);
        stripUnstablePaint.setAlpha(255);

        stripFreezePaint.setColor(
                palette.semanticError);
        stripFreezePaint.setStyle(Paint.Style.FILL);
        stripFreezePaint.setAlpha(255);

        /*
         * «Нет данных» — не тревога: тихий серый,
         * как на графике качества.
         */
        stripUnknownPaint.setColor(
                palette.semanticNoSignal);
        stripUnknownPaint.setStyle(Paint.Style.FILL);
        stripUnknownPaint.setAlpha(120);

        stripNoInternetPaint.setColor(
                palette.semanticNoSignal);
        stripNoInternetPaint.setStyle(Paint.Style.FILL);
        stripNoInternetPaint.setAlpha(255);

        /*
         * Средняя линия и её подпись — нейтральные:
         * фиолет остаётся за TX и джиттером.
         */
        medianLinePaint.setColor(palette.textSecondary);
        medianLinePaint.setStyle(Paint.Style.STROKE);
        medianLinePaint.setStrokeWidth(1.10f * density);
        medianLinePaint.setStrokeCap(Paint.Cap.ROUND);

        averageLabelPaint.setColor(
                palette.textSecondary);
        averageLabelPaint.setTextAlign(Paint.Align.LEFT);
        averageLabelPaint.setTextSize(
                TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_SP,
                        8.0f,
                        getResources().getDisplayMetrics()));
        averageLabelPaint.setAlpha(210);

        noDataPaint.setColor(
                palette.semanticNoData);
        noDataPaint.setTextAlign(Paint.Align.CENTER);
        noDataPaint.setTextSize(
                TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_SP,
                        9.0f,
                        getResources().getDisplayMetrics()));
        noDataPaint.setAlpha(210);

        /*
         * Контракт графика качества (этап 3):
         * BLUE — стабильная работа, RED — нестабильность,
         * RED MARKER — фриз, GOLD — нет сети,
         * приглушённый серый — нет данных.
         */
        ttfbYellowPaint.setColor(palette.semanticWarning);
        ttfbYellowPaint.setStyle(Paint.Style.STROKE);
        ttfbYellowPaint.setStrokeWidth(1.9f * density);
        ttfbYellowPaint.setStrokeCap(Paint.Cap.ROUND);
        ttfbYellowPaint.setStrokeJoin(Paint.Join.ROUND);

        ttfbRedPaint.setColor(palette.danger);
        ttfbRedPaint.setStyle(Paint.Style.STROKE);
        ttfbRedPaint.setStrokeWidth(2.15f * density);
        ttfbRedPaint.setStrokeCap(Paint.Cap.ROUND);
        ttfbRedPaint.setStrokeJoin(Paint.Join.ROUND);

        qualityFreezeMarkerPaint.setColor(palette.danger);
        qualityFreezeMarkerPaint.setStyle(Paint.Style.FILL);
        qualityFreezeMarkerPaint.setAlpha(80);

        timeMinus60 = text(R.string.chart_minus_60);
        timeMinus30 = text(R.string.chart_minus_30);
        timeNow = text(R.string.chart_now);
        noProbeDataText = text(R.string.chart_no_probe_data);
        probeSensorsDisabledText =
                text(R.string.chart_probe_sensors_disabled);
    }
    void setSeriesVisibility(
            boolean showRx,
            boolean showTx) {

        if (showRxSeries == showRx &&
            showTxSeries == showTx) {

            return;
        }

        showRxSeries = showRx;
        showTxSeries = showTx;
        invalidate();
    }


    public void setProbeSensorsEnabled(
            boolean enabled) {

        if (probeSensorsEnabled == enabled) {
            return;
        }

        probeSensorsEnabled = enabled;
        invalidate();
    }

    public void setHistory(
            NetHistorySnapshot value) {

        history =
                value != null
                        ? value
                        : NetHistorySnapshot.EMPTY;

        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        int width = getWidth();
        int height = getHeight();

        if (width <= 1 || height <= 1) {
            return;
        }

        float left = dp(2);
        float right = width - dp(2);
        float top = dp(2);
        float timeBottom = height - dp(14);

        float bottom =
                mode == MODE_SPEED
                        ? timeBottom - dp(7)
                        : timeBottom;

        if (right <= left || bottom <= top) {
            return;
        }

        NetHistorySnapshot data = history;

        ChartRange speedRange =
                mode == MODE_SPEED
                        ? speedRange(data)
                        : null;

        ChartRange pingRange =
                mode == MODE_PING
                        ? pingRange(data)
                        : null;

        ensureGridLayer(left, right, top, bottom);

        if (gridLayer != null) {
            canvas.drawBitmap(gridLayer, 0f, 0f, null);
        }

        if (mode == MODE_SPEED) {
            drawSpeed(
                    canvas,
                    data,
                    left,
                    right,
                    top,
                    bottom,
                    speedRange);

            drawStabilityStrip(
                    canvas,
                    data,
                    left,
                    right,
                    bottom + dp(2),
                    timeBottom - dp(1));

            drawSpeedNoInternetBaseline(
                    canvas,
                    data,
                    left,
                    right,
                    bottom);
        } else {
            drawPing(
                    canvas,
                    data,
                    left,
                    right,
                    top,
                    bottom,
                    pingRange);
        }



        drawAxisLabels(
                canvas,
                left,
                right,
                top,
                bottom,
                timeBottom,
                speedRange,
                pingRange);
    }

    private void ensureGridLayer(
            float left,
            float right,
            float top,
            float bottom) {

        int w = getWidth();
        int h = getHeight();

        if (w <= 0 || h <= 0) {
            return;
        }

        if (gridLayer != null &&
            gridLayerW == w &&
            gridLayerH == h) {

            return;
        }

        if (gridLayer != null) {
            gridLayer.recycle();
        }

        if (gridLayer != null) {
            gridLayer.recycle();
        }

        gridLayer =
                Bitmap.createBitmap(
                        w,
                        h,
                        Bitmap.Config.ARGB_8888);

        gridLayerW = w;
        gridLayerH = h;

        Canvas layerCanvas = new Canvas(gridLayer);

        drawGrid(layerCanvas, left, right, top, bottom);
    }

    private void drawGrid(
            Canvas canvas,
            float left,
            float right,
            float top,
            float bottom) {

        float height = bottom - top;

        /*
         * Три смысловых уровня MAX / CENTER / MIN —
         * на обоих графиках: нижний давно не лента,
         * его шкала так же трёхуровневая.
         */
        for (int i = 0; i < 3; i++) {
            float y =
                    top +
                    height *
                    i / 2.0f;

            canvas.drawLine(
                    left,
                    y,
                    right,
                    y,
                    gridPaint);
        }

        long newest =
                history.size() > 0
                        ? history.times[
                                history.size() - 1]
                        : 0L;

        if (newest == 0L) {
            return;
        }

        float middle =
                xForTime(
                        newest - 30_000L,
                        newest,
                        left,
                        right);

        canvas.drawLine(
                middle,
                top,
                middle,
                bottom,
                gridPaint);
    }

    private void drawAxisLabels(
            Canvas canvas,
            float left,
            float right,
            float top,
            float bottom,
            float timeBottom,
            ChartRange speedRange,
            ChartRange pingRange) {

        float height = bottom - top;

        boolean pingScaleAlive =
                mode == MODE_SPEED ||
                history.pingMedian >= 0;

        for (int i = 0;
             pingScaleAlive && i < 3;
             i++) {
            float y =
                    top +
                    height *
                    i / 2.0f;

            String label =
                    mode == MODE_SPEED
                            ? speedAxisLabel(
                                    i,
                                    speedRange)
                            : pingAxisLabel(
                                    i,
                                    pingRange);

            /*
             * Центральное значение TTFB —
             * это теперь и есть Среднее.
             */
            Paint paint =
                    mode == MODE_PING &&
                    i == 1
                            ? averageLabelPaint
                            : labelPaint;

            paint.setTextAlign(
                    Paint.Align.LEFT);

            float baseline;

            if (i == 0) {
                baseline =
                        top +
                        paint.getTextSize();

            } else if (i == 2) {
                baseline =
                        bottom -
                        dp(2);

            } else {
                baseline =
                        y +
                        paint.getTextSize() *
                        0.35f;
            }

            float textWidth =
                    paint.measureText(label);

            float x =
                    left +
                    dp(2);

            canvas.drawRect(
                    x - dp(1),
                    baseline -
                    paint.getTextSize(),
                    x +
                    textWidth +
                    dp(3),
                    baseline +
                    dp(2),
                    labelBackgroundPaint);

            canvas.drawText(
                    label,
                    x,
                    baseline,
                    paint);
        }

        drawTimeLabel(
                canvas,
                timeMinus60,
                left,
                timeBottom);

        drawTimeLabel(
                canvas,
                timeMinus30,
                (left + right) / 2.0f,
                timeBottom);

        drawTimeLabel(
                canvas,
                timeNow,
                right,
                timeBottom);
    }

    private void drawTimeLabel(
            Canvas canvas,
            String text,
            float x,
            float bottom) {

        if (x <= dp(6)) {
            labelPaint.setTextAlign(Paint.Align.LEFT);
        } else if (x >= getWidth() - dp(6)) {
            labelPaint.setTextAlign(Paint.Align.RIGHT);
        } else {
            labelPaint.setTextAlign(Paint.Align.CENTER);
        }

        canvas.drawText(text, x, bottom + dp(11), labelPaint);
    }

    private void drawSpeed(
            Canvas canvas,
            NetHistorySnapshot data,
            float left,
            float right,
            float top,
            float bottom,
            ChartRange range) {

        if (range == null || data.size() <= 0) {
            return;
        }

        primaryPaint.setAlpha(225);
        secondaryPaint.setAlpha(205);

        if (showRxSeries) {
            drawSpeedSeries(
                    canvas,
                    data.times,
                    data.rx,
                    data.size(),
                    range,
                    left,
                    right,
                    top,
                    bottom,
                    primaryPaint);
        }


        if (showTxSeries) {
            drawSpeedSeries(
                    canvas,
                    data.times,
                    data.tx,
                    data.size(),
                    range,
                    left,
                    right,
                    top,
                    bottom,
                    secondaryPaint);
        }

    }

    private void drawPing(
            Canvas canvas,
            NetHistorySnapshot data,
            float left,
            float right,
            float top,
            float bottom,
            ChartRange range) {

        if (!probeSensorsEnabled) {
            drawNoDataMessage(
                    canvas,
                    left,
                    right,
                    top,
                    bottom);
            return;
        }

        if (data.size() <= 0 || range == null) {
            return;
        }

        long newest = data.times[data.size() - 1];
        float chartHeight = bottom - top;

        infoPaint.setAlpha(215);
        noResponsePaint.setAlpha(220);
        noInternetPaint.setAlpha(235);

        /*
         * RED MARKER контракта: каждый вердикт FREEZE —
         * вертикальная плашка полного роста, минимум
         * 2.5 dp. Рисуется ПОД линией полупрозрачной:
         * подсветка не должна перекрывать сам график.
         * Не зависит от наличия измеренных проб: фриз
         * при двойном отказе не имеет точек на линии,
         * но обязан быть виден.
         */
        for (int i = 0; i < data.size(); i++) {
            if (qualityAt(data, i) !=
                    QualityClassifier.FREEZE) {
                continue;
            }

            float fx1 =
                    xForTime(
                            data.times[i],
                            newest,
                            left,
                            right);

            float fx2 =
                    i + 1 < data.size()
                            ? xForTime(
                                    data.times[i + 1],
                                    newest,
                                    left,
                                    right)
                            : right;

            fx2 =
                    Math.max(
                            fx2,
                            fx1 + dp(2.5f));

            canvas.drawRect(
                    fx1,
                    top,
                    Math.min(fx2, right),
                    bottom,
                    qualityFreezeMarkerPaint);
        }

        long zoneMedian =
                data.pingMedian >= 0L
                        ? data.pingMedian
                        : data.pingReference;

        float centerY =
                top + chartHeight * 0.5f;

        /*
         * Единая цепочка узлов: реальные пробы плюс
         * серые узлы несостоявшихся (на Средней,
         * в момент запроса пробы — pingFailed уже
         * лежит на историческом timestamp старта).
         * Всё соединено; разрыв только на «нет сети».
         */
        int nodes = 0;
        int golds = 0;
        boolean inGold = false;

        for (int i = 0; i < data.size(); i++) {
            int state = probeStateAt(data, i);

            if (breaksRealPingLine(state)) {
                float gx =
                        xForTime(
                                data.times[i],
                                newest,
                                left,
                                right);

                float gx2 =
                        i + 1 < data.size()
                                ? xForTime(
                                        data.times[i + 1],
                                        newest,
                                        left,
                                        right)
                                : right;

                if (inGold) {
                    goldX2[golds - 1] = gx2;
                } else if (golds < goldX1.length) {
                    goldX1[golds] = gx;
                    goldX2[golds] = gx2;
                    goldBefore[golds] = nodes;
                    golds++;
                    inGold = true;
                }

                continue;
            }

            inGold = false;

            boolean failed =
                    i < data.pingFailed.length &&
                    data.pingFailed[i];

            boolean measured =
                    i < data.pingMeasured.length &&
                    data.pingMeasured[i];

            long value = data.ping[i];

            boolean real =
                    measured &&
                    value != NetHistorySnapshot.PING_NO_SAMPLE &&
                    value >= 0;

            if (!failed && !real) {
                continue;
            }

            if (nodes >= nodeXs.length) {
                break;
            }

            nodeXs[nodes] =
                    xForTime(
                            data.times[i],
                            newest,
                            left,
                            right);

            nodeValues[nodes] =
                    real ? value : 0.0;

            nodeUnknown[nodes] = !real;
            nodes++;
        }

        drawNodeChain(
                canvas,
                nodes,
                golds,
                zoneMedian,
                range,
                top,
                chartHeight,
                centerY);

        flushBatches(canvas);

        /*
         * Фиолетовая опорная линия является фоном.
         * GREY проходит по тому же CENTER и должен
         * рисоваться поверх неё, иначе backfill визуально
         * скрывается фиолетовым слоем.
         */
        /*
         * Средняя рисуется только по живой медиане окна.
         * Reference-хвост убран: при обрыве длиннее окна
         * линия висела призраком над пустым графиком.
         */
        if (data.pingMedian >= 0) {

            medianLinePaint.setAlpha(150);

            float y =
                    top +
                    chartHeight * 0.5f;

            canvas.drawLine(
                    left,
                    y,
                    right,
                    y,
                    medianLinePaint);
        }

        if (range.validCount == 0 &&
            !hasProbeState(
                    data,
                    NetHistorySnapshot.STABILITY_NO_RESPONSE) &&
            !hasProbeState(
                    data,
                    NetHistorySnapshot.STABILITY_NO_INTERNET)) {

            drawNoDataMessage(
                    canvas,
                    left,
                    right,
                    top,
                    bottom);
        }

        infoPaint.setAlpha(255);
        secondaryPaint.setAlpha(255);
    }

    private boolean breaksRealPingLine(
            int state) {

        /*
         * Единственный разрыв линии — «нет сети»:
         * там её роль играет золотая полка по нулю.
         * Молчащие пробы больше не рвут линию —
         * они входят в цепочку серыми узлами на Средней.
         */
        return state ==
                NetHistorySnapshot.STABILITY_NO_INTERNET;
    }

    private int probeStateAt(
            NetHistorySnapshot data,
            int index) {

        return index >= 0 &&
               index < data.probeState.length
                ? data.probeState[index]
                : NetHistorySnapshot.STABILITY_UNKNOWN;
    }

    private int flowStateAt(
            NetHistorySnapshot data,
            int index) {

        return index >= 0 &&
               index < data.stability.length
                ? data.stability[index]
                : NetHistorySnapshot.STABILITY_UNKNOWN;
    }

    private void drawFilledPoint(
            Canvas canvas,
            float x,
            float y,
            float radius,
            Paint paint) {

        Paint.Style previousStyle =
                paint.getStyle();

        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(x, y, radius, paint);
        paint.setStyle(previousStyle);
    }








    private boolean isSyntheticState(
            int state) {

        return state ==
                    NetHistorySnapshot.STABILITY_NO_RESPONSE ||
               state ==
                    NetHistorySnapshot.STABILITY_NO_INTERNET;
    }




    private void drawNodeChain(
            Canvas canvas,
            int nodes,
            int golds,
            long median,
            ChartRange range,
            float top,
            float chartHeight,
            float centerY) {

        if (nodes <= 0 && golds <= 0) {
            return;
        }

        float zeroY =
                yForValue(
                        0L,
                        range,
                        top,
                        chartHeight);

        int g = 0;

        /*
         * Прогоны до первого узла: золотая полка,
         * из последней — золотой подъём к первому узлу.
         */
        while (g < golds && goldBefore[g] == 0) {
            batchLine(
                    canvas,
                    goldX1[g],
                    zeroY,
                    goldX2[g],
                    zeroY,
                    noInternetPaint);

            if (nodes > 0 &&
                g + 1 >= golds) {

                batchLine(
                    canvas,
                        goldX2[g],
                        zeroY,
                        goldX2[g],
                        nodeY(0, range, top,
                                chartHeight, centerY),
                        noInternetPaint);

                batchLine(
                    canvas,
                        goldX2[g],
                        nodeY(0, range, top,
                                chartHeight, centerY),
                        nodeXs[0],
                        nodeY(0, range, top,
                                chartHeight, centerY),
                        nodePaint(0, median));
            }

            g++;
        }

        for (int k = 1; k < nodes; k++) {
            boolean bridged = false;

            /*
             * Прогоны между узлами k-1 и k: горизонталь
             * цветом левого узла до обрыва, золотые
             * вертикаль-полка-вертикаль, горизонталь
             * цветом правого узла.
             */
            while (g < golds && goldBefore[g] == k) {
                float yLeft =
                        nodeY(k - 1, range, top,
                                chartHeight, centerY);

                float yRight =
                        nodeY(k, range, top,
                                chartHeight, centerY);

                batchLine(
                    canvas,
                        nodeXs[k - 1],
                        yLeft,
                        goldX1[g],
                        yLeft,
                        nodePaint(k - 1, median));

                batchLine(
                    canvas,
                        goldX1[g],
                        yLeft,
                        goldX1[g],
                        zeroY,
                        noInternetPaint);

                batchLine(
                    canvas,
                        goldX1[g],
                        zeroY,
                        goldX2[g],
                        zeroY,
                        noInternetPaint);

                batchLine(
                    canvas,
                        goldX2[g],
                        zeroY,
                        goldX2[g],
                        yRight,
                        noInternetPaint);

                batchLine(
                    canvas,
                        goldX2[g],
                        yRight,
                        nodeXs[k],
                        yRight,
                        nodePaint(k, median));

                bridged = true;
                g++;
            }

            if (bridged) {
                continue;
            }

            boolean anyUnknown =
                    nodeUnknown[k - 1] ||
                    nodeUnknown[k];

            if (anyUnknown) {
                batchLine(
                    canvas,
                        nodeXs[k - 1],
                        nodeY(k - 1, range, top,
                                chartHeight, centerY),
                        nodeXs[k],
                        nodeY(k, range, top,
                                chartHeight, centerY),
                        noResponsePaint);

            } else {
                drawZonedEdge(
                        canvas,
                        nodeXs[k - 1],
                        Math.round(nodeValues[k - 1]),
                        nodeXs[k],
                        Math.round(nodeValues[k]),
                        median,
                        range,
                        top,
                        chartHeight);
            }
        }

        /*
         * Прогоны после последнего узла: горизонталь
         * от него до обрыва, золотой спуск и полка.
         * Подъёма нет — обрыв ещё не закончился узлом.
         */
        while (g < golds && nodes > 0) {
            float yLast =
                    nodeY(nodes - 1, range, top,
                            chartHeight, centerY);

            batchLine(
                    canvas,
                    nodeXs[nodes - 1],
                    yLast,
                    goldX1[g],
                    yLast,
                    nodePaint(nodes - 1, median));

            batchLine(
                    canvas,
                    goldX1[g],
                    yLast,
                    goldX1[g],
                    zeroY,
                    noInternetPaint);

            batchLine(
                    canvas,
                    goldX1[g],
                    zeroY,
                    goldX2[g],
                    zeroY,
                    noInternetPaint);

            g++;
        }

        for (int k = 0; k < nodes; k++) {
            if (nodeUnknown[k]) {
                batchDot(
                        canvas,
                        nodeXs[k],
                        centerY,
                        noResponsePaint);
            } else {
                batchDot(
                        canvas,
                        nodeXs[k],
                        yForValue(
                                (float) nodeValues[k],
                                range,
                                top,
                                chartHeight),
                        zonePaint(
                                nodeValues[k],
                                median));
            }
        }
    }

    private float nodeY(
            int k,
            ChartRange range,
            float top,
            float chartHeight,
            float centerY) {

        return nodeUnknown[k]
                ? centerY
                : yForValue(
                        (float) nodeValues[k],
                        range,
                        top,
                        chartHeight);
    }

    private Paint nodePaint(
            int k,
            long median) {

        return nodeUnknown[k]
                ? noResponsePaint
                : zonePaint(
                        nodeValues[k],
                        median);
    }

    private Paint zonePaint(
            double value,
            long median) {

        if (median <= 0L ||
            value <=
                    median * TTFB_YELLOW_MIN_RATIO) {

            return infoPaint;
        }

        if (value <=
                median * TTFB_RED_MIN_RATIO) {

            return ttfbYellowPaint;
        }

        return ttfbRedPaint;
    }

    /*
     * Ребро между пробами режется границами зон
     * (+25% и +75% Среднего) и самой Средней.
     * Кусок красится своей зоной; в точке пересечения
     * границы — маркер-кружочек: на Средней синий,
     * на +25% жёлтый, на +75% красный. Интерполяция
     * по значению, Y границы берётся из той же
     * нелинейной шкалы, что и точки, поэтому маркер
     * лежит ровно на линии.
     */
    private void drawZonedEdge(
            Canvas canvas,
            float x1,
            long v1,
            float x2,
            long v2,
            long median,
            ChartRange range,
            float top,
            float chartHeight) {

        float y1 =
                yForValue(v1, range, top, chartHeight);

        float y2 =
                yForValue(v2, range, top, chartHeight);

        if (median <= 0L ||
            x2 <= x1 ||
            v1 == v2) {

            batchLine(
                    canvas,
                    x1, y1, x2, y2,
                    zonePaint(
                            Math.max(v1, v2),
                            median));
            return;
        }

        edgeBounds[0] = median;
        edgeBounds[1] =
                Math.round(
                        median * TTFB_YELLOW_MIN_RATIO);
        edgeBounds[2] =
                Math.round(
                        median * TTFB_RED_MIN_RATIO);

        edgeMarker[0] = infoPaint;
        edgeMarker[1] = ttfbYellowPaint;
        edgeMarker[2] = ttfbRedPaint;

        long[] bounds = edgeBounds;
        Paint[] markerPaints = edgeMarker;

        float[] ct = edgeT;
        float[] cValue = edgeValue;
        Paint[] cMarker = edgeCrossMarker;
        int crossings = 0;

        for (int b = 0; b < 3; b++) {
            long boundary = bounds[b];

            boolean crosses =
                    (v1 < boundary) !=
                    (v2 < boundary);

            if (!crosses) {
                continue;
            }

            ct[crossings] =
                    (boundary - v1) /
                    (float) (v2 - v1);

            cValue[crossings] = boundary;
            cMarker[crossings] = markerPaints[b];
            crossings++;
        }

        /*
         * До трёх пересечений; порядок — по ходу линии.
         */
        for (int a = 1; a < crossings; a++) {
            for (int b = a;
                 b > 0 && ct[b] < ct[b - 1];
                 b--) {

                float tt = ct[b];
                ct[b] = ct[b - 1];
                ct[b - 1] = tt;

                float tv = cValue[b];
                cValue[b] = cValue[b - 1];
                cValue[b - 1] = tv;

                Paint tp = cMarker[b];
                cMarker[b] = cMarker[b - 1];
                cMarker[b - 1] = tp;
            }
        }

        float px = x1;
        double pv = v1;

        for (int c = 0; c <= crossings; c++) {
            float nx =
                    c < crossings
                            ? x1 + (x2 - x1) * ct[c]
                            : x2;

            double nv =
                    c < crossings
                            ? cValue[c]
                            : v2;

            batchLine(
                    canvas,
                    px,
                    yForValue(
                            (float) pv,
                            range,
                            top,
                            chartHeight),
                    nx,
                    yForValue(
                            (float) nv,
                            range,
                            top,
                            chartHeight),
                    zonePaint(
                            Math.max(pv, nv),
                            median));

            if (c < crossings) {
                batchDot(
                        canvas,
                        nx,
                        yForValue(
                                (float) nv,
                                range,
                                top,
                                chartHeight),
                        cMarker[c]);
            }

            px = nx;
            pv = nv;
        }
    }

    private static int qualityAt(
            NetHistorySnapshot data,
            int index) {

        return index >= 0 &&
                index < data.size() &&
                index < data.quality.length
                ? data.quality[index]
                : QualityClassifier.UNKNOWN;
    }

    private void drawStabilityStrip(
            Canvas canvas,
            NetHistorySnapshot data,
            float left,
            float right,
            float top,
            float bottom) {

        if (data.size() <= 0 ||
            bottom <= top) {

            return;
        }

        long newest =
                data.times[data.size() - 1];

        /*
         * Соседние ячейки одного состояния сливаются
         * в один прямоугольник: вместо ~120 drawRect
         * на кадр — по числу фактических полос.
         */
        int runState = Integer.MIN_VALUE;
        float runStart = 0f;

        for (int i = 0;
             i < data.size();
             i++) {

            int state =
                    flowStateAt(data, i);

            float x1 =
                    xForTime(
                            data.times[i],
                            newest,
                            left,
                            right);

            if (state != runState) {
                if (runState != Integer.MIN_VALUE &&
                    x1 > runStart) {

                    canvas.drawRect(
                            runStart,
                            top,
                            x1,
                            bottom,
                            stripPaintForState(
                                    runState));
                }

                runState = state;
                runStart = x1;
            }
        }

        if (runState != Integer.MIN_VALUE &&
            right > runStart) {

            canvas.drawRect(
                    runStart,
                    top,
                    right,
                    bottom,
                    stripPaintForState(runState));
        }
    }

    private Paint stripPaintForState(
            int state) {

        if (state ==
                NetHistorySnapshot.STABILITY_STABLE) {

            return stripStablePaint;
        }

        if (state ==
                NetHistorySnapshot.STABILITY_UNSTABLE) {

            return stripUnstablePaint;
        }

        if (state ==
                NetHistorySnapshot.STABILITY_FREEZE) {

            return stripFreezePaint;
        }

        if (state ==
                NetHistorySnapshot.STABILITY_NO_INTERNET) {

            return stripNoInternetPaint;
        }

        /*
         * UNKNOWN и отсутствие данных WEB:
         * NO DATA: нейтральный серый, а не ложный OK.
         */
        return stripUnknownPaint;
    }

    private boolean hasProbeState(
            NetHistorySnapshot data,
            int wanted) {

        int count =
                Math.min(
                        data.size(),
                        data.probeState.length);

        for (int i = 0; i < count; i++) {
            if (data.probeState[i] == wanted) {
                return true;
            }
        }

        return false;
    }



    /*
     * «Нет сети» на верхнем графике: золотая полка
     * на нулевой отметке, как на нижнем. Полновысотная
     * серая заливка убрана — она перекрывала график.
     */
    private void drawSpeedNoInternetBaseline(
            Canvas canvas,
            NetHistorySnapshot data,
            float left,
            float right,
            float bottom) {

        if (data.size() <= 0) {
            return;
        }

        long newest =
                data.times[data.size() - 1];

        float y = bottom - dp(1);

        int i = 0;

        while (i < data.size()) {
            boolean noSignal =
                    probeStateAt(data, i) ==
                            NetHistorySnapshot
                                    .STABILITY_NO_INTERNET ||
                    flowStateAt(data, i) ==
                            NetHistorySnapshot
                                    .STABILITY_NO_INTERNET;

            if (!noSignal) {
                i++;
                continue;
            }

            int start = i;

            while (i + 1 < data.size() &&
                   (probeStateAt(data, i + 1) ==
                            NetHistorySnapshot
                                    .STABILITY_NO_INTERNET ||
                    flowStateAt(data, i + 1) ==
                            NetHistorySnapshot
                                    .STABILITY_NO_INTERNET)) {

                i++;
            }

            float x1 =
                    xForTime(
                            data.times[start],
                            newest,
                            left,
                            right);

            float x2 =
                    i + 1 < data.size()
                            ? xForTime(
                                    data.times[i + 1],
                                    newest,
                                    left,
                                    right)
                            : right;

            canvas.drawLine(
                    x1,
                    y,
                    Math.max(x2, x1 + dp(2)),
                    y,
                    noInternetPaint);

            i++;
        }
    }


    private void drawNoDataMessage(
            Canvas canvas,
            float left,
            float right,
            float top,
            float bottom) {

        float centerX = (left + right) * 0.5f;
        float centerY =
                (top + bottom) * 0.5f +
                noDataPaint.getTextSize() * 0.35f;

        String message =
                probeSensorsEnabled
                        ? noProbeDataText
                        : probeSensorsDisabledText;

        canvas.drawText(
                message,
                centerX,
                centerY,
                noDataPaint);
    }

    private ChartRange speedRange(
            NetHistorySnapshot data) {

        float observedMin =
                Float.POSITIVE_INFINITY;

        float observedMax =
                Float.NEGATIVE_INFINITY;

        int count = 0;

        /*
         * Одна общая шкала для RX и TX.
         * Ни одно направление не имеет приоритета.
         */
        for (int i = 0;
             i < data.size();
             i++) {

            double rx = data.rx[i];
            double tx = data.tx[i];

            if (Double.isFinite(rx)) {
                float value =
                        Math.max(
                                0.0f,
                                (float) rx);

                observedMin =
                        Math.min(
                                observedMin,
                                value);

                observedMax =
                        Math.max(
                                observedMax,
                                value);

                count++;
            }

            if (Double.isFinite(tx)) {
                float value =
                        Math.max(
                                0.0f,
                                (float) tx);

                observedMin =
                        Math.min(
                                observedMin,
                                value);

                observedMax =
                        Math.max(
                                observedMax,
                                value);

                count++;
            }
        }

        if (count == 0) {
            return new ChartRange(
                    0.0f,
                    512.0f,
                    1_024.0f,
                    0);
        }

        float center =
                observedMin +
                (observedMax - observedMin) *
                0.5f;

        float observedSpan =
                Math.max(
                        0.0f,
                        observedMax - observedMin);

        /*
         * Базовая модель:
         *
         * MAX    = общий максимум RX/TX
         * CENTER = (MAX + MIN) / 2
         * MIN    = общий минимум RX/TX
         *
         * При почти плоском окне добавляем только
         * визуальный gap, чтобы IDLE не превращался
         * в одну прижатую линию.
         *
         * Минимальный визуальный span:
         * - не меньше 1 KiB/s;
         * - не меньше двух шагов текущей подписи оси.
         *
         * Сами RX/TX при этом не изменяются.
         */
        float minimumSpan =
                Math.max(
                        1_024.0f,
                        speedAxisQuantum(center) *
                        2.0f);

        if (observedSpan < minimumSpan) {
            float half =
                    minimumSpan *
                    0.5f;

            float min =
                    center - half;

            float max =
                    center + half;

            /*
             * Скорость отрицательной быть не может.
             * Если нижний gap вышел ниже нуля,
             * сдвигаем весь визуальный диапазон вверх.
             */
            if (min < 0.0f) {
                min = 0.0f;
                max = minimumSpan;
            }

            return new ChartRange(
                    min,
                    min +
                    (max - min) *
                    0.5f,
                    max,
                    count);
        }

        return new ChartRange(
                observedMin,
                center,
                observedMax,
                count);
    }

    private float speedAxisQuantum(
            float value) {

        float absolute =
                Math.abs(value);

        /*
         * Совпадает с фактической точностью
         * Format.STYLE_AXIS:
         *
         * >= 1 MB/s  -> 0.1 M
         * >= 1 KB/s  -> 1 K
         * <  1 KB/s  -> 1 B
         */
        if (absolute >= 1_000_000.0f) {
            return 100_000.0f;
        }

        if (absolute >= 1_000.0f) {
            return 1_000.0f;
        }

        return 1.0f;
    }

    private ChartRange pingRange(
            NetHistorySnapshot data) {

        float min =
                Float.POSITIVE_INFINITY;

        float max =
                Float.NEGATIVE_INFINITY;

        int count = 0;

        boolean hasOffline =
                hasProbeState(
                        data,
                        NetHistorySnapshot.STABILITY_NO_INTERNET);

        for (int i = 0;
             i < data.size();
             i++) {

            long value =
                    data.ping[i];

            if (i < data.pingMeasured.length &&
                data.pingMeasured[i] &&
                value >= 0) {
                float sample =
                        value;

                min =
                        Math.min(
                                min,
                                sample);

                max =
                        Math.max(
                                max,
                                sample);

                count++;
            }
        }

        if (count == 0) {
            /*
             * Пока реальных TTFB нет, reference нужен
             * только для разумного числового диапазона.
             * Геометрический CENTER всё равно ровно 50%.
             */
            float pivot =
                    data.pingReference >= 0
                            ? data.pingReference
                            : 50.0f;

            float pad =
                    Math.max(
                            100.0f,
                            Math.abs(pivot) *
                            0.15f);

            return new ChartRange(
                    hasOffline
                            ? 0.0f
                            : Math.max(
                                    0.0f,
                                    pivot - pad),
                    pivot,
                    pivot + pad,
                    0);
        }

        if (hasOffline) {
            min = 0.0f;
        }

        /*
         * Когда Среднее известно:
         * его число является CENTER.
         *
         * Когда на оси "--":
         * старое Среднее не двигает график;
         * числовой CENTER берётся из текущих MIN/MAX.
         *
         * В обоих случаях CENTER геометрически
         * находится строго на 50% высоты.
         */
        float center =
                data.pingMedian >= 0
                        ? data.pingMedian
                        : min +
                          (max - min) *
                          0.5f;

        min =
                Math.min(
                        min,
                        center);

        max =
                Math.max(
                        max,
                        center);

        float pad =
                Math.max(
                        100.0f,
                        Math.abs(center) *
                        0.15f);

        /*
         * Если Среднее совпало с одной из границ,
         * добавляем рабочий gap соответствующей половины.
         */
        if (center <= min) {
            min =
                    hasOffline
                            ? 0.0f
                            : Math.max(
                                    0.0f,
                                    center - pad);
        }

        if (center >= max) {
            max =
                    center + pad;
        }

        if (max <= min) {
            min =
                    Math.max(
                            0.0f,
                            center - pad);

            max =
                    center + pad;
        }

        return new ChartRange(
                min,
                center,
                max,
                count);
    }

    private String speedAxisLabel(
            int index,
            ChartRange range) {

        double value =
                index == 0
                        ? range.max
                        : index == 1
                                ? range.center
                                : range.min;

        return Format.rate(
                value,
                Format.STYLE_AXIS);
    }

    private String pingAxisLabel(
            int index,
            ChartRange range) {

        if (index == 1 &&
            history.pingMedian < 0) {

            return "--";
        }

        long value =
                Math.round(
                        index == 0
                                ? range.max
                                : index == 1
                                        ? range.center
                                        : range.min);

        return text(
                R.string.response_ms,
                value);
    }

    private String text(
            int resourceId) {
        return uiContext.getString(resourceId);
    }

    private String text(
            int resourceId,
            Object... args) {
        return uiContext.getString(resourceId, args);
    }

    private float labelBaselineOffset() {
        return labelPaint.getTextSize() * 0.35f;
    }

    private float yForValue(
            long value,
            ChartRange range,
            float top,
            float chartHeight) {

        return yForValue((float) value, range, top, chartHeight);
    }

    private float yForValue(
            float value,
            ChartRange range,
            float top,
            float chartHeight) {

        /*
         * Нелинейная только в смысле двух половин:
         *
         * MIN    -> низ
         * CENTER -> ровно центр
         * MAX    -> верх
         *
         * Поэтому реальное Среднее TTFB всегда
         * находится геометрически посередине,
         * независимо от асимметрии min/max.
         */
        if (value <= range.center) {
            float lowerSpan =
                    Math.max(
                            1.0f,
                            range.center -
                            range.min);

            float lower =
                    (value - range.min) /
                    lowerSpan;

            lower =
                    Math.max(
                            0.0f,
                            Math.min(
                                    1.0f,
                                    lower));

            return top +
                    chartHeight *
                    (1.0f -
                     lower *
                     0.5f);
        }

        float upperSpan =
                Math.max(
                        1.0f,
                        range.max -
                        range.center);

        float upper =
                (value - range.center) /
                upperSpan;

        upper =
                Math.max(
                        0.0f,
                        Math.min(
                                1.0f,
                                upper));

        return top +
                chartHeight *
                (0.5f -
                 upper *
                 0.5f);
    }

    private void drawSpeedSeries(
            Canvas canvas,
            long[] times,
            double[] values,
            int count,
            ChartRange range,
            float left,
            float right,
            float top,
            float bottom,
            Paint paint) {

        if (count <= 0) {
            return;
        }

        speedPath.rewind();
        boolean open = false;

        long newest = times[count - 1];
        float chartHeight = bottom - top;

        for (int i = 0; i < count; i++) {
            double value = values[i];

            if (!Double.isFinite(value)) {
                open = false;
                continue;
            }

            float x = xForTime(times[i], newest, left, right);
            float y = yForValue((float) value, range, top, chartHeight);

            if (!open) {
                speedPath.moveTo(x, y);
                open = true;
            } else {
                speedPath.lineTo(x, y);
            }
        }

        canvas.drawPath(speedPath, paint);
    }

    private float xForTime(
            long time,
            long newest,
            float left,
            float right) {

        long age = Math.max(0L, newest - time);
        float normalized = Math.min(1.0f, age / (float) WINDOW_MS);

        return left + (right - left) * (1.0f - normalized);
    }

    private float dp(float value) {
        return value * density;
    }
}
