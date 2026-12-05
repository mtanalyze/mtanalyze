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


import com.mtanalyze.model.LineItem;
import com.mtanalyze.model.LineItemListener;
import com.mtanalyze.model.SwiftMessage;
import com.mtanalyze.ui.LineItemPanel;
import com.mtanalyze.parser.HintDictionary;
import com.mtanalyze.profile.DataHelper;
import com.mtanalyze.ui.ColumnDef;
import com.mtanalyze.ui.FilterSupport;
import com.mtanalyze.ui.ToolbarIcons;
import com.mtanalyze.ui.ToolWindowButton;
import com.mtanalyze.ui.filter.ColumnFilterRow;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.*;
import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.function.Consumer;
import java.util.prefs.Preferences;

public class TagView extends RoundedPanel implements LineItemListener {

    // -----------------------------------------------------------------------
    // Host interface – callbacks to the surrounding application
    // -----------------------------------------------------------------------
    public interface Host {
        JMenuItem makeCopyCellItem(JTable table, int viewRow, int viewCol);
        JMenuItem makeCopyTableItem(JTable table);
    }

    // -----------------------------------------------------------------------
    // Constants
    // -----------------------------------------------------------------------
    private static final int    DETAIL_MIN_WIDTH            = 380;
    private static final String MT_COL_KEY   = "\t_MT_\t\t1";
    private static final String FILE_COL_KEY = "\t_FILE_\t\t1";
    private static final String MT_COL_LABEL = "MT";
    private static final String COL_SEQUENCE  = tr("tag.col.sequence");
    private static final String COL_TAG       = tr("tag.col.tag");
    private static final String COL_QUALIFIER = tr("tag.col.qualifier");
    private static final String COL_VALUE     = tr("tag.col.value");
    private static final String COL_COMPONENT = tr("tag.col.component");
    private static final String LABEL_COMPONENTS            = tr("detail.components");
    private static final String PREF_DETAIL_COL_VIS_TV      = "detail_col_vis_tv";
    private static final String PREF_DETAIL_COL_VIS_COMP    = "detail_col_vis_comp";


    // -----------------------------------------------------------------------
    // Dependencies
    // -----------------------------------------------------------------------
    private final transient Host               host;
    private final transient Preferences        prefs;
    private final transient HintDictionary dict;

    // -----------------------------------------------------------------------
    // Table
    // -----------------------------------------------------------------------
    private DefaultTableModel                              tranDetailModel;
    private JTable                                         tranDetailTable;
    private final JScrollPane                              detailScrollPane;
    private transient TableRowSorter<DefaultTableModel>    detailRowSorter;
    private ColumnFilterRow                                detailColumnFilterRow;
    private transient WrapValueRenderer                    detailWrapRenderer;

    private final transient DataHelper         dataHelper         = new DataHelper();

    // -----------------------------------------------------------------------
    // State
    // -----------------------------------------------------------------------
    private transient LineItem              currentLineItem;
    private transient Consumer<Boolean>  onComponentsToggled;
    protected boolean                    showComponents;
    private boolean[]           detailColVisible;

    // -----------------------------------------------------------------------
    // Toolbar controls
    // -----------------------------------------------------------------------
    private ToolWindowButton btnComp;

    // -----------------------------------------------------------------------
    // Constructor
    // -----------------------------------------------------------------------
    public TagView(Host host, Preferences prefs, HintDictionary dict) {
        super(new BorderLayout(4, 4));
        this.showComponents = false;
        this.host  = host;
        this.prefs = prefs;
        this.dict  = dict;
        setBorder(new EmptyBorder(6, 6, 6, 6));
        setMinimumSize(new Dimension(DETAIL_MIN_WIDTH, 0));

        setupTable();
        setupComponentsToggle();

        detailScrollPane = new JScrollPane();
        detailScrollPane.setViewportView(tranDetailTable);
        tranDetailTable.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                if (detailColumnFilterRow != null) detailColumnFilterRow.refreshLayout();
            }
        });
        add(detailScrollPane, BorderLayout.CENTER);
    }

    // -----------------------------------------------------------------------
    // Public API
    // -----------------------------------------------------------------------
    public JTable            getTable()              { return tranDetailTable; }
    public ToolWindowButton  componentsToggle()      { return btnComp; }
    public boolean           isComponentsMode()      { return showComponents; }

    public void setOnComponentsToggled(Consumer<Boolean> callback) { this.onComponentsToggled = callback; }
    public void setComponentsButtonSelected(boolean selected)      { btnComp.setSelected(selected); }

    public void clear() {
        currentLineItem = null;
        tranDetailModel.setRowCount(0);
    }

    public void rebuildModel(boolean withComponents) {
        showComponents  = withComponents;
        tranDetailModel = buildDetailTableModel(withComponents);
        tranDetailTable.setModel(tranDetailModel);
        loadDetailColVisible();
        applyDetailColVisibility();
        setupDetailSorterAndRenderer();
        if (currentLineItem != null) refreshFromCurrentLineItem();
        else applyDetailFilters();
    }

    // -----------------------------------------------------------------------
    // LineItemListener
    // -----------------------------------------------------------------------

    @Override
    public void onSingleLineItem(LineItem entry, SwiftMessage message) {
        currentLineItem = entry;
        refreshFromCurrentLineItem();
    }

    @Override public void onMultipleLineItems(List<LineItem> entries) { clear(); }
    @Override public void onDeselect()                           { clear(); }

    private void refreshFromCurrentLineItem() {
        dataHelper.refreshDetailTable(tranDetailModel, currentLineItem, showComponents,
                buildHeaders(currentLineItem));
        updateFilterValues();
        applyDetailFilters();
    }

    private static List<String[]> buildHeaders(LineItem entry) {
        List<String[]> h = new ArrayList<>();
        String mt = entry.getValue(MT_COL_KEY);
        String fn = entry.getValue(FILE_COL_KEY);
        if (!mt.isEmpty()) h.add(new String[]{MT_COL_LABEL, mt});
        if (!fn.isEmpty()) h.add(new String[]{tr("header.file"), fn});
        return h;
    }

    public void updateFilterValues() {
        if (detailColumnFilterRow == null || tranDetailModel == null) return;
        detailColumnFilterRow.updateColumnValues(tranDetailModel);
    }

    public JPopupMenu buildContextMenu(int viewRow, int viewCol) {
        return buildDetailContextMenu(tranDetailTable, viewRow, viewCol);
    }

    /** Index of the tag shown by column {@code cd} within {@code item.fullDisplaySequence()}, or -1. */
    public int findTagIndex(LineItem item, ColumnDef cd) {
        return dataHelper.findTagIndex(item, cd.seqLabel, cd.tagName, cd.qualifier, cd.occurrence);
    }

    // -----------------------------------------------------------------------
    // Setup
    // -----------------------------------------------------------------------
    private void setupTable() {
        tranDetailModel       = buildDetailTableModel(showComponents);
        detailColumnFilterRow = new ColumnFilterRow(this::applyDetailFilters);

        tranDetailTable = new JTable(tranDetailModel) {
            @Override
            protected void configureEnclosingScrollPane() {
                super.configureEnclosingScrollPane();
                FilterSupport.installFilterRowsInScrollPane(detailScrollPane, getTableHeader(), detailColumnFilterRow);
            }
        };
        tranDetailTable.setRowHeight(22);
        tranDetailTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tranDetailTable.setFillsViewportHeight(true);
        tranDetailTable.getTableHeader().setReorderingAllowed(false);
        attachDetailPopup(tranDetailTable);
        loadDetailColVisible();
        applyDetailColVisibility();
        setupDetailSorterAndRenderer();
    }

    private void setupComponentsToggle() {
        btnComp = new ToolWindowButton(LABEL_COMPONENTS, ToolbarIcons.splitValues());
        btnComp.addActionListener(e -> {
            if (onComponentsToggled != null) onComponentsToggled.accept(btnComp.isSelected());
        });
    }

    // -----------------------------------------------------------------------
    // Table model
    // -----------------------------------------------------------------------
    private DefaultTableModel buildDetailTableModel(boolean withComponents) {
        String[] cols = withComponents
            ? new String[]{COL_SEQUENCE, COL_TAG, COL_QUALIFIER, COL_COMPONENT, COL_VALUE}
            : new String[]{COL_SEQUENCE, COL_TAG, COL_QUALIFIER, COL_VALUE};
        return new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
    }

    // -----------------------------------------------------------------------
    // Sorter and renderer
    // -----------------------------------------------------------------------
    private void setupDetailSorterAndRenderer() {
        detailRowSorter = new TableRowSorter<>(tranDetailModel);
        tranDetailTable.setRowSorter(detailRowSorter);
        detailRowSorter.addRowSorterListener(e -> repackDetailRows());
        tranDetailTable.getTableHeader().addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mousePressed (java.awt.event.MouseEvent e) { maybeShowDetailHeaderPopup(e); }
            @Override public void mouseReleased(java.awt.event.MouseEvent e) { maybeShowDetailHeaderPopup(e); }
        });

        DictionaryTooltipRenderer hlr = new DictionaryTooltipRenderer();
        int last = tranDetailTable.getColumnCount() - 1;
        for (int i = 0; i < last; i++)
            tranDetailTable.getColumnModel().getColumn(i).setCellRenderer(hlr);
        detailWrapRenderer = new WrapValueRenderer(dict);
        tranDetailTable.getColumnModel().getColumn(last).setCellRenderer(detailWrapRenderer);

        tranDetailTable.getColumnModel().addColumnModelListener(
            LineItemPanel.columnMarginListener(this::repackDetailRows));
        if (detailColumnFilterRow != null) rebuildDetailFilterRows();
    }

    private void maybeShowDetailHeaderPopup(java.awt.event.MouseEvent e) {
        if (!e.isPopupTrigger()) return;
        int viewCol = tranDetailTable.getTableHeader().columnAtPoint(e.getPoint());
        if (viewCol < 0) return;
        int modelCol = tranDetailTable.convertColumnIndexToModel(viewCol);
        JPopupMenu popup = new JPopupMenu();
        FilterSupport.addSortMenuItems(popup, detailRowSorter, modelCol);
        popup.show(e.getComponent(), e.getX(), e.getY());
    }

    private void repackDetailRows() {
        if (tranDetailTable == null || detailWrapRenderer == null) return;
        if (tranDetailModel == null || tranDetailModel.getRowCount() == 0) return;
        int valueCol = findDetailValueColumn();
        if (valueCol < 0) return;
        int colW = tranDetailTable.getColumnModel().getColumn(valueCol).getWidth();
        JTextArea probe = detailWrapRenderer.getProbeArea();
        probe.setFont(tranDetailTable.getFont());
        for (int vr = 0; vr < tranDetailTable.getRowCount(); vr++) {
            Object val = tranDetailTable.getValueAt(vr, valueCol);
            probe.setText(val != null ? val.toString() : "");
            probe.setSize(Math.max(1, colW), Short.MAX_VALUE);
            int h = Math.max(22, probe.getPreferredSize().height + 4);
            tranDetailTable.setRowHeight(vr, h);
        }
    }

    private int findDetailValueColumn() {
        for (int c = 0; c < tranDetailTable.getColumnCount(); c++) {
            if (COL_VALUE.equals(tranDetailTable.getColumnName(c))) return c;
        }
        return -1;
    }

    // -----------------------------------------------------------------------
    // Context menu
    // -----------------------------------------------------------------------
    private void attachDetailPopup(JTable table) {
        table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mousePressed (java.awt.event.MouseEvent e) { maybeShow(e); }
            @Override public void mouseReleased(java.awt.event.MouseEvent e) { maybeShow(e); }
            private void maybeShow(java.awt.event.MouseEvent e) {
                if (!e.isPopupTrigger()) return;
                int viewRow = table.rowAtPoint(e.getPoint());
                int viewCol = table.columnAtPoint(e.getPoint());
                if (viewRow < 0 || viewCol < 0) return;
                table.setRowSelectionInterval(viewRow, viewRow);
                buildDetailContextMenu(table, viewRow, viewCol)
                    .show(e.getComponent(), e.getX(), e.getY());
            }
        });
    }

    private JPopupMenu buildDetailContextMenu(JTable table, int viewRow, int viewCol) {
        JPopupMenu popup = new JPopupMenu();
        popup.add(host.makeCopyCellItem(table, viewRow, viewCol));
        popup.add(host.makeCopyTableItem(table));
        return popup;
    }

    // -----------------------------------------------------------------------
    // Filtering
    // -----------------------------------------------------------------------
    private void rebuildDetailFilterRows() {
        if (detailColumnFilterRow == null || tranDetailModel == null) return;
        TableColumnModel tcm = tranDetailTable.getColumnModel();
        detailColumnFilterRow.rebuild(tcm, tranDetailModel);
    }

    private void applyDetailFilters() {
        if (detailRowSorter == null) return;
        List<RowFilter<DefaultTableModel, Integer>> filters = new ArrayList<>();
        buildDetailDropFilter(filters);
        applyDetailRowFilter(filters);
        tranDetailTable.repaint();
    }

    private void buildDetailDropFilter(List<RowFilter<DefaultTableModel, Integer>> filters) {
        if (detailColumnFilterRow == null) return;
        Map<Integer, Set<String>> dropFilters = detailColumnFilterRow.getActiveFilters();
        if (dropFilters.isEmpty()) return;
        filters.add(new RowFilter<DefaultTableModel, Integer>() {
            @Override
            public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> e) {
                return FilterSupport.passesDropFilter(e, dropFilters);
            }
        });
    }

    private void applyDetailRowFilter(List<RowFilter<DefaultTableModel, Integer>> filters) {
        if (filters.isEmpty()) {
            detailRowSorter.setRowFilter(null);
        } else if (filters.size() == 1) {
            detailRowSorter.setRowFilter(filters.get(0));
        } else {
            detailRowSorter.setRowFilter(RowFilter.andFilter(filters));
        }
    }

    // -----------------------------------------------------------------------
    // Column visibility
    // -----------------------------------------------------------------------
    private void loadDetailColVisible() {
        int n = tranDetailModel.getColumnCount();
        String key = showComponents ? PREF_DETAIL_COL_VIS_COMP : PREF_DETAIL_COL_VIS_TV;
        String saved = prefs.get(key, "");
        String[] parts = saved.isEmpty() ? new String[0] : saved.split(",", -1);
        detailColVisible = new boolean[n];
        for (int i = 0; i < n; i++)
            detailColVisible[i] = (i >= parts.length) || "1".equals(parts[i]);
    }

    private void applyDetailColVisibility() {
        if (detailColVisible == null) loadDetailColVisible();
        TableColumnModel tcm = tranDetailTable.getColumnModel();
        for (int i = 0; i < tcm.getColumnCount(); i++) {
            boolean vis = (i < detailColVisible.length) && detailColVisible[i];
            applyDetailColWidth(tcm.getColumn(i), i, vis);
        }
    }

    private void applyDetailColWidth(TableColumn col, int idx, boolean visible) {
        if (!visible) {
            col.setMinWidth(0); col.setMaxWidth(0); col.setPreferredWidth(0);
        } else {
            col.setMinWidth(15);
            col.setMaxWidth(Integer.MAX_VALUE);
            col.setPreferredWidth(defaultDetailColWidth(idx));
        }
    }

    private int defaultDetailColWidth(int colIndex) {
        switch (colIndex) {
            case 0:
            case 2:  return 80;
            case 1:  return 50;
            case 3:  return showComponents ? 130 : 350;
            case 4:  return 250;
            default: return 100;
        }
    }

    // -----------------------------------------------------------------------
    // Cell renderers
    // -----------------------------------------------------------------------

    private static class WrapValueRenderer implements TableCellRenderer {

        private final JTextArea area = new JTextArea();
        private final HintDictionary dict;

        WrapValueRenderer(HintDictionary dict) {
            this.dict       = dict;
            area.setLineWrap(true);
            area.setWrapStyleWord(true);
            area.setOpaque(true);
            area.setMargin(new Insets(0, 0, 0, 0));
            area.setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
        }

        JTextArea getProbeArea() { return area; }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean isSelected, boolean hasFocus, int row, int col) {
            String text = value != null ? value.toString() : "";
            area.setText(text);
            area.setFont(table.getFont());
            if (isSelected) {
                area.setBackground(table.getSelectionBackground());
                area.setForeground(table.getSelectionForeground());
            } else {
                Color alt = UIManager.getColor("Table.alternateRowColor");
                area.setBackground(alt != null && row % 2 != 0 ? alt : table.getBackground());
                area.setForeground(table.getForeground());
            }
            area.setToolTipText(LineItemPanel.HighlightCellRenderer.resolveValueTooltip(table, text, row, dict));
            return area;
        }
    }

    private class DictionaryTooltipRenderer extends LineItemPanel.HighlightCellRenderer {

        DictionaryTooltipRenderer() {
            super(() -> "");
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean isSelected, boolean hasFocus, int row, int col) {
            super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, col);
            setToolTipText(resolveTooltip(table, value, row, col));
            return this;
        }

        private String resolveTooltip(JTable table, Object value, int row, int col) {
            if (value == null) return null;
            String text = value.toString().trim();
            if (text.isEmpty()) return null;
            String colName = table.getColumnName(col);
            if (COL_SEQUENCE.equals(colName))  return dict.tagDescription(text);
            if (COL_TAG.equals(colName))       return dict.tagDescription(text);
            if (COL_QUALIFIER.equals(colName)) return dict.qualifierDescription(text);
            if (COL_COMPONENT.equals(colName)) return dict.componentDescription(text);
            if (COL_VALUE.equals(colName))     return resolveValueTooltip(table, text, row, dict);
            return null;
        }
    }
}