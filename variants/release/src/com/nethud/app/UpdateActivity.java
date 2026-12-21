package com.nethud.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;

public final class UpdateActivity extends Activity {
    private UpdateSheetHost sheet;
    private int page, notePage;
    private final UpdateCore.Listener listener = state -> render();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        page = state == null ? 0 : state.getInt("page", 0);
        notePage = state == null ? 0 : state.getInt("note_page", 0);
        sheet = new UpdateSheetHost(this);
        sheet.setOnSizeChanged(() -> { if (!isFinishing() && !isDestroyed()) render(); });
        UpdateCore.listen(listener);
        render();
        UpdateCore.reconcile(this);
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("page", page); state.putInt("note_page", notePage);
        super.onSaveInstanceState(state);
    }
    @Override protected void onResume() {
        super.onResume();
        UpdateCore.reconcile(this);
        UpdateCore.resumePermission(this);
        UpdateCore.startup(this);
        render();
    }
    @Override protected void onDestroy() { UpdateCore.unlisten(listener); super.onDestroy(); }
    @Override public void onBackPressed() {
        if (page != 0) { page = 0; render(); } else super.onBackPressed();
    }

    private void render() {
        if (sheet == null) return;
        if (page == 1) { details(); return; }
        if (page == 2) { notes(); return; }
        if (page == 3) { automatic(); return; }
        android.content.SharedPreferences prefs = UpdateCore.prefs(this);
        String state = prefs.getString("state", "idle");
        String available = prefs.getString("available", "");
        String summary = sheet.tr("Current: ", "Текущая: ") + UpdateCore.installedVersion(this)
                + "\n" + sheet.tr("Available: ", "Доступная: ") + (available.isEmpty() ? "—" : available)
                + "\n" + UpdateAppearance.status(sheet.ru, state)
                + ("downloading".equals(state) ? " " + prefs.getInt("progress", 0) + "%" : "");
        sheet.show(sheet.tr("Updates", "Обновления"), summary);
        LinearLayout links = new LinearLayout(this);
        links.setOrientation(LinearLayout.HORIZONTAL);
        TextView more = sheet.label(sheet.tr("Details ›", "Детали ›"));
        more.setPadding(0, sheet.dp(8), sheet.dp(6), sheet.dp(8));
        more.setOnClickListener(v -> { page = 1; render(); });
        links.addView(more, new LinearLayout.LayoutParams(0, -2, 1));
        if (!prefs.getString("notes", "").isEmpty()) {
            TextView notes = sheet.label(sheet.tr("Notes ›", "Новое ›"));
            notes.setContentDescription(sheet.tr("What's new", "Что нового"));
            notes.setPadding(sheet.dp(6), sheet.dp(8), 0, sheet.dp(8));
            notes.setOnClickListener(v -> { page = 2; notePage = 0; sheet.root.post(this::render); });
            links.addView(notes, new LinearLayout.LayoutParams(0, -2, 1));
        }
        sheet.add(links);
        switch (UpdateActionPlan.release(state, !available.isEmpty(), "idle".equals(UpdateCore.operation()))) {
            case CANCEL: sheet.action("Cancel", "Отменить", () -> { UpdateCore.cancel(); render(); }); break;
            case INSTALL: sheet.action("Install", "Установить", this::confirmInstall); break;
            case DOWNLOAD: sheet.action("Download", "Скачать", () -> { UpdateCore.download(this); render(); }); break;
            case CHECK: sheet.action("Check", "Проверить", () -> { UpdateCore.check(this, true); render(); }); break;
            default: break;
        }
    }
    private void details() {
        android.content.SharedPreferences prefs = UpdateCore.prefs(this);
        long time = prefs.getLong("last", 0), size = prefs.getLong("size", 0);
        String available = prefs.getString("available", "");
        sheet.show(sheet.tr("Update details", "Об обновлении"),
                sheet.tr("Size: ", "Размер: ") + (available.isEmpty() || size <= 0 ? "—" : size / 1024 + " KiB")
                + "\n" + sheet.tr("Last check: ", "Последняя проверка: ")
                + (time == 0 ? "—" : DateFormat.getDateTimeInstance().format(new Date(time))));
        UpdateActionPlan.Action primary = UpdateActionPlan.release(
                prefs.getString("state", "idle"), !available.isEmpty(), "idle".equals(UpdateCore.operation()));
        if (primary != UpdateActionPlan.Action.NONE && primary != UpdateActionPlan.Action.CANCEL)
            sheet.action("Check now", "Проверить", () -> { UpdateCore.check(this, true); page = 0; render(); });
        sheet.action("Automatic check", "Автопроверка", () -> { page = 3; render(); });
    }
    private void automatic() {
        sheet.show(sheet.tr("Automatic check", "Автопроверка"),
                sheet.tr("Check once a day when enabled.", "Проверять раз в сутки, если включено."));
        CheckBox auto = new CheckBox(this);
        String enabledLabel = sheet.tr("Enabled", "Включено");
        auto.setContentDescription(enabledLabel);
        auto.setTextColor(sheet.theme.textPrimary);
        auto.setChecked(UpdateCore.enabled(this));
        auto.setOnCheckedChangeListener((v, enabled) -> UpdateCore.enable(this, enabled));
        android.widget.LinearLayout row = new android.widget.LinearLayout(this);
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        android.widget.TextView label = sheet.label(enabledLabel);
        row.addView(label, new android.widget.LinearLayout.LayoutParams(0, -2, 1));
        row.addView(auto, new android.widget.LinearLayout.LayoutParams(-2, -2));
        sheet.add(row);
        sheet.action("Back", "Назад", () -> { page = 1; render(); });
    }
    private void notes() {
        ArrayList<String> pages = sheet.notePages(UpdateCore.prefs(this).getString("notes", ""));
        notePage = Math.min(notePage, pages.size() - 1);
        sheet.show(sheet.tr("What's new", "Что нового") + " " + (notePage + 1) + "/" + pages.size(), pages.get(notePage));
        if (notePage > 0) sheet.action("Previous", "Назад", () -> { notePage--; render(); });
        if (notePage + 1 < pages.size()) sheet.action("Next", "Далее", () -> { notePage++; render(); });
        sheet.action("Done", "Готово", () -> { page = 1; render(); });
    }
    private void confirmInstall() {
        new AlertDialog.Builder(this).setTitle(sheet.tr("Install update?", "Установить обновление?"))
                .setMessage(sheet.tr("Android will ask you to confirm installation.", "Android запросит подтверждение установки."))
                .setNegativeButton(sheet.tr("Cancel", "Отмена"), null)
                .setPositiveButton(sheet.tr("Continue", "Продолжить"), (dialog, which) -> {
                    UpdateCore.install(this); render();
                }).show();
    }
}
