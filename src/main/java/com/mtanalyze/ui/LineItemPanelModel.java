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
package com.mtanalyze.ui;

import static com.mtanalyze.util.I18n.tr;

import com.mtanalyze.model.LineItem;
import com.mtanalyze.model.SwiftMessage;
import com.mtanalyze.parser.MtParser;
import com.prowidesoftware.swift.model.SwiftTagListBlock;
import com.prowidesoftware.swift.model.mt.AbstractMT;

import java.util.*;

/**
 * All data state for the entry panel in one place.
 * No Swing dependency — pure domain + data management.
 */
final class LineItemPanelModel {

    // ── Column-key constants ───────────────────────────────────────────────
    static final String FILE_COL_KEY       = "\t_FILE_\t\t1";
    static final String MT_COL_KEY         = "\t_MT_\t\t1";
    static final String MT_COL_LABEL       = "MT";

    /** Metadata columns pinned to the front of the table, in display order (MT leftmost). */
    private static final List<String> PINNED_FRONT_KEYS = Collections.singletonList(MT_COL_KEY);

    // ── State ──────────────────────────────────────────────────────────────
    private final List<SwiftMessage> messages = new ArrayList<>();
    private final List<LineItem>    allLineItems         = new ArrayList<>();
    private final List<ColumnDef> allColumnDefs     = new ArrayList<>();

    // ── Package-private accessors (LineItemTableModel + column-pref methods) ─
    List<LineItem>     allLineItems() { return Collections.unmodifiableList(allLineItems); }
    /** Mutable — {@code LineItemPanel.syncColumnOrder()} reorders this list in place. */
    List<ColumnDef> columnDefs() { return allColumnDefs; }

    // ── Public accessors ───────────────────────────────────────────────────
    public List<SwiftMessage> getLoadedMessages() { return Collections.unmodifiableList(messages); }
    // ── Bulk load ──────────────────────────────────────────────────────────
    public void clear() {
        messages.clear();
        allLineItems.clear();
        allColumnDefs.clear();
    }

    public void loadBatch(List<SwiftMessage> incoming, List<ColumnDef> columnDefs) {
        clear();
        for (SwiftMessage msg : incoming) {
            messages.add(msg);
            allLineItems.addAll(msg.lineItems());
        }
        mergeColumnDefs(columnDefs);
    }

    public void mergeBatch(List<SwiftMessage> incoming, List<ColumnDef> columnDefs) {
        for (SwiftMessage msg : incoming) {
            messages.add(msg);
            allLineItems.addAll(msg.lineItems());
        }
        mergeColumnDefs(columnDefs);
    }

    /**
     * Parses entries from {@code msg}, decorates them with MT/TYPE/FILE metadata columns,
     * adds entries to the message, and merges any new column definitions into {@code outCols}
     * using {@code knownKeys} for deduplication.
     * Returns the list of new entries (empty if the message has no block 4 tags or its type is not supported).
     */
    static List<LineItem> parseAndDecorate(SwiftMessage msg, Set<String> knownKeys, List<ColumnDef> outCols) {
        SwiftTagListBlock b4 = msg.raw().getSwiftMessage().getBlock4();
        if (b4 == null || b4.getTags().isEmpty()) return Collections.emptyList();

        String rowSeq = detectRowSequence(msg.raw());
        if (rowSeq == null) return Collections.emptyList();   // message type not supported
        MtParser parser = new MtParser(rowSeq);
        parser.parse(msg.raw());
        List<LineItem> newLineItems = parser.getLineItems();

        for (ColumnDef cd : parser.getColumnDefs())
            if (knownKeys.add(cd.key)) outCols.add(cd);

        String mtType = msg.mtType();
        if (!mtType.isEmpty()) {
            if (knownKeys.add(MT_COL_KEY)) insertPinned(outCols, new ColumnDef("", "_MT_", "", 1, MT_COL_LABEL));
            newLineItems.forEach(e -> e.data().put(MT_COL_KEY, mtType));
        }
        String fileLabel = fileLabel(msg);
        if (fileLabel != null) {
            if (knownKeys.add(FILE_COL_KEY)) outCols.add(new ColumnDef("", "_FILE_", "", 1, tr("header.file")));
            newLineItems.forEach(e -> e.data().put(FILE_COL_KEY, fileLabel));
        }
        newLineItems.forEach(msg::addLineItem);
        return newLineItems;
    }

    private static String fileLabel(SwiftMessage msg) {
        return msg.sourceFile() != null ? msg.sourceFile().getAbsolutePath() : null;
    }

    private int messageIndexForRow(int modelRow) {
        int offset = 0;
        List<SwiftMessage> msgs = messages;
        for (int i = 0; i < msgs.size(); i++) {
            offset += msgs.get(i).lineItems().size();
            if (modelRow < offset) return i;
        }
        throw new IndexOutOfBoundsException("modelRow=" + modelRow);
    }

    // ── Row queries ────────────────────────────────────────────────────────

