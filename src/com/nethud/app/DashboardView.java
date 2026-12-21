package com.nethud.app;

import android.animation.ValueAnimator;
import android.util.Log;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.NetworkCapabilities;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;


public final class DashboardView extends LinearLayout
        implements View.OnClickListener,
                   View.OnTouchListener,
                   Runnable {

    private final Activity owner;
    private final DashboardHost host;
    private final NetHudSettings settings;
    private final Context uiContext;
    private final AppTheme theme;

    private final int bg;
    private final int surface;
    private final int text;
    private final int secondary;
    private final int accent;
    private final int secondaryAccent;
    private final int divider;
    private final int danger;

    private final int semanticOk;
    private final int semanticWarning;
    private final int semanticError;
    private final int semanticInfo;
    private final int semanticNoData;
    private NetHistorySnapshot pendingHistory;
    private View dashboardPage;

    private HudSwitch hudToggle;
    private HudSwitch autostartToggle;
// #if DEVELOPMENT
    private HudSwitch simulationToggle;

    private View simulationPanel;
    private TextView simulationScenarioButton;
// #endif

    private HudSwitch rxToggle;
    private HudSwitch txToggle;
    private HudSwitch latencyToggle;

    private final GradientDrawable overlayPermissionPulseDrawable;
    private final GradientDrawable overlayPermissionNormalDrawable;

    private TextView networkPhysical;
    private TextView networkVpn;

    private final GradientDrawable vpnDotOnDrawable;
    private final GradientDrawable vpnDotOffDrawable;

    private String lastNetworkPhysical;

    private TextView dUp;
    private TextView dDown;
    private TextView dLeft;
    private TextView dRight;
    private TextView dCenter;

    private TextView fontMinus;
    private TextView fontPlus;
    private TextView fontValue;
    private final View[] hudColorOptions = new View[7];
    private ImageView settingsGear;
    private ImageView settingsBack;
    private LinearLayout settingsContent;
    private View settingsScroll;
    private final java.util.ArrayList<View> settingsItems = new java.util.ArrayList<>();
    private View settingsColumns;
    private View settingsFooter;
    private boolean settingsWide;
    private boolean settingsPaging;
    private int settingsPage;
    private int settingsLayoutWidth, settingsLayoutHeight;
    private static int settingsPageSticky;
    /*
     * Живёт в процессе: смена темы или языка
     * пересоздаёт интерфейс, но пользователь
     * должен остаться на экране настроек.
     */
    private static boolean settingsOpenSticky;

    private boolean settingsOpen;
    private HudSwitch cpuToggle;
    private HudSwitch chartRxToggle;
    private HudSwitch chartTxToggle;
    private HudSwitch chartLatencyToggle;
    private View pingSectionView;
    private HudSwitch permissionSwitch;
    private View savedDot;
    private TextView savedText;
    private GradientDrawable savedDotRed;
    private String savingFullText = "";
    private int savingIndex;

    private final Runnable savedTypeTick =
            () -> typeSavedStep();

    private final Runnable savedFinishTick =
            () -> finishSavedAnimation();
    private TextView permWarnButton;
    private LinearLayout pingHeaderRow;
    private LinearLayout permSheet;
// #if DEVELOPMENT
    private LinearLayout simSheet;
    private LinearLayout simSheetList;
    private int simSheetSelected;
// #endif
    private ValueAnimator permWarnPulse;
    private boolean permWarnPulseActive;

    private final java.util.Random pulseRandom =
            new java.util.Random();

    private final Runnable permWarnPulseTick =
            () -> runPermWarnPulseTick();
    private View processDiagBlockView;

    /*
     * Шторка «Диагностика процесса»: живёт в
     * контент-фрейме активити поверх всего, выезжает
     * снизу. Жест вниз от верхней зоны или тап по
     * ручке убирает; затемнение ловит тап мимо.
     */
    private final FrameLayout diagSheetHost;
    private View bottomGestureCatcher;
    private View rightGestureCatcher;
    private float gestureDownX;
    private float gestureDownY;
    private boolean mainSwipeCancelled;
    private boolean mainBottomCancelled;
    private boolean settingsDragging;
    private boolean settingsSettling;
    private View diagSheetScrim;
    private LinearLayout diagSheet;
    private float diagSheetDownY;
    private boolean diagSheetDragging;
    private TextView themeAmoledOption;
    private TextView themeLightOption;
    private TextView themeGraphiteOption;
    private TextView langSystemOption;
    private TextView langRuOption;
    private TextView langEnOption;
    private HudSwitch bitsToggle;
    private View exit;

    private final Handler moveHandler =
            new Handler(Looper.getMainLooper());

    private View heldDirection;
    private boolean holdMoved;

    private boolean hudMoveActive;
    private boolean hudMoveLandscape;
    private boolean hudMoveDirty;
    private int hudMoveX;
    private int hudMoveY;

    private TextView rateRx;
    private TextView rateTx;

    private TextView loadForegroundCpu;
    private TextView loadForegroundCycles;
    private TextView loadForegroundHttps;
    private TextView loadForegroundWindow;

    private TextView loadBackgroundCpu;
    private TextView loadBackgroundCycles;
    private TextView loadBackgroundHttps;
    private TextView loadBackgroundWindow;

    private TextView speedDropValue;
    private TextView speedFreezeValue;
    private TextView pingNowValue;
    private TextView latencyBigValue;
    private ImageView latencyWarnIcon;
    private View networkDot;
    private View networkVpnDot;
    private LinearLayout headerRow;
    private TextView updateBanner;
    private TextView title;
    private boolean monitoringPaused;
    private TextView verdictValue;
    private TextView verdictSubstatus;
    private TextView verdictReason;
    private TextView pingP50Value;
    private TextView pingP95Value;
    private TextView pingJitterValue;
    private TextView diagCpu;
    private TextView loadSocValue;
    private TextView loadCoreLabel;
    private TextView loadCoreValue;
    private TextView loadMainValue;
    private TextView loadProbeValue;
    private TextView loadOtherValue;
    private CpuChartView cpuChart;
    private TextView cpuLegendCore;
    private TextView perfReportButton;
    private NetMonitor perfMonitor;
    private NetLoadSnapshot perfForeground =
            NetLoadSnapshot.EMPTY;

    private NetLoadSnapshot perfBackground =
            NetLoadSnapshot.EMPTY;

    private NetLoadSnapshot perfForegroundMature =
            NetLoadSnapshot.EMPTY;

    private NetLoadSnapshot perfBackgroundMature =
            NetLoadSnapshot.EMPTY;

    private NetSnapshot perfNet;

    private final long[] cpuChartTimes = new long[64];
    private final float[] cpuChartSoc = new float[64];
    private final float[] cpuChartCore = new float[64];
    private final byte[] cpuChartState =
            new byte[64];
    private TextView diagHttps;
    private TextView diagWindow;
    private View loadSectionView;
    private TextView pingLossValue;

    private NetChartView speedGraph;
    private NetChartView pingGraph;

    public DashboardView(
            Activity owner,
            UiConfig uiConfig,
            DashboardHost host,
            FrameLayout panelHost) {

        super(owner);

        this.owner = owner;
        this.host = host;
        this.diagSheetHost = panelHost;
        this.settings = new NetHudSettings(owner);

        UiConfig config =
                uiConfig != null
                        ? uiConfig
                        : settings.getUiConfig();

        this.uiContext =
                UiResources.context(
                        owner,
                        config.languageId);

        this.theme =
                Themes.resolve(
                        config.themeId);

        bg = this.theme.background;
        surface = this.theme.surface;
        text = this.theme.textPrimary;
        secondary = this.theme.textSecondary;
        accent = this.theme.rx;
        secondaryAccent = this.theme.tx;
        divider = this.theme.divider;
        danger = this.theme.danger;

        semanticOk = this.theme.semanticOk;
        semanticWarning = this.theme.semanticWarning;
        semanticError = this.theme.semanticError;
        semanticInfo = this.theme.semanticInfo;
        semanticNoData = this.theme.semanticNoData;

        overlayPermissionPulseDrawable =
                roundDrawable(
                        surface,
                        14);

        overlayPermissionNormalDrawable =
                roundDrawable(
                        surface,
                        14);

        vpnDotOnDrawable =
                statusDotDrawable(
                        this.theme.statusOn);

        vpnDotOffDrawable =
                statusDotDrawable(
                        this.theme.statusOff);

        build();
    }

    void setMonitoringPaused(boolean paused) {
        if (paused == monitoringPaused) return;
        monitoringPaused = paused;
        title.setText(paused ? text(R.string.monitoring_resume) : "netHUD");
        title.setTextColor(paused ? theme.statusOn : text);
        title.setOnClickListener(paused ? v -> MonitoringControl.resume(owner) : null);
        title.setClickable(paused);
        if (paused) {
            stopPermWarnPulse();
            perfMonitor = null;
            title.setMaxLines(1);
            title.setAutoSizeTextTypeUniformWithConfiguration(
                    8, 15, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        } else {
            title.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
            title.setMaxLines(Integer.MAX_VALUE);
            title.setTextSize(15);
            refreshPermissionState();
        }
    }

    private void build() {
        setOrientation(VERTICAL);
        setBackgroundColor(bg);
        setPadding(dp(12), dp(2), dp(12), dp(2));

        headerRow = row(Gravity.CENTER_VERTICAL);
        LinearLayout header = headerRow;
        header.setPadding(dp(10), 0, dp(10), 0);

        title = textView();
        title.setText("netHUD");
        title.setTextColor(text);
        title.setTextSize(15);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        title.setGravity(Gravity.CENTER_VERTICAL);

        header.addView(
                title,
                lp(
                        0,
                        dp(32),
                        1));

        settingsBack =
                iconButton(R.drawable.ic_back, text);
        settingsBack.setVisibility(GONE);

        LinearLayout.LayoutParams backParams =
                lp(dp(30), dp(30));

        backParams.leftMargin = dp(7);

        header.addView(settingsBack, backParams);

        settingsGear =
                iconButton(
                        R.drawable.ic_settings,
                        text);

        LinearLayout.LayoutParams gearParams =
                lp(dp(30), dp(30));

        gearParams.leftMargin = dp(7);

        header.addView(settingsGear, gearParams);

        exit =
                iconButton(
                        R.drawable.ic_power,
                        theme.danger);

        LinearLayout.LayoutParams powerParams =
                lp(
                        dp(30),
                        dp(30));

        powerParams.leftMargin = dp(7);

        header.addView(
                exit,
                powerParams);

        addView(
                header,
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(32)));

        updateBanner = textView();
        updateBanner.setTextColor(accent);
        updateBanner.setTextSize(12);
        updateBanner.setSingleLine(true);
        updateBanner.setMaxWidth(dp(100));
        updateBanner.setEllipsize(android.text.TextUtils.TruncateAt.END);
        updateBanner.setPadding(dp(10), dp(2), dp(10), dp(2));
        updateBanner.setOnClickListener(v -> UpdateBridge.open(owner));
        // The banner shares the header height instead of shifting dashboard content.
        header.addView(updateBanner, lp(LayoutParams.WRAP_CONTENT, dp(32)));
        refreshUpdateBanner();

        settingsOpen = settingsOpenSticky;

        settingsContent = new SettingsTouchPanel(owner);
        settingsContent.setOrientation(LinearLayout.VERTICAL);

        settingsScroll = settingsContent;
        settingsScroll.setVisibility(GONE);

        if (!settingsOpen) createMainContent();

        /*
         * Настройки живут оверлеем в контент-фрейме
         * (см. installPanels): поверх главного,
         * с фоном темы, едут по translationX.
         */
        settingsScroll.setBackgroundColor(
                theme.background);

    }

    private final class SettingsTouchPanel extends LinearLayout {
        private final PanelGesture gesture = new PanelGesture(
                Math.max(ViewConfiguration.get(getContext()).getScaledTouchSlop(), dp(24)), -1, true);
        private int closeDirection = 1;

        SettingsTouchPanel(Context context) { super(context); }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            if (settingsSettling) return true;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    gesture.down(event.getRawX(), event.getRawY());
                    return false;
                case MotionEvent.ACTION_MOVE:
                    return move(event);
                case MotionEvent.ACTION_POINTER_DOWN:
                    gesture.cancel();
                    return true; // ViewGroup sends one CANCEL to the child target.
                default:
                    return gesture.claimed();
            }
        }

        private boolean move(MotionEvent event) {
            boolean claimed = gesture.move(event.getRawX(), event.getRawY());
            if (gesture.direction() == PanelGesture.Result.HORIZONTAL) {
                if (!settingsDragging) beginSettingsDrag();
                closeDirection = gesture.dx() < 0 ? -1 : 1;
                dragSettingsTo(gesture.dx());
            }
            return claimed;
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (settingsSettling) return true;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    return true; // Consume empty panel space; never pass through.
                case MotionEvent.ACTION_MOVE:
                    move(event);
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                    gesture.cancel();
                    if (settingsDragging) settleSettings(true, closeDirection);
                    return true;
                case MotionEvent.ACTION_UP:
                    PanelGesture.Result result = gesture.finish(
                            event.getRawX(), event.getRawY(), revealWidth());
                    if (settingsDragging) settleSettings(
                            result != PanelGesture.Result.HORIZONTAL, closeDirection);
                    else if (result == PanelGesture.Result.VERTICAL && settingsOpen)
                        UpdateBridge.open(owner);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    gesture.cancel();
                    if (settingsDragging) settleSettings(true, closeDirection);
                    return true;
                default:
                    return true;
            }
        }
    }

    private void createMainContent() {
// #if DEVELOPMENT
        simulationPanel = createSimulationPanel();

        addView(
                simulationPanel,
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT));
// #endif

        dashboardPage = createDashboardPage();

        addView(
                dashboardPage,
                lp(
                        LayoutParams.MATCH_PARENT,
                        0,
                        1));

        processDiagBlockView =
                createProcessDiagBlock();

        LinearLayout.LayoutParams diagParams =
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT);

        diagParams.topMargin = settingsGap();

        addView(
                processDiagBlockView,
                diagParams);

    }

    private void ensureMainContent() {
        boolean created = dashboardPage == null;
        if (created) createMainContent();
        updateDashboard(perfNet, perfForeground, perfBackground);
        if (pendingHistory != null) updateGraphs(pendingHistory);
        pendingHistory = null;
        if (created) refreshSettings();
    }

    private static final int SETTINGS_SIDE_DP = 14;
    private static final int CONTROL_GAP_DP = 6;
    private int settingsColumnWidthDp;

    private int settingsGap() {
        Configuration c = getResources().getConfiguration();
        return dp(c.screenHeightDp < 720 || c.screenWidthDp < 380 || c.fontScale > 1f ? 3 : 6);
    }

    private void createSettingsContent() {
        LinearLayout page = settingsContent;
        settingsPage = settingsPageSticky;
        Configuration c = getResources().getConfiguration();
        int side = dp(SETTINGS_SIDE_DP);
        page.setPadding(side, 0, side, 0);
        boolean wide = c.screenWidthDp >= 720 * Math.max(1f, c.fontScale);
        settingsWide = wide;
        settingsColumnWidthDp = (c.screenWidthDp - 2 * SETTINGS_SIDE_DP) / (wide ? 2 : 1);
        LinearLayout first = page;
        LinearLayout second = page;
        if (wide) {
            LinearLayout columns = row(Gravity.TOP);
            settingsColumns = columns;
            columns.setBaselineAligned(false);
            first = col();
            second = col();
            columns.addView(first, lp(0, LayoutParams.WRAP_CONTENT, 1));
            columns.addView(second, lp(0, LayoutParams.WRAP_CONTENT, 1));
            page.addView(columns);
        }

        first.addView(sectionCaption(
                text(R.string.hud_section)));

        first.addView(
                createSettingsHudSection(),
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT));

        first.addView(settingsDivider());

        first.addView(sectionCaption(
                text(R.string.charts_section)));

        first.addView(
                createSettingsChartsSection(),
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT));

        if (!wide) second.addView(settingsDivider());

        second.addView(
                createHudColorRow(),
                lp(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        second.addView(
                createHudPage(),
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT));

        second.addView(settingsDivider());

        second.addView(sectionCaption(
                text(R.string.sensors_section)));

        second.addView(
                createSettingsSensorsSection(),
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT));

        second.addView(settingsDivider());

        second.addView(sectionCaption(
                text(R.string.interface_section)));

        second.addView(
                createSettingsInterfaceSection(),
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT));

        settingsItems.clear();
        for (int i = 0; i < first.getChildCount(); i++) settingsItems.add(first.getChildAt(i));
        if (wide) for (int i = 0; i < second.getChildCount(); i++) settingsItems.add(second.getChildAt(i));

        page.addView(
                new View(owner),
                lp(LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout.LayoutParams footerParams =
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(30));

        footerParams.bottomMargin = settingsGap();

        settingsFooter = createSettingsFooter();
        page.addView(settingsFooter, footerParams);
        page.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r-l != settingsLayoutWidth || b-t != settingsLayoutHeight) {
                settingsLayoutWidth = r-l;
                settingsLayoutHeight = b-t;
                page.post(this::layoutSettingsPages);
            }
        });


    }

    private void layoutSettingsPages() {
        int width = settingsContent.getWidth() - settingsContent.getPaddingLeft() - settingsContent.getPaddingRight();
        int height = settingsContent.getHeight();
        if (width <= 0 || height <= 0 || settingsItems.isEmpty()) return;
        int footerHeight = dp(30) + settingsGap();
        int limit = height - footerHeight;
        if (limit <= 0) return;
        int spec = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY);
        if (settingsWide && !settingsPaging && settingsColumns != null && settingsColumns.getParent() == settingsContent) {
            View columns = settingsColumns;
            columns.measure(spec, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            if (columns.getMeasuredHeight() <= limit) return;
        }
        // A tall vertical group can be divided at its real child boundaries.
        for (int i = 0; i < settingsItems.size(); i++) {
            View item = settingsItems.get(i);
            item.measure(spec, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            if (item.getMeasuredHeight() > limit - dp(38) && item instanceof LinearLayout
                    && ((LinearLayout)item).getOrientation() == VERTICAL
                    && ((LinearLayout)item).getChildCount() > 1) {
                LinearLayout group = (LinearLayout)item;
                settingsItems.remove(i);
                int count = group.getChildCount();
                for (int j = 0; j < count; j++) settingsItems.add(i + j, group.getChildAt(j));
                i--;
            }
        }
        int[] heights = new int[settingsItems.size()];
        boolean[] headings = new boolean[settingsItems.size()];
        int total = 0;
        for (int i = 0; i < heights.length; i++) {
            View item = settingsItems.get(i);
            item.measure(spec, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            heights[i] = item.getMeasuredHeight();
            if (item.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams params = (LinearLayout.LayoutParams)item.getLayoutParams();
                heights[i] += params.topMargin + params.bottomMargin;
            }
            headings[i] = "settings_caption".equals(item.getTag());
            total += heights[i];
        }
        int[][] pages = SettingsPagePlan.pack(heights, headings, total <= limit ? limit : Math.max(1, limit - dp(38)));
        settingsPaging = pages.length > 1;
        settingsPage = Math.min(settingsPage, pages.length - 1);
        settingsPageSticky = settingsPage;
        settingsContent.removeAllViews();
        for (int i = pages[settingsPage][0]; i < pages[settingsPage][1]; i++) {
            View item = settingsItems.get(i);
            LinearLayout.LayoutParams old = item.getLayoutParams() instanceof LinearLayout.LayoutParams
                    ? (LinearLayout.LayoutParams)item.getLayoutParams() : null;
            android.view.ViewParent parent = item.getParent();
            if (parent instanceof android.view.ViewGroup) ((android.view.ViewGroup)parent).removeView(item);
            LinearLayout.LayoutParams next = lp(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            if (old != null) next.setMargins(old.leftMargin, old.topMargin, old.rightMargin, old.bottomMargin);
            settingsContent.addView(item, next);
        }
        settingsContent.addView(new View(owner), lp(LayoutParams.MATCH_PARENT, 0, 1));
        if (settingsPaging) {
            LinearLayout nav = row(Gravity.CENTER);
            TextView previous = textView();
            previous.setText("‹"); previous.setTextSize(24); previous.setTextColor(accent);
            previous.setGravity(Gravity.CENTER); previous.setContentDescription(UpdateAppearance.russian(owner) ? "Предыдущая страница" : "Previous page");
            previous.setEnabled(settingsPage > 0);
            previous.setOnClickListener(v -> { settingsPage--; layoutSettingsPages(); });
            nav.addView(previous, lp(dp(48), dp(38)));
            TextView count = textView();
            count.setText((settingsPage + 1) + " / " + pages.length);
            count.setTextColor(text); count.setGravity(Gravity.CENTER);
            nav.addView(count, lp(0, dp(38), 1));
            TextView next = textView();
            next.setText("›"); next.setTextSize(24); next.setTextColor(accent);
            next.setGravity(Gravity.CENTER); next.setContentDescription(UpdateAppearance.russian(owner) ? "Следующая страница" : "Next page");
            next.setEnabled(settingsPage + 1 < pages.length);
            next.setOnClickListener(v -> { settingsPage++; layoutSettingsPages(); });
            nav.addView(next, lp(dp(48), dp(38)));
            settingsContent.addView(nav, lp(LayoutParams.MATCH_PARENT, dp(38)));
        }
        settingsContent.addView(settingsFooter, lp(LayoutParams.MATCH_PARENT, dp(30)));
    }

    void refreshUpdateBanner() {
        if (updateBanner == null) return;
        String version = UpdateBridge.available(owner);
        updateBanner.setVisibility(version.isEmpty() || settingsOpen || settingsDragging ? GONE : VISIBLE);
        if (!version.isEmpty()) {
            updateBanner.setText("↻ " + version);
            updateBanner.setContentDescription(text(R.string.update_available) + " " + version + " · " + text(R.string.update_action));
        }
    }

    private TextView sectionCaption(String title) {
        TextView view = compactCaption(title);
        view.setTag("settings_caption");
        view.setPadding(0, settingsGap(), 0, 0);
        return view;
    }

    private View settingsDivider() {
        View line = divider();
        LinearLayout.LayoutParams params =
                lp(LayoutParams.MATCH_PARENT, dp(1));
        params.topMargin = settingsGap() / 2;
        return wrap(line, params);
    }

    private View wrap(
            View view,
            LinearLayout.LayoutParams params) {

        LinearLayout host = col();
        host.addView(view, params);
        return host;
    }


    private View createSettingsHudSection() {
        hudToggle = toggle();
        autostartToggle = toggle();
        latencyToggle = toggle();
        rxToggle = toggle();
        txToggle = toggle();

        hudToggle.setOnClickListener(this);
        autostartToggle.setOnClickListener(this);
        latencyToggle.setOnClickListener(this);
        rxToggle.setOnClickListener(this);
        txToggle.setOnClickListener(this);

        bitsToggle = toggle();
        bitsToggle.setOnClickListener(this);
        LinearLayout section = col();
        addHudRow(section, iconRow(R.drawable.ic_show_hud, text(R.string.show_hud), hudToggle),
                iconRow(R.drawable.ic_incoming, text(R.string.incoming).replace("↓", "").trim(), rxToggle));
        addHudRow(section, iconRow(R.drawable.ic_autostart, text(R.string.autostart), autostartToggle),
                iconRow(R.drawable.ic_outgoing, text(R.string.outgoing).replace("↑", "").trim(), txToggle));
        addHudRow(section, iconRow(R.drawable.ic_ping, text(R.string.ping_in_hud), latencyToggle),
                iconRow(R.drawable.ic_incoming, text(R.string.large_rate_bits), bitsToggle));
        return section;
    }

    private void addHudRow(LinearLayout section, View left, View right) {
        LinearLayout pair = row(Gravity.CENTER_VERTICAL);
        pair.setBaselineAligned(false);
        pair.addView(left, lp(0, LayoutParams.WRAP_CONTENT, 1));
        LinearLayout.LayoutParams separator = lp(dp(1), LayoutParams.MATCH_PARENT);
        separator.leftMargin = separator.rightMargin = dp(3);
        pair.addView(divider(), separator);
        pair.addView(right, lp(0, LayoutParams.WRAP_CONTENT, 1));
        section.addView(pair);
    }

    /*
     * Показ на графиках приложения: линии верхнего
     * и вся секция задержки. Датчики живут всегда —
     * тумблеры влияют только на отображение.
     */
    private View createSettingsChartsSection() {
        LinearLayout section = col();

        chartRxToggle = toggle();
        chartRxToggle.setOnClickListener(this);

        section.addView(
                iconRow(
                        R.drawable.ic_incoming,
                        text(R.string.incoming)
                                .replace("↓", "")
                                .trim(),
                        chartRxToggle),
                lp(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        chartTxToggle = toggle();
        chartTxToggle.setOnClickListener(this);

        section.addView(
                iconRow(
                        R.drawable.ic_outgoing,
                        text(R.string.outgoing)
                                .replace("↑", "")
                                .trim(),
                        chartTxToggle),
                lp(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        chartLatencyToggle = toggle();
        chartLatencyToggle.setOnClickListener(this);

        section.addView(
                iconRow(
                        R.drawable.ic_ping,
                        text(R.string.chart_latency),
                        chartLatencyToggle),
                lp(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        return section;
    }

    private View createSettingsSensorsSection() {
        LinearLayout section = col();

// #if DEVELOPMENT
        simulationToggle = toggle();
        simulationToggle.setOnClickListener(this);

        section.addView(
                iconRow(
                        R.drawable.ic_simulation,
                        text(R.string.sim_mode),
                        simulationToggle),
                lp(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
// #endif

        cpuToggle = toggle();
        cpuToggle.setOnClickListener(this);

        section.addView(
                iconRow(
                        R.drawable.ic_cpu,
                        text(R.string.show_cpu),
                        cpuToggle),
                lp(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        permissionSwitch = new HudSwitch(owner, theme);
        permissionSwitch.setActiveColor(
                theme.statusOn);

        permissionSwitch.setOnClickListener(v -> {
            if (host != null) {
                host.requestOverlayPermission();
            }
        });

        LinearLayout permRow =
                iconRow(
                        R.drawable.ic_overlay,
                        text(R.string.overlay_permission_row),
                        permissionSwitch);

        section.addView(
                permRow,
                lp(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        return section;
    }

    private TextView selectorOption(String label) {
        TextView view = textView();
        view.setText(label);
        view.setMinimumHeight(dp(34));
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        view.setTypeface(
                Typeface.MONOSPACE,
                Typeface.BOLD);
        view.setGravity(Gravity.CENTER);
        view.setOnClickListener(this);
        return view;
    }


    private LinearLayout selectorHost(LinearLayout line) {
        Configuration c = getResources().getConfiguration();
        if (settingsColumnWidthDp >= 340 * Math.max(1f, c.fontScale)) return line;
        LinearLayout title = row(Gravity.CENTER_VERTICAL);
        while (line.getChildCount() > 0) {
            View child = line.getChildAt(0);
            line.removeViewAt(0);
            title.addView(child);
        }
        line.setOrientation(VERTICAL);
        line.addView(title, lp(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        LinearLayout options = row(Gravity.CENTER_VERTICAL);
        if (settingsColumnWidthDp < 220 * c.fontScale) options.setOrientation(VERTICAL);
        line.addView(options, lp(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return options;
    }

    private View createSettingsInterfaceSection() {
        LinearLayout section = col();

        themeAmoledOption =
                selectorOption(
                        text(R.string.theme_amoled));

        themeGraphiteOption =
                selectorOption(
                        text(R.string.theme_graphite));

        LinearLayout themeRow =
                iconRow(
                        R.drawable.ic_theme,
                        text(R.string.theme_label),
                        null);

        LinearLayout.LayoutParams optionParams =
                lp(
                        LayoutParams.WRAP_CONTENT,
                        LayoutParams.MATCH_PARENT);

        optionParams.leftMargin = dp(CONTROL_GAP_DP);

        LinearLayout themeOptions = selectorHost(themeRow);
        themeOptions.addView(
                themeAmoledOption,
                optionParams);

        LinearLayout.LayoutParams optionParams2 =
                lp(
                        LayoutParams.WRAP_CONTENT,
                        LayoutParams.MATCH_PARENT);

        optionParams2.leftMargin = dp(CONTROL_GAP_DP);

        themeOptions.addView(
                themeGraphiteOption,
                optionParams2);

        themeLightOption =
                selectorOption(
                        text(R.string.theme_light));

        LinearLayout.LayoutParams optionParams3 =
                lp(
                        LayoutParams.WRAP_CONTENT,
                        LayoutParams.MATCH_PARENT);

        optionParams3.leftMargin = dp(CONTROL_GAP_DP);

        themeOptions.addView(
                themeLightOption,
                optionParams3);

        section.addView(
                themeRow,
                lp(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        langSystemOption =
                selectorOption(
                        text(R.string.lang_system));

        langRuOption =
                selectorOption(text(R.string.lang_ru));

        langEnOption =
                selectorOption(text(R.string.lang_en));

        LinearLayout langRow =
                iconRow(
                        R.drawable.ic_language,
                        text(R.string.language_label),
                        null);

        LinearLayout langOptions = selectorHost(langRow);
        for (TextView option : new TextView[] {
                langSystemOption,
                langRuOption,
                langEnOption }) {

            LinearLayout.LayoutParams params =
                    lp(
                            LayoutParams.WRAP_CONTENT,
                            LayoutParams.MATCH_PARENT);

            params.leftMargin = dp(CONTROL_GAP_DP);

            langOptions.addView(option, params);
        }

        section.addView(
                langRow,
                lp(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        return section;
    }

    private View createSettingsFooter() {
        LinearLayout footer =
                row(Gravity.CENTER_VERTICAL);

        footer.setBaselineAligned(false);

        TextView version = textView();
        String fullVersion = "↻ " + AppVersion.label(uiContext);
        String shortVersion = "↻ " + AppVersion.number(uiContext);
        version.setText(fullVersion);
        version.setTextColor(accent);
        version.setTextSize(
                TypedValue.COMPLEX_UNIT_DIP, 10);
        version.setGravity(
                Gravity.CENTER_VERTICAL);
        version.setSingleLine(true);
        version.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            String wanted = FooterVersionPlan.select(fullVersion, shortVersion,
                    version.getPaint().measureText(fullVersion), r-l-version.getPaddingLeft()-version.getPaddingRight());
            if (!wanted.contentEquals(version.getText())) version.setText(wanted);
        });
        version.setOnClickListener(v -> UpdateBridge.open(owner));
        version.setContentDescription(text(R.string.update_section) + " · " + AppVersion.label(uiContext));

        footer.addView(
                version,
                lp(0, LayoutParams.MATCH_PARENT, 1));

        footer.addView(
                footerDivider());

        TextView build = textView();
        build.setText(text(R.string.footer_build));
        build.setTextColor(secondary);
        build.setTextSize(
                TypedValue.COMPLEX_UNIT_DIP, 10);
        build.setGravity(Gravity.CENTER);
        build.setSingleLine(true);

        footer.addView(
                build,
                lp(0, LayoutParams.MATCH_PARENT, 1));

        footer.addView(
                footerDivider());

        savedText = textView();
        savedText.setText(text(R.string.footer_saved));
        savedText.setTextColor(secondary);
        savedText.setTextSize(
                TypedValue.COMPLEX_UNIT_DIP, 10);
        savedText.setSingleLine(true);
        savedText.setGravity(
                Gravity.END | Gravity.CENTER_VERTICAL);

        footer.addView(
                savedText,
                lp(0, LayoutParams.MATCH_PARENT, 1));

        savedDot = new View(owner);
        savedDot.setBackground(vpnDotOnDrawable);

        LinearLayout.LayoutParams dotParams =
                lp(dp(8), dp(8));

        dotParams.leftMargin = dp(7);

        footer.addView(savedDot, dotParams);

        footer.setOnClickListener(v -> UpdateBridge.open(owner));
        footer.setContentDescription(text(R.string.update_section) + " · " + AppVersion.label(uiContext));

        return footer;
    }

    private View footerDivider() {
        View line = divider();

        LinearLayout.LayoutParams params =
                lp(dp(1), dp(14));

        params.leftMargin = dp(10);
        params.rightMargin = dp(10);

        line.setLayoutParams(params);

        return line;
    }

    /*
     * Вспышка «сохранено»: точка коротко
     * раздувается при каждом изменении настройки.
     */
    private void noteSettingsChanged() {
        if (savedDot == null || savedText == null) {
            return;
        }

        moveHandler.removeCallbacks(savedTypeTick);
        moveHandler.removeCallbacks(savedFinishTick);

        if (savedDotRed == null) {
            savedDotRed = new GradientDrawable();
            savedDotRed.setShape(
                    GradientDrawable.OVAL);
            savedDotRed.setColor(theme.danger);
        }

        savedDot.setBackground(savedDotRed);

        savingFullText =
                text(R.string.footer_saving);
        savingIndex = 0;
        savedText.setText("");

        moveHandler.post(savedTypeTick);
    }

    private void typeSavedStep() {
        if (savedText == null) {
            return;
        }

        if (savingIndex < savingFullText.length()) {
            savingIndex++;

            savedText.setText(
                    savingFullText.substring(
                            0,
                            savingIndex));

            moveHandler.postDelayed(
                    savedTypeTick, 40L);
        } else {
            moveHandler.postDelayed(
                    savedFinishTick, 180L);
        }
    }

    private void finishSavedAnimation() {
        if (savedText == null || savedDot == null) {
            return;
        }

        savedText.setText(
                text(R.string.footer_saved));

        savedDot.setBackground(vpnDotOnDrawable);

        savedDot.animate().cancel();
        savedDot.setScaleX(1f);
        savedDot.setScaleY(1f);

        savedDot.animate()
                .scaleX(1.6f)
                .scaleY(1.6f)
                .setDuration(120)
                .withEndAction(() ->
                        savedDot.animate()
                                .scaleX(1f)
                                .scaleY(1f)
                                .setDuration(180)
                                .start())
                .start();
    }

    /*
     * Шапочная кнопка зоны: тот же стиль, что был
     * у кнопки UI.
     */
    /*
     * Иконочная кнопка шапки: векторный ресурс
     * в квадратной рамке, строго 30x30.
     */
    private ImageView iconButton(
            int drawableRes,
            int tint) {

        ImageView button = new ImageView(owner);
        button.setImageResource(drawableRes);

        button.setColorFilter(
                tint,
                PorterDuff.Mode.SRC_IN);

        int pad = dp(6);
        button.setPadding(pad, pad, pad, pad);
        button.setOnClickListener(this);

        return button;
    }

    /*
     * Плоская иконка без рамки: минимум бордеров.
     */
    private ImageView flatIcon(
            int drawableRes,
            int tint,
            int sizeDp) {

        ImageView view = new ImageView(owner);
        view.setImageResource(drawableRes);
        view.setColorFilter(
                tint,
                PorterDuff.Mode.SRC_IN);

        int pad = dp(2);
        view.setPadding(pad, pad, pad, pad);

        view.setLayoutParams(
                lp(dp(sizeDp), dp(sizeDp)));

        return view;
    }

    private GradientDrawable circleDrawable() {
        GradientDrawable circle =
                new GradientDrawable();

        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(theme.surface);

        return circle;
    }

    /*
     * Строка настроек референса: иконка, подпись
     * 14sp, элемент управления у правого края.
     */
    private LinearLayout iconRow(
            int iconRes,
            String label,
            View trailing) {

        LinearLayout rowView =
                row(Gravity.CENTER_VERTICAL);

        rowView.setBaselineAligned(false);
        rowView.setMinimumHeight(dp(34));

        rowView.addView(
                flatIcon(iconRes, text, 18));

        TextView labelView = textView();
        labelView.setText(label);
        labelView.setTextColor(text);
        labelView.setTextSize(
                TypedValue.COMPLEX_UNIT_SP, 12);
        labelView.setGravity(
                Gravity.CENTER_VERTICAL);
        /*
         * Подписи настроек — sans, как в референсе:
         * моноширинный не умещает русские подписи
         * в полуколонку HUD.
         */
        labelView.setTypeface(Typeface.DEFAULT);
        labelView.setSingleLine(false);

        LinearLayout.LayoutParams labelParams =
                lp(0, LayoutParams.WRAP_CONTENT, 1);

        labelParams.leftMargin = dp(CONTROL_GAP_DP);

        rowView.addView(labelView, labelParams);

        if (trailing != null) {
            if (trailing instanceof HudSwitch) {
                LinearLayout.LayoutParams
                        switchParams =
                        lp(dp(30), dp(16));

                switchParams.leftMargin = dp(CONTROL_GAP_DP);
                trailing.setContentDescription(label);

                rowView.addView(
                        trailing,
                        switchParams);
            } else {
                rowView.addView(trailing);
            }
        }

        return rowView;
    }

    private TextView headerButton(String label) {
        TextView button = textView();
        button.setText(label);
        button.setTextColor(text);
        button.setTextSize(9);
        button.setTypeface(
                Typeface.MONOSPACE,
                Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setBackground(controlDrawable());
        button.setOnClickListener(this);
        return button;
    }





    private String[] hudColorNames() {
        return new String[] {
                text(R.string.hud_color_white),
                text(R.string.hud_color_black),
                text(R.string.hud_color_gray),
                text(R.string.hud_color_blue),
                text(R.string.hud_color_green),
                text(R.string.hud_color_yellow),
                text(R.string.hud_color_red)
        };
    }

    private View createHudColorRow() {
        LinearLayout colorRow = row(Gravity.CENTER_VERTICAL);
        colorRow.setBaselineAligned(false);
        Configuration config = getResources().getConfiguration();
        boolean stacked = settingsColumnWidthDp < 350 * Math.max(1f, config.fontScale);
        LinearLayout swatches = row(Gravity.CENTER_VERTICAL);
        if (stacked) colorRow.setOrientation(VERTICAL);

        TextView label = textView();
        label.setText(text(R.string.hud_text_color));
        label.setTextColor(text);
        label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        label.setSingleLine(true);
        LinearLayout.LayoutParams labelParams =
                lp(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        labelParams.rightMargin = dp(8);
        colorRow.addView(label, labelParams);

        String[] names = hudColorNames();
        for (int i = 0; i < hudColorOptions.length; i++) {
            final int color = HudColors.colorAt(i);
            FrameLayout option = new FrameLayout(owner);
            option.setContentDescription(names[i]);
            option.setFocusable(true);
            option.setOnClickListener(v -> chooseHudColor(color));

            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(Color.TRANSPARENT);
            ring.setStroke(dp(2), accent);
            View selection = new View(owner);
            selection.setBackground(ring);
            option.addView(selection, new FrameLayout.LayoutParams(
                    dp(28), dp(28), Gravity.CENTER));

            GradientDrawable fill = new GradientDrawable();
            fill.setShape(GradientDrawable.OVAL);
            fill.setColor(color);
            fill.setStroke(dp(1), secondary);
            View swatch = new View(owner);
            swatch.setBackground(fill);
            option.addView(swatch, new FrameLayout.LayoutParams(
                    dp(20), dp(20), Gravity.CENTER));

            hudColorOptions[i] = option;
            swatches.addView(option, lp(0, LayoutParams.MATCH_PARENT, 1));
        }
        colorRow.addView(swatches, stacked ? lp(LayoutParams.MATCH_PARENT, dp(48))
                : lp(0, dp(48), 1));
        return colorRow;
    }

    private void refreshHudColors() {
        int hudColor = settings.getHudTextColor();
        for (int i = 0; i < hudColorOptions.length; i++) {
            FrameLayout option = (FrameLayout) hudColorOptions[i];
            boolean selected = HudColors.colorAt(i) == hudColor;
            option.setSelected(selected);
            option.getChildAt(0).setVisibility(selected ? VISIBLE : INVISIBLE);
        }
    }

    private void chooseHudColor(int color) {
        settings.setHudTextColor(color);
        noteSettingsChanged();
        refreshSettings();
        notifySettingsChanged();
    }

    private View createHudPage() {
        LinearLayout lower = row(Gravity.TOP);
        Configuration c = getResources().getConfiguration();
        boolean stacked = settingsColumnWidthDp < 180 + 140 * Math.max(1f, c.fontScale);
        if (stacked) lower.setOrientation(VERTICAL);

        // ---------- РАЗМЕР ТЕКСТА HUD ----------

        LinearLayout fontGroup =
                col(Gravity.CENTER_HORIZONTAL);

        TextView fontTitle = compactCaption(
                text(R.string.caption_text_size));
        fontTitle.setGravity(Gravity.CENTER);

        fontGroup.addView(
                fontTitle,
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(22)));

        LinearLayout fontControls =
                row(Gravity.CENTER);

        fontMinus = roundControl("−", dp(38));

        fontValue = textView();
        fontValue.setTextColor(text);
        fontValue.setTextSize(16);
        fontValue.setTypeface(
                Typeface.MONOSPACE,
                Typeface.BOLD);
        fontValue.setGravity(Gravity.CENTER);

        fontPlus = roundControl("+", dp(38));

        fontControls.addView(fontMinus);

        LinearLayout.LayoutParams fontValueParams =
                lp(0, dp(38), 1);

        fontValueParams.leftMargin = dp(CONTROL_GAP_DP);
        fontValueParams.rightMargin = dp(CONTROL_GAP_DP);

        fontControls.addView(
                fontValue,
                fontValueParams);

        fontControls.addView(fontPlus);

        LinearLayout.LayoutParams controlsParams =
                lp(
                        LayoutParams.MATCH_PARENT,
                        stacked ? LayoutParams.WRAP_CONTENT : dp(118));

        fontControls.setGravity(Gravity.CENTER);

        fontGroup.addView(
                fontControls,
                controlsParams);

        lower.addView(
                fontGroup,
                stacked ? lp(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
                        : lp(0, LayoutParams.WRAP_CONTENT, 1));

        // ---------- Разделитель ----------

        View centerDivider = divider();

        LinearLayout.LayoutParams dividerParams =
                lp(dp(1), dp(128));

        dividerParams.topMargin = dp(8);

        if (!stacked) lower.addView(centerDivider, dividerParams);

        // ---------- ПОЗИЦИЯ HUD ----------

        LinearLayout positionGroup =
                col(Gravity.CENTER_HORIZONTAL);

        TextView positionTitle = compactCaption(
                text(R.string.caption_position));
        positionTitle.setGravity(Gravity.CENTER);

        positionGroup.addView(
                positionTitle,
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(22)));

        FrameLayout dpadHost =
                new FrameLayout(owner);

        View dpad = createDpad();

        FrameLayout.LayoutParams dpadParams =
                new FrameLayout.LayoutParams(
                        dp(118),
                        dp(118),
                        Gravity.CENTER);

        dpadHost.addView(dpad, dpadParams);

        positionGroup.addView(
                dpadHost,
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(118)));

        lower.addView(
                positionGroup,
                stacked ? lp(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
                        : lp(0, LayoutParams.WRAP_CONTENT, 1));

        return lower;
    }

    /*
     * Разрешение поверх окон: критично для работы HUD,
     * поэтому строка живёт на главном экране и в норме
     * занимает минимум места.
     */
    /*
     * Свёртка «Диагностика процесса»: строка с краткой
     * сводкой по активному окну, тап раскрывает полную
     * CPU-секцию. Это самоконтроль стоимости мониторинга,
     * в поле он не нужен постоянно.
     */
    private View createProcessDiagBlock() {
        LinearLayout block = col();

        LinearLayout headerRow =
                row(Gravity.CENTER_VERTICAL);

        headerRow.setPadding(dp(10), 0, dp(10), 0);

        TextView arrow = textView();
        arrow.setText("△");
        arrow.setTextColor(text);
        arrow.setTextSize(18);
        arrow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout.LayoutParams arrowParams =
                lp(
                        LayoutParams.WRAP_CONTENT,
                        dp(38));

        arrowParams.rightMargin = dp(9);

        headerRow.addView(arrow, arrowParams);

        TextView label = textView();
        label.setText(text(R.string.process_diag));
        label.setTextColor(text);
        label.setTextSize(12);
        label.setGravity(Gravity.CENTER_VERTICAL);
        label.setMaxLines(2);

        headerRow.addView(
                label,
                lp(0, dp(38), 5));

        diagCpu =
                addStatCell(
                        headerRow,
                        "CPU",
                        text,
                        "%");

        diagHttps =
                addStatCell(
                        headerRow,
                        "HTTP(S)",
                        text);

        diagWindow =
                addStatCell(
                        headerRow,
                        text(R.string.load_window),
                        text);

        /*
         * Пропорции референса: подпись — половина,
         * три показателя — по три доли.
         */
        ((LinearLayout.LayoutParams)
                ((View) diagCpu.getParent())
                        .getLayoutParams()).weight = 3;

        ((LinearLayout.LayoutParams)
                ((View) diagHttps.getParent())
                        .getLayoutParams()).weight = 3;

        ((LinearLayout.LayoutParams)
                ((View) diagWindow.getParent())
                        .getLayoutParams()).weight = 3;

        View aliveDot = new View(owner);
        aliveDot.setBackground(vpnDotOnDrawable);

        LinearLayout.LayoutParams aliveParams =
                lp(dp(8), dp(8));

        aliveParams.leftMargin = dp(8);

        headerRow.addView(aliveDot, aliveParams);

        headerRow.setOnClickListener(
                v -> showDiagSheet());

        block.addView(
                headerRow,
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(38)));

        return block;
    }

    /* ============ шторка диагностики ============ */

    /*
     * Общий низ для всех шторок: контейнер
     * текущего Dashboard и одно затемнение на всех.
     */
    /*
     * Жестовые зоны релиза 1.1: нижняя полоса —
     * свайп вверх (и тап) открывает шторку
     * ресурсов; правая кромка — свайп влево
     * открывает настройки. Индекс 0 держит их под
     * шторками и затемнением.
     */
    private void ensureGestureCatchers() {
        if (bottomGestureCatcher == null) {
            bottomGestureCatcher = new View(owner);

            bottomGestureCatcher.setOnTouchListener(
                    (v, e) -> {
                        switch (e.getActionMasked()) {
                            case MotionEvent
                                    .ACTION_DOWN:
                                gestureDownY =
                                        e.getRawY();
                                mainBottomCancelled = false;
                                return true;

                            case MotionEvent.ACTION_POINTER_DOWN:
                            case MotionEvent.ACTION_CANCEL:
                                mainBottomCancelled = true;
                                return true;

                            case MotionEvent.ACTION_UP: {
                                float dy =
                                        e.getRawY() -
                                        gestureDownY;

                                if (!mainBottomCancelled && (dy < -dp(24) ||
                                    Math.abs(dy) <
                                            dp(10))) {

                                    showDiagSheet();
                                }

                                return true;
                            }

                            default:
                                return true;
                        }
                    });
        }

        if (bottomGestureCatcher.getParent()
                == null) {

            FrameLayout.LayoutParams params =
                    new FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams
                                    .MATCH_PARENT,
                            dp(150));

            params.gravity = Gravity.BOTTOM;
            params.bottomMargin = dp(56);

            diagSheetHost.addView(
                    bottomGestureCatcher,
                    0,
                    params);
        }

        if (rightGestureCatcher == null) {
            rightGestureCatcher = new View(owner);

            /*
             * Интерактивное выдвигание настроек:
             * экран едет за пальцем справа, доводка
             * за третью ширины, иначе откат.
             */
            rightGestureCatcher.setOnTouchListener(
                    (v, e) -> {
                        switch (e.getActionMasked()) {
                            case MotionEvent
                                    .ACTION_DOWN:
                                gestureDownX =
                                        e.getRawX();
                                mainSwipeCancelled = false;
                                return true;

                            case MotionEvent.ACTION_POINTER_DOWN:
                                mainSwipeCancelled = true;
                                return true;

                            case MotionEvent
                                    .ACTION_MOVE: {
                                if (mainSwipeCancelled) return true;
                                float pull =
                                        gestureDownX -
                                        e.getRawX();

                                if (!settingsDragging &&
                                    pull > dp(12)) {

                                    beginSettingsDrag();
                                }

                                if (settingsDragging) {
                                    dragSettingsTo(
                                            revealWidth()
                                            - pull);
                                }

                                return true;
                            }

                            case MotionEvent.ACTION_UP:
                            case MotionEvent.ACTION_CANCEL: {
                                if (settingsDragging) {
                                    settleSettings(
                                            !mainSwipeCancelled &&
                                            e.getActionMasked() != MotionEvent.ACTION_CANCEL &&
                                            gestureDownX -
                                            e.getRawX() >
                                            revealWidth()
                                            / 3f);
                                }

                                return true;
                            }

                            default:
                                return true;
                        }
                    });
        }

        if (rightGestureCatcher.getParent()
                == null) {

            FrameLayout.LayoutParams params =
                    new FrameLayout.LayoutParams(
                            dp(150),
                            FrameLayout.LayoutParams
                                    .MATCH_PARENT);

            params.gravity = Gravity.END;
            params.rightMargin = dp(4);
            params.topMargin = dp(130);
            params.bottomMargin = dp(150);

            diagSheetHost.addView(
                    rightGestureCatcher,
                    0,
                    params);
        }

    }

    private float revealWidth() {
        int width =
                settingsScroll != null
                        ? settingsScroll.getWidth()
                        : 0;

        if (width <= 0 && diagSheetHost != null) {
            width = diagSheetHost.getWidth();
        }

        return Math.max(1, width);
    }

    private void ensureSettingsContent() {
        if (bitsToggle == null) {
            createSettingsContent();
            refreshSettings();
        }
    }

    boolean isSettingsOpen() {
        return settingsOpen;
    }

    static void restoreScreen(boolean open) {
        settingsOpenSticky = open;
    }

    void restoreFrom(DashboardView previous) {
        settingsPage = previous.settingsPage;
        perfForegroundMature = previous.perfForegroundMature;
        perfBackgroundMature = previous.perfBackgroundMature;
        updateDashboard(previous.perfNet, previous.perfForeground, previous.perfBackground);
    }

    private void beginSettingsDrag() {
        settingsScroll.animate().cancel();
        settingsDragging = true;
        refreshUpdateBanner();
        if (settingsOpen) ensureMainContent();
        ensureSettingsContent();
        applyScreenState();

        if (settingsScroll != null &&
            !settingsOpen) {

            settingsScroll.setTranslationX(
                    revealWidth());
        }
    }

    private void dragSettingsTo(float translation) {
        if (settingsScroll == null) {
            return;
        }

        settingsScroll.setTranslationX(Math.max(-revealWidth(),
                Math.min(revealWidth(), translation)));
    }

    /*
     * Доводка: open — настройки остаются, иначе
     * уезжают; финал синхронизирует состояние.
     */
    private void settleSettings(boolean open) {
        settleSettings(open, 1);
    }

    private void settleSettings(boolean open, int direction) {
        if (settingsScroll == null) {
            settingsDragging = false;
            return;
        }

        settingsSettling = true;
        settingsScroll.animate()
                .translationX(
                        open ? 0f : (direction < 0 ? -revealWidth() : revealWidth()))
                .setDuration(160)
                .withEndAction(() -> {
                    settingsDragging = false;
                    settingsSettling = false;
                    settingsOpen = open;
                    settingsOpenSticky = open;
                    refreshUpdateBanner();

                    settingsScroll
                            .setTranslationX(0f);

                    applyScreenState();
                })
                .start();
    }

    private void openSettingsScreen() {
        ensureSettingsContent();
        settingsOpen = true;
        settingsOpenSticky = true;
        refreshUpdateBanner();
        applyScreenState();
    }

    private final Runnable alignWarning = this::alignWarnTab;

    void installPanels() {
        ensureGestureCatchers();
        FrameLayout.LayoutParams overlayParams =
                new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams
                                .MATCH_PARENT,
                        FrameLayout.LayoutParams
                                .MATCH_PARENT);

        /*
         * Шапка с НАЗАД и питанием — всегда
         * сверху: оверлей начинается под ней.
         */
        overlayParams.topMargin = getPaddingTop() + headerRow.getLayoutParams().height;

        diagSheetHost.addView(
                settingsScroll,
                overlayParams);

        diagSheetScrim = new View(owner);
        diagSheetScrim.setBackgroundColor(0x8C000000);
        diagSheetScrim.setVisibility(GONE);
        diagSheetScrim.setOnClickListener(v -> {
            hideSheetView(diagSheet, true);
// #if DEVELOPMENT
            hideSheetView(simSheet, true);
// #endif
            hideSideSheet(permSheet, true);
        });

        diagSheetHost.addView(
                diagSheetScrim,
                new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT));
        if (settingsOpen) ensureSettingsContent();
        else refreshSettings();
    }

    private GradientDrawable sheetBackground() {
        GradientDrawable background =
                new GradientDrawable();

        background.setColor(theme.surface);

        float r = dp(16);

        background.setCornerRadii(
                new float[] {
                        r, r, r, r, 0, 0, 0, 0
                });

        return background;
    }

    /*
     * Зона захвата шторки: ручка, заголовок и жест.
     * Тап или протяжка дальше трети высоты закрывает.
     */
    private LinearLayout sheetGrabZone(
            String title,
            java.util.function.Supplier<LinearLayout>
                    sheetRef) {

        LinearLayout grabZone =
                col(Gravity.CENTER_HORIZONTAL);

        View handle = new View(owner);

        GradientDrawable handleDrawable =
                new GradientDrawable();

        handleDrawable.setColor(secondary);
        handleDrawable.setCornerRadius(dp(2));
        handle.setBackground(handleDrawable);
        handle.setAlpha(0.55f);

        LinearLayout.LayoutParams handleParams =
                lp(dp(38), dp(4));

        handleParams.topMargin = dp(8);
        handleParams.bottomMargin = dp(6);

        grabZone.addView(handle, handleParams);

        TextView sheetTitle = textView();
        sheetTitle.setText(title);
        sheetTitle.setTextColor(secondary);
        sheetTitle.setTextSize(11);
        sheetTitle.setGravity(Gravity.CENTER);

        grabZone.addView(
                sheetTitle,
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(20)));

        attachVerticalSheetDrag(
                grabZone,
                () -> diagSheet,
                true);

        return grabZone;
    }


    /*
     * Вертикальный жест закрытия: работает и от
     * полоски (tapCloses=true, тап тоже закрывает),
     * и по всей площади шторки (tapCloses=false —
     * тап по фону ничего не делает).
     */
    private void attachVerticalSheetDrag(
            View target,
            java.util.function.Supplier<LinearLayout>
                    sheetRef,
            boolean tapCloses) {

        attachVerticalSheetDrag(
                target,
                sheetRef,
                tapCloses
                        ? () -> hideSheetView(
                                sheetRef.get(),
                                true)
                        : null);
    }

    /*
     * Ядро вертикального жеста: тап отдаётся колбэку —
     * так кликабельные строки списка не глушат свайп.
     */
    private void attachVerticalSheetDrag(
            View target,
            java.util.function.Supplier<LinearLayout>
                    sheetRef,
            Runnable onTap) {

        target.setOnTouchListener(
                (v, event) -> {
                    LinearLayout sheet =
                            sheetRef.get();

                    if (sheet == null) {
                        return false;
                    }

                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            diagSheetDownY =
                                    event.getRawY();
                            diagSheetDragging = true;
                            return true;

                        case MotionEvent.ACTION_MOVE: {
                            if (!diagSheetDragging) {
                                return false;
                            }

                            float shift =
                                    event.getRawY() -
                                    diagSheetDownY;

                            sheet.setTranslationY(
                                    Math.max(0f, shift));

                            return true;
                        }

                        case MotionEvent.ACTION_UP:
                        case MotionEvent.ACTION_CANCEL: {
                            if (!diagSheetDragging) {
                                return false;
                            }

                            diagSheetDragging = false;

                            float shift =
                                    event.getRawY() -
                                    diagSheetDownY;

                            boolean tap =
                                    Math.abs(shift) <
                                            dp(6);

                            boolean flungAway =
                                    shift >
                                            sheet
                                                    .getHeight()
                                                    / 3f;

                            if (flungAway) {
                                hideSheetView(
                                        sheet,
                                        true);
                            } else if (tap) {
                                sheet.setTranslationY(0f);

                                if (onTap != null) {
                                    onTap.run();
                                }
                            } else {
                                sheet.animate()
                                        .translationY(0f)
                                        .setDuration(140)
                                        .start();
                            }

                            return true;
                        }

                        default:
                            return false;
                    }
                });
    }

    private void attachHorizontalSheetDrag(
            View target,
            java.util.function.Supplier<LinearLayout>
                    sheetRef,
            boolean tapCloses) {

        target.setOnTouchListener(
                (v, event) -> {
                    LinearLayout sheet =
                            sheetRef.get();

                    if (sheet == null) {
                        return false;
                    }

                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            diagSheetDownY =
                                    event.getRawX();
                            diagSheetDragging = true;
                            return true;

                        case MotionEvent.ACTION_MOVE: {
                            if (!diagSheetDragging) {
                                return false;
                            }

                            float shift =
                                    event.getRawX() -
                                    diagSheetDownY;

                            sheet.setTranslationX(
                                    Math.max(0f, shift));

                            return true;
                        }

                        case MotionEvent.ACTION_UP:
                        case MotionEvent.ACTION_CANCEL: {
                            if (!diagSheetDragging) {
                                return false;
                            }

                            diagSheetDragging = false;

                            float shift =
                                    event.getRawX() -
                                    diagSheetDownY;

                            boolean tap =
                                    Math.abs(shift) <
                                            dp(6);

                            boolean flungAway =
                                    shift >
                                            sheet
                                                    .getWidth()
                                                    / 3f;

                            if ((tap && tapCloses) ||
                                flungAway) {

                                hideSideSheet(
                                        sheet,
                                        true);
                            } else {
                                sheet.animate()
                                        .translationX(0f)
                                        .setDuration(140)
                                        .start();
                            }

                            return true;
                        }

                        default:
                            return false;
                    }
                });
    }

    private void showSheetView(LinearLayout sheet) {
        if (sheet == null ||
            diagSheetScrim == null) {

            return;
        }

        diagSheetScrim.setAlpha(0f);
        diagSheetScrim.setVisibility(VISIBLE);

        diagSheetScrim.animate()
                .alpha(1f)
                .setDuration(180)
                .start();

        sheet.setTranslationY(dp(4000));
        sheet.setVisibility(VISIBLE);

        Runnable slideIn = slideInDiagnostics;
// #if DEVELOPMENT
        if (sheet == simSheet) {
            slideIn = slideInSimulation;
        }
// #endif
        sheet.post(slideIn);
    }

    private final Runnable slideInDiagnostics = () -> slideInBottom(diagSheet);
// #if DEVELOPMENT
    private final Runnable slideInSimulation = () -> slideInBottom(simSheet);
// #endif

    private void slideInBottom(View sheet) {
        sheet.setTranslationY(
                sheet.getHeight());

        sheet.animate()
                .translationY(0f)
                .setDuration(220)
                .start();
    }

    private void hideSheetView(
            LinearLayout sheet,
            boolean animated) {

        if (sheet == null ||
            sheet.getVisibility() != VISIBLE) {

            return;
        }

        if (!animated) {
            sheet.setVisibility(GONE);

            if (diagSheetScrim != null) {
                diagSheetScrim.setVisibility(GONE);
            }

            return;
        }

        sheet.animate()
                .translationY(sheet.getHeight())
                .setDuration(200)
                .withEndAction(() ->
                        sheet.setVisibility(GONE))
                .start();

        if (diagSheetScrim != null) {
            diagSheetScrim.animate()
                    .alpha(0f)
                    .setDuration(200)
                    .withEndAction(() ->
                            diagSheetScrim
                                    .setVisibility(GONE))
                    .start();
        }
    }

    /*
     * Боковая шторка разрешения: выезжает справа,
     * скруглена слева, закрывается жестом вправо,
     * тапом по ручке или по затемнению.
     */
    private void ensurePermissionSheet() {
        if (permSheet != null) {
            return;
        }

        permSheet = row(Gravity.CENTER_VERTICAL);

        GradientDrawable sideBackground =
                new GradientDrawable();

        sideBackground.setColor(theme.surface);

        float r = dp(16);

        sideBackground.setCornerRadii(
                new float[] {
                        r, r, 0, 0, 0, 0, r, r
                });

        permSheet.setBackground(sideBackground);
        permSheet.setVisibility(GONE);
        permSheet.setClickable(true);

        // Зона захвата слева: вертикальная ручка.
        LinearLayout grabColumn =
                col(Gravity.CENTER);

        View handle = new View(owner);

        GradientDrawable handleDrawable =
                new GradientDrawable();

        handleDrawable.setColor(secondary);
        handleDrawable.setCornerRadius(dp(2));
        handle.setBackground(handleDrawable);
        handle.setAlpha(0.55f);

        grabColumn.addView(
                handle,
                lp(dp(4), dp(38)));

        attachHorizontalSheetDrag(
                grabColumn,
                () -> permSheet,
                true);

        permSheet.addView(
                grabColumn,
                lp(dp(22), LayoutParams.MATCH_PARENT));

        LinearLayout content = col();
        content.setPadding(
                dp(4), dp(14), dp(16), dp(16));

        TextView sheetTitle = textView();
        sheetTitle.setText(
                text(R.string.perm_sheet_title));
        sheetTitle.setTextColor(text);
        sheetTitle.setTextSize(14);
        sheetTitle.setTypeface(
                Typeface.MONOSPACE,
                Typeface.BOLD);

        content.addView(
                sheetTitle,
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT));

        TextView explain = textView();
        explain.setText(
                text(R.string.perm_sheet_text));
        explain.setTextColor(secondary);
        explain.setTextSize(14);
        explain.setLineSpacing(dp(4), 1f);

        LinearLayout.LayoutParams explainParams =
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT);

        explainParams.topMargin = dp(10);

        content.addView(explain, explainParams);

        LinearLayout buttons =
                row(Gravity.CENTER_VERTICAL);

        TextView later =
                headerButton(
                        text(R.string.perm_later));

        later.setOnClickListener(v ->
                hideSideSheet(permSheet, true));

        buttons.addView(
                later,
                lp(0, dp(32), 1));

        TextView allow =
                headerButton(
                        text(R.string.perm_allow));

        allow.setTextColor(accent);

        allow.setOnClickListener(v -> {
            hideSideSheet(permSheet, true);

            if (host != null) {
                host.requestOverlayPermission();
            }
        });

        LinearLayout.LayoutParams allowParams =
                lp(0, dp(32), 1);

        allowParams.leftMargin = dp(10);

        buttons.addView(allow, allowParams);

        LinearLayout.LayoutParams buttonsParams =
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT);

        buttonsParams.topMargin = dp(14);

        content.addView(buttons, buttonsParams);

        // Краткие подписи: что делает каждая кнопка.
        TextView laterHint = textView();
        laterHint.setText(
                text(R.string.perm_later_hint));
        laterHint.setTextColor(secondary);
        laterHint.setTextSize(11);
        laterHint.setAlpha(0.8f);

        LinearLayout.LayoutParams laterHintParams =
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT);

        laterHintParams.topMargin = dp(10);

        content.addView(laterHint, laterHintParams);

        TextView allowHint = textView();
        allowHint.setText(
                text(R.string.perm_allow_hint));
        allowHint.setTextColor(secondary);
        allowHint.setTextSize(11);
        allowHint.setAlpha(0.8f);

        LinearLayout.LayoutParams allowHintParams =
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT);

        allowHintParams.topMargin = dp(4);

        content.addView(allowHint, allowHintParams);

        permSheet.addView(
                content,
                lp(0, LayoutParams.WRAP_CONTENT, 1));

        FrameLayout.LayoutParams sheetParams =
                new FrameLayout.LayoutParams(
                        dp(304),
                        FrameLayout.LayoutParams
                                .WRAP_CONTENT);

        sheetParams.gravity =
                Gravity.CENTER_VERTICAL | Gravity.END;

        attachHorizontalSheetDrag(
                permSheet,
                () -> permSheet,
                false);

        diagSheetHost.addView(permSheet, sheetParams);
    }

    private void showSideSheet(LinearLayout sheet) {
        if (sheet == null ||
            diagSheetScrim == null) {

            return;
        }

        diagSheetScrim.setAlpha(0f);
        diagSheetScrim.setVisibility(VISIBLE);

        diagSheetScrim.animate()
                .alpha(1f)
                .setDuration(180)
                .start();

        sheet.setTranslationX(dp(4000));
        sheet.setVisibility(VISIBLE);

        sheet.post(slideInPermission);
    }

    private final Runnable slideInPermission = () -> {
        permSheet.setTranslationX(
                permSheet.getWidth());

        permSheet.animate()
                .translationX(0f)
                .setDuration(220)
                .start();
    };

    private void hideSideSheet(
            LinearLayout sheet,
            boolean animated) {

        if (sheet == null ||
            sheet.getVisibility() != VISIBLE) {

            return;
        }

        if (!animated) {
            sheet.setVisibility(GONE);

            if (diagSheetScrim != null) {
                diagSheetScrim.setVisibility(GONE);
            }

            if (sheet == permSheet) {
                restoreWarnTabAfterSheet();
            }

            return;
        }

        sheet.animate()
                .translationX(sheet.getWidth())
                .setDuration(200)
                .withEndAction(() -> {
                    sheet.setVisibility(GONE);

                    if (sheet == permSheet) {
                        restoreWarnTabAfterSheet();
                    }
                })
                .start();

        if (diagSheetScrim != null) {
            diagSheetScrim.animate()
                    .alpha(0f)
                    .setDuration(200)
                    .withEndAction(() ->
                            diagSheetScrim
                                    .setVisibility(GONE))
                    .start();
        }
    }

    private void showPermissionSheet() {
        ensurePermissionSheet();

        if (permSheet == null) {
            return;
        }

        hideSheetView(diagSheet, false);

        /*
         * Морфинг-лайт: язычок втягивается в край,
         * из той же точки выезжает панель.
         */
        if (permWarnButton != null &&
            permWarnButton.getVisibility()
                    == VISIBLE) {

            stopPermWarnPulse();

            permWarnButton.setPivotX(
                    permWarnButton.getWidth());

            permWarnButton.animate()
                    .scaleX(0f)
                    .setDuration(130)
                    .withEndAction(() ->
                            showSideSheet(permSheet))
                    .start();
        } else {
            showSideSheet(permSheet);
        }
    }

    /*
     * Обратный морфинг: панель ушла — язычок
     * выдвигается из края и снова дышит.
     */
    private void restoreWarnTabAfterSheet() {
        if (permWarnButton == null ||
            android.provider.Settings
                    .canDrawOverlays(owner)) {

            return;
        }

        permWarnButton.setVisibility(VISIBLE);
        permWarnButton.setPivotX(
                permWarnButton.getWidth());
        permWarnButton.setScaleX(0f);

        permWarnButton.animate()
                .scaleX(1f)
                .setDuration(170)
                .withEndAction(
                        () -> startPermWarnPulse())
                .start();
    }

    private void ensureDiagSheet() {
        if (diagSheet != null) {
            return;
        }

        diagSheet = col();

        GradientDrawable sheetBackground =
                new GradientDrawable();

        sheetBackground.setColor(theme.surface);

        float r = dp(16);

        sheetBackground.setCornerRadii(
                new float[] {
                        r, r, r, r, 0, 0, 0, 0
                });

        diagSheet.setBackground(sheetBackground);
        diagSheet.setPadding(
                dp(10), 0, dp(10), dp(12));
        diagSheet.setVisibility(GONE);
        diagSheet.setClickable(true);

        diagSheet.addView(
                sheetGrabZone(
                        text(R.string.process_diag),
                        () -> diagSheet),
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT));

        loadSectionView = createLoadSection();

        diagSheet.addView(
                loadSectionView,
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams sheetParams =
                new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT);

        sheetParams.gravity = Gravity.BOTTOM;

        attachVerticalSheetDrag(
                diagSheet,
                () -> diagSheet,
                false);

        diagSheetHost.addView(diagSheet, sheetParams);
    }

    private void showDiagSheet() {
        ensureDiagSheet();

        if (diagSheet == null) {
            return;
        }

        if (diagSheetHost.getHeight() > 0) {
            diagSheet.setMinimumHeight(
                    diagSheetHost.getHeight() / 2);
        }

        hideSideSheet(permSheet, false);
        showSheetView(diagSheet);
    }

    private void hideDiagSheet(boolean animated) {
        hideSheetView(diagSheet, animated);
    }


    private View createDpad() {
        FrameLayout root = new FrameLayout(owner);

        int button = dp(36);
        int center = dp(36);
        int gap = dp(3);

        dUp = dpadControl("▲");
        dDown = dpadControl("▼");
        dLeft = dpadControl("◀");
        dRight = dpadControl("▶");
        dCenter = dpadControl("●");

        int cx = dp(59);
        int cy = dp(59);

        place(
                root,
                dUp,
                cx - button / 2,
                cy - center / 2 - gap - button,
                button,
                button);

        place(
                root,
                dDown,
                cx - button / 2,
                cy + center / 2 + gap,
                button,
                button);

        place(
                root,
                dLeft,
                cx - center / 2 - gap - button,
                cy - button / 2,
                button,
                button);

        place(
                root,
                dRight,
                cx + center / 2 + gap,
                cy - button / 2,
                button,
                button);

        place(
                root,
                dCenter,
                cx - center / 2,
                cy - center / 2,
                center,
                center);

        dUp.setOnTouchListener(this);
        dDown.setOnTouchListener(this);
        dLeft.setOnTouchListener(this);
        dRight.setOnTouchListener(this);
        dCenter.setOnClickListener(this);

        return root;
    }

    private TextView dpadControl(String symbol) {
        TextView view = textView();
        view.setText(symbol);
        view.setTextColor(text);
        view.setTextSize(12);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        view.setBackground(controlDrawable());
        view.setClickable(true);
        return view;
    }

    private TextView roundControl(
            String symbol,
            int size) {

        TextView view = textView();
        view.setText(symbol);
        view.setTextColor(text);
        view.setTextSize(15);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        view.setBackground(circleDrawable());
        view.setOnClickListener(this);

        view.setLayoutParams(
                lp(
                        size,
                        size));

        return view;
    }


    private TextView compactCaption(
            String title) {

        TextView view = textView();
        view.setText(title);
        view.setTextColor(secondary);
        view.setTextSize(9);
        view.setTypeface(
                Typeface.MONOSPACE,
                Typeface.BOLD);
        view.setGravity(
                Gravity.START | Gravity.CENTER_VERTICAL);

        return view;
    }

    private TextView textView() {
        TextView view = new TextView(owner);
        view.setTypeface(Typeface.MONOSPACE);
        return view;
    }

    private TextView metricValueText(String... suffixes) {
        return new StableMetricView(owner, suffixes);
    }

    private String responseSuffix() {
        return text(R.string.response_ms, 0L).substring(1);
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(owner);
        layout.setOrientation(HORIZONTAL);
        return layout;
    }

    private LinearLayout row(int gravity) {
        LinearLayout layout = row();
        layout.setGravity(gravity);
        return layout;
    }

    private LinearLayout col() {
        LinearLayout layout = new LinearLayout(owner);
        layout.setOrientation(VERTICAL);
        return layout;
    }

    private LinearLayout col(int gravity) {
        LinearLayout layout = col();
        layout.setGravity(gravity);
        return layout;
    }

    private View divider() {
        View line = new View(owner);
        line.setBackgroundColor(divider);
        line.setAlpha(0.35f);
        return line;
    }

    private LinearLayout.LayoutParams lp(
            int width,
            int height) {

        return new LinearLayout.LayoutParams(
                width,
                height);
    }

    private LinearLayout.LayoutParams lp(
            int width,
            int height,
            float weight) {

        return new LinearLayout.LayoutParams(
                width,
                height,
                weight);
    }

    private HudSwitch toggle() {
        return new HudSwitch(
                owner,
                theme);
    }

    private View createDashboardPage() {
        LinearLayout page = col();
        page.setPadding(0, 0, 0, 0);

        rateRx = speedValueText(accent);
        rateTx = speedValueText(secondaryAccent);

        speedGraph =
                new NetChartView(
                        owner,
                        NetChartView.MODE_SPEED,
                        theme,
                        uiContext);

        pingGraph =
                new NetChartView(
                        owner,
                        NetChartView.MODE_PING,
                        theme,
                        uiContext);

        // СЕТЬ — максимально компактно.
        page.addView(
                createNetworkSection(),
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(34)));

        page.addView(sectionDivider());

        // Вердикт словом и текущая задержка крупно.
        page.addView(
                createStateSection(),
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT));

        page.addView(sectionDivider());

        // СКОРОСТЬ
        page.addView(
                createSpeedSection(),
                lp(
                        LayoutParams.MATCH_PARENT,
                        0,
                        1));

        page.addView(sectionDivider());

        // Качество идёт сразу после скорости,
        // чтобы всегда оставаться в видимой области.
        // Лента одномерна — высота ей не нужна:
        // 90 = заголовок 18 + лента ~45 + строка 24.
        LinearLayout.LayoutParams pingParams =
                lp(
                        LayoutParams.MATCH_PARENT,
                        0,
                        1);

        pingParams.topMargin = settingsGap();

        pingSectionView = createPingSection();

        page.addView(
                pingSectionView,
                pingParams);

        page.addView(sectionDivider());

        return page;
    }

    /*
     * Верх экрана диагностики: вердикт словом
     * с причиной и текущая задержка крупно.
     */
    private View createStateSection() {
        LinearLayout section =
                row(Gravity.CENTER_VERTICAL);

        section.setPadding(dp(10), 0, dp(10), 0);
        section.setMinimumHeight(dp(88));

        pingNowValue = metricValueText(responseSuffix());
        ((StableMetricView) pingNowValue).setLargeKpiTextSizes(34.5f, 16.1f, 4);
        pingNowValue.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        pingNowValue.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        int valueHeight = Math.max(dp(44),
                (int) Math.ceil(pingNowValue.getPaint().getFontSpacing()));

        LinearLayout leftCol = col();

        TextView leftCaption =
                compactCaption(
                        text(R.string.response_section_title));

        leftCol.addView(
                leftCaption,
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(16)));

        verdictValue = textView();
        verdictValue.setTextSize(19);
        verdictValue.setTypeface(
                Typeface.MONOSPACE,
                Typeface.BOLD);
        verdictValue.setSingleLine(true);
        verdictValue.setGravity(
                Gravity.CENTER_VERTICAL);
        verdictValue.setIncludeFontPadding(false);

        leftCol.addView(
                verdictValue,
                lp(
                        LayoutParams.MATCH_PARENT,
                        valueHeight));

        verdictSubstatus = textView();
        verdictSubstatus.setTextColor(secondary);
        verdictSubstatus.setTextSize(
                TypedValue.COMPLEX_UNIT_DIP, 9);
        verdictSubstatus.setTypeface(
                Typeface.DEFAULT);
        verdictSubstatus.setSingleLine(true);

        leftCol.addView(
                verdictSubstatus,
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(12)));

        section.addView(
                leftCol,
                lp(0, LayoutParams.WRAP_CONTENT, 1));

        LinearLayout rightCol = col();

        TextView rightCaption =
                compactCaption(
                        text(R.string.network_response_title));

        rightCol.addView(
                rightCaption,
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(16)));

        LinearLayout valueRow =
                row(Gravity.CENTER_VERTICAL);

        latencyWarnIcon = new ImageView(owner);
        latencyWarnIcon.setImageResource(
                R.drawable.ic_alert);
        latencyWarnIcon.setScaleType(
                ImageView.ScaleType.FIT_CENTER);

        LinearLayout.LayoutParams iconParams =
                lp(dp(20), dp(20));

        iconParams.rightMargin = dp(7);

        valueRow.addView(
                latencyWarnIcon,
                iconParams);

        valueRow.addView(
                pingNowValue,
                lp(0, LayoutParams.MATCH_PARENT, 1));

        rightCol.addView(
                valueRow,
                lp(
                        LayoutParams.MATCH_PARENT,
                        valueHeight));

        TextView responseSubstatus = textView();
        responseSubstatus.setText(text(R.string.network_response_substatus));
        responseSubstatus.setTextColor(secondary);
        responseSubstatus.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 9);
        responseSubstatus.setTypeface(Typeface.DEFAULT);
        responseSubstatus.setSingleLine(true);
        rightCol.addView(
                responseSubstatus,
                lp(LayoutParams.MATCH_PARENT, dp(12)));

        section.addView(
                rightCol,
                lp(0, LayoutParams.WRAP_CONTENT, 1));

        return section;
    }

    private View createNetworkSection() {
        LinearLayout section =
                row(Gravity.CENTER_VERTICAL);

        section.setPadding(dp(10), 0, dp(10), 0);

        LinearLayout left =
                row(Gravity.CENTER_VERTICAL);

        networkDot = new View(owner);
        networkDot.setBackground(vpnDotOffDrawable);

        LinearLayout.LayoutParams dotParams =
                lp(dp(8), dp(8));

        dotParams.rightMargin = dp(7);

        left.addView(networkDot, dotParams);

        networkPhysical = textView();
        networkPhysical.setTextColor(text);
        networkPhysical.setTextSize(12);
        networkPhysical.setSingleLine(true);
        networkPhysical.setGravity(
                Gravity.START | Gravity.CENTER_VERTICAL);

        left.addView(
                networkPhysical,
                lp(
                        LayoutParams.WRAP_CONTENT,
                        LayoutParams.MATCH_PARENT));

        section.addView(
                left,
                lp(0, LayoutParams.MATCH_PARENT, 1));

        LinearLayout right =
                row(Gravity.CENTER_VERTICAL);

        networkVpnDot = new View(owner);
        networkVpnDot.setBackground(vpnDotOffDrawable);

        LinearLayout.LayoutParams vpnDotParams =
                lp(dp(8), dp(8));

        vpnDotParams.rightMargin = dp(7);

        right.addView(networkVpnDot, vpnDotParams);

        networkVpn = textView();
        networkVpn.setText("VPN");
        networkVpn.setTextColor(secondary);
        networkVpn.setTextSize(12);
        networkVpn.setSingleLine(true);
        networkVpn.setGravity(
                Gravity.START | Gravity.CENTER_VERTICAL);

        right.addView(
                networkVpn,
                lp(
                        LayoutParams.WRAP_CONTENT,
                        LayoutParams.MATCH_PARENT));

        section.addView(
                right,
                lp(0, LayoutParams.MATCH_PARENT, 1));

        return section;
    }

    /*
     * Один источник истины по видимости экранов.
     * Плоская структура: dashboardPage остаётся weighted-
     * ребёнком корня, без вложенных весов.
     */
    private void applyScreenState() {
        boolean showMain =
                !settingsOpen || settingsDragging;

// #if DEVELOPMENT
        boolean simulationEnabled =
                SimulationController.isEnabled();

        if (simulationPanel != null) {
            simulationPanel.setVisibility(
                    showMain && simulationEnabled
                            ? VISIBLE
                            : GONE);
        }

        refreshSimInjectRow();
// #endif

        if (bottomGestureCatcher != null) {
            bottomGestureCatcher.setVisibility(
                    settingsOpen ? GONE : VISIBLE);
        }

        if (rightGestureCatcher != null) {
            rightGestureCatcher.setVisibility(
                    settingsOpen ? GONE : VISIBLE);
        }


        if (dashboardPage != null) {
            dashboardPage.setVisibility(
                    showMain ? VISIBLE : GONE);
        }

        if (processDiagBlockView != null) {
            processDiagBlockView.setVisibility(
                    showMain &&
                    settings.isShowCpuDiag()
                            ? VISIBLE
                            : GONE);
        }

        if (settingsScroll != null) {
            settingsScroll.setVisibility(
                    settingsOpen || settingsDragging
                            ? VISIBLE
                            : GONE);
        }

        if (settingsOpen) {
            hideDiagSheet(false);
// #if DEVELOPMENT
            hideSheetView(simSheet, false);
// #endif
            hideSideSheet(permSheet, false);
        }

        refreshPermissionState();

        if (settingsBack != null) {
            settingsBack.setVisibility(
                    settingsOpen ? VISIBLE : GONE);
        }

        if (settingsGear != null) {
            settingsGear.setVisibility(
                    settingsOpen ? GONE : VISIBLE);
        }
    }

    private void applySelectorState(
            TextView option,
            boolean active) {

        if (option == null) {
            return;
        }

        option.setTextColor(
                active ? accent : secondary);

        option.setPaintFlags(
                active
                        ? option.getPaintFlags() |
                                Paint.UNDERLINE_TEXT_FLAG
                        : option.getPaintFlags() &
                                ~Paint.UNDERLINE_TEXT_FLAG);
    }

    private void updateNetworkStatus(
            String physical,
            boolean transportUp,
            boolean vpnOn) {

        String safePhysical =
                physical != null
                        ? physical
                        : "";

        if (networkPhysical != null &&
            !safePhysical.equals(
                    lastNetworkPhysical)) {

            networkPhysical.setText(safePhysical);

            lastNetworkPhysical = safePhysical;
        }

        if (networkDot != null) {
            networkDot.setBackground(
                    transportUp
                            ? vpnDotOnDrawable
                            : vpnDotOffDrawable);
        }

        if (networkVpnDot != null) {
            networkVpnDot.setBackground(
                    vpnOn
                            ? vpnDotOnDrawable
                            : vpnDotOffDrawable);
        }
    }

    private View createSpeedSection() {
        LinearLayout section = col();
        section.setPadding(dp(10), dp(2), dp(10), 0);

        LinearLayout rateRow =
                row(Gravity.CENTER_VERTICAL);

        LinearLayout rxCell =
                createSpeedCell(
                        text(R.string.incoming_speed),
                        rateRx,
                        accent,
                        "↓");

        LinearLayout txCell =
                createSpeedCell(
                        text(R.string.outgoing_speed),
                        rateTx,
                        secondaryAccent,
                        "↑");

        rateRow.addView(
                rxCell,
                lp(
                        0,
                        LayoutParams.WRAP_CONTENT,
                        1));

        addMetricDivider(
                rateRow,
                dp(38));

        rateRow.addView(
                txCell,
                lp(
                        0,
                        LayoutParams.WRAP_CONTENT,
                        1));

        LinearLayout.LayoutParams rateParams =
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT);

        rateParams.topMargin = dp(4);

        section.addView(rateRow, rateParams);

        LinearLayout.LayoutParams graphParams =
                lp(
                        LayoutParams.MATCH_PARENT,
                        0,
                        1);

        graphParams.topMargin = dp(16);
        graphParams.bottomMargin = dp(16);

        section.addView(
                speedGraph,
                graphParams);

        LinearLayout stats =
                row(Gravity.CENTER_VERTICAL);

        speedDropValue =
                addMetricCell(
                        stats,
                        text(R.string.speed_drops),
                        semanticWarning);

        addMetricDivider(
                stats,
                dp(18));

        speedFreezeValue =
                addMetricCell(
                        stats,
                        text(R.string.response_freezes),
                        semanticError);

        section.addView(
                stats,
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(24)));

        return section;
    }

    private LinearLayout createSpeedCell(
            String labelText,
            TextView value,
            int color,
            String arrow) {

        LinearLayout cell = col();

        LinearLayout top =
                row(Gravity.CENTER_VERTICAL);

        TextView arrowView = textView();
        arrowView.setText(arrow);
        arrowView.setTextColor(color);
        arrowView.setTextSize(14);
        arrowView.setTypeface(
                Typeface.MONOSPACE,
                Typeface.BOLD);

        LinearLayout.LayoutParams arrowParams =
                lp(
                        LayoutParams.WRAP_CONTENT,
                        LayoutParams.MATCH_PARENT);

        arrowParams.rightMargin = dp(5);

        top.addView(arrowView, arrowParams);

        TextView label = textView();
        label.setText(
                labelText
                        .replace("↓", "")
                        .replace("↑", "")
                        .trim());
        label.setTextColor(color);
        label.setTextSize(11);
        label.setGravity(
                Gravity.START | Gravity.CENTER_VERTICAL);
        label.setSingleLine(true);

        top.addView(
                label,
                lp(
                        0,
                        LayoutParams.MATCH_PARENT,
                        1));

        cell.addView(
                top,
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(18)));

        value.setTextColor(color);
        ((StableMetricView) value).setLargeKpiTextSizes(31.5f, 14.7f, 5);
        value.setTypeface(
                Typeface.MONOSPACE,
                Typeface.BOLD);
        value.setGravity(
                Gravity.START | Gravity.CENTER_VERTICAL);

        cell.addView(
                value,
                lp(
                        LayoutParams.MATCH_PARENT,
                        Math.max(dp(42),
                                (int) Math.ceil(value.getPaint().getFontSpacing()))));

        return cell;
    }

    private TextView speedValueText(int color) {
        TextView view = metricValueText(" B/s", " KB/s", " MB/s", " GB/s",
                " b/s", " Kb/s", " Mb/s", " Gb/s");
        view.setTextColor(color);
        view.setTextSize(17);
        view.setGravity(
                Gravity.END | Gravity.CENTER_VERTICAL);
        view.setSingleLine(true);
        return view;
    }

    private View createLoadSection() {
        LinearLayout section = col();
        section.setPadding(dp(10), 0, dp(10), 0);

        TextView header = textView();
        header.setText(text(R.string.process_cpu_section));
        header.setTextColor(secondary);
        header.setTextSize(12);
        header.setGravity(Gravity.CENTER);

        section.addView(
                header,
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(18)));

        LinearLayout columns = row();

        LinearLayout foreground =
                createLoadColumn(
                        text(R.string.window_active),
                        true);

        LinearLayout background =
                createLoadColumn(
                        text(R.string.window_background),
                        false);

        columns.addView(
                foreground,
                lp(
                        0,
                        LayoutParams.WRAP_CONTENT,
                        1));

        View split = divider();

        LinearLayout.LayoutParams splitParams =
                lp(
                        dp(1),
                        LayoutParams.MATCH_PARENT);

        splitParams.leftMargin = dp(8);
        splitParams.rightMargin = dp(10);

        columns.addView(
                split,
                splitParams);

        columns.addView(
                background,
                lp(
                        0,
                        LayoutParams.WRAP_CONTENT,
                        1));

        /*
         * Секция живёт в WRAP-контейнере. Вес здесь
         * запрещён: weight-ребёнок WRAP-родителя без
         * скролла забирает всю оставшуюся высоту экрана
         * и обнуляет weight-соседей корня.
         */
        section.addView(
                columns,
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT));

        TextView whereHeader = textView();
        whereHeader.setText(text(R.string.load_where));
        whereHeader.setTextColor(secondary);
        whereHeader.setTextSize(12);
        whereHeader.setGravity(Gravity.CENTER);

        LinearLayout.LayoutParams whereParams =
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(26));

        whereParams.topMargin = dp(10);

        section.addView(whereHeader, whereParams);

        loadSocValue =
                addLoadRow(
                        section,
                        text(R.string.load_soc), "%");

        LinearLayout coreRow =
                row(Gravity.CENTER_VERTICAL);

        loadCoreLabel = textView();
        loadCoreLabel.setTextColor(secondary);
        loadCoreLabel.setTextSize(11);

        coreRow.addView(
                loadCoreLabel,
                lp(0, dp(22), 3));

        loadCoreValue = metricValueText("%");
        loadCoreValue.setTextColor(text);
        loadCoreValue.setTextSize(12);
        loadCoreValue.setGravity(
                Gravity.END | Gravity.CENTER_VERTICAL);

        coreRow.addView(
                loadCoreValue,
                lp(0, dp(22), 2));

        section.addView(
                coreRow,
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(22)));

        loadMainValue =
                addLoadRow(
                        section,
                        text(R.string.load_thread_main), "%");

        loadProbeValue =
                addLoadRow(
                        section,
                        text(R.string.load_thread_probes), "%");

        loadOtherValue =
                addLoadRow(
                        section,
                        text(R.string.load_thread_other), "%");

        cpuChart = new CpuChartView(owner, theme);

        LinearLayout.LayoutParams chartParams =
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(120));

        chartParams.topMargin = dp(10);

        section.addView(cpuChart, chartParams);

        /*
         * Одна строка, три равные колонки:
         * [• SoC] [• Ядро N] [ОТЧЁТ].
         */
        LinearLayout legendRow =
                row(Gravity.CENTER_VERTICAL);

        LinearLayout socCell =
                row(Gravity.CENTER);

        View socDot = new View(owner);

        GradientDrawable socDotBg =
                new GradientDrawable();

        socDotBg.setShape(GradientDrawable.OVAL);
        socDotBg.setColor(secondary);
        socDot.setBackground(socDotBg);

        socCell.addView(socDot, lp(dp(7), dp(7)));

        TextView socLabel = textView();
        socLabel.setText("SoC");
        socLabel.setTextColor(secondary);
        socLabel.setTextSize(
                TypedValue.COMPLEX_UNIT_DIP, 9);
        socLabel.setTypeface(Typeface.DEFAULT);

        LinearLayout.LayoutParams socLabelParams =
                lp(
                        LayoutParams.WRAP_CONTENT,
                        LayoutParams.WRAP_CONTENT);

        socLabelParams.leftMargin = dp(5);

        socCell.addView(socLabel, socLabelParams);

        legendRow.addView(
                socCell,
                lp(0, LayoutParams.MATCH_PARENT, 1));

        LinearLayout coreCell =
                row(Gravity.CENTER);

        View coreDot = new View(owner);

        GradientDrawable coreDotBg =
                new GradientDrawable();

        coreDotBg.setShape(GradientDrawable.OVAL);
        coreDotBg.setColor(text);
        coreDot.setBackground(coreDotBg);

        coreCell.addView(coreDot, lp(dp(7), dp(7)));

        cpuLegendCore = textView();
        cpuLegendCore.setText(
                text(R.string.load_core, 0));
        cpuLegendCore.setTextColor(text);
        cpuLegendCore.setTextSize(
                TypedValue.COMPLEX_UNIT_DIP, 9);
        cpuLegendCore.setTypeface(Typeface.DEFAULT);

        LinearLayout.LayoutParams coreLabelParams =
                lp(
                        LayoutParams.WRAP_CONTENT,
                        LayoutParams.WRAP_CONTENT);

        coreLabelParams.leftMargin = dp(5);

        coreCell.addView(
                cpuLegendCore,
                coreLabelParams);

        legendRow.addView(
                coreCell,
                lp(0, LayoutParams.MATCH_PARENT, 1));

        perfReportButton =
                headerButton(
                        text(R.string.perf_report_button));

        legendRow.addView(
                perfReportButton,
                lp(0, dp(26), 1));

        LinearLayout.LayoutParams legendRowParams =
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(30));

        legendRowParams.topMargin = dp(10);

        section.addView(
                legendRow,
                legendRowParams);

        return section;
    }

    private LinearLayout createLoadColumn(
            String titleText,
            boolean foreground) {

        LinearLayout column = col();

        TextView title = textView();
        title.setText(titleText);
        title.setTextColor(secondary);
        title.setTextSize(11);
        title.setGravity(Gravity.CENTER);

        column.addView(
                title,
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(18)));

        TextView cpu =
                addLoadRow(
                        column,
                        text(R.string.load_cpu), "%");

        TextView cycles =
                addLoadRow(
                        column,
                        text(R.string.load_cycles),
                        text(R.string.load_rate_value, 0.0).substring(1));

        TextView https =
                addLoadRow(
                        column,
                        text(R.string.load_https),
                        text(R.string.load_rate_value, 0.0).substring(1));

        TextView window =
                addLoadRow(
                        column,
                        text(R.string.load_window));

        if (foreground) {
            loadForegroundCpu = cpu;
            loadForegroundCycles = cycles;
            loadForegroundHttps = https;
            loadForegroundWindow = window;

        } else {
            loadBackgroundCpu = cpu;
            loadBackgroundCycles = cycles;
            loadBackgroundHttps = https;
            loadBackgroundWindow = window;
        }

        return column;
    }

    private TextView addLoadRow(
            LinearLayout parent,
            String labelText,
            String... suffixes) {

        LinearLayout row = row(Gravity.CENTER_VERTICAL);

        TextView label = textView();
        label.setText(labelText);
        label.setTextColor(secondary);
        label.setTextSize(11);

        TextView value = metricValueText(suffixes);
        value.setTextColor(text);
        value.setTextSize(12);
        value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);

        row.addView(
                label,
                lp(
                        0,
                        dp(22),
                        3));

        row.addView(
                value,
                lp(
                        0,
                        dp(22),
                        2));

        parent.addView(
                row,
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(22)));

        return value;
    }

    private void updateLoadValues(
            NetLoadSnapshot load,
            boolean foreground) {

        if (foreground &&
            diagCpu != null &&
            load != null) {

            int cpuPercent =
                    (int) Math.round(
                            load.cpuMsPerMinute / 600.0);

            diagCpu.setText(cpuPercent + "%");

            diagHttps.setText(
                    String.valueOf(
                            Math.round(
                                    load.pingsPerMinute)));

            diagWindow.setText(
                    Format.duration(load.windowMs));
        }

        TextView cpu =
                foreground
                        ? loadForegroundCpu
                        : loadBackgroundCpu;

        TextView cycles =
                foreground
                        ? loadForegroundCycles
                        : loadBackgroundCycles;

        TextView https =
                foreground
                        ? loadForegroundHttps
                        : loadBackgroundHttps;

        TextView window =
                foreground
                        ? loadForegroundWindow
                        : loadBackgroundWindow;

        if (cpu == null ||
            cycles == null ||
            https == null ||
            window == null) {
            return;
        }

        if (load == null ||
            load.windowMs <= 0L) {

            cpu.setText("--");
            cycles.setText("--");
            https.setText("--");
            window.setText("--");
            return;
        }

        cpu.setText(
                (int) Math.round(
                        load.cpuMsPerMinute / 600.0)
                        + "%");

        cycles.setText(
                text(
                        R.string.load_rate_value,
                        load.cyclesPerMinute));

        https.setText(
                text(
                        R.string.load_rate_value,
                        load.pingsPerMinute));

        window.setText(
                Format.duration(load.windowMs));

        if (foreground &&
            loadSocValue != null) {

            loadSocValue.setText(
                    String.format(
                            java.util.Locale.ROOT,
                            "%.1f%%",
                            load.socPercent));

            if (load.topCore >= 0) {
                loadCoreLabel.setText(
                        text(
                                R.string.load_core,
                                load.topCore));

                if (cpuLegendCore != null) {
                    cpuLegendCore.setText(
                            text(
                                    R.string.load_core,
                                    load.topCore));
                }

                loadCoreValue.setText(
                        String.format(
                                java.util.Locale.ROOT,
                                "%.0f%%",
                                load.topCorePercent));
            } else {
                loadCoreLabel.setText(
                        text(R.string.load_core, 0));
                loadCoreValue.setText("--");
            }

            loadMainValue.setText(
                    String.format(
                            java.util.Locale.ROOT,
                            "%.1f%%",
                            load.mainMsPerMinute / 600.0));

            loadProbeValue.setText(
                    String.format(
                            java.util.Locale.ROOT,
                            "%.1f%%",
                            load.probeMsPerMinute / 600.0));

            loadOtherValue.setText(
                    String.format(
                            java.util.Locale.ROOT,
                            "%.1f%%",
                            load.otherMsPerMinute / 600.0));
        }
    }

    private View createPingSection() {
        LinearLayout section = col();
        section.setPadding(dp(10), 0, dp(10), 0);

        TextView header = textView();
        header.setText(
                text(
                        R.string.latency_section));
        header.setTextColor(secondary);
        header.setTextSize(9);
        header.setGravity(
                Gravity.START | Gravity.CENTER_VERTICAL);

        LinearLayout headerRow =
                row(Gravity.CENTER_VERTICAL);

        headerRow.addView(
                header,
                lp(
                        LayoutParams.WRAP_CONTENT,
                        LayoutParams.MATCH_PARENT));

        latencyBigValue = metricValueText(responseSuffix());
        latencyBigValue.setTextSize(12);
        latencyBigValue.setTextColor(secondary);
        latencyBigValue.setSingleLine(true);
        latencyBigValue.setGravity(
                Gravity.END | Gravity.CENTER_VERTICAL);

        LinearLayout.LayoutParams bigParams =
                lp(
                        0,
                        LayoutParams.MATCH_PARENT,
                        1);

        bigParams.leftMargin = dp(10);

        headerRow.addView(
                latencyBigValue,
                bigParams);

        pingHeaderRow = headerRow;

        section.addView(
                headerRow,
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(18)));

        LinearLayout.LayoutParams graphParams =
                lp(
                        LayoutParams.MATCH_PARENT,
                        0,
                        1);

        graphParams.topMargin = dp(16);
        graphParams.bottomMargin = dp(16);

        section.addView(
                pingGraph,
                graphParams);

        LinearLayout stats =
                row(Gravity.CENTER_VERTICAL);

        pingLossValue =
                addStatCell(
                        stats,
                        text(R.string.response_no_reply),
                        danger);

        addMetricDivider(
                stats,
                dp(24));

        pingP50Value =
                addStatCell(
                        stats,
                        text(R.string.stat_p50),
                        semanticInfo,
                        responseSuffix());

        addMetricDivider(
                stats,
                dp(24));

        pingP95Value =
                addStatCell(
                        stats,
                        text(R.string.stat_p95),
                        semanticWarning,
                        responseSuffix());

        addMetricDivider(
                stats,
                dp(24));

        pingJitterValue =
                addStatCell(
                        stats,
                        text(R.string.stat_jitter),
                        secondaryAccent,
                        responseSuffix());

        LinearLayout.LayoutParams statsParams =
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(30));

        statsParams.bottomMargin = dp(8);

        section.addView(stats, statsParams);

        return section;
    }

    private TextView addStatCell(
            LinearLayout parent,
            String caption,
            int valueColor,
            String... suffixes) {

        LinearLayout cell =
                col(Gravity.CENTER_HORIZONTAL);

        TextView label = textView();
        label.setText(caption);
        label.setTextColor(secondary);
        label.setTextSize(8);
        label.setSingleLine(true);
        label.setGravity(Gravity.CENTER);

        TextView value = metricValueText(suffixes);
        value.setTextColor(valueColor);
        value.setTextSize(12);
        value.setTypeface(
                Typeface.MONOSPACE,
                Typeface.BOLD);
        value.setSingleLine(true);
        value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);

        cell.addView(
                label,
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(12)));

        cell.addView(
                value,
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(16)));

        parent.addView(
                cell,
                lp(
                        0,
                        LayoutParams.MATCH_PARENT,
                        1));

        return value;
    }

    private TextView addMetricCell(
            LinearLayout parent,
            String labelText,
            int valueColor) {

        LinearLayout cell =
                row(Gravity.CENTER_VERTICAL);

        TextView label = textView();
        label.setText(labelText);
        label.setTextColor(secondary);
        label.setTextSize(9);
        label.setSingleLine(true);
        label.setGravity(
                Gravity.START |
                Gravity.CENTER_VERTICAL);

        TextView value = metricValueText();
        value.setTextColor(valueColor);
        value.setTextSize(9);
        value.setSingleLine(true);
        value.setGravity(
                Gravity.END |
                Gravity.CENTER_VERTICAL);

        cell.addView(
                label,
                lp(
                        0,
                        LayoutParams.MATCH_PARENT,
                        1));

        cell.addView(
                value,
                lp(
                        0,
                        LayoutParams.MATCH_PARENT,
                        1));

        parent.addView(
                cell,
                lp(
                        0,
                        dp(24),
                        1));

        return value;
    }

    private void addMetricDivider(
            LinearLayout parent,
            int height) {

        View split = divider();

        LinearLayout.LayoutParams params =
                lp(
                        dp(1),
                        height);

        params.leftMargin = dp(8);
        params.rightMargin = dp(10);

        parent.addView(
                split,
                params);
    }

    private View sectionDivider() {
        View line = divider();

        LinearLayout.LayoutParams params =
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(1));

        params.topMargin = dp(3);
        params.bottomMargin = dp(3);

        line.setLayoutParams(params);
        return line;
    }

