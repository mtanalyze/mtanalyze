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

import javax.swing.*;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.util.*;

public final class FilterSupport {

    private FilterSupport() {}

    public static boolean passesDropFilter(
            RowFilter.Entry<?, ?> e, Map<Integer, Set<String>> filters) {
        for (Map.Entry<Integer, Set<String>> f : filters.entrySet()) {
            Object v = e.getValue(f.getKey());
            if (!f.getValue().contains(v != null ? v.toString() : "")) return false;
        }
        return true;
    }

    public static String buildTableTsv(JTable table) {
        int cols = table.getColumnCount();
        int rows = table.getRowCount();
        StringBuilder sb = new StringBuilder();
        for (int c = 0; c < cols; c++) {
            if (c > 0) sb.append('\t');
            sb.append(table.getColumnName(c));
        }
        sb.append('\n');
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                if (c > 0) sb.append('\t');
                Object val = table.getValueAt(r, c);
                sb.append(val != null ? val.toString().replace("\t", " ").replace("\n", " ") : "");
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    public static JMenuItem makeCopyCellItem(JTable table) {
        JMenuItem item = new JMenuItem("Copy", ToolbarIcons.menuCopy());
        item.addActionListener(e -> {
            int row = table.getSelectedRow();
            int col = table.getSelectedColumn();
            if (row < 0 || col < 0 || table.getColumnCount() == 0) return;
            Object val = table.getValueAt(row, col);
            Toolkit.getDefaultToolkit().getSystemClipboard()
                   .setContents(new StringSelection(val != null ? val.toString() : ""), null);
        });
        return item;
    }

    public static void copyTableToClipboard(JTable table) {
        if (table.getRowCount() == 0) return;
        Toolkit.getDefaultToolkit().getSystemClipboard()
               .setContents(new StringSelection(buildTableTsv(table)), null);
    }

    public static void installFilterRowsInScrollPane(JScrollPane scrollPane, JTableHeader tableHeader,
                                                     JComponent filterRow) {
        if (scrollPane == null) return;
        JPanel colHdr = new JPanel(new BorderLayout());
        colHdr.add(tableHeader,  BorderLayout.NORTH);
        colHdr.add(filterRow,    BorderLayout.SOUTH);
        scrollPane.setColumnHeaderView(colHdr);
    }

    public static void addSortMenuItems(JPopupMenu popup, TableRowSorter<?> sorter, int modelCol) {
        JMenuItem sortAsc  = new JMenuItem("Sort ascending",  ToolbarIcons.menuSortAsc());
        sortAsc.addActionListener(ae -> sorter.setSortKeys(Collections.singletonList(
                new RowSorter.SortKey(modelCol, SortOrder.ASCENDING))));
        JMenuItem sortDesc = new JMenuItem("Sort descending", ToolbarIcons.menuSortDesc());
        sortDesc.addActionListener(ae -> sorter.setSortKeys(Collections.singletonList(
                new RowSorter.SortKey(modelCol, SortOrder.DESCENDING))));
        JMenuItem sortReset = new JMenuItem("Clear sort", ToolbarIcons.menuSortClear());
        sortReset.addActionListener(ae -> sorter.setSortKeys(null));
        popup.add(sortAsc);
        popup.add(sortDesc);
        popup.add(sortReset);
    }

    public static JLabel makeMatchLabel() {
        JLabel label = new JLabel("  ");
        label.setFont(label.getFont().deriveFont(11f));
        return label;
    }

    public static JButton makeClearButton(JTextField field) {
        JButton btn = new JButton("✕");
        btn.setMargin(new Insets(1, 4, 1, 4));
        btn.setFont(btn.getFont().deriveFont(11f));
        btn.setToolTipText("Clear search");
        btn.addActionListener(e -> field.setText(""));
        return btn;
    }
}