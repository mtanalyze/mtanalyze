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
package com.mtanalyze.profile;

import com.prowidesoftware.swift.model.SwiftTagListBlock;
import com.prowidesoftware.swift.model.Tag;
import com.mtanalyze.model.LineItem;
import com.mtanalyze.parser.Lookups;
import com.mtanalyze.parser.MtParser;
import com.mtanalyze.parser.SequenceNames;

import javax.swing.table.DefaultTableModel;
import java.util.*;

public final class DataHelper {

    private static final String COMP_PREFIX = "Comp. ";

    private final Lookups lookups = new Lookups();

    // -----------------------------------------------------------------------
    // Detail table (right panel)
    // -----------------------------------------------------------------------

    public void refreshDetailTable(DefaultTableModel model, LineItem item, boolean showComponents,
                                    List<String[]> headerEntries) {
        model.setRowCount(0);
        for (String[] entry : headerEntries)
            addInfoRow(model, entry[0], entry[1], showComponents, entry.length > 2 && "1".equals(entry[2]));
        String baseSeq = stripTrailingNumericCounter(item.getValue(MtParser.SEQ_KEY));
        processDetailTags(model, item.fullDisplaySequence(), baseSeq, showComponents, item.names());
    }

    private static void addInfoRow(DefaultTableModel model, String label, String value,
                                    boolean showComponents, boolean alwaysAdd) {
        if (!alwaysAdd && (value == null || value.isEmpty())) return;
        String v = value != null ? value : "";
        if (showComponents)
            model.addRow(new Object[]{"", label, "", "", v});
        else
            model.addRow(new Object[]{"", label, "", v});
    }

    /**
     * Index, within {@code item.fullDisplaySequence()}, of the tag a table column stands for:
     * the {@code occurrence}-th tag with this sequence, tag name and qualifier, or -1.
     * Walks the tags like {@link #refreshDetailTable} so the sequence labels agree.
     */
    public int findTagIndex(LineItem item, String seqLabel, String tagName, String qualifier, int occurrence) {
        String baseSeq = stripTrailingNumericCounter(item.getValue(MtParser.SEQ_KEY));
        TagStacks s = new TagStacks();
        int matches = 0;
        int index = 0;
        for (Tag t : item.fullDisplaySequence().getTags()) {
            String name = t.getName();
            if ("16R".equals(name)) {
                open16R(t, s, item.names());
            } else if ("16S".equals(name)) {
                close16S(s);
            } else if (seqLabel.equals(withoutOccurrence(s.seqLabel.isEmpty() ? baseSeq : s.seqLabel.peek()))
                    && tagName.equals(name) && qualifier.equals(lookups.extractQualifier(t))
                    && ++matches == occurrence) {
                return index;
            }
            index++;
        }
        return -1;
    }

    /** The sequence label without its occurrence suffix: {@code E1.2} gives {@code E1}. */
    private static String withoutOccurrence(String label) {
        int dot = label.indexOf('.');
        return dot > 0 ? label.substring(0, dot) : label;
    }

    private static String stripTrailingNumericCounter(String label) {
        String trimmed = label.trim();
        int closeParen = trimmed.length() - 1;
        if (closeParen < 2 || trimmed.charAt(closeParen) != ')') return trimmed;

        int openParen = trimmed.lastIndexOf('(', closeParen);
        if (openParen < 0) return trimmed;

        for (int i = openParen + 1; i < closeParen; i++) {
            if (!Character.isDigit(trimmed.charAt(i))) return trimmed;
        }
        if (openParen + 1 == closeParen) return trimmed;

        return trimmed.substring(0, openParen).trim();
    }

    private void processDetailTags(DefaultTableModel model, SwiftTagListBlock seq,
                                          String baseSeq, boolean showComponents, SequenceNames names) {
        TagStacks s = new TagStacks();
        for (Tag t : seq.getTags()) {
            if ("16R".equals(t.getName())) {
                open16R(t, s, names);
            } else if ("16S".equals(t.getName())) {
                close16S(s);
            } else {
                addDetailRows(model, t, s.seqLabel.isEmpty() ? baseSeq : s.seqLabel.peek(), showComponents);
            }
        }
    }

    /** Opens a sequence: its label is the designator, with {@code .n} for the n-th occurrence within its parent. */
    private static void open16R(Tag t, TagStacks s, SequenceNames names) {
        String designator = names.designator(s.des.isEmpty() ? "" : s.des.peek(), nvl(t.getValue()));
        Map<String, Integer> occ = s.occ.peek();
        if (occ == null) return;
        int n = occ.merge(designator, 1, Integer::sum);
        s.des.push(designator);
        s.seqLabel.push(n > 1 ? designator + "." + n : designator);
        s.occ.push(new LinkedHashMap<>());
    }

    private static void close16S(TagStacks s) {
        if (!s.des.isEmpty())      s.des.pop();
        if (!s.seqLabel.isEmpty()) s.seqLabel.pop();
        if (s.occ.size() > 1)      s.occ.pop();
    }

    private void addDetailRows(DefaultTableModel model, Tag t, String seqLabel, boolean showComponents) {
        String tagName   = t.getName();
        String qualifier = lookups.extractQualifier(t);
        com.prowidesoftware.swift.model.field.Field field = t.asField();

        if (showComponents && field != null) {
            addComponentRows(model, field, seqLabel, tagName, qualifier);
        } else if (showComponents) {
            model.addRow(new Object[]{seqLabel, tagName, qualifier, "", lookups.valueWithoutQualifier(t)});
        } else {
            model.addRow(new Object[]{seqLabel, tagName, qualifier, lookups.valueWithoutQualifier(t)});
        }
    }

    private static void addComponentRows(DefaultTableModel model, com.prowidesoftware.swift.model.field.Field field,
                                        String seqLabel, String tagName, String qualifier) {
        boolean firstShown = true;
        for (int c = 1; c <= field.componentsSize(); c++) {
            if (shouldAddComponentRow(field, c)) {
                String lbl = nvl(field.getComponentLabel(c));
                String cv = nvl(field.getValueDisplay(c, null));
                model.addRow(new Object[]{
                    seqLabel, tagName,
                    firstShown ? qualifier : "",
                    lbl.isEmpty() ? (COMP_PREFIX + c) : lbl,
                    cv.trim()
                });
                firstShown = false;
            }
        }
    }

    private static boolean shouldAddComponentRow(com.prowidesoftware.swift.model.field.Field field, int c) {
        if (field.getComponent(c) == null) return false;
        String lbl = nvl(field.getComponentLabel(c));
        if ("qualifier".equalsIgnoreCase(lbl)) return false;
        String cv = nvl(field.getValueDisplay(c, null));
        return !cv.trim().isEmpty();
    }

    private static String nvl(String s) { return s != null ? s.trim() : ""; }

    private static final class TagStacks {
        final Deque<String>               des      = new ArrayDeque<>();
        final Deque<String>               seqLabel = new ArrayDeque<>();
        final Deque<Map<String, Integer>> occ      = new ArrayDeque<>();
        TagStacks() { occ.push(new LinkedHashMap<>()); }
    }
}
