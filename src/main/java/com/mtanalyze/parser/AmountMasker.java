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

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Masks amounts and quantities: replaces every digit in the value of the fields 19x and 36x
 * of a message with {@code 9}. Tag, qualifier, currency and decimal comma are kept.
 */
public final class AmountMasker {

    /** A field 19x or 36x: the tag at the start of a line, then its value up to the line end. */
    private static final Pattern FIELD = Pattern.compile("(?m)^(:(?:19|36)[A-Z]?:)([^\r\n]*)");

    private AmountMasker() {}

    public static String mask(String message) {
        Matcher m = FIELD.matcher(message);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String value = m.group(2).replaceAll("\\d", "9");
            m.appendReplacement(out, Matcher.quoteReplacement(m.group(1) + value));
        }
        m.appendTail(out);
        return out.toString();
    }
}
