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

import com.mtanalyze.model.LineItem;
import com.prowidesoftware.swift.model.SwiftTagListBlock;
import com.prowidesoftware.swift.model.Tag;
import com.prowidesoftware.swift.model.mt.AbstractMT;
import com.mtanalyze.ui.ColumnDef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Collections;

public class MtParser {

    /**
     * Reserved column key for the synthetic sequence label.
     */
    public static final String SEQ_KEY = "\t_SEQ_\t";

    /** Row sequence marker for messages without a repeating line item: the whole block 4 is one row. */
    public static final String WHOLE_MESSAGE = "MSG";

    /** Name of the leaf sequence that becomes one table row (e.g. "TRAN" for MT 536, "SUBBAL" for MT 535). */
    private final String rowSeqName;

    private final Lookups          lookups    = new Lookups();
    /** Sequence designators of the message being parsed and the designator of each data tag's sequence. */
    private SequenceNames          names      = SequenceNames.NONE;
    private Map<Tag, String>       tagSeq     = Collections.emptyMap();
    private final List<LineItem>      lineItems    = new ArrayList<>();
    private final List<ColumnDef>  columnDefs = new ArrayList<>();
    private final Set<String>      knownColKeys = new HashSet<>();

    public MtParser(String rowSeqName)   { this.rowSeqName = rowSeqName; }

    public List<LineItem>     getLineItems()    { return lineItems; }
    public List<ColumnDef> getColumnDefs() { return columnDefs; }

    /**
     * Populates the instance fields from the SWIFT message.
     * Each rowSeqName block (e.g. TRAN / SUBBAL) becomes one row;
     * FIN-level fields are carried into every row.
     * parentSequences[i] holds the ancestor context (GENL + SUBSAFE outer + FIN level)
     * for display in the detail panel; sequences[i] holds only the row-sequence tags (used for deletion).
     */
    public void parse(AbstractMT mt) {
        lineItems.clear();
        columnDefs.clear();
        knownColKeys.clear();

        SwiftTagListBlock b4 = mt.getSwiftMessage().getBlock4();
        if (b4 == null || b4.getTags().isEmpty()) return;

        names  = SequenceNames.forMessage(mt);
        tagSeq = names.designatorsByTag(b4);


        if (WHOLE_MESSAGE.equals(rowSeqName)) {
            parseWholeMessage(b4);
        } else if ("61".equals(rowSeqName)) {
            parse61Mode(b4);
        } else if ("TRANS".equals(rowSeqName) || "CAOPTN".equals(rowSeqName)
                || "REQD".equals(rowSeqName) || "STAT".equals(rowSeqName)
                || "SECDET".equals(rowSeqName) || "VALDET".equals(rowSeqName) || "TRANSDET".equals(rowSeqName)) {
            parseTransMode(b4);
        } else {
            ParseState state = new ParseState();
            for (Tag t : b4.getTags()) processTag(t, state);
            // Truncated message: commit any row sequence that was never closed by :16S:
            if (state.tranData != null) {
                lineItems.add(new LineItem(state.tranData,
                        new SwiftTagListBlock(state.tranTags),
                        new SwiftTagListBlock(buildParentTags(state)), names));
            }
        }
    }

    /**
     * Statement mode (MT 940/950): each :61: tag starts a new row.
     * Tags before the first :61: are header fields inherited by every row.
     */
    private void parse61Mode(SwiftTagListBlock b4) {
        List<Tag>            headerTags   = new ArrayList<>();
        Map<String, String>  headerData   = new LinkedHashMap<>();
        Map<String, Integer> headerCounts = new LinkedHashMap<>();
        Map<String, String>  currentRow   = null;
        List<Tag>            currentTags  = null;
        Map<String, Integer> rowCounts    = null;
        int rowNum = 0;

        for (Tag t : b4.getTags()) {
            if (is61Tag(t)) {
                if (currentRow != null) commit61Row(currentRow, currentTags, headerTags);
                rowNum++;
                currentRow  = new LinkedHashMap<>(headerData);
                rowCounts   = new LinkedHashMap<>();
                currentTags = new ArrayList<>();
                currentRow.put(SEQ_KEY, "61 (" + rowNum + ")");
                registerTag(t, currentRow, rowCounts);
                currentTags.add(t);
            } else if (currentRow != null) {
                registerTag(t, currentRow, rowCounts);
                currentTags.add(t);
            } else {
                registerTag(t, headerData, headerCounts);
                headerTags.add(t);
            }
        }
        if (currentRow != null) commit61Row(currentRow, currentTags, headerTags);
    }

