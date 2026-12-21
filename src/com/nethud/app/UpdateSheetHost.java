package com.nethud.app;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.text.Layout;
import android.text.StaticLayout;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;

/** Shared, non-scrolling update sheet for both product variants. */
final class UpdateSheetHost {
    final Activity activity;
    final AppTheme theme;
    final boolean ru;
    final FrameLayout root;
    final LinearLayout sheet;
    final LinearLayout content;
    final LinearLayout actions;
    private final TextView heading;
    private final LinearLayout headingRow;
    private final TextView message;
    private final int pad;
    private Runnable onSizeChanged;

    private final class SheetPanel extends LinearLayout {
        private final PanelGesture gesture = new PanelGesture(
                Math.max(ViewConfiguration.get(getContext()).getScaledTouchSlop(), dp(24)), 1, false);

        SheetPanel(Activity owner) { super(owner); }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    gesture.down(event.getRawX(), event.getRawY());
                    return false;
                case MotionEvent.ACTION_MOVE:
                    return gesture.move(event.getRawX(), event.getRawY());
                case MotionEvent.ACTION_POINTER_DOWN:
                    gesture.cancel();
                    return true;
                default:
                    return gesture.claimed();
            }
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: return true;
                case MotionEvent.ACTION_MOVE:
                    gesture.move(event.getRawX(), event.getRawY());
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                case MotionEvent.ACTION_CANCEL:
                    gesture.cancel();
                    return true;
                case MotionEvent.ACTION_UP:
                    if (gesture.finish(event.getRawX(), event.getRawY(), getWidth())
                            == PanelGesture.Result.VERTICAL) activity.finish();
                    return true;
                default: return true;
            }
        }
    }

    UpdateSheetHost(Activity activity) {
        this.activity = activity;
        theme = UpdateAppearance.theme(activity);
        ru = UpdateAppearance.russian(activity);
        pad = dp(16);
        root = new FrameLayout(activity);
        root.setBackgroundColor(0x99000000);
        root.setOnClickListener(v -> activity.finish());
        sheet = new SheetPanel(activity);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(pad, dp(8), pad, pad);
        GradientDrawable background = new GradientDrawable();
        background.setColor(theme.surface);
        background.setCornerRadii(new float[]{dp(18),dp(18),dp(18),dp(18),0,0,0,0});
        sheet.setBackground(background);
        sheet.setOnClickListener(v -> { });
        FrameLayout.LayoutParams placement = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        placement.leftMargin = dp(8);
        placement.rightMargin = dp(8);
        root.addView(sheet, placement);
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            FrameLayout.LayoutParams p = (FrameLayout.LayoutParams)sheet.getLayoutParams();
            int desired = Math.min(r-l-dp(16), dp(560));
            if (p.width != desired && desired > 0) { p.width = desired; sheet.setLayoutParams(p); }
            if ((r-l != or-ol || b-t != ob-ot) && onSizeChanged != null)
                root.post(onSizeChanged);
        });
        View handle = new View(activity);
        GradientDrawable grip = new GradientDrawable();
        grip.setColor(theme.textSecondary);
        grip.setCornerRadius(dp(3));
        handle.setBackground(grip);
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(dp(42), dp(4));
        handleParams.gravity = Gravity.CENTER_HORIZONTAL;
        handleParams.bottomMargin = dp(10);
        sheet.addView(handle, handleParams);
        headingRow = new LinearLayout(activity);
        headingRow.setOrientation(LinearLayout.HORIZONTAL);
        headingRow.setGravity(Gravity.CENTER_VERTICAL);
        sheet.addView(headingRow, new LinearLayout.LayoutParams(-1, -2));
        heading = new TextView(activity);
        heading.setTextColor(theme.textPrimary);
        heading.setTextSize(18);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setMinHeight(dp(32));
        headingRow.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        TextView close = new TextView(activity);
        close.setText("×");
        close.setTextSize(24);
        close.setTextColor(theme.textPrimary);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription(tr("Close updates", "Закрыть обновления"));
        close.setOnClickListener(v -> activity.finish());
        headingRow.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        sheet.addView(content, new LinearLayout.LayoutParams(-1, -2));
        message = new TextView(activity);
        message.setTextColor(theme.textPrimary);
        message.setTextSize(14);
        message.setPadding(0, dp(6), 0, dp(6));
        content.addView(message, new LinearLayout.LayoutParams(-1, -2));
        actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        sheet.addView(actions, new LinearLayout.LayoutParams(-1, -2));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int bottom = pad + insets.getSystemWindowInsetBottom();
            if (sheet.getPaddingBottom() != bottom) {
                sheet.setPadding(pad, dp(8), pad, bottom);
                if (onSizeChanged != null) root.post(onSizeChanged);
            }
            return insets;
        });
        activity.setContentView(root);
        sheet.setTranslationY(dp(500));
        sheet.post(() -> sheet.animate().translationY(0).setDuration(180).start());
    }

    int dp(int value) { return Math.round(value * activity.getResources().getDisplayMetrics().density); }
    void setOnSizeChanged(Runnable callback) { onSizeChanged = callback; }
    String tr(String en, String russian) { return ru ? russian : en; }
    void show(String title, String text) {
        heading.setText(title);
        message.setText(text);
        for (int i = content.getChildCount() - 1; i > 0; i--) content.removeViewAt(i);
        actions.removeAllViews();
    }
    Button action(String en, String russian, Runnable callback) {
        Button button = new Button(activity);
        button.setAllCaps(false);
        button.setText(tr(en,russian));
        button.setTextColor(theme.textPrimary);
        button.setMinHeight(dp(48));
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(theme.background));
        button.setOnClickListener(v -> callback.run());
        actions.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        return button;
    }
    void add(View view) { content.addView(view, new LinearLayout.LayoutParams(-1,-2)); }
    TextView label(String value) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextColor(theme.textSecondary);
        view.setTextSize(13);
        return view;
    }
    ArrayList<String> notePages(String notes) {
        ArrayList<String> pages = new ArrayList<>();
        if (notes.isEmpty()) { pages.add("—"); return pages; }
        int width = Math.max(dp(80), message.getWidth());
        int available = SheetPagePlan.textBudget(root.getHeight(), sheet.getPaddingTop(),
                sheet.getPaddingBottom(), dp(14), headingRow.getHeight(), actions.getHeight(),
                message.getPaddingTop() + message.getPaddingBottom(),
                dp(48), dp(96), dp(96), dp(12));
        StaticLayout layout = StaticLayout.Builder.obtain(notes, 0, notes.length(), message.getPaint(), width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(true).build();
        int[] tops = new int[layout.getLineCount()], bottoms = new int[layout.getLineCount()];
        for (int line = 0; line < tops.length; line++) {
            tops[line] = layout.getLineTop(line);
            bottoms[line] = layout.getLineBottom(line);
        }
        for (int[] range : TextPagePlan.pack(tops, bottoms, available)) {
            int from = layout.getLineStart(range[0]);
            int to = layout.getLineEnd(range[1] - 1);
            pages.add(notes.substring(from, to));
        }
        return pages;
    }
}