    public SwiftMessage getMessageForRow(int modelRow) {
        return messages.get(messageIndexForRow(modelRow));
    }

    public LineItem getLineItemForRow(int modelRow) {
        if (modelRow < 0 || modelRow >= allLineItems.size()) return null;
        return allLineItems.get(modelRow);
    }

    public String getRowValue(int modelRow, String key) {
        if (modelRow < 0 || modelRow >= allLineItems.size()) return "";
        return allLineItems.get(modelRow).getValue(key);
    }

    public List<Map<String, String>> getRowData() {
        return new AbstractList<Map<String, String>>() {
            @Override public Map<String, String> get(int i) { return allLineItems.get(i).data(); }
            @Override public int size()                      { return allLineItems.size(); }
        };
    }

    // ── Column management (package-private, used by panel's prefs methods) ─

    private void mergeColumnDefs(List<ColumnDef> incoming) {
        Set<String> knownKeys = new HashSet<>();
        allColumnDefs.forEach(cd -> knownKeys.add(cd.key));
        for (ColumnDef cd : incoming) {
            if (!knownKeys.add(cd.key)) continue;
            if (PINNED_FRONT_KEYS.contains(cd.key)) insertPinned(allColumnDefs, cd);
            else allColumnDefs.add(cd);
        }
    }

    /** Inserts {@code cd} among the leading pinned columns, keeping {@link #PINNED_FRONT_KEYS} order. */
    private static void insertPinned(List<ColumnDef> cols, ColumnDef cd) {
        int priority = PINNED_FRONT_KEYS.indexOf(cd.key);
        int insertAt = 0;
        while (insertAt < cols.size()) {
            int existingPriority = PINNED_FRONT_KEYS.indexOf(cols.get(insertAt).key);
            if (existingPriority < 0 || existingPriority > priority) break;
            insertAt++;
        }
        cols.add(insertAt, cd);
    }


    // ── Static helpers ─────────────────────────────────────────────────────

    /** Message types without a repeating line item: the whole message is shown as one row. */
    private static final Set<String> WHOLE_MESSAGE_TYPES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
        "502", "509", "514","515", "516", "517", "518", "527",
        "540", "541", "542", "543", "544", "545", "546", "547", "548",
        "558", "565", "566", "568", "578")));

    /** Statement types shown as one row per line item. */
    private static final List<String> STATEMENT_TYPES = Collections.unmodifiableList(Arrays.asList("530", "535", "536", "537", "564", "567", "569", "940", "950"));

    /** All message types that can be displayed, sorted. */
    static List<String> supportedTypes() {
        Set<String> all = new TreeSet<>(WHOLE_MESSAGE_TYPES);
        all.addAll(STATEMENT_TYPES);
        return new ArrayList<>(all);
    }

    /** Name of the leaf sequence that becomes one row, or {@code null} if the message type is not supported. */
    static String detectRowSequence(AbstractMT mt) {
        com.prowidesoftware.swift.model.SwiftBlock2 b2 = mt.getSwiftMessage().getBlock2();
        if (b2 == null) return "TRAN";
        String type = b2.getMessageType();
        if ("535".equals(type)) return "SUBBAL";
        if ("537".equals(type)) return "TRANS";
        if ("564".equals(type)) return "CAOPTN";
        if ("530".equals(type)) return "REQD";
        if ("567".equals(type)) return "STAT";
        if ("569".equals(type)) return detect569RowSequence(mt.getSwiftMessage().getBlock4());
        if (type != null && WHOLE_MESSAGE_TYPES.contains(type)) return MtParser.WHOLE_MESSAGE;
        if ("940".equals(type) || "950".equals(type)) return "61";
        SwiftTagListBlock b4 = mt.getSwiftMessage().getBlock4();
        if (b4 != null && b4.getTags().stream().noneMatch(t -> "16R".equals(t.getName()))) return null;
        return "TRAN";
    }

    /**
     * MT 569: VALDET and SECDET are both optional (only TRANSDET is mandatory). SECDET is
     * always nested inside VALDET (Sequence C1a1A under C1a1), and VALDET itself repeats
     * (one per valuation within a transaction), so VALDET is the row: any SECDET(s) it
     * contains fold into that row as nested tags, same as CAOPTN folding in LINK/SETPRTY.
     * Picking SECDET as the row instead would make VALDET a repeating header wrapper,
     * whose fields would then wrongly accumulate across VALDET occurrences (see header
     * folding in {@link MtParser#parse}).
     */
    private static String detect569RowSequence(SwiftTagListBlock b4) {
        if (b4 == null) return "TRANSDET";
        if (has16R(b4, "VALDET")) return "VALDET";
        if (has16R(b4, "SECDET")) return "SECDET";
        return "TRANSDET";
    }

    private static boolean has16R(SwiftTagListBlock b4, String value) {
        return b4.getTags().stream().anyMatch(t ->
                "16R".equals(t.getName()) && value.equals(t.getValue() != null ? t.getValue().trim() : ""));
    }

}