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
 * Masks quantities (UNIT, FAMT, ...) and money amounts in a message by replacing digits
 * with {@code 9}. Tag, qualifier, currency and decimal comma are kept.
 * <p>
 * In the fields 19x and 36x every digit of the value is replaced. The other fields with
 * amounts also carry dates, codes or references, so only their numbers with a decimal comma,
 * which every SWIFT amount has, are replaced.
 */
public final class AmountMasker {

    /** A field with a quantity or an amount: the tag at the start of a line, then its value up to the line end. */
    private static final Pattern FIELD = Pattern.compile("(?m)^(:(?:"
            + "(19[A-Z]?|36[A-Z]?)"                 // amounts and quantities
            + "|93[B-F]"                            // balances
            + "|32[A-DF-HKMRU]|33[A-HJKSTZ]|34[A-CEFJPR]|35[AHNSU]|71[FG]"  // payments, charges
            + "|6[02][FM]|6[1458]A?"                // statement balances and entries
            + "|90[A-DFJKL]|92[FHJLMNP]"            // prices, and rates given as money
            + "):)([^\r\n]*)");

    /** A run of digits and commas; a single character class, so matching never backtracks. */
    private static final Pattern NUMBER = Pattern.compile("[\\d,]++");

    private AmountMasker() {}

    public static String mask(String message) {
        Matcher m = FIELD.matcher(message);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String value = m.group(2) != null ? nines(m.group(3)) : maskAmounts(m.group(3));
            m.appendReplacement(out, Matcher.quoteReplacement(m.group(1) + value));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static String maskAmounts(String value) {
        Matcher m = NUMBER.matcher(value);
        StringBuffer out = new StringBuffer();
        // an amount has digits before its decimal comma; dates and references have no comma
        while (m.find()) {
            String number = m.group();
            boolean amount = number.contains(",") && !number.startsWith(",");
            m.appendReplacement(out, amount ? nines(number) : number);
        }
        m.appendTail(out);
        return out.toString();
    }

    private static String nines(String text) {
        return text.replaceAll("\\d", "9");
    }
}
