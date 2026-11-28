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
package com.mtanalyze.model;

import com.mtanalyze.parser.SequenceNames;
import com.prowidesoftware.swift.model.SwiftTagListBlock;
import com.prowidesoftware.swift.model.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * One row in the entry table: a line item of a statement, i.e. one occurrence of the
 * repeating row sequence (e.g. one {@code TRAN} of an MT 536), or the whole message for
 * types without a repeating sequence (e.g. MT 540-548).
 * Wraps the flat key/value data together with the two SWIFT block contexts needed for
 * display and deletion.
 * {@code data} is mutable so that synthetic columns (MT type, file, entry type)
 * can be added after parsing.
 */
public final class LineItem {
    private final Map<String, String> data;
    private final SwiftTagListBlock sequence;
    private final SwiftTagListBlock parentContext;
    private final SequenceNames names;

    public LineItem(Map<String, String> data,
            SwiftTagListBlock sequence,
            SwiftTagListBlock parentContext,
            SequenceNames names) {
        this.data = data;
        this.sequence = sequence;
        this.parentContext = parentContext;
        this.names = names;
    }

    public Map<String, String> data() { return data; }
    public SwiftTagListBlock sequence() { return sequence; }
    public SwiftTagListBlock parentContext() { return parentContext; }
    public SequenceNames names() { return names; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof LineItem)) return false;
        LineItem other = (LineItem) o;
        return Objects.equals(data, other.data) && Objects.equals(sequence, other.sequence)
                && Objects.equals(parentContext, other.parentContext) && Objects.equals(names, other.names);
    }

    @Override
    public int hashCode() {
        return Objects.hash(data, sequence, parentContext, names);
    }

    @Override
    public String toString() {
        return "LineItem[data=" + data + ", sequence=" + sequence
                + ", parentContext=" + parentContext + ", names=" + names + "]";
    }

    public String getValue(String key) {
        return data.getOrDefault(key, "");
    }

    /** Combined block used for tag display: parentContext tags followed by sequence tags. */
    public SwiftTagListBlock fullDisplaySequence() {
        List<Tag> tags = new ArrayList<>(parentContext.getTags());
        tags.addAll(sequence.getTags());
        return new SwiftTagListBlock(tags);
    }
}