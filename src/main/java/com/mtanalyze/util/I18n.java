/*
 * Copyright 2026 Ralf Michael Schwarz
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.mtanalyze.util;

import com.mtanalyze.config.SystemConfig;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.Locale;
import java.util.Properties;

/**
 * The texts of the user interface in English and German.
 * <p>
 * The texts live in {@code /i18n/messages_en.properties} and {@code /i18n/messages_de.properties},
 * read as UTF-8. The language is chosen in Settings and read once, on the first text requested;
 * a change takes effect after a restart. A key missing in German falls back to English, a key
 * missing in both is shown as is.
 */
public final class I18n {

    /** The languages offered in Settings; {@link #SYSTEM} follows the language of the operating system. */
    public enum Language {
        SYSTEM("", "language.system"), ENGLISH("en", "language.english"), GERMAN("de", "language.german");

        private final String code;
        private final String key;

        Language(String code, String key) { this.code = code; this.key = key; }

        public String code() { return code; }

        /** The language stored under {@code code}; {@link #SYSTEM} for an empty or unknown code. */
        public static Language of(String code) {
            for (Language l : values()) if (l.code.equals(code)) return l;
            return SYSTEM;
        }

        @Override public String toString() { return tr(key); }
    }

    private static Properties english;
    private static Properties active;

    private I18n() {}

    /** The text for {@code key}. */
    public static String tr(String key) {
        String text = texts().getProperty(key);
        if (text == null) text = english.getProperty(key);
        return text != null ? text : key;
    }

    /** The text for {@code key} with {@code {0}}, {@code {1}} ... replaced by {@code args} (see {@link MessageFormat}). */
    public static String tr(String key, Object... args) {
        return new MessageFormat(tr(key), locale()).format(args);
    }

    /** The language the texts are shown in: German or English. */
    public static Locale locale() {
        return texts() == english ? Locale.ENGLISH : Locale.GERMAN;
    }

    private static synchronized Properties texts() {
        if (active == null) {
            english = load("en");
            String code = Language.of(new SystemConfig().getLanguage()).code();
            if (code.isEmpty()) code = Locale.getDefault().getLanguage();
            active = "de".equals(code) ? load("de") : english;
        }
        return active;
    }

    private static Properties load(String code) {
        Properties p = new Properties();
        try (InputStream in = I18n.class.getResourceAsStream("/i18n/messages_" + code + ".properties")) {
            if (in != null) p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            // no texts: keys are shown instead
        }
        return p;
    }
}
