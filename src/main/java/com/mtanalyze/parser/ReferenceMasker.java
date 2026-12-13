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
 * Masks the references of the sender ({@code :20C::SEME}), of the related message
 * ({@code :20C::RELA}) and of the previous one ({@code :20C::PREV}): every letter and digit becomes {@code X}. The keyword {@code NONREF},
 * which stands for "no reference", is kept. In the safekeeping account ({@code :97A::SAFE},
 * {@code :97B::SAFE}) every digit becomes {@code 9}; letters and the account type code are kept.
 * The same applies to the text after the code of a place ({@code :94B:}).
 */
public final class ReferenceMasker {

    private static final Pattern FIELD = Pattern.compile("(?m)^(:20C::(?:SEME|RELA|PREV)//)([^\r\n]*)");

    /** A safekeeping account or the text of a place: what is kept, then the part whose digits are masked. */
    private static final Pattern DIGIT_FIELD = Pattern.compile(
            "(?m)^(:97A::SAFE//|:97B::SAFE/[A-Z0-9]{0,8}/[A-Z0-9]{4}/"
            + "|:94B::[A-Z0-9]{4}/[A-Z0-9]{0,8}/[A-Z0-9]{4}/)([^\r\n]*)");

    private ReferenceMasker() {}

    public static String mask(String message) {
        Matcher m = FIELD.matcher(message);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String reference = m.group(2);
            if (!"NONREF".equals(reference.trim())) reference = reference.replaceAll("[A-Za-z0-9]", "X");
            m.appendReplacement(out, Matcher.quoteReplacement(m.group(1) + reference));
        }
        m.appendTail(out);
        return maskDigits(out.toString());
    }

    private static String maskDigits(String message) {
        Matcher m = DIGIT_FIELD.matcher(message);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String digits = m.group(2).replaceAll("\\d", "9");
            m.appendReplacement(out, Matcher.quoteReplacement(m.group(1) + digits));
        }
        m.appendTail(out);
        return out.toString();
    }
}