    private static boolean is61Tag(Tag t) {
        return "61".equals(t.getName() != null ? t.getName() : "");
    }

    private void commit61Row(Map<String, String> row, List<Tag> rowTags, List<Tag> headerTags) {
        lineItems.add(new LineItem(row, new SwiftTagListBlock(rowTags), new SwiftTagListBlock(new ArrayList<>(headerTags)), names));
    }

    /**
     * Multiple-line-item mode, mostly statements. Wrapper-less row mode (MT 537: TRANS, MT 564: CAOPTN, MT 530: REQD, MT 567: STAT,
     * MT 569: SECDET/VALDET/TRANSDET depending on message content): each
     * :16R:{rowSeqName}...:16S:{rowSeqName} block is one row. Unlike
     * MT 535/536 there is no SUBSAFE/FIN wrapper around the row sequence, so the row is
     * recognised wherever it occurs in block4 (right after GENL, or nested inside repeated
     * wrapper sequences such as USECU / SUMC / SUME / TRANSDET / VALDET, which are folded
     * into the header instead).
     * Tags before the first row sequence (e.g. GENL, USECU, CADETL) are header fields inherited by
     * every row; tags inside a row are labelled by their nearest enclosing 16R (TRANSDET, LINK,
     * SETPRTY, STAT, REAS, SECMOVE, CASHMOVE...).
     */
    private void parseTransMode(SwiftTagListBlock b4) {
        TransState s = new TransState();
        for (Tag t : b4.getTags()) {
            if (s.currentRow == null) onHeaderTag(t, s);
            else onRowTag(t, s);
        }

        // No row sequence occurred at all (e.g. an MT 564 notification with no CAOPTN block):
        // show the whole message as a single row instead of an empty table.
        if (s.rowNum == 0 && !s.headerData.isEmpty()) {
            s.headerData.put(SEQ_KEY, "MSG (1)");
            lineItems.add(new LineItem(s.headerData, new SwiftTagListBlock(new ArrayList<>(s.headerTags)),
                    new SwiftTagListBlock(new ArrayList<>()), names));
        }
    }

    /** A tag before the next row sequence: part of the header, or the start of a row. */
    private void onHeaderTag(Tag t, TransState s) {
        if ("16R".equals(t.getName()) && rowSeqName.equals(nvl(t.getValue()))) {
            s.rowNum++;
            s.currentRow  = new LinkedHashMap<>(s.headerData);
            s.rowCounts   = new LinkedHashMap<>();
            s.currentTags = new ArrayList<>();
            s.currentRow.put(SEQ_KEY, rowSeqName + " (" + s.rowNum + ")");
            s.rowDepth = 1;
            s.currentTags.add(t);
            return;
        }
        if (isDataTag(t)) registerTag(t, s.headerData, s.headerCounts);
        s.headerTags.add(t);
    }

    /** A tag inside a row sequence; the row ends when its 16S closes the outermost 16R. */
    private void onRowTag(Tag t, TransState s) {
        s.currentTags.add(t);
        if ("16R".equals(t.getName())) {
            s.rowDepth++;
        } else if ("16S".equals(t.getName())) {
            s.rowDepth--;
            if (s.rowDepth == 0) finishRow(s);
        } else {
            registerTag(t, s.currentRow, s.rowCounts);
        }
    }

