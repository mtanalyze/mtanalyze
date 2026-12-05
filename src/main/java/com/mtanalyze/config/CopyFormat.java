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

import static com.mtanalyze.util.I18n.tr;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How Copy Table writes the table for pasting into Excel: tab-separated, since Excel splits pasted
 * text into columns at tabs, with numbers in the decimal separator of the Excel locale.
 */
public final class CopyFormat {

    public static final String FIELD_SEPARATOR = "\t";

    public enum DecimalSeparator {
        COMMA("decimal.comma", ','), POINT("decimal.point", '.');

        private final String key;
        private final char symbol;

        DecimalSeparator(String key, char symbol) { this.key = key; this.symbol = symbol; }

        public char symbol() { return symbol; }
        @Override public String toString() { return tr(key); }
    }

    /** A SWIFT number, optionally after a currency or a code such as {@code UNIT/}: {@code EUR1234,56}, {@code 1000,}. */
    // possessive quantifiers: letters, slash and digits are disjoint, so nothing needs to be given back
    private static final Pattern SWIFT_NUMBER = Pattern.compile("([A-Z]*+/?+[A-Z]*+)(\\d++),(\\d*+)");

    private final DecimalSeparator decimal;

    public CopyFormat(DecimalSeparator decimal) {
        this.decimal = decimal;
    }

    public DecimalSeparator decimal() { return decimal; }

    /**
     * The cell text for Excel: on one line without tabs, and a SWIFT number written with the decimal
     * separator; a number without decimals loses its trailing comma ({@code 1000,} becomes {@code 1000}).
     */
    public String cell(String value) {
        String v = value == null ? "" : value.replaceAll("[\t\r\n]", " ");
        Matcher m = SWIFT_NUMBER.matcher(v);
        if (!m.matches()) return v;
        return m.group(1) + m.group(2) + (m.group(3).isEmpty() ? "" : decimal.symbol() + m.group(3));
    }
}
