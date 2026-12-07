package com.nethud.app;

import android.content.Context;
import android.content.res.Configuration;
import android.os.LocaleList;

import java.util.Locale;

public final class UiResources {

    private UiResources() {
    }

    public static Context context(
            Context base,
            String languageId) {

        if (base == null ||
            languageId == null ||
            UiConfig.LANGUAGE_SYSTEM.equals(languageId)) {

            return base;
        }

        String tag;

        if (UiConfig.LANGUAGE_RU.equals(languageId)) {
            tag = "ru";

        } else if (UiConfig.LANGUAGE_EN.equals(languageId)) {
            tag = "en";

        } else {
            return base;
        }

        Locale locale =
                Locale.forLanguageTag(tag);

        Configuration configuration =
                new Configuration(
                        base.getResources()
                                .getConfiguration());

        configuration.setLocale(locale);
        configuration.setLocales(
                new LocaleList(locale));

        return base.createConfigurationContext(
                configuration);
    }
}
