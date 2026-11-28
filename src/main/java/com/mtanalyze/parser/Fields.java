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
package com.mtanalyze.parser;

import com.prowidesoftware.swift.model.Tag;

/** Reading tags and writing field lines, shared by the message builders. */
final class Fields {

    private Fields() {}

    /** The tag as a field of a text block, for example {@code :23G:NEWM}. */
    static String text(Tag t) {
        return ":" + t.getName() + ":" + value(t).replace("\r\n", "\n");
    }

    static String value(Tag t) {
        return t.getValue() != null ? t.getValue().trim() : "";
    }

    static void line(StringBuilder b, String text) {
        b.append(text).append('\n');
    }
}