// #if DEVELOPMENT
    private TextView[] simInjectButtons;
    private LinearLayout simInjectRow;

    private static final int[] SIM_INJECT_TYPES = {
            SimulationController.INJECT_DROP,
            SimulationController.INJECT_SPIKE,
            SimulationController.INJECT_DIP,
            SimulationController.INJECT_FREEZE,
            SimulationController.INJECT_LOSS
    };

    private View createSimulationPanel() {
        LinearLayout panel = col();

        panel.setVisibility(GONE);

        simulationScenarioButton = textView();
        simulationScenarioButton.setTextSize(9);

        simulationScenarioButton.setTypeface(
                Typeface.MONOSPACE,
                Typeface.BOLD);

        simulationScenarioButton.setGravity(
                Gravity.CENTER);

        simulationScenarioButton.setSingleLine(true);

        simulationScenarioButton.setBackground(
                controlDrawable());

        simulationScenarioButton.setOnClickListener(
                this);

        panel.addView(
                simulationScenarioButton,
                lp(
                        LayoutParams.MATCH_PARENT,
                        dp(22)));

        // Ряд инъекций: виден только при идущем
        // сценарии, активное событие подсвечено.
        simInjectRow = row(Gravity.CENTER_VERTICAL);
        simInjectRow.setVisibility(GONE);

        int[] labels = {
                R.string.sim_inject_drop,
                R.string.sim_inject_spike,
                R.string.sim_inject_dip,
                R.string.sim_inject_freeze,
                R.string.sim_inject_loss
        };

        long[] durations = {
                8_000L, 8_000L, 6_000L,
                6_000L, 6_000L
        };

        simInjectButtons =
                new TextView[labels.length];

        for (int i = 0; i < labels.length; i++) {
            final int type = SIM_INJECT_TYPES[i];
            final long duration = durations[i];

            TextView button =
                    headerButton(text(labels[i]));

            button.setTextSize(
                    TypedValue.COMPLEX_UNIT_DIP,
                    8.5f);

            button.setOnClickListener(v ->
                    SimulationController.inject(
                            type,
                            android.os.SystemClock
                                    .elapsedRealtime(),
                            duration));

            LinearLayout.LayoutParams params =
                    lp(0, dp(22), 1);

            if (i > 0) {
                params.leftMargin = dp(4);
            }

            simInjectButtons[i] = button;
            simInjectRow.addView(button, params);
        }

        LinearLayout.LayoutParams rowParams =
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT);

        rowParams.topMargin = dp(5);

        panel.addView(simInjectRow, rowParams);

        return panel;
    }

    /*
     * Видимость ряда инъекций и подсветка летящего
     * события; зовётся из applyScreenState и 1 Гц.
     */
    private void refreshSimInjectRow() {
        if (simInjectRow == null ||
            simInjectButtons == null) {

            return;
        }

        boolean running =
                SimulationController.isRunning() &&
                !settingsOpen;

        simInjectRow.setVisibility(
                running ? VISIBLE : GONE);

        if (!running) {
            return;
        }

        // The last source frame owns both manual and automatic events.
        // Refreshing UI must not advance the stress schedule.
        int active =
                SimulationController.effectiveInject();

        for (int i = 0;
             i < simInjectButtons.length;
             i++) {

            simInjectButtons[i].setTextColor(
                    SIM_INJECT_TYPES[i] == active
                            ? theme.danger
                            : text);
        }
    }


    private String scenarioDisplayName(String id) {
        switch (id) {
            case "PERFECT_NETWORK":
                return text(R.string.sim_scenario_perfect_network);
            case "REAL_HOME_WIFI":
                return text(R.string.sim_scenario_real_home_wifi);
            case "CONGESTED_WIFI":
                return text(R.string.sim_scenario_congested_wifi);
            case "WEAK_SIGNAL":
                return text(R.string.sim_scenario_weak_signal);
            case "PACKET_LOSS":
                return text(R.string.sim_scenario_packet_loss);
            case "MICRO_FREEZES":
                return text(R.string.sim_scenario_micro_freezes);
            case "LONG_FREEZE":
                return text(R.string.sim_scenario_long_freeze);
            case "NETWORK_HANDOFF":
                return text(R.string.sim_scenario_network_handoff);
            case "NO_INTERNET":
                return text(R.string.sim_scenario_no_internet);
            case "IDLE_BACKGROUND":
                return text(R.string.sim_scenario_idle_background);
            case "MOBILE_FIELD_NETWORK":
                return text(R.string.sim_scenario_mobile_field_network);
            case "STRESS_COMBO":
                return text(R.string.sim_scenario_stress_combo);
            default:
                return id;
        }
    }

    /*
     * Выбор сценария симуляции — нижняя шторка на
     * общей механике: ручка, свайп по всей площади,
     * затемнение. Список с точками-индикаторами,
     * кнопки СБРОС и СТАРТ.
     */
    private void ensureSimSheet() {
        if (simSheet != null) {
            return;
        }

        simSheet = col();
        simSheet.setBackground(sheetBackground());
        simSheet.setPadding(
                dp(14), 0, dp(14), dp(14));
        simSheet.setVisibility(GONE);
        simSheet.setClickable(true);

        simSheet.addView(
                sheetGrabZone(
                        text(
                                R.string
                                        .simulation_scenario),
                        () -> simSheet),
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT));

        simSheetList = col();

        simSheet.addView(
                simSheetList,
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT));

        LinearLayout buttons =
                row(Gravity.CENTER_VERTICAL);

        TextView reset =
                headerButton(
                        text(R.string.simulation_reset));

        reset.setOnClickListener(v -> {
            SimulationController.resetScenario();
            refreshSettings();
            NetMonitor.notifySettingsChanged();
            hideSheetView(simSheet, true);
        });

        buttons.addView(
                reset,
                lp(0, dp(30), 1));

        TextView start =
                headerButton(
                        text(R.string.simulation_start));

        start.setTextColor(accent);

        start.setOnClickListener(v -> {
            SimulationController.startScenario(
                    simSheetSelected);
            refreshSettings();
            NetMonitor.notifySettingsChanged();
            hideSheetView(simSheet, true);
        });

        LinearLayout.LayoutParams startParams =
                lp(0, dp(30), 1);

        startParams.leftMargin = dp(10);

        buttons.addView(start, startParams);

        LinearLayout.LayoutParams buttonsParams =
                lp(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT);

        buttonsParams.topMargin = dp(12);

        simSheet.addView(buttons, buttonsParams);

        attachVerticalSheetDrag(
                simSheet,
                () -> simSheet,
                false);

        FrameLayout.LayoutParams sheetParams =
                new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams
                                .MATCH_PARENT,
                        FrameLayout.LayoutParams
                                .WRAP_CONTENT);

        sheetParams.gravity = Gravity.BOTTOM;

        diagSheetHost.addView(simSheet, sheetParams);
    }

    private void populateSimSheetList() {
        if (simSheetList == null) {
            return;
        }

        simSheetList.removeAllViews();

        String[] ids =
                SimulationController.scenarioNames();

        for (int i = 0; i < ids.length; i++) {
            final int index = i;

            LinearLayout rowView =
                    row(Gravity.CENTER_VERTICAL);

            rowView.setPadding(dp(6), 0, dp(6), 0);

            View dot = new View(owner);
            dot.setBackground(
                    index == simSheetSelected
                            ? vpnDotOnDrawable
                            : vpnDotOffDrawable);

            rowView.addView(dot, lp(dp(9), dp(9)));

            TextView name = textView();
            name.setText(
                    scenarioDisplayName(ids[index]));
            name.setTextColor(
                    index == simSheetSelected
                            ? text
                            : secondary);
            name.setTextSize(
                    TypedValue.COMPLEX_UNIT_DIP, 12);
            name.setTypeface(Typeface.DEFAULT);
            name.setGravity(
                    Gravity.CENTER_VERTICAL);

            LinearLayout.LayoutParams nameParams =
                    lp(0, LayoutParams.MATCH_PARENT, 1);

            nameParams.leftMargin = dp(10);

            rowView.addView(name, nameParams);

            attachVerticalSheetDrag(
                    rowView,
                    () -> simSheet,
                    () -> {
                        simSheetSelected = index;
                        populateSimSheetList();
                    });

            simSheetList.addView(
                    rowView,
                    lp(
                            LayoutParams.MATCH_PARENT,
                            dp(32)));
        }
    }

    private void showSimulationSheet() {
        if (!SimulationController.isEnabled()) {
            return;
        }

        ensureSimSheet();

        if (simSheet == null) {
            return;
        }

        simSheetSelected =
                SimulationController.scenarioIndex();

        populateSimSheetList();

        hideSheetView(diagSheet, false);
        hideSideSheet(permSheet, false);
        showSheetView(simSheet);
    }

// #endif
    private void refreshSettings() {
        if (bitsToggle != null) bitsToggle.setChecked(settings.isLargeRateBits());
        if (hudToggle != null) hudToggle.setChecked(
                settings.isHudVisible());

        if (autostartToggle != null) autostartToggle.setChecked(
                settings.isAutostartEnabled());

// #if DEVELOPMENT
        boolean simulationEnabled =
                SimulationController
                        .isEnabled();

        if (simulationToggle != null) simulationToggle.setChecked(
                simulationEnabled);

        if (simulationScenarioButton != null) {
            simulationScenarioButton.setText(
                    scenarioDisplayName(
                            SimulationController
                                    .scenarioId())

                    + (SimulationController
                            .isRunning()
                            ? "  ▶  ▼"
                            : "  ■  ▼"));

            simulationScenarioButton.setTextColor(
                    SimulationController
                            .isRunning()
                            ? accent
                            : secondary);
        }
// #endif

        if (rxToggle != null) rxToggle.setChecked(
                settings.isRxEnabled());

        if (txToggle != null) txToggle.setChecked(
                settings.isTxEnabled());

        boolean latencyEnabled =
                settings.isLatencyEnabled();

        if (latencyToggle != null) latencyToggle.setChecked(
                latencyEnabled);

        if (pingGraph != null) {
            /*
             * Тумблер «Пинг в HUD» — про HUD, график
             * задержки живёт всегда.
             */
            pingGraph.setProbeSensorsEnabled(true);
        }

        if (cpuToggle != null) {
            cpuToggle.setChecked(
                    settings.isShowCpuDiag());
        }

        boolean chartRx = settings.isChartRx();
        boolean chartTx = settings.isChartTx();
        boolean chartLatency =
                settings.isChartLatency();

        if (chartRxToggle != null) {
            chartRxToggle.setChecked(chartRx);
        }

        if (chartTxToggle != null) {
            chartTxToggle.setChecked(chartTx);
        }

        if (chartLatencyToggle != null) {
            chartLatencyToggle.setChecked(
                    chartLatency);
        }

        if (speedGraph != null) {
            speedGraph.setSeriesVisibility(
                    chartRx,
                    chartTx);
        }

        if (pingSectionView != null) {
            pingSectionView.setVisibility(
                    chartLatency ? VISIBLE : GONE);
        }

        applyScreenState();


        applySelectorState(
                themeAmoledOption,
                Themes.ID_AMOLED.equals(
                        settings.getUiThemeId()));

        applySelectorState(
                themeGraphiteOption,
                Themes.ID_DARK.equals(
                        settings.getUiThemeId()));

        applySelectorState(
                themeLightOption,
                Themes.ID_LIGHT.equals(
                        settings.getUiThemeId()));

        String lang =
                settings.getUiLanguageId();

        applySelectorState(
                langSystemOption,
                UiConfig.LANGUAGE_SYSTEM.equals(lang));

        applySelectorState(
                langRuOption,
                UiConfig.LANGUAGE_RU.equals(lang));

        applySelectorState(
                langEnOption,
                UiConfig.LANGUAGE_EN.equals(lang));

        if (fontValue != null) fontValue.setText(
                text(
                        R.string.font_size_px,
                        settings.getFontSize()));

        if (bitsToggle != null) refreshHudColors();

    }

    public void refreshPermissionState() {
        boolean granted =
                android.provider.Settings
                        .canDrawOverlays(owner);

        if (permissionSwitch != null) {
            permissionSwitch.setChecked(granted);
        }

        if (!granted && !settingsOpen) ensureWarnTab();

        /*
         * Язычок живёт только на главном экране:
         * в настройках про разрешение говорит свитч.
         */
        boolean showTab = !granted && !settingsOpen;

        if (permWarnButton != null) {
            permWarnButton.setVisibility(
                    showTab ? VISIBLE : GONE);

            if (showTab) {
                permWarnButton.bringToFront();
                startPermWarnPulse();
                permWarnButton.post(alignWarning);
            } else {
                stopPermWarnPulse();
            }
        }

        if (granted && permSheet != null) {
            hideSideSheet(permSheet, false);
        }
    }

    /*
     * Язычок у правого края: скруглён слева, фон
     * шторки, треугольник-намёк. Живёт в контент-
     * фрейме поверх, вертикально — напротив строки
     * ЗАДЕРЖКА.
     */
    private void ensureWarnTab() {
        if (permWarnButton != null) {
            return;
        }

        permWarnButton = textView();
        permWarnButton.setText("◁");
        permWarnButton.setTextSize(13);
        permWarnButton.setTextColor(text);
        permWarnButton.setGravity(Gravity.CENTER);

        GradientDrawable tabBackground =
                new GradientDrawable();

        tabBackground.setColor(theme.surface);

        float r = dp(12);

        tabBackground.setCornerRadii(
                new float[] {
                        r, r, 0, 0, 0, 0, r, r
                });

        permWarnButton.setBackground(tabBackground);
        permWarnButton.setVisibility(GONE);
        permWarnButton.setOnClickListener(
                v -> showPermissionSheet());

        FrameLayout.LayoutParams tabParams =
                new FrameLayout.LayoutParams(
                        dp(32),
                        dp(52));

        tabParams.gravity =
                Gravity.TOP | Gravity.END;

        diagSheetHost.addView(
                permWarnButton,
                tabParams);

        if (pingHeaderRow != null) {
            pingHeaderRow.addOnLayoutChangeListener(
                    (v, l, t, rr, b,
                     ol, ot, or, ob) ->
                            alignWarnTab());
        }
    }

    private void alignWarnTab() {
        if (permWarnButton == null ||
            pingHeaderRow == null ||
            diagSheetHost == null) {

            return;
        }

        int[] rowLocation = new int[2];
        int[] hostLocation = new int[2];

        pingHeaderRow.getLocationInWindow(
                rowLocation);

        diagSheetHost.getLocationInWindow(
                hostLocation);

        FrameLayout.LayoutParams params =
                (FrameLayout.LayoutParams)
                        permWarnButton
                                .getLayoutParams();

        /*
         * Треугольник язычка — по центру текста
         * ЗАДЕРЖКА: центр язычка совмещается с
         * центром строки заголовка.
         */
        int tabHeight =
                permWarnButton.getHeight() > 0
                        ? permWarnButton.getHeight()
                        : dp(52);

        int target =
                rowLocation[1] -
                hostLocation[1] +
                pingHeaderRow.getHeight() / 2 -
                tabHeight / 2;

        if (target <= 0) {
            /*
             * Строка ещё не разложена — запасная
             * позиция на две трети высоты, чтобы
             * язычок был виден в любом случае.
             */
            target =
                    (int) (diagSheetHost.getHeight()
                            * 0.62f);
        }

        if (target > 0 &&
            params.topMargin != target) {

            params.topMargin = target;
            permWarnButton.setLayoutParams(params);
        }
    }

    /*
     * Мягкая пульсация предупреждения: дыхание
     * альфой, привлекает взгляд без агрессии.
     */
    /*
     * Пульс язычка: растягивается по ширине от края
     * (pivot у правой кромки), медленно, паузы между
     * рывками случайные — живое «помоги выехать»,
     * а не отбойный молоток.
     */
    private void startPermWarnPulse() {
        if (monitoringPaused || permWarnPulseActive) {
            return;
        }

        permWarnPulseActive = true;

        moveHandler.postDelayed(
                permWarnPulseTick,
                500L);
    }

    private void runPermWarnPulseTick() {
        if (!permWarnPulseActive ||
            permWarnButton == null ||
            permWarnButton.getVisibility()
                    != VISIBLE) {

            return;
        }

        permWarnButton.setPivotX(
                permWarnButton.getWidth());

        permWarnPulse =
                ValueAnimator.ofFloat(1f, 1.32f);

        permWarnPulse.setDuration(620L);
        permWarnPulse.setRepeatCount(1);
        permWarnPulse.setRepeatMode(
                ValueAnimator.REVERSE);
        permWarnPulse.setInterpolator(
                new android.view.animation
                        .AccelerateDecelerateInterpolator());

        permWarnPulse.addUpdateListener(
                animation -> {
                    if (permWarnButton != null) {
                        permWarnButton.setScaleX(
                                (Float)
                                        animation
                                                .getAnimatedValue());
                    }
                });

        permWarnPulse.start();

        /*
         * Следующий рывок планируется по времени:
         * длительность туда-обратно плюс случайная
         * пауза. Без листенера — меньше классов,
         * старому d8 легче.
         */
        moveHandler.postDelayed(
                permWarnPulseTick,
                620L * 2 +
                1400L +
                pulseRandom.nextInt(2600));
    }

    private void stopPermWarnPulse() {
        permWarnPulseActive = false;

        moveHandler.removeCallbacks(
                permWarnPulseTick);

        if (permWarnPulse != null) {
            permWarnPulse.cancel();
            permWarnPulse = null;
        }

        if (permWarnButton != null) {
            permWarnButton.setScaleX(1f);
        }
    }



    @Override
    public void onClick(View view) {
        if (view == bitsToggle) {
            chooseLargeRateUnits(!settings.isLargeRateBits());
            return;
        }
        if (view == settingsGear) {
            openSettingsScreen();
            return;
        }

        if (view == settingsBack) {
            settingsOpen = !settingsOpen;
            if (!settingsOpen) ensureMainContent();
            settingsOpenSticky = settingsOpen;
            refreshUpdateBanner();
            applyScreenState();
            return;
        }

        if (view == perfReportButton) {
            copyPerfReport();
            return;
        }

        if (view == chartRxToggle) {
            settings.setChartRx(
                    !settings.isChartRx());
            noteSettingsChanged();
            refreshSettings();
            return;
        }

        if (view == chartTxToggle) {
            settings.setChartTx(
                    !settings.isChartTx());
            noteSettingsChanged();
            refreshSettings();
            return;
        }

        if (view == chartLatencyToggle) {
            settings.setChartLatency(
                    !settings.isChartLatency());
            noteSettingsChanged();
            refreshSettings();
            return;
        }

        if (view == cpuToggle) {
            settings.setShowCpuDiag(
                    !settings.isShowCpuDiag());
            noteSettingsChanged();

            refreshSettings();
            return;
        }

        if (view == themeAmoledOption ||
            view == themeGraphiteOption ||
            view == themeLightOption) {

            settings.setUiThemeId(
                    view == themeAmoledOption
                            ? Themes.ID_AMOLED
                            : view == themeLightOption
                                    ? Themes.ID_LIGHT
                                    : Themes.ID_DARK);

            if (host != null) {
                host.recreateUi();
            }

            return;
        }

        if (view == langSystemOption ||
            view == langRuOption ||
            view == langEnOption) {

            settings.setUiLanguageId(
                    view == langRuOption
                            ? UiConfig.LANGUAGE_RU
                            : view == langEnOption
                                    ? UiConfig.LANGUAGE_EN
                                    : UiConfig.LANGUAGE_SYSTEM);

            if (host != null) {
                host.recreateUi();
            }

            return;
        }

        if (view == hudToggle) {
            boolean visible =
                    !settings.isHudVisible();

            settings.setHudVisible(visible);
            refreshSettings();

            Intent serviceIntent =
                    new Intent(
                            owner,
                            OverlayService.class);

            if (settings.isMonitoringPaused()) return;
            if (settings.wantsForeground()) {
                notifySettingsChanged();
            } else if (visible) {
                try {
                    owner.startForegroundService(
                            serviceIntent);
                } catch (Exception e) {
                    Log.e(
                            "NetHUD",
                            "Не удалось запустить OverlayService",
                            e);
                }
            } else {
                owner.stopService(serviceIntent);
            }

            return;
        }

        if (view == autostartToggle) {
            settings.setAutostartEnabled(
                    !settings.isAutostartEnabled());
            noteSettingsChanged();

            refreshSettings();
            return;
        }

// #if DEVELOPMENT
        if (view == simulationToggle) {
            boolean enable =
                    !SimulationController
                            .isEnabled();

            SimulationController
                    .setEnabled(
                            enable);

            refreshSettings();

            NetMonitor
                    .notifySettingsChanged();

            if (enable) {
                showSimulationSheet();
            }

            return;
        }

        if (view == simulationScenarioButton) {
            showSimulationSheet();
            return;
        }
// #endif

        if (view == rxToggle) {
            settings.setRxEnabled(
                    !settings.isRxEnabled());
            noteSettingsChanged();

            refreshSettings();
            NetMonitor.notifySettingsChanged();
            notifySettingsChanged();
            return;
        }

        if (view == txToggle) {
            settings.setTxEnabled(
                    !settings.isTxEnabled());
            noteSettingsChanged();

            refreshSettings();
            NetMonitor.notifySettingsChanged();
            notifySettingsChanged();
            return;
        }

        if (view == latencyToggle) {
            settings.setLatencyEnabled(
                    !settings.isLatencyEnabled());
            noteSettingsChanged();

            refreshSettings();
            NetMonitor.notifySettingsChanged();
            notifySettingsChanged();
            return;
        }

        if (view == fontMinus) {
            changeFont(-1);
            return;
        }

        if (view == fontPlus) {
            changeFont(1);
            return;
        }

        if (view == dCenter) {
            settings.resetPosition(isLandscape());
            notifySettingsChanged();
            return;
        }

if (view == exit) {
            owner.stopService(
                    new Intent(
                            owner,
                            OverlayService.class));

            owner.finishAndRemoveTask();

            // Процесс завершается штатно через lifecycle Android.
            // killProcess() не используется.
        }
    }

    @Override
    public boolean onTouch(
            View view,
            MotionEvent event) {

        if (view != dUp &&
            view != dDown &&
            view != dLeft &&
            view != dRight) {

            return false;
        }

        switch (event.getActionMasked()) {

            case MotionEvent.ACTION_DOWN:
                heldDirection = view;
                holdMoved = false;

                beginHudMove();

                moveHandler.removeCallbacks(this);
                moveHandler.postDelayed(this, 250);

                return true;

            case MotionEvent.ACTION_UP:
                moveHandler.removeCallbacks(this);

                if (heldDirection == view &&
                    !holdMoved) {

                    moveDirection(view, 2);
                }

                finishHudMove();
                heldDirection = null;
                return true;

            case MotionEvent.ACTION_CANCEL:
                moveHandler.removeCallbacks(this);
                finishHudMove();
                heldDirection = null;
                return true;

            default:
                return true;
        }
    }

    @Override
    public void run() {
        View direction = heldDirection;

        if (direction == null) {
            return;
        }

        holdMoved = true;

        /*
         * Было 2 px каждые 25 мс = 80 px/s.
         * На 20 Гц шаг 4 px сохраняет ту же скорость.
         */
        moveDirection(direction, 4);

        moveHandler.postDelayed(
                this,
                50);
    }

    private void moveDirection(
            View view,
            int step) {

        if (view == dUp) {
            moveHud(0, -step);

        } else if (view == dDown) {
            moveHud(0, step);

        } else if (view == dLeft) {
            moveHud(-step, 0);

        } else if (view == dRight) {
            moveHud(step, 0);
        }
    }

    private void changeFont(float delta) {
        float value =
                settings.getFontSize() + delta;

        value = Math.max(
                12,
                Math.min(96, value));

        settings.setFontSize(value);

        refreshSettings();
        notifySettingsChanged();
    }

    private void beginHudMove() {
        hudMoveLandscape = isLandscape();
        hudMoveX = settings.getX(hudMoveLandscape);
        hudMoveY = settings.getY(hudMoveLandscape);
        hudMoveDirty = false;
        hudMoveActive = true;
    }

    private void finishHudMove() {
        if (!hudMoveActive) {
            return;
        }

        if (hudMoveDirty) {
            settings.setPosition(
                    hudMoveLandscape,
                    hudMoveX,
                    hudMoveY);
        }

        hudMoveActive = false;
        hudMoveDirty = false;
    }

    private void moveHud(int dx, int dy) {
        if (!hudMoveActive) {
            beginHudMove();
        }

        hudMoveX += dx;
        hudMoveY += dy;
        hudMoveDirty = true;

        sendHudPosition(
                hudMoveX,
                hudMoveY);
    }

    private void sendHudPosition(
            int x,
            int y) {

        if (settings.isMonitoringPaused()) return;
        Intent intent =
                new Intent(
                        owner,
                        OverlayService.class);

        intent.setAction(
                OverlayService.ACTION_SET_POSITION);

        intent.putExtra(
                OverlayService.EXTRA_POSITION_X,
                x);

        intent.putExtra(
                OverlayService.EXTRA_POSITION_Y,
                y);

        try {
            owner.startService(intent);
        } catch (Exception e) {
            Log.e(
                    "NetHUD",
                    "Не удалось переместить HUD",
                    e);
        }
    }

    private boolean isLandscape() {
        return getResources()
                .getConfiguration()
                .orientation
                == Configuration.ORIENTATION_LANDSCAPE;
    }

    private void notifySettingsChanged() {
        if (settings.isMonitoringPaused()) return;
        Intent intent =
                new Intent(
                        owner,
                        OverlayService.class);

        intent.setAction(OverlayService.ACTION_REFRESH_SETTINGS);

        try {
            owner.startService(intent);
        } catch (Exception e) {
            Log.e(
                    "NetHUD",
                    "Не удалось обновить настройки HUD",
                    e);
        }
    }

    private void chooseLargeRateUnits(boolean bits) {
        settings.setLargeRateBits(bits);
        noteSettingsChanged();
        refreshSettings();
        updateLargeRates(perfNet != null ? perfNet : NetSnapshot.EMPTY);
        if (settings.isHudVisible()) notifySettingsChanged();
    }

    private void updateLargeRates(NetSnapshot net) {
        boolean bits = settings.isLargeRateBits();
        if (rateRx != null) rateRx.setText(Format.largeRate(net.physicalRxRate, bits));
        if (rateTx != null) rateTx.setText(Format.largeRate(net.physicalTxRate, bits));
    }

    public void updateDashboard(
            NetSnapshot snapshot,
            NetLoadSnapshot foregroundLoad,
            NetLoadSnapshot backgroundLoad) {

        NetSnapshot net =
                snapshot != null
                        ? snapshot
                        : NetSnapshot.EMPTY;

        /*
         * Захват для отчёта: последний сетевой
         * снапшот и окна нагрузки, включая последние
         * зрелые (>=10 c) — их отчёт предпочитает
         * свежесозданным после resume.
         */
        perfNet = net;


        if (foregroundLoad != null) {
            perfForeground = foregroundLoad;

            if (foregroundLoad.windowMs >= 10_000L) {
                perfForegroundMature = foregroundLoad;
            }
        }

        if (backgroundLoad != null) {
            perfBackground = backgroundLoad;

            if (backgroundLoad.windowMs >= 10_000L) {
                perfBackgroundMature = backgroundLoad;
            }
        }

        if (dashboardPage == null || (settingsOpen && !settingsDragging)) return;

// #if DEVELOPMENT
        refreshSimInjectRow();
// #endif

        updateNetworkStatus(
                networkText(net),
                net.physicalTransport >= 0,
                net.vpnOn);

        updateLoadValues(
                foregroundLoad,
                true);

        updateLoadValues(
                backgroundLoad,
                false);

        updateLargeRates(net);

        if (speedDropValue != null) {
            speedDropValue.setText(
                    plainCount(
                            net.dropEpisodes));
        }

        if (speedFreezeValue != null) {
            speedFreezeValue.setText(
                    plainCount(
                            net.freezeEpisodes));
        }

        if (pingNowValue != null) {
            pingNowValue.setText(
                    responseText(
                            net.responseNow));

            int zoneColor =
                    latencyZoneColor(
                            net.responseNow,
                            net.responseP50);

            pingNowValue.setTextColor(zoneColor);

            if (latencyBigValue != null) {
                latencyBigValue.setText(
                        responseText(net.responseNow));
            }

            if (latencyWarnIcon != null) {
                boolean alarmed =
                        net.responseNow ==
                                NetSnapshot.RESPONSE_LOSS ||
                        (net.responseNow >= 0 &&
                         net.responseP50 > 0 &&
                         net.responseNow >
                                 net.responseP50 * 1.25);

                latencyWarnIcon.setColorFilter(
                        alarmed
                                ? zoneColor
                                : semanticInfo,
                        PorterDuff.Mode.SRC_IN);
            }
        }

        if (verdictValue != null) {
            verdictValue.setText(
                    verdictText(net.quality));

            if (verdictSubstatus != null) {
                verdictSubstatus.setText(
                        channelSubstatus(net));
            }

            verdictValue.setTextColor(
                    verdictColor(net.quality));
        }

        if (verdictReason != null) {
            verdictReason.setText(
                    reasonText(net.qualityReason));
        }

        if (pingP50Value != null) {
            pingP50Value.setText(
                    responseText(net.responseP50));
        }

        if (pingP95Value != null) {
            pingP95Value.setText(
                    responseText(net.responseP95));
        }

        if (pingJitterValue != null) {
            pingJitterValue.setText(
                    responseText(net.responseJitter));
        }

        if (pingLossValue != null) {
            pingLossValue.setText(
                    plainCount(
                            net.lossEpisodes));
        }
    }

    /*
     * Подстатус направления: техжаргон единый для
     * локалей, offline — приоритетом при обрыве.
     */
    private String channelSubstatus(NetSnapshot net) {
        if (net.quality ==
                QualityClassifier.UNKNOWN) {

            return "—";
        }

        if (net.internetOff) {
            return "offline";
        }

        switch (net.channelState) {
            case ChannelStateClassifier.DOWNLOAD:
                return "download";
            case ChannelStateClassifier.UPLOAD:
                return "upload";
            case ChannelStateClassifier
                    .BIDIRECTIONAL:
                return "bidirect";
            case ChannelStateClassifier.NO_INTERNET:
                return "offline";
            default:
                return "idle";
        }
    }

    private String verdictText(int quality) {
        return text(verdictStringId(quality));
    }

    private int verdictColor(int quality) {
        switch (quality) {
            case QualityClassifier.OK:
                return semanticOk;
            case QualityClassifier.WARNING:
                return semanticWarning;
            case QualityClassifier.FREEZE:
                return danger;
            case QualityClassifier.ERROR:
                return semanticWarning;
            default:
                return secondary;
        }
    }

    private String reasonText(int reason) {
        return text(reasonStringId(reason));
    }

    /*
     * Зона текущей задержки — те же границы, что у линии
     * графика: до +25% Среднего синяя, до +75% жёлтая,
     * выше красная.
     */
    private int latencyZoneColor(
            long value,
            long median) {

        if (value == NetSnapshot.RESPONSE_LOSS) {
            return danger;
        }

        if (value < 0 || median <= 0) {
            return semanticInfo;
        }

        if (value <= median * 1.25) {
            return semanticInfo;
        }

        if (value <= median * 1.75) {
            return semanticWarning;
        }

        return danger;
    }

    private String networkText(
            NetSnapshot net) {

        String label;

        if (net.physicalTransport ==
                NetworkCapabilities.TRANSPORT_CELLULAR) {

            label =
                    text(
                            R.string.network_mobile);

            if (net.operatorName != null &&
                !net.operatorName.trim().isEmpty() &&
                !net.operatorName.equals("unknown")) {

                return label
                        + " — "
                        + net.operatorName;
            }

            return label;
        }

        if (net.physicalTransport ==
                NetworkCapabilities.TRANSPORT_WIFI) {

            return text(
                    R.string.network_wifi);
        }

        if (net.physicalTransport ==
                NetworkCapabilities.TRANSPORT_ETHERNET) {

            return text(
                    R.string.network_ethernet);
        }

        if (net.physicalTransport ==
                NetworkCapabilities.TRANSPORT_USB) {

            return text(
                    R.string.network_usb);
        }

        return text(
                R.string.network_none);
    }

    private String responseText(
            long value) {

        if (value == NetSnapshot.RESPONSE_UNKNOWN) {
            return "--";
        }

        if (value == NetSnapshot.RESPONSE_LOSS) {
            return text(
                    R.string.response_loss);
        }

        return text(
                R.string.response_ms,
                value);
    }

    private String plainCount(long count) {
        return count < 0L
                ? "--"
                : String.valueOf(count);
    }


    public void updateGraphs(
            NetHistorySnapshot history) {
        if (dashboardPage == null || (settingsOpen && !settingsDragging)) {
            pendingHistory = history;
            return;
        }

        if (speedGraph != null) {
            speedGraph.setHistory(history);
        }

        if (pingGraph != null) {
            pingGraph.setHistory(history);
        }
    }

    private void place(
            FrameLayout root,
            View view,
            int x,
            int y,
            int width,
            int height) {

        FrameLayout.LayoutParams params =
                new FrameLayout.LayoutParams(
                        width,
                        height);

        params.leftMargin = x;
        params.topMargin = y;

        root.addView(view, params);
    }

    private GradientDrawable statusDotDrawable(
            int color) {

        GradientDrawable drawable =
                new GradientDrawable();

        drawable.setShape(
                GradientDrawable.OVAL);

        drawable.setColor(color);

        return drawable;
    }

    private GradientDrawable controlDrawable() {
        GradientDrawable drawable =
                new GradientDrawable();

        drawable.setColor(
                Color.TRANSPARENT);

        drawable.setCornerRadius(
                dp(6));

        drawable.setStroke(
                dp(1),
                theme.controlBorder);

        return drawable;
    }

    private GradientDrawable roundDrawable(
            int color,
            int radiusDp) {

        GradientDrawable drawable =
                new GradientDrawable();

        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));

        return drawable;
    }

    public void onHostPause() {
        stopPermWarnPulse();
    }

    /*
     * Отчёт замера в буфер обмена: пользователь
     * вставляет его в чат — без ADB и logcat.
     */
    /*
     * Человекочитаемый отчёт (Markdown) в буфер:
     * сводка людям, посекундные ряды — тех-блоком
     * в конце. Локализуется строками приложения.
     */
    private String latencyText(long value) {
        return value == NetSnapshot.RESPONSE_LOSS ||
                value < 0
                        ? "—"
                        : String.valueOf(value);
    }

    private String pct(double value) {
        return String.format(
                java.util.Locale.ROOT,
                "%.1f%%",
                value);
    }

    private int verdictStringId(int quality) {
        switch (quality) {
            case QualityClassifier.OK:
                return R.string.verdict_ok;
            case QualityClassifier.WARNING:
                return R.string.verdict_warning;
            case QualityClassifier.FREEZE:
                return R.string.verdict_freeze;
            case QualityClassifier.ERROR:
                return R.string.verdict_error;
            default:
                return R.string.verdict_unknown;
        }
    }

    private int reasonStringId(int reason) {
        switch (reason) {
            case QualityClassifier.REASON_NO_NET:
                return R.string.reason_no_net;
            case QualityClassifier.REASON_RATE_FREEZE:
                return R.string.reason_rate_freeze;
            case QualityClassifier.REASON_PROBES_LOST:
                return R.string.reason_probes_lost;
            case QualityClassifier.REASON_RATE_UNSTABLE:
                return R.string.reason_rate_unstable;
            case QualityClassifier.REASON_PROBE_LOST:
                return R.string.reason_probe_lost;
            case QualityClassifier.REASON_SLOW:
                return R.string.reason_slow;
            case QualityClassifier.REASON_NO_DATA:
                return R.string.reason_no_data;
            default:
                return R.string.reason_ok;
        }
    }

    private NetLoadSnapshot pickWindow(
            NetLoadSnapshot current,
            NetLoadSnapshot mature) {

        if (current != null &&
            current.windowMs >= 10_000L) {

            return current;
        }

        if (mature != null &&
            mature.windowMs > 0L) {

            return mature;
        }

        return current;
    }

    private void appendLoadRow(
            StringBuilder report,
            String label,
            NetLoadSnapshot load) {

        report.append("| ").append(label);

        if (load == null || load.windowMs <= 0L) {
            report.append(" | ")
                    .append(text(R.string.rep_nodata))
                    .append(" | | | |\n");
            return;
        }

        report.append(" | ")
                .append(
                        pct(load.cpuMsPerMinute
                                / 600.0))
                .append(" | ")
                .append(
                        Math.round(
                                load.cyclesPerMinute))
                .append(text(R.string.rep_per_min))
                .append(" | ")
                .append(
                        Math.round(
                                load.pingsPerMinute))
                .append(text(R.string.rep_per_min))
                .append(" | ")
                .append(
                        Format.duration(load.windowMs))
                .append(" |\n");
    }

    private void copyPerfReport() {
        StringBuilder report =
                new StringBuilder(2048);

        String stamp =
                new java.text.SimpleDateFormat(
                        "dd.MM.yyyy HH:mm",
                        java.util.Locale.getDefault())
                        .format(new java.util.Date());

        boolean granted =
                android.provider.Settings
                        .canDrawOverlays(owner);

        report.append("# ")
                .append(text(R.string.rep_title))
                .append('\n')
                .append(stamp)
                .append(" · ")
                .append(
                        text(
                                isDiagSheetOpen()
                                        ? R.string
                                                .rep_sheet_open
                                        : R.string
                                                .rep_sheet_closed))
                .append(" · ")
                .append(
                        text(
                                granted
                                        ? R.string
                                                .rep_perm_on
                                        : R.string
                                                .rep_perm_off))
                .append("\n\n");

        // ---------- Ресурсы ----------

        report.append("## ")
                .append(text(R.string.rep_resources))
                .append('\n');

        report.append("| ")
                .append(text(R.string.rep_col_window))
                .append(" | CPU | ")
                .append(text(R.string.rep_col_cycles))
                .append(" | ")
                .append(text(R.string.rep_col_probes))
                .append(" | ")
                .append(text(R.string.rep_col_time))
                .append(" |\n|---|---|---|---|---|\n");

        NetLoadSnapshot fgPick =
                pickWindow(
                        perfForeground,
                        perfForegroundMature);

        NetLoadSnapshot bgPick =
                pickWindow(
                        perfBackground,
                        perfBackgroundMature);

        appendLoadRow(
                report,
                text(R.string.rep_row_open),
                fgPick);

        appendLoadRow(
                report,
                text(R.string.rep_row_min),
                bgPick);

        boolean anyFresh =
                (fgPick != null &&
                 fgPick.windowMs > 0L &&
                 fgPick.windowMs < 10_000L) ||
                (bgPick != null &&
                 bgPick.windowMs > 0L &&
                 bgPick.windowMs < 10_000L);

        if (anyFresh) {
            report.append(
                    text(R.string.rep_fresh))
                    .append('\n');
        }

        report.append('\n');

        NetLoadSnapshot where =
                fgPick != null &&
                fgPick.windowMs > 0L
                        ? fgPick
                        : bgPick;

        if (where != null &&
            where.windowMs > 0L) {

            report.append(
                    String.format(
                            java.util.Locale
                                    .getDefault(),
                            text(
                                    R.string
                                            .rep_where_line),
                            pct(where.mainMsPerMinute
                                    / 600.0),
                            pct(where.probeMsPerMinute
                                    / 600.0),
                            pct(where.otherMsPerMinute
                                    / 600.0),
                            pct(where.socPercent),
                            where.topCore,
                            pct(where.topCorePercent)))
                    .append("\n\n");
        }

        if (bgPick != null &&
            bgPick.windowMs >= 10_000L) {

            double bgCpu =
                    bgPick.cpuMsPerMinute / 600.0;

            report.append(
                    String.format(
                            java.util.Locale
                                    .getDefault(),
                            text(
                                    bgCpu <= 3.0
                                            ? R.string
                                                    .rep_budget_ok
                                            : R.string
                                                    .rep_budget_fail),
                            pct(bgCpu)))
                    .append("\n\n");
        } else {
            report.append(
                    text(
                            R.string
                                    .rep_budget_nodata))
                    .append("\n\n");
        }

        // ---------- Сеть ----------

        NetSnapshot net = perfNet;

        if (net != null) {
            report.append("## ")
                    .append(text(R.string.rep_net))
                    .append('\n');

            report.append(
                    String.format(
                            java.util.Locale
                                    .getDefault(),
                            text(
                                    R.string
                                            .rep_net_verdict),
                            text(
                                    verdictStringId(
                                            net.quality)),
                            text(
                                    reasonStringId(
                                            net.qualityReason))))
                    .append('\n');

            report.append(
                    String.format(
                            java.util.Locale
                                    .getDefault(),
                            text(
                                    R.string
                                            .rep_net_latency),
                            latencyText(
                                    net.responseNow),
                            latencyText(
                                    net.responseP50),
                            latencyText(
                                    net.responseP95),
                            latencyText(
                                    net.responseJitter)))
                    .append('\n');

            report.append(
                    String.format(
                            java.util.Locale
                                    .getDefault(),
                            text(
                                    R.string
                                            .rep_net_events),
                            Math.max(
                                    0L,
                                    net.dropEpisodes),
                            Math.max(
                                    0L,
                                    net.freezeEpisodes),
                            (long) net.lossEpisodes,
                            (long) net
                                    .noNetworkEpisodes))
                    .append("\n\n");
        }

        // ---------- Минута по сегментам ----------

        int n = 0;

        if (perfMonitor != null) {
            n =
                    perfMonitor.copyCpuRing(
                            cpuChartTimes,
                            cpuChartSoc,
                            cpuChartCore,
                            cpuChartState);
        }

        if (n > 0) {
            report.append("## ")
                    .append(
                            text(R.string.rep_minute))
                    .append('\n');

            int cores =
                    Math.max(
                            1,
                            Runtime.getRuntime()
                                    .availableProcessors());

            byte[] order = { 2, 0, 1 };

            int[] labels = {
                    R.string.rep_seg_b,
                    R.string.rep_seg_c,
                    R.string.rep_seg_o
            };

            for (int k = 0; k < order.length; k++) {
                byte state = order[k];

                int count = 0;
                double sum = 0;
                double peak = 0;

                for (int i = 0; i < n; i++) {
                    if (cpuChartState[i] != state) {
                        continue;
                    }

                    double total =
                            cpuChartSoc[i] * cores;

                    count++;
                    sum += total;

                    if (total > peak) {
                        peak = total;
                    }
                }

                if (count == 0) {
                    continue;
                }

                report.append(
                        String.format(
                                java.util.Locale
                                        .getDefault(),
                                text(
                                        R.string
                                                .rep_seg_line),
                                text(labels[k]),
                                count,
                                pct(sum / count),
                                pct(peak)))
                        .append('\n');
            }

            report.append('\n');

            // ---------- Технические ряды ----------

            report.append("## ")
                    .append(text(R.string.rep_raw))
                    .append("\n```\n");

            report.append("state/s: ");

            for (int i = 0; i < n; i++) {
                byte state = cpuChartState[i];

                report.append(
                        state == 2
                                ? 'b'
                                : state == 1
                                        ? 'o'
                                        : 'c');
            }

            report.append('\n');
            report.append("core%/s: ");

            for (int i = 0; i < n; i++) {
                if (i > 0) {
                    report.append(' ');
                }

                report.append(
                        Math.round(
                                cpuChartCore[i]));
            }

            report.append('\n');
            report.append("soc%/s: ");

            for (int i = 0; i < n; i++) {
                if (i > 0) {
                    report.append(' ');
                }

                report.append(
                        String.format(
                                java.util.Locale.ROOT,
                                "%.1f",
                                cpuChartSoc[i]));
            }

            report.append("\n```\n");
        }

        ClipboardManager clipboard =
                (ClipboardManager)
                        owner.getSystemService(
                                Context.CLIPBOARD_SERVICE);

        if (clipboard != null) {
            clipboard.setPrimaryClip(
                    ClipData.newPlainText(
                            "netHUD report",
                            report.toString()));

            Toast.makeText(
                    owner,
                    text(R.string.perf_report_copied),
                    Toast.LENGTH_SHORT)
                    .show();
        }
    }


    public boolean isDiagSheetOpen() {
        return diagSheet != null &&
                diagSheet.getVisibility() == VISIBLE;
    }

    public void updateCpuChart(NetMonitor monitor) {
        perfMonitor = monitor;

        if (monitor != null) {
            monitor.setSheetOpenForPerf(
                    isDiagSheetOpen());
        }

        if (cpuChart == null ||
            monitor == null ||
            diagSheet == null ||
            diagSheet.getVisibility() != VISIBLE) {

            return;
        }

        int n =
                monitor.copyCpuRing(
                        cpuChartTimes,
                        cpuChartSoc,
                        cpuChartCore,
                        cpuChartState);

        cpuChart.setData(
                cpuChartTimes,
                cpuChartSoc,
                cpuChartCore,
                n);
    }

    public void onHostResume() {
        refreshPermissionState();
    }

    @Override
    protected void onDetachedFromWindow() {
        moveHandler.removeCallbacksAndMessages(null);

        settingsScroll.animate().cancel();
        cancelPanelWork(permWarnButton, alignWarning);
        cancelPanelWork(diagSheet, slideInDiagnostics);
        cancelPanelWork(permSheet, slideInPermission);
// #if DEVELOPMENT
        cancelPanelWork(simSheet, slideInSimulation);
// #endif
        diagSheetScrim.animate().cancel();
        if (savedDot != null) {
            savedDot.animate().cancel();
        }
        perfMonitor = null;
        heldDirection = null;
        stopPermWarnPulse();
        super.onDetachedFromWindow();
    }

    private void cancelPanelWork(View panel, Runnable callback) {
        if (panel != null) {
            panel.removeCallbacks(callback);
            panel.animate().cancel();
        }
    }

    private String text(
            int resourceId) {

        return uiContext.getString(
                resourceId);
    }

    private String text(
            int resourceId,
            Object... args) {

        return uiContext.getString(
                resourceId,
                args);
    }

    private int dp(int value) {
        return Math.round(
                value
                        * getResources()
                                .getDisplayMetrics()
                                .density);
    }
}
