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
package com.mtanalyze.ui.view;

import static com.mtanalyze.util.I18n.tr;

import com.mtanalyze.config.CopyFormat;
import com.mtanalyze.model.LineItem;
import com.mtanalyze.model.LineItemListener;
import com.mtanalyze.model.SwiftMessage;
import com.mtanalyze.parser.HintDictionary;
import com.mtanalyze.profile.DataHelper;
import com.mtanalyze.ui.FilterSupport;
import com.mtanalyze.ui.ToolbarIcons;

import javax.swing.*;
import javax.swing.event.RowSorterEvent;
import javax.swing.table.*;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.util.*;
import java.util.List;
import java.util.function.Supplier;

/**
 * Compares the selected line items side by side: one row per field, one value column per line
 * item. Characters that differ from the first line item are highlighted.
 */
public final class DiffPanel extends JPanel implements LineItemListener {

    /** More columns than this cannot be read and take long to build. */
    private static final int MAX_ITEMS = 50;
    private static final int FIXED_COLS = 3;   // sequence, tag, qualifier
    private static final String SELECT_HINT = "diff.select";
    private static final String MT_COL_KEY = "\t_MT_\t\t1";
    private static final String CELL_STYLE = "border:1px solid #ccc;padding:4px 8px;vertical-align:top";

    private final transient HintDictionary dict;
    private final transient Supplier<CopyFormat> copyFormat;
    private final transient DataHelper dataHelper = new DataHelper();

    public DiffPanel(HintDictionary dict, Supplier<CopyFormat> copyFormat) {
        super(new BorderLayout());
        this.dict = dict;
        this.copyFormat = copyFormat;
        showHint(tr(SELECT_HINT));
    }

    @Override
    public void onSingleLineItem(LineItem entry, SwiftMessage message) {
        showHint(tr(SELECT_HINT));
    }

    @Override
    public void onMultipleLineItems(List<LineItem> entries) {
        if (entries.size() < 2) {
            showHint(tr(SELECT_HINT));
        } else if (entries.size() > MAX_ITEMS) {
            showHint(tr("diff.tooMany", MAX_ITEMS));
        } else {
            show(new JScrollPane(buildTable(buildModel(entries), entries.size())));
        }
    }

    @Override
    public void onDeselect() {
        showHint(tr(SELECT_HINT));
    }

    private void showHint(String text) {
        JLabel label = new JLabel(text, SwingConstants.CENTER);
        label.setForeground(UIManager.getColor("Label.disabledForeground"));
        show(label);
    }

    private void show(JComponent component) {
        removeAll();
        add(component, BorderLayout.CENTER);
        revalidate();
        repaint();
    }

    // -----------------------------------------------------------------------
    // Model
    // -----------------------------------------------------------------------

    /** One row per field of any line item, in the order the fields are first seen. */
    DefaultTableModel buildModel(List<LineItem> entries) {
        Map<String, String[]> rows = new LinkedHashMap<>();
        for (int i = 0; i < entries.size(); i++) addItem(rows, entries.get(i), FIXED_COLS + i, entries.size());

        List<String> columns = new ArrayList<>(Arrays.asList(
                tr("tag.col.sequence"), tr("tag.col.tag"), tr("tag.col.qualifier")));
        for (int i = 0; i < entries.size(); i++) columns.add(tr("diff.item", i + 1));
        DefaultTableModel model = new DefaultTableModel(columns.toArray(), 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        for (String[] row : rows.values()) model.addRow(row);
        return model;
    }

    private void addItem(Map<String, String[]> rows, LineItem item, int column, int items) {
        DefaultTableModel fields = new DefaultTableModel(new Object[]{"", "", "", ""}, 0);
        List<String[]> header = Collections.singletonList(new String[]{"MT", item.getValue(MT_COL_KEY)});
        dataHelper.refreshDetailTable(fields, item, false, header);

        Map<String, Integer> occurrences = new HashMap<>();
        for (int r = 0; r < fields.getRowCount(); r++) {
            String sequence  = text(fields.getValueAt(r, 0));
            String tag       = text(fields.getValueAt(r, 1));
            String qualifier = text(fields.getValueAt(r, 2));
            String field     = sequence + '\t' + tag + '\t' + qualifier;
            String key       = field + '\t' + occurrences.merge(field, 1, Integer::sum);
            String[] row = rows.computeIfAbsent(key, k -> {
                String[] empty = new String[FIXED_COLS + items];
                Arrays.fill(empty, "");
                empty[0] = sequence;
                empty[1] = tag;
                empty[2] = qualifier;
                return empty;
            });
            row[column] = text(fields.getValueAt(r, 3));
        }
    }

    // -----------------------------------------------------------------------
    // Table
    // -----------------------------------------------------------------------

    private JTable buildTable(DefaultTableModel model, int items) {
        JTable table = new JTable(model);
        TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(model);
        table.setRowSorter(sorter);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.setRowHeight(22);
        table.setFillsViewportHeight(true);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);

        DiffRenderer renderer = new DiffRenderer();
        int[] widths = {80, 60, 100};
        for (int i = 0; i < table.getColumnCount(); i++) {
            TableColumn column = table.getColumnModel().getColumn(i);
            column.setPreferredWidth(i < FIXED_COLS ? widths[i] : 220);
            column.setCellRenderer(renderer);
        }
        sorter.addRowSorterListener(e -> {
            if (e.getType() == RowSorterEvent.Type.SORTED) adjustRowHeights(table);
        });
        SwingUtilities.invokeLater(() -> adjustRowHeights(table));
        addPopup(table, sorter, items);
        return table;
    }

    private static void adjustRowHeights(JTable table) {
        for (int row = 0; row < table.getRowCount(); row++) {
            int height = table.getRowHeight();
            for (int column = 0; column < table.getColumnCount(); column++) {
                Component c = table.prepareRenderer(table.getCellRenderer(row, column), row, column);
                height = Math.max(height, c.getPreferredSize().height);
            }
            table.setRowHeight(row, height);
        }
    }

    private void addPopup(JTable table, TableRowSorter<DefaultTableModel> sorter, int items) {
        JMenuItem copyCell = new JMenuItem(tr("common.copy"), ToolbarIcons.menuCopy());
        copyCell.addActionListener(e -> copyToClipboard(new java.awt.datatransfer.StringSelection(
                text(table.getValueAt(table.getSelectedRow(), table.getSelectedColumn())))));
        JMenuItem copyTable = new JMenuItem(tr("common.copyTable"), ToolbarIcons.menuCopyTable());
        copyTable.addActionListener(e -> copyToClipboard(transferable(
                FilterSupport.buildTableText(table, copyFormat.get()), htmlTable(table))));
        JCheckBoxMenuItem onlyDifferences = new JCheckBoxMenuItem(tr("diff.onlyDifferences"), ToolbarIcons.menuDiff());
        onlyDifferences.addActionListener(e ->
                sorter.setRowFilter(onlyDifferences.isSelected() ? differences(items) : null));

        JPopupMenu popup = new JPopupMenu();
        popup.add(copyCell);
        popup.add(copyTable);
        popup.addSeparator();
        popup.add(onlyDifferences);
        table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mousePressed (java.awt.event.MouseEvent e) { maybeShow(e); }
            @Override public void mouseReleased(java.awt.event.MouseEvent e) { maybeShow(e); }
            private void maybeShow(java.awt.event.MouseEvent e) {
                if (!e.isPopupTrigger()) return;
                int row = table.rowAtPoint(e.getPoint());
                int column = table.columnAtPoint(e.getPoint());
                if (row >= 0 && column >= 0) table.changeSelection(row, column, false, false);
                copyCell.setEnabled(table.getSelectedRow() >= 0 && table.getSelectedColumn() >= 0);
                popup.show(e.getComponent(), e.getX(), e.getY());
            }
        });
    }

    private static RowFilter<DefaultTableModel, Integer> differences(int items) {
        return new RowFilter<DefaultTableModel, Integer>() {
            @Override
            public boolean include(RowFilter.Entry<? extends DefaultTableModel, ? extends Integer> entry) {
                return differs(entry.getModel(), entry.getIdentifier(), items);
            }
        };
    }

    static boolean differs(TableModel model, int row, int items) {
        Object first = model.getValueAt(row, FIXED_COLS);
        for (int i = 1; i < items; i++) {
            if (!Objects.equals(first, model.getValueAt(row, FIXED_COLS + i))) return true;
        }
        return false;
    }

    /** The cell as HTML; in a row with differences the first value is bold, the others are marked. */
    private static String cellHtml(TableModel model, int row, int column) {
        String value = text(model.getValueAt(row, column));
        boolean compared = column >= FIXED_COLS && differs(model, row, model.getColumnCount() - FIXED_COLS);
        if (!compared) return escape(value);
        if (column == FIXED_COLS) return "<b>" + escape(value) + "</b>";
        return markDifference(value, text(model.getValueAt(row, FIXED_COLS)));
    }

    /** Marks what is left of {@code value} between the start and the end it shares with {@code reference}. */
    static String markDifference(String value, String reference) {
        if (value.equals(reference)) return escape(value);
        int max = Math.min(value.length(), reference.length());
        int head = 0;
        while (head < max && value.charAt(head) == reference.charAt(head)) head++;
        int tail = 0;
        while (tail < max - head
                && value.charAt(value.length() - 1 - tail) == reference.charAt(reference.length() - 1 - tail)) {
            tail++;
        }
        String middle = value.substring(head, value.length() - tail);
        String marked = middle.isEmpty() ? ""
                : "<span style=\"background-color:#FFE082;color:#0000CC;text-decoration:underline\">"
                  + escape(middle) + "</span>";
        return escape(value.substring(0, head)) + marked + escape(value.substring(value.length() - tail));
    }

    // -----------------------------------------------------------------------
    // Clipboard
    // -----------------------------------------------------------------------

    /** The visible rows with their highlighting, for pasting into Word or Outlook. */
    private static String htmlTable(JTable table) {
        StringBuilder html = new StringBuilder("<table style=\"border-collapse:collapse;font-size:12px\"><tr>");
        for (int column = 0; column < table.getColumnCount(); column++) {
            html.append("<th style=\"").append(CELL_STYLE).append("\">")
                .append(escape(table.getColumnName(column))).append("</th>");
        }
        html.append("</tr>");
        for (int row = 0; row < table.getRowCount(); row++) {
            html.append("<tr>");
            for (int column = 0; column < table.getColumnCount(); column++) {
                html.append("<td style=\"").append(CELL_STYLE).append("\">")
                    .append(cellHtml(table.getModel(), table.convertRowIndexToModel(row),
                            table.convertColumnIndexToModel(column)))
                    .append("</td>");
            }
            html.append("</tr>");
        }
        return html.append("</table>").toString();
    }

    private static Transferable transferable(String plain, String html) {
        DataFlavor htmlFlavor = new DataFlavor("text/html;class=java.lang.String", "HTML");
        return new Transferable() {
            @Override public DataFlavor[] getTransferDataFlavors() {
                return new DataFlavor[]{htmlFlavor, DataFlavor.stringFlavor};
            }
            @Override public boolean isDataFlavorSupported(DataFlavor flavor) {
                return htmlFlavor.equals(flavor) || DataFlavor.stringFlavor.equals(flavor);
            }
            @Override public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
                if (!isDataFlavorSupported(flavor)) throw new UnsupportedFlavorException(flavor);
                return htmlFlavor.equals(flavor) ? html : plain;
            }
        };
    }

    private static void copyToClipboard(Transferable content) {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(content, null);
    }

    // -----------------------------------------------------------------------

    private static String text(Object value) { return value != null ? value.toString().trim() : ""; }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\n", "<br>");
    }

    private final class DiffRenderer extends DefaultTableCellRenderer {

        DiffRenderer() {
            setVerticalAlignment(TOP);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean isSelected, boolean hasFocus, int row, int column) {
            super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            int modelColumn = table.convertColumnIndexToModel(column);
            setText("<html>" + cellHtml(table.getModel(), table.convertRowIndexToModel(row), modelColumn)
                    + "</html>");
            setToolTipText(tooltip(modelColumn, text(value)));
            return this;
        }

        private String tooltip(int column, String value) {
            if (value.isEmpty()) return null;
            String description = null;
            if (column == 1) description = dict.tagDescription(value);
            else if (column == 2) description = dict.qualifierDescription(value);
            else if (column >= FIXED_COLS) description = "<html>" + escape(value) + "</html>";
            return description == null || description.isEmpty() ? null : description;
        }
    }
}
