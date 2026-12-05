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
package com.mtanalyze.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.prefs.Preferences;

public final class SystemConfig {

    private static final String KEY_MT_EXPORT_SENDER   = "mt_export_sender";
    private static final String KEY_MT_EXPORT_RECEIVER = "mt_export_receiver";
    private static final String KEY_BIC_LIST           = "bic_list";
    private static final String KEY_LANGUAGE           = "language";
    private static final String KEY_DECIMAL_SEPARATOR  = "copy_decimal_separator";

    /** Fixed import limit: the most line items one tab loads; not configurable. */
    public static final int MAX_ENTRIES = 100;

    /** The BICs offered as sender and receiver until the list is edited in Settings. */
    public static final List<String> DEFAULT_BICS = Collections.unmodifiableList(Arrays.asList(
        "DAKVDEFFXXX", "CEDELULLXXX"));

    private final Preferences prefs;

    public SystemConfig() {
        this.prefs = Preferences.userNodeForPackage(SystemConfig.class);
    }

    public int getMaxEntries() {
        return MAX_ENTRIES;
    }

    public String getDefaultSenderBic() {
        return prefs.get(KEY_MT_EXPORT_SENDER, "");
    }

    public String getDefaultReceiverBic() {
        return prefs.get(KEY_MT_EXPORT_RECEIVER, "");
    }

    /** The BICs selectable as sender or receiver; the default list until it was saved once. */
    public List<String> getBicList() {
        String stored = prefs.get(KEY_BIC_LIST, null);
        if (stored == null) return DEFAULT_BICS;
        List<String> bics = new ArrayList<>();
        for (String b : stored.split(",")) {
            String bic = b.trim().toUpperCase(Locale.ROOT);
            if (!bic.isEmpty() && !bics.contains(bic)) bics.add(bic);
        }
        return Collections.unmodifiableList(bics);
    }

    /** The format of Copy Table; decimal comma until changed in Settings. */
    public CopyFormat getCopyFormat() {
        CopyFormat.DecimalSeparator fallback = CopyFormat.DecimalSeparator.COMMA;
        try {
            return new CopyFormat(CopyFormat.DecimalSeparator.valueOf(prefs.get(KEY_DECIMAL_SEPARATOR, fallback.name())));
        } catch (IllegalArgumentException e) {
            return new CopyFormat(fallback);
        }
    }

    /** The language code of the user interface ({@code en}, {@code de}), empty for the language of the system. */
    public String getLanguage() {
        return prefs.get(KEY_LANGUAGE, "");
    }

    /** Persists the BICs offered as sender and receiver. */
    public void saveBicList(List<String> bics) {
        prefs.put(KEY_BIC_LIST, String.join(",", bics));
    }

    /** Persists all Settings-dialog-editable values. */
    public void saveSettings(String sender, String receiver, List<String> bics, CopyFormat copyFormat, String language) {
        prefs.put(KEY_MT_EXPORT_SENDER,   sender   == null ? "" : sender);
        prefs.put(KEY_MT_EXPORT_RECEIVER, receiver == null ? "" : receiver);
        prefs.put(KEY_BIC_LIST, String.join(",", bics));
        prefs.put(KEY_DECIMAL_SEPARATOR, copyFormat.decimal().name());
        prefs.put(KEY_LANGUAGE, language == null ? "" : language);
    }
}
