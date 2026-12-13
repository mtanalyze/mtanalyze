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
 * Masks the dates and times in the date fields of a message: a date becomes 1 January 1999
 * ({@code 19990101}, or {@code 990101} where the field has six digits) and a time becomes
 * {@code 000000} (or {@code 0000}). Offsets to UTC, codes and references are kept.
 */
public final class DateMasker {

    /** A field: the tag at the start of a line, then its value up to the line end. */
    private static final Pattern FIELD = Pattern.compile("(?m)^(:(\\d{2}[A-Z]?):)([^\r\n]*)");

    /** Fields with eight-digit dates, optionally followed by a time. */
    private static final Pattern LONG_DATE_TAG = Pattern.compile("30[F-Z]|69[A-F]|98[ACDEGJK]");
    private static final Pattern LONG_DATE =
            Pattern.compile("(?<!\\d)\\d{8}(?:(\\d{6})(,\\d{1,3})?)?(?!\\d)");

    /** Fields with a time but no date. */
    private static final Pattern TIME_TAG = Pattern.compile("98[FH]");
    private static final Pattern TIME = Pattern.compile("(?<!\\d)\\d{6}(?!\\d)");

    /** Fields starting with a six-digit date, after an optional debit or credit mark. */
    private static final Pattern SHORT_DATE_TAG =
            Pattern.compile("13D|30|31[C-GLPRSX]|32[ACD]|33[ACD]|34[APR]|35D|44C|6[02][FM]|6[145]");
    private static final Pattern SHORT_DATE = Pattern.compile("^([CD]?)\\d{6}(\\d{4})?");
    private static final Pattern SECOND_SHORT_DATE = Pattern.compile("/\\d{6}(?!\\d)");
    private static final Pattern CLOCK = Pattern.compile("/\\d{4}(?=[/+-])");

    private DateMasker() {}

    public static String mask(String message) {
        Matcher m = FIELD.matcher(message);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String value = maskValue(m.group(2), m.group(3));
            m.appendReplacement(out, Matcher.quoteReplacement(m.group(1) + value));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static String maskValue(String tag, String value) {
        if (LONG_DATE_TAG.matcher(tag).matches()) return maskLongDates(value);
        if (TIME_TAG.matcher(tag).matches()) return TIME.matcher(value).replaceAll("000000");
        if ("13C".equals(tag)) return CLOCK.matcher(value).replaceAll("/0000");
        if (SHORT_DATE_TAG.matcher(tag).matches()) return maskShortDates(tag, value);
        return value;
    }

    private static String maskLongDates(String value) {
        Matcher m = LONG_DATE.matcher(value);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String time = m.group(1) == null ? "" : "000000";
            String fraction = m.group(2) == null ? "" : ",000";
            m.appendReplacement(out, "19990101" + time + fraction);
        }
        m.appendTail(out);
        return out.toString();
    }

    private static String maskShortDates(String tag, String value) {
        Matcher m = SHORT_DATE.matcher(value);
        if (!m.find()) return value;
        String next = "";
        // the four digits after the date are a time in 13D, the entry date (MMDD) in 61
        if (m.group(2) != null) next = "13D".equals(tag) ? "0000" : "0101";
        String masked = m.group(1) + "990101" + next + value.substring(m.end());
        if ("31F".equals(tag) || "31R".equals(tag)) {
            return SECOND_SHORT_DATE.matcher(masked).replaceAll("/990101");
        }
        return "31G".equals(tag) || "31X".equals(tag) ? CLOCK.matcher(masked).replaceAll("/0000") : masked;
    }
}
