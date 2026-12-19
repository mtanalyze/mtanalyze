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
import com.prowidesoftware.swift.model.field.Field;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a field table with the columns tag, qualifier and value into the lines of a Block 4.
 * The table is tab-separated, as copied from Excel, or semicolon-separated, as in a CSV file.
 * How a row is written is derived from the format Prowide knows for its tag, so no tag needs
 * to be listed here.
 */
public final class TagTable {

    private static final Pattern TAG = Pattern.compile("\\d{2}[A-Z]?");

    private static final Pattern PADDING = Pattern.compile("[\\s;]+/");

    /** Format of a generic field with a mandatory or optional data source scheme. */
    private static final Pattern SCHEME = Pattern.compile(":4!c/(\\[8c]|8c)/(.*)");

    private static final String BYTE_ORDER_MARK = String.valueOf((char) 0xFEFF);

    private TagTable() {}

    /**
     * The Block 4 lines of the table in {@code text}, or {@code null} when the text is not
     * such a table. A first row that does not start with a tag is a heading and is skipped.
     */
    public static String toBlock4(String text) {
        String body = text.replace(BYTE_ORDER_MARK, "").replace("\r\n", "\n").trim();
        int end = body.indexOf('\n');
        String first = end < 0 ? body : body.substring(0, end);
        char separator = first.indexOf('\t') >= 0 ? '\t' : ';';

        List<String[]> rows = split(body, separator);
        if (!TAG.matcher(cell(rows.get(0), 0)).matches()) rows.remove(0);
        if (rows.isEmpty() || rows.get(0).length < 3) return null;

        List<String[]> fields = fields(rows);
        if (fields.isEmpty()) return null;

        StringBuilder block = new StringBuilder();
        for (String[] f : fields) block.append(line(f[0], f[1], f[2])).append('\n');
        return block.toString().trim();
    }

    /** Tag, qualifier and value of every field; empty when a row does not start with a tag. */
    private static List<String[]> fields(List<String[]> rows) {
        List<String[]> fields = new ArrayList<>();
        for (String[] row : rows) {
            String tag = cell(row, 0);
            String qualifier = cell(row, 1);
            String value = cell(row, 2);
            boolean blank = tag.isEmpty() && qualifier.isEmpty() && value.isEmpty();
            if (!blank) {
                if (!TAG.matcher(tag).matches()) return Collections.emptyList();
                add(fields, new String[]{tag, qualifier, value});
            }
        }
        return fields;
    }

    /** Adds the field, or its value to the previous one when it continues that over a further line. */
    private static void add(List<String[]> fields, String[] next) {
        String[] previous = fields.isEmpty() ? null : fields.get(fields.size() - 1);
        if (previous != null && previous[0].equals(next[0]) && previous[1].equals(next[1])
                && isMultiline(field(next[0]))) {
            previous[2] = previous[2] + '\n' + next[2];
        } else {
            fields.add(next);
        }
    }

    private static String line(String tag, String qualifier, String value) {
        String start = ":" + tag + ":";
        if (qualifier.isEmpty() || "*".equals(qualifier)) return start + value;

        Field field = field(tag);
        String format = field == null ? ":4!c//" : field.validatorPattern();
        // not a generic field: the qualifier is a leading word, as in "ISIN DE000..."
        if (!format.startsWith(":4!c")) return start + qualifier + " " + value;

        start += ":" + qualifier;
        Matcher scheme = SCHEME.matcher(format);
        if (!scheme.matches()) return start + "//" + value;
        // only the code, no scheme before the slash: "" and "/EFGH"
        if (value.startsWith("/")) return start + "/" + value;
        boolean mandatory = "8c".equals(scheme.group(1));
        if (!mandatory && !startsWithScheme(value, scheme.group(2).replace("(***)", ""))) {
            return start + "//" + value;
        }
        // exports may pad the scheme to its 8 characters: "ABCD    /EFGH"
        return start + "/" + PADDING.matcher(value).replaceFirst("/");
    }

    /**
     * An optional scheme is there when the value has more parts than the format has after it,
     * and, where that is just a code, the second part has the four characters of a code.
     */
    private static boolean startsWithScheme(String value, String format) {
        String[] parts = value.split("/", -1);
        if (parts.length <= parts(format)) return false;
        return !"4!c".equals(format) || parts[1].length() == 4;
    }

    private static Field field(String tag) {
        return new Tag(tag, "").asField();
    }

    /** Whether the field may run over several lines; free formats are marked {@code CUSTOM}. */
    private static boolean isMultiline(Field field) {
        return field != null
                && (field.parserPattern().contains("$") || "CUSTOM".equals(field.validatorPattern()));
    }

    private static int parts(String text) {
        return text.split("/", -1).length;
    }

    private static String cell(String[] row, int index) {
        return index < row.length ? row[index].trim() : "";
    }

    /**
     * Splits into rows and cells. A cell in double quotes may contain separators, line
     * breaks and doubled quotes; any other quote is taken literally. With {@code ;} the
     * third cell keeps further semicolons, which belong to the value.
     */
    private static List<String[]> split(String text, char separator) {
        List<String[]> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        int pos = 0;
        while (true) {
            int close = closingQuote(text, pos, separator);
            boolean rest = separator == ';' && row.size() == 2;
            int end = close < 0 ? pos : close + 1;
            while (end < text.length() && text.charAt(end) != '\n' && (rest || text.charAt(end) != separator)) end++;
            row.add(close < 0 ? text.substring(pos, end) : text.substring(pos + 1, close).replace("\"\"", "\""));
            boolean last = end >= text.length();
            if (last || text.charAt(end) == '\n') {
                rows.add(row.toArray(new String[0]));
                row.clear();
            }
            if (last) return rows;
            pos = end + 1;
        }
    }

    /** Position of the quote closing the cell that starts at {@code pos}, or -1 if it is not quoted. */
    private static int closingQuote(String text, int pos, char separator) {
        if (pos >= text.length() || text.charAt(pos) != '"') return -1;
        int quote = text.indexOf('"', pos + 1);
        while (quote >= 0 && text.startsWith("\"\"", quote)) quote = text.indexOf('"', quote + 2);
        if (quote < 0) return -1;
        boolean endsCell = quote + 1 == text.length()
                || text.charAt(quote + 1) == separator || text.charAt(quote + 1) == '\n';
        return endsCell ? quote : -1;
    }
}
