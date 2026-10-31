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

import java.util.prefs.Preferences;

public final class SystemConfig {

    private static final String KEY_MT_EXPORT_SENDER   = "mt_export_sender";
    private static final String KEY_MT_EXPORT_RECEIVER = "mt_export_receiver";
    private static final String KEY_MAX_ENTRIES        = "max_entries";

    public static final int DEFAULT_MAX_ENTRIES = 1000;

    private final Preferences prefs;

    public SystemConfig() {
        this.prefs = Preferences.userNodeForPackage(SystemConfig.class);
    }

    public int getMaxEntries() {
        int v = prefs.getInt(KEY_MAX_ENTRIES, DEFAULT_MAX_ENTRIES);
        return v > 0 ? v : DEFAULT_MAX_ENTRIES;
    }

    public String getDefaultSenderBic() {
        return prefs.get(KEY_MT_EXPORT_SENDER, "");
    }

    public String getDefaultReceiverBic() {
        return prefs.get(KEY_MT_EXPORT_RECEIVER, "");
    }

    /** Persists all Settings-dialog-editable values. */
    public void saveSettings(String sender, String receiver, int maxEntries) {
        prefs.put(KEY_MT_EXPORT_SENDER,   sender   == null ? "" : sender);
        prefs.put(KEY_MT_EXPORT_RECEIVER, receiver == null ? "" : receiver);
        prefs.putInt(KEY_MAX_ENTRIES, maxEntries);
    }
}