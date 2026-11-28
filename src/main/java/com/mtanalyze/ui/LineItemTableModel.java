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

import com.mtanalyze.model.LineItem;

import javax.swing.table.AbstractTableModel;
import java.util.List;
import java.util.Collections;
import java.util.ArrayList;

/**
 * Live-view {@link AbstractTableModel} backed by the panel's entry list.
 * Reads directly from the list — no data copy.
 */
final class LineItemTableModel extends AbstractTableModel {

    private final transient List<LineItem> allLineItems;
    private transient List<ColumnDef>   visibleCols = Collections.emptyList();

    LineItemTableModel(List<LineItem> allLineItems) {
        this.allLineItems = allLineItems;
    }

    /** Replaces the visible column set, then fires fireTableStructureChanged(). */
    void update(List<ColumnDef> visible) {
        this.visibleCols = Collections.unmodifiableList(new ArrayList<>(visible));
        fireTableStructureChanged();
    }

    @Override public int     getRowCount()               { return allLineItems.size(); }
    @Override public int     getColumnCount()            { return visibleCols.size(); }
    @Override public String  getColumnName(int c)        { return visibleCols.get(c).label; }
    @Override
    public Object getValueAt(int r, int c) {
        if (r < 0 || c < 0 || c >= visibleCols.size() || r >= allLineItems.size()) return "";
        return allLineItems.get(r).getValue(visibleCols.get(c).key);
    }
}