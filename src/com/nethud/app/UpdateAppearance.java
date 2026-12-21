package com.nethud.app;

import android.content.Context;

final class UpdateAppearance {
    static String status(boolean ru,String key) {
        switch(key) {
            case "checking": return ru?"Проверка":"Checking";
            case "available": return ru?"Доступно":"Available";
            case "current": return ru?"Уже актуально":"Up to date";
            case "offline": return ru?"Нет сети":"No network";
            case "error": return ru?"Ошибка":"Error";
            case "downloading": return ru?"Загрузка":"Downloading";
            case "cancelled": return ru?"Отменено":"Cancelled";
            case "ready": return ru?"Готово к установке":"Ready to install";
            case "permission": return ru?"Разрешите установку":"Grant install permission";
            case "installing": return ru?"Подготовка установки":"Preparing installation";
            case "awaiting_user": return ru?"Ожидание подтверждения Android":"Waiting for Android confirmation";
            case "install_failed": return ru?"Установка отклонена или не удалась":"Installation declined or failed";
            case "installed": return ru?"Установлено":"Installed";
            default: return ru?"Не проверялось":"Not checked";
        }
    }
    static boolean russian(Context context) {
        UiConfig config=new NetHudSettings(context).getUiConfig();
        Context localized=UiResources.context(context,config.languageId);
        return "ru".equals(localized.getResources().getConfiguration().getLocales().get(0).getLanguage());
    }
    static AppTheme theme(Context context) {
        return Themes.resolve(new NetHudSettings(context).getUiConfig().themeId);
    }
}