    private void finishRow(TransState s) {
        lineItems.add(new LineItem(s.currentRow, new SwiftTagListBlock(s.currentTags),
                new SwiftTagListBlock(new ArrayList<>(s.headerTags)), names));
        s.currentRow  = null;
        s.currentTags = null;
        s.rowCounts   = null;
    }

    private static boolean isDataTag(Tag t) {
        return !"16R".equals(t.getName()) && !"16S".equals(t.getName());
    }

    /** Mutable state of {@link #parseTransMode}: the header collected so far and the row being read. */
    private static final class TransState {
        final List<Tag>            headerTags   = new ArrayList<>();
        final Map<String, String>  headerData   = new LinkedHashMap<>();
        final Map<String, Integer> headerCounts = new LinkedHashMap<>();
        Map<String, String>  currentRow  = null;
        List<Tag>            currentTags = null;
        Map<String, Integer> rowCounts   = null;
        int rowDepth = 0;
        int rowNum   = 0;
    }

    /** Whole-message mode: the entire block4 becomes one row (e.g. MT 540-548 settlement instructions). */
    private void parseWholeMessage(SwiftTagListBlock b4) {
        Map<String, String>  row       = new LinkedHashMap<>();
        Map<String, Integer> occCounts = new LinkedHashMap<>();
        for (Tag t : b4.getTags()) {
            if (isDataTag(t)) registerTag(t, row, occCounts);
        }

        if (!row.isEmpty()) {
            row.put(SEQ_KEY, "MSG (1)");
            lineItems.add(new LineItem(row, b4, new SwiftTagListBlock(new ArrayList<>()), names));
        }
    }

    // -----------------------------------------------------------------------
    // Tag dispatch
    // -----------------------------------------------------------------------

    private void processTag(Tag t, ParseState state) {
        if ("16R".equals(t.getName())) {
            processSegmentOpen(t, state);
        } else if ("16S".equals(t.getName())) {
            processSegmentClose(t, state);
        } else {
            processDataTag(t, state);
        }
    }

    // -----------------------------------------------------------------------
    // Segment open
    // -----------------------------------------------------------------------

    private void processSegmentOpen(Tag t, ParseState state) {
        String seg = nvl(t.getValue());
        int depth = state.segStack.size() + 1;

        Map<String, Integer> cnt = state.cntStack.peek();
        if (cnt == null) return;
        cnt.merge(seg, 1, Integer::sum);
        int idx = cnt.get(seg);
        String label = seg + " (" + idx + ")";

        state.segStack.push(seg);
        state.cntStack.push(new LinkedHashMap<>());

        collectAncestorOpen(t, state, seg, depth);
        processFinTranOpen(t, state, seg, depth, label);
    }

    private void collectAncestorOpen(Tag t, ParseState state, String seg, int depth) {
        collectGenlOpen(t, state, seg);
        collectSubSafeOpen(t, state, seg, depth);
    }

    private void collectGenlOpen(Tag t, ParseState state, String seg) {
        if (state.genlCollectDepth > 0) {
            state.genlTags.add(t);
            state.genlCollectDepth++;
        } else if ("GENL".equals(seg)) {
            state.genlCollectDepth = 1;
            state.genlTags.add(t);
        }
    }

    private void collectSubSafeOpen(Tag t, ParseState state, String seg, int depth) {
        if ("SUBSAFE".equals(seg) && state.subSafeDepth < 0) {
            state.subSafeDepth = depth;
            state.subSafeOuterTags = new ArrayList<>();
            state.subSafeOuterTags.add(t);
            state.subSafeData = new LinkedHashMap<>();
            state.subSafeOccCounts = new LinkedHashMap<>();
        } else if (isSubSafeOuterContext(state) && !"FIN".equals(seg)) {
            state.subSafeOuterTags.add(t);
        }
    }

    private void processFinTranOpen(Tag t, ParseState state, String seg, int depth, String label) {
        if ("FIN".equals(seg) && state.finContextData == null) {
            state.finContextData = new LinkedHashMap<>();
            state.finContextData.put(SEQ_KEY, label);
            state.finOccCounts = new LinkedHashMap<>();
            state.finDepth = depth;
            state.tranCount = 0;
            state.finLevelTags = new ArrayList<>();
            state.finLevelTags.add(t);
            state.finLevelFrozen = false;
        } else if (rowSeqName.equals(seg) && state.finContextData != null && state.tranData == null) {
            state.finLevelFrozen = true;
            state.tranCount++;
            state.tranData = new LinkedHashMap<>(state.genlData);
            state.tranData.putAll(state.subSafeData);
            state.tranData.putAll(state.finContextData);
            state.tranData.put(SEQ_KEY, rowSeqName + " (" + state.tranCount + ")");
            state.tranTags = new ArrayList<>();
            state.tranTags.add(t);
            state.tranOccCounts = new LinkedHashMap<>();
            state.tranDepth = depth;
        } else if (state.tranData != null) {
            state.tranTags.add(t);
        } else if (state.finLevelTags != null && !state.finLevelFrozen) {
            state.finLevelTags.add(t);
        }
    }

    // -----------------------------------------------------------------------
    // Segment close
    // -----------------------------------------------------------------------

    private void processSegmentClose(Tag t, ParseState state) {
        int curDep = state.segStack.size();
        String seg = nvl(t.getValue());

        if (state.tranData != null) state.tranTags.add(t);

        finalizeTranOnClose(state, seg, curDep);
        finalizeFinOnClose(state, seg, curDep);
        collectAncestorClose(t, state, seg, curDep);

        if (!state.segStack.isEmpty())    state.segStack.pop();
        if (state.cntStack.size() > 1)    state.cntStack.pop();
    }

    private void finalizeTranOnClose(ParseState state, String seg, int curDep) {
        if (!rowSeqName.equals(seg) || state.tranDepth != curDep || state.tranData == null) return;

        List<Tag> parentTags = buildParentTags(state);
        lineItems.add(new LineItem(state.tranData, new SwiftTagListBlock(state.tranTags), new SwiftTagListBlock(parentTags), names));

        state.tranData = null;
        state.tranTags = null;
        state.tranOccCounts = null;
        state.tranDepth = -1;
    }

    private List<Tag> buildParentTags(ParseState state) {
        List<Tag> parentTags = new ArrayList<>();
        parentTags.addAll(state.genlTags);
        parentTags.addAll(state.subSafeOuterTags);
        if (state.finLevelTags != null) parentTags.addAll(state.finLevelTags);
        return parentTags;
    }

    private void finalizeFinOnClose(ParseState state, String seg, int curDep) {
        if (!"FIN".equals(seg) || state.finDepth != curDep || state.finContextData == null) return;
        state.finContextData = null;
        state.finOccCounts = null;
        state.finDepth = -1;
        state.tranCount = 0;
        state.finLevelTags = null;
        state.finLevelFrozen = false;
    }

    private void collectAncestorClose(Tag t, ParseState state, String seg, int curDep) {
        collectGenlClose(t, state);
        collectSubSafeClose(t, state, seg, curDep);
        collectFinLevelClose(t, state, seg);
    }

    private void collectGenlClose(Tag t, ParseState state) {
        if (state.genlCollectDepth > 0) {
            state.genlTags.add(t);
            state.genlCollectDepth--;
        }
    }

    private void collectSubSafeClose(Tag t, ParseState state, String seg, int curDep) {
        if ("SUBSAFE".equals(seg) && state.subSafeDepth == curDep) {
            state.subSafeDepth = -1;
        } else if (isSubSafeOuterContext(state) && !"FIN".equals(seg)) {
            state.subSafeOuterTags.add(t);
        }
    }

    private void collectFinLevelClose(Tag t, ParseState state, String seg) {
        if (state.finLevelTags != null && !state.finLevelFrozen
                && !"FIN".equals(seg) && !rowSeqName.equals(seg)) {
            state.finLevelTags.add(t);
        }
    }

    // -----------------------------------------------------------------------
    // Data tag
    // -----------------------------------------------------------------------

    private void processDataTag(Tag t, ParseState state) {
        collectAncestorData(t, state);
        if (state.tranData != null) {
            registerTag(t, state.tranData, state.tranOccCounts);
            state.tranTags.add(t);
        } else if (state.finContextData != null) {
            registerTag(t, state.finContextData, state.finOccCounts);
            if (state.finLevelTags != null && !state.finLevelFrozen) state.finLevelTags.add(t);
        }
    }

    private void collectAncestorData(Tag t, ParseState state) {
        if (state.genlCollectDepth > 0) {
            state.genlTags.add(t);
            registerTag(t, state.genlData, state.genlOccCounts);
        } else if (isSubSafeOuterContext(state)) {
            state.subSafeOuterTags.add(t);
            registerTag(t, state.subSafeData, state.subSafeOccCounts);
        }
    }

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    /** True when we are inside a SUBSAFE block but outside any FIN. */
    private static boolean isSubSafeOuterContext(ParseState state) {
        return state.subSafeDepth >= 0
                && state.genlCollectDepth == 0
                && state.finContextData == null;
    }

    private static class ParseState {
        final Deque<String>              segStack      = new ArrayDeque<>();
        final Deque<Map<String, Integer>> cntStack     = new ArrayDeque<>();

        // FIN context (for table column data)
        Map<String, String>  finContextData = null;
        Map<String, Integer> finOccCounts   = null;
        int finDepth = -1;
        int tranCount = 0;

        // Current row sequence
        Map<String, String>  tranData      = null;
        List<Tag>            tranTags      = null;
        Map<String, Integer> tranOccCounts = null;
        int tranDepth = -1;

        // Ancestor context: GENL (collected via nesting depth counter)
        final List<Tag>            genlTags       = new ArrayList<>();
        int                  genlCollectDepth = 0;
        final Map<String, String>  genlData       = new LinkedHashMap<>();
        final Map<String, Integer> genlOccCounts  = new LinkedHashMap<>();

        // Ancestor context: SUBSAFE outer (tags in SUBSAFE but outside FIN)
        List<Tag>            subSafeOuterTags  = new ArrayList<>();
        int                  subSafeDepth      = -1;
        Map<String, String>  subSafeData       = new LinkedHashMap<>();
        Map<String, Integer> subSafeOccCounts  = new LinkedHashMap<>();

        // Ancestor context: FIN-level tags (outside row sequence, frozen on first row open)
        List<Tag> finLevelTags   = null;
        boolean   finLevelFrozen = false;

        ParseState() {
            cntStack.push(new LinkedHashMap<>());
        }
    }

    private void registerTag(Tag t,
                             Map<String, String> rowDataMap, Map<String, Integer> occCounts) {
        if (t == null) return;
        String seqLabel  = tagSeq.getOrDefault(t, "");
        String qualifier = lookups.extractQualifier(t);
        String tagName   = t.getName() != null ? t.getName() : "";
        String baseKey   = seqLabel + "\t" + tagName + "\t" + qualifier;

        int n = occCounts.merge(baseKey, 1, Integer::sum);
        String key = baseKey + "\t" + n;

        if (knownColKeys.add(key)) {
            String label = (seqLabel.isEmpty() ? "" : seqLabel.trim() + " ") + tagName.trim()
                    + (qualifier.isEmpty() ? "" : ":" + qualifier.trim())
                    + (n > 1 ? " (" + n + ")" : "");
            columnDefs.add(new ColumnDef(seqLabel, tagName, qualifier, n, label));
        }

        rowDataMap.put(key, lookups.valueWithoutQualifier(t));
    }

    private static String nvl(String s)        { return s != null ? s.trim() : ""; }
}