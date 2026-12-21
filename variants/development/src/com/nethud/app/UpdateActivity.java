package com.nethud.app;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class UpdateActivity extends Activity {
    private static final ExecutorService REPORT_WORKER = Executors.newSingleThreadExecutor();
    private UpdateSheetHost sheet;
    private int page, reportPage;
    private String reportText;
    private boolean reportLoading;
    private final Runnable listener = this::render;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        page = state == null ? 0 : state.getInt("page", 0);
        if (page == 1) page = 0;
        reportPage = state == null ? 0 : state.getInt("report_page", 0);
        reportText = state == null ? null : state.getString("report_text");
        sheet = new UpdateSheetHost(this);
        sheet.setOnSizeChanged(() -> { if (!isFinishing() && !isDestroyed()) render(); });
        UpdateBridge.listen(listener);
        render();
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("page", page);
        state.putInt("report_page", reportPage);
        state.putString("report_text", reportText);
        super.onSaveInstanceState(state);
    }
    @Override protected void onDestroy() { UpdateBridge.unlisten(listener); super.onDestroy(); }
    @Override public void onBackPressed() {
        if (page != 0) { page = 0; render(); } else super.onBackPressed();
    }
    private void render() {
        if (sheet == null || isDestroyed()) return;
        if (page == 2) { renderReport(); return; }
        String state = UpdateBridge.state();
        sheet.show(sheet.tr("Updates · DEV model", "Обновления · модель DEV"),
                "0.6.6 DEV → " + (UpdateBridge.available(this).isEmpty() ? "—"
                        : sheet.tr("simulated ", "имитация ") + UpdateBridge.available(this)) + "\n"
                + UpdateAppearance.status(sheet.ru, state)
                + ("downloading".equals(state) ? " " + UpdateBridge.progress() + "%" : ""));
        TextView report = sheet.label(sheet.tr("Install report ›", "Отчёт об установке ›"));
        report.setTextSize(12);
        report.setMinHeight(sheet.dp(40));
        report.setPadding(0, sheet.dp(4), 0, sheet.dp(4));
        report.setContentDescription(sheet.tr("Install report for this package, real device data", "Отчёт об установке этого пакета, реальные данные устройства"));
        report.setOnClickListener(v -> { page = 2; reportPage = 0; reportText = null; render(); requestReport(); });
        sheet.add(report);
        switch (DevUpdateActionPlan.choose(state)) {
            case CANCEL: sheet.action("Cancel", "Отменить", UpdateBridge::cancel); break;
            case FINISH: sheet.action("Finish", "Готово", UpdateBridge::finish); break;
            case DOWNLOAD: sheet.action("Download", "Скачать", UpdateBridge::start); break;
            default: sheet.action("Check", "Проверить", UpdateBridge::check); break;
        }
    }
    private void renderReport() {
        String title = sheet.tr("Install report", "Отчёт установки");
        if (reportText == null) {
            sheet.show(title, reportLoading
                    ? sheet.tr("Reading this package's local history…", "Чтение локальной истории этого пакета…")
                    : sheet.tr("Read this package's installation history.", "Прочитать историю установки этого пакета."));
            if (!reportLoading) sheet.action("Read", "Получить", this::requestReport);
            sheet.action("Back", "Назад", () -> { page = 0; render(); });
            return;
        }
        ArrayList<String> pages = sheet.notePages(reportText);
        reportPage = Math.min(reportPage, pages.size() - 1);
        sheet.show(title + " " + (reportPage + 1) + "/" + pages.size(), pages.get(reportPage));
        if (reportPage > 0) sheet.action("‹", "‹", () -> { reportPage--; render(); });
        if (reportPage + 1 < pages.size()) sheet.action("›", "›", () -> { reportPage++; render(); });
        sheet.action("Back", "Назад", () -> { page = 0; render(); });
    }
    private void requestReport() {
        if (reportLoading) return;
        reportLoading = true;
        render();
        Context app = getApplicationContext();
        boolean russian = sheet.ru;
        WeakReference<UpdateActivity> owner = new WeakReference<>(this);
        REPORT_WORKER.execute(() -> {
            String result = DevInstallReport.read(app, russian);
            new Handler(Looper.getMainLooper()).post(() -> {
                UpdateActivity current = owner.get();
                if (current == null || current.isDestroyed() || current.isFinishing()) return;
                current.reportLoading = false;
                current.reportText = (russian ? "Данные устройства этого пакета\n" : "Device data for this package\n") + result;
                if (current.page == 2) current.render();
            });
        });
    }
}
