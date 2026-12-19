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

import com.mtanalyze.parser.HintDictionary;
import com.mtanalyze.ui.view.PanelDecor;
import com.mtanalyze.ui.view.RoundedPanel;
import com.mtanalyze.ui.filter.ColumnFilterRow;

import javax.swing.*;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import javax.swing.event.ChangeEvent;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.TableColumnModelEvent;
import javax.swing.event.TableColumnModelListener;
import javax.swing.table.*;

import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.KeyEvent;
import java.io.File;
import java.net.URI;
import java.util.*;
import java.util.List;
import java.util.prefs.Preferences;
import java.util.stream.Collectors;

/**
 * Panel that shows the parsed MT entries in a filterable, sortable table.
 * All interactions with the rest of the application (detail panel,
 * file loading) are routed through the {@link Host} callback interface.
 */
public class LineItemPanel extends JPanel {

    // -----------------------------------------------------------------------
    // Host interface – callbacks to the surrounding application
    // -----------------------------------------------------------------------
    public interface Host {
        void onRowSelected(int modelRow);
        void onMultipleRowsSelected(List<LineItem> entries);
        void onRowDeselected();
        void onFilesDropped(List<File> files);
        void focusDetailTag(LineItem item, ColumnDef cd);
        void switchDetailCard(String card);
        void showAppendTextDialog();
        void appendFile();
        void maskAmounts();
        void copyTable(JTable table);
        void setStatus(String message);
    }

    // -----------------------------------------------------------------------
    // Preference-key bundle
    // -----------------------------------------------------------------------
    public static final class PrefKeys {
        private final String colOrder;
        private final String colVis;

        public PrefKeys(String colOrder,
                String colVis) {
            this.colOrder = colOrder;
            this.colVis = colVis;
        }

        public String colOrder() { return colOrder; }
        public String colVis() { return colVis; }
    }


    private static final String TOOLTIP_WRAP_MULTI  = tr("entries.wrap.multi");
    private static final String TOOLTIP_WRAP_SINGLE = tr("entries.wrap.single");



    private static final String DETAIL_CARD_EDITOR = "editor";

    // -----------------------------------------------------------------------
    // Dependencies
    // -----------------------------------------------------------------------
    private final transient Host               host;
    private final transient Preferences        prefs;
    private final transient PrefKeys           prefKeys;
    private final transient HintDictionary dict;

    // -----------------------------------------------------------------------
    // Table components
    // -----------------------------------------------------------------------
    private LineItemTableModel                  lineItemTableModel;
    private JTable                           lineItemTable;
    private transient TableRowSorter<LineItemTableModel> rowSorter;
    private JScrollPane                      lineItemScrollPane;
    private ColumnFilterRow                  columnFilterRow;
    @SuppressWarnings("java:S1450") // must be a field so the lambda keeps a live reference and the timer survives GC
    private transient Timer                  repackDebounceTimer;

    // Search bar
    JTextField finSearchField;
    JLabel     finMatchLabel;
    JButton    finPrevBtn;
    JButton    finNextBtn;
    JButton    finClearBtn;
    private String     finSearchText = "";

    // Wrap button – lives in this panel's own toolbar row
    private JButton  wrapBtn;
    private boolean singleLineMode  = false;

    // -----------------------------------------------------------------------
    // Data model
    // -----------------------------------------------------------------------
    private final transient LineItemPanelModel model = new LineItemPanelModel();

    // -----------------------------------------------------------------------
    // Constructor
    // -----------------------------------------------------------------------
    public LineItemPanel(Host host, Preferences prefs, PrefKeys prefKeys, HintDictionary dict) {
        super(new BorderLayout());
        this.host     = host;
        this.prefs    = prefs;
        this.prefKeys = prefKeys;
        this.dict     = dict;
    }

    // -----------------------------------------------------------------------
    // Initialisation
    // -----------------------------------------------------------------------

    /** Must be called once before {@link #buildContentPanel()}. */
    public void init() {
        buildFilterButtons();
        setupPositionTable();
    }

    /** Returns the scrollable entries panel to be embedded in the main layout. */
    public JPanel buildContentPanel() {
        finSearchField = new JTextField(16);
        finSearchField.setToolTipText(tr("search.tooltip"));
        finMatchLabel = FilterSupport.makeMatchLabel();
        finClearBtn   = FilterSupport.makeClearButton(finSearchField);

        finPrevBtn = new JButton("▲");
        finPrevBtn.setMargin(new Insets(1, 4, 1, 4));
        finPrevBtn.setFont(finPrevBtn.getFont().deriveFont(11f));
        finPrevBtn.setToolTipText(tr("search.prev"));
        finPrevBtn.setEnabled(false);
        finPrevBtn.addActionListener(e -> navigateFinMatch(-1));

        finNextBtn = new JButton("▼");
        finNextBtn.setMargin(new Insets(1, 4, 1, 4));
        finNextBtn.setFont(finNextBtn.getFont().deriveFont(11f));
        finNextBtn.setToolTipText(tr("search.next"));
        finNextBtn.setEnabled(false);
        finNextBtn.addActionListener(e -> navigateFinMatch(+1));

        finSearchField.addActionListener(e -> navigateFinMatch(+1));
        addSearchListener(finSearchField, this::applyFinSearch);

        RoundedPanel panel = new RoundedPanel(new BorderLayout(4, 4));
        panel.setBorder(new EmptyBorder(6, 6, 6, 6));
        panel.add(lineItemScrollPane, BorderLayout.CENTER);
        return panel;
    }

    private void buildFilterButtons() {
        wrapBtn = new JButton(ToolbarIcons.wrapMulti());
        wrapBtn.setFocusable(false);
        wrapBtn.setToolTipText(TOOLTIP_WRAP_MULTI);
        wrapBtn.addActionListener(e -> {
            singleLineMode = !singleLineMode;
            wrapBtn.setIcon(singleLineMode ? ToolbarIcons.wrapSingle() : ToolbarIcons.wrapMulti());
            wrapBtn.setToolTipText(singleLineMode ? TOOLTIP_WRAP_SINGLE : TOOLTIP_WRAP_MULTI);
            rebuildPositionTable();
            repackPositionRows();
        });
    }

    // -----------------------------------------------------------------------
    // Table setup
    // -----------------------------------------------------------------------

    private void setupPositionTable() {
        lineItemTableModel = new LineItemTableModel(model.allLineItems());
        columnFilterRow = new ColumnFilterRow(this::applyFinFilters);

        lineItemTable = createLineItemTable();
        lineItemTable.setRowHeight(22);
        lineItemTable.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        lineItemTable.setFillsViewportHeight(true);
        lineItemTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        lineItemTable.getTableHeader().setReorderingAllowed(true);

        setupPositionTableMouseListeners();

        lineItemScrollPane = new JScrollPane();
        lineItemScrollPane.setViewport(createHintViewport());
        lineItemScrollPane.setViewportView(lineItemTable);

        rowSorter = new TableRowSorter<>(lineItemTableModel);
        lineItemTable.setRowSorter(rowSorter);
        rowSorter.addRowSorterListener(e -> repackPositionRows());
        repackDebounceTimer = new Timer(120, e -> repackPositionRows());
        repackDebounceTimer.setRepeats(false);
        lineItemTable.getColumnModel().addColumnModelListener(columnMarginListener(() -> repackDebounceTimer.restart()));

        TransferHandler dropHandler = buildEntriesDropHandler();
        lineItemTable.setTransferHandler(dropHandler);
        lineItemScrollPane.setTransferHandler(dropHandler);

        lineItemTable.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                columnFilterRow.refreshLayout();
            }
        });

        setupLineItemTableSelectionListener();
    }

    private JTable createLineItemTable() {
        return new JTable(lineItemTableModel) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
            @Override
            protected JTableHeader createDefaultTableHeader() {
                return new JTableHeader(columnModel) {
                    @Override
                    public String getToolTipText(java.awt.event.MouseEvent e) {
                        int col = columnAtPoint(e.getPoint());
                        if (col < 0) return null;
                        int modelCol = lineItemTable.convertColumnIndexToModel(col);
                        ColumnDef cd = visibleColumnDefAt(modelCol);
                        return cd != null ? buildColumnHeaderTooltip(cd) : null;
                    }
                };
            }
            @Override
            protected void configureEnclosingScrollPane() {
                super.configureEnclosingScrollPane();
                FilterSupport.installFilterRowsInScrollPane(lineItemScrollPane, getTableHeader(), columnFilterRow);
            }
        };
    }

    private JViewport createHintViewport() {
        return new JViewport() {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (!model.allLineItems().isEmpty()) return;
                PanelDecor.paintHintLines(g, this,
                    tr("entries.drop1"), tr("entries.drop2"));
            }
        };
    }

    private void setupLineItemTableSelectionListener() {
        lineItemTable.getSelectionModel().addListSelectionListener(e -> {
            if (e.getValueIsAdjusting()) return;
            int[] viewRows = lineItemTable.getSelectedRows();
            if (viewRows.length == 0) { host.onRowDeselected(); return; }
            if (viewRows.length > 1) {
                notifyMultipleSelected(viewRows);
                return;
            }
            host.onRowSelected(lineItemTable.convertRowIndexToModel(viewRows[0]));
        });
    }

    private void notifyMultipleSelected(int[] viewRows) {
        List<LineItem> entries = new ArrayList<>();
        for (int vr : viewRows) {
            com.mtanalyze.model.LineItem entry = model.getLineItemForRow(lineItemTable.convertRowIndexToModel(vr));
            if (entry != null) entries.add(entry);
        }
        host.onMultipleRowsSelected(entries);
    }

    private TransferHandler buildEntriesDropHandler() {
        return new FileListTransferHandler() {
            @Override
            protected boolean handleFiles(List<File> files) {
                List<File> fileFiles = files.stream().filter(File::isFile).collect(Collectors.toList());
                if (fileFiles.isEmpty()) return false;
                host.onFilesDropped(fileFiles);
                return true;
            }
        };
    }

    // -----------------------------------------------------------------------
    // Mouse listeners – header and row context menus
    // -----------------------------------------------------------------------

    private void setupPositionTableMouseListeners() {
        lineItemTable.getTableHeader().addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mousePressed (java.awt.event.MouseEvent e) { maybeShowHeaderPopup(e); }
            @Override public void mouseReleased(java.awt.event.MouseEvent e) { syncColumnOrder(); maybeShowHeaderPopup(e); }
        });
        lineItemTable.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mousePressed (java.awt.event.MouseEvent e) { maybeShowRowPopup(e); }
            @Override public void mouseReleased(java.awt.event.MouseEvent e) { maybeShowRowPopup(e); }
            @Override public void mouseClicked (java.awt.event.MouseEvent e) { onRowDoubleClick(e); }
        });
    }

    private void maybeShowHeaderPopup(java.awt.event.MouseEvent e) {
        if (!e.isPopupTrigger()) return;
        int viewCol = lineItemTable.getTableHeader().columnAtPoint(e.getPoint());
        if (viewCol < 0) return;
        int modelCol = lineItemTable.convertColumnIndexToModel(viewCol);
        ColumnDef cd = visibleColumnDefAt(viewCol);
        if (cd == null) return;
        showHeaderContextMenu(e, viewCol, modelCol, cd);
    }

    private void maybeShowRowPopup(java.awt.event.MouseEvent e) {
        if (!e.isPopupTrigger()) return;
        int viewRow = lineItemTable.rowAtPoint(e.getPoint());
        int viewCol = lineItemTable.columnAtPoint(e.getPoint());
        if (viewRow < 0) return;
        // keep a multi-row selection when the click is inside it
        if (!lineItemTable.isRowSelected(viewRow)) lineItemTable.setRowSelectionInterval(viewRow, viewRow);
        int modelRow = lineItemTable.convertRowIndexToModel(viewRow);
        buildRowContextMenu(modelRow, viewRow, viewCol).show(e.getComponent(), e.getX(), e.getY());
    }

    private void onRowDoubleClick(java.awt.event.MouseEvent e) {
        if (e.getClickCount() != 2 || e.isPopupTrigger()) return;
        int viewCol = lineItemTable.columnAtPoint(e.getPoint());
        if (viewCol < 0) return;
        int viewRow = lineItemTable.rowAtPoint(e.getPoint());
        ColumnDef cd = visibleColumnDefAt(viewCol);
        if (cd == null || viewRow < 0) return;
        LineItem item = model.getLineItemForRow(lineItemTable.convertRowIndexToModel(viewRow));
        if (item != null) host.focusDetailTag(item, cd);
    }

    private void showHeaderContextMenu(java.awt.event.MouseEvent e, int viewCol, int modelCol, ColumnDef cd) {
        JPopupMenu popup = new JPopupMenu();
        FilterSupport.addSortMenuItems(popup, rowSorter, modelCol);
        popup.addSeparator();
        JMenuItem moveFirst = new JMenuItem(tr("col.moveStart"),  ToolbarIcons.menuMoveFirst());
        moveFirst.addActionListener(ae -> {
            lineItemTable.getColumnModel().moveColumn(viewCol, 0);
            syncColumnOrder();
        });
        popup.add(moveFirst);
        popup.addSeparator();
        JMenuItem hide = new JMenuItem(tr("col.hide"),         ToolbarIcons.menuHideColumn());
        hide.addActionListener(ae -> { cd.setVisible(false); rebuildPositionTable(); });
        popup.add(hide);
        JMenuItem hideEmpty = new JMenuItem(tr("col.hideEmpty"), ToolbarIcons.menuHideColumn());
        hideEmpty.addActionListener(ae -> hideEmptyColumns());
        popup.add(hideEmpty);
        JMenuItem colChooserItem = new JMenuItem(tr("col.chooser"), ToolbarIcons.menuShowColumns());
        colChooserItem.addActionListener(ae -> ColumnChooser.show(
            SwingUtilities.getWindowAncestor(this), model.columnDefs(),
            this::saveColumnPrefs, this::rebuildPositionTable, dict));
        popup.add(colChooserItem);
        popup.show(e.getComponent(), e.getX(), e.getY());
    }

    /** Builds the right-click context menu for an entry row. */
    public JPopupMenu buildRowContextMenu(int modelRow, int viewRow, int viewCol) {
        JPopupMenu popup = new JPopupMenu();

        // ── Clipboard ─────────────────────────────────────────────────────
        popup.add(makeCopyCellItem(viewRow, viewCol));
        popup.add(makeCopyTableItem());
        JMenuItem appendItem = new JMenuItem(tr("common.paste"), ToolbarIcons.menuPaste());
        appendItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_V, Toolkit.getDefaultToolkit().getMenuShortcutKeyMask()));
        appendItem.addActionListener(ae -> host.showAppendTextDialog());
        popup.add(appendItem);
        JMenuItem appendFileItem = new JMenuItem(tr("common.append"), ToolbarIcons.menuAppendFile());
        appendFileItem.addActionListener(ae -> host.appendFile());
        popup.add(appendFileItem);

        // ── Navigate / View ───────────────────────────────────────────────
        popup.addSeparator();
        ColumnDef hoveredCd = visibleColumnDefAt(viewCol);
        LineItem rowLineItem = model.getLineItemForRow(modelRow);
        if (hoveredCd != null && rowLineItem != null) {
            JMenuItem showInDetail = new JMenuItem(tr("row.gotoTag"), ToolbarIcons.menuSelectDetail());
            showInDetail.addActionListener(ae -> host.focusDetailTag(rowLineItem, hoveredCd));
            popup.add(showInDetail);
        }
        addShowInEditorMenuItem(popup, modelRow);
        if (rowLineItem != null) {
            String mtVal = rowLineItem.data().get(LineItemPanelModel.MT_COL_KEY);
            if (mtVal != null && mtVal.length() > 2) popup.add(makeIsoDocItem(mtVal));
            if ("MT515".equals(mtVal)) popup.add(makeConvertSetr027Item(rowLineItem));
            if (com.mtanalyze.convert.Mt54xToMt515.supports(mtVal)) {
                popup.add(makeConvertMt515Item(rowLineItem, mtVal));
                popup.add(makeConvertMt518Item(rowLineItem, mtVal));
            }
        }

        popup.addSeparator();
        JMenuItem maskItem = new JMenuItem(tr("row.mask"));
        maskItem.setToolTipText(tr("row.mask.tooltip"));
        maskItem.addActionListener(ae -> host.maskAmounts());
        popup.add(maskItem);

        // ── Display ───────────────────────────────────────────────────────
        popup.addSeparator();
        popup.add(makeMultilineRowItem());

        // ── Search & Filter ───────────────────────────────────────────────
        popup.addSeparator();
        JMenuItem clearFiltersItem = new JMenuItem(tr("row.clearFilters"), ToolbarIcons.menuFilterClear());
        clearFiltersItem.addActionListener(ae -> clearAllFilters());
        popup.add(clearFiltersItem);

        return popup;
    }

    private JCheckBoxMenuItem makeMultilineRowItem() {
        JCheckBoxMenuItem item = new JCheckBoxMenuItem(tr("row.multiline"));
        item.setSelected(!singleLineMode);
        item.addActionListener(ae -> {
            singleLineMode = !singleLineMode;
            wrapBtn.setIcon(singleLineMode ? ToolbarIcons.wrapSingle() : ToolbarIcons.wrapMulti());
            wrapBtn.setToolTipText(singleLineMode ? TOOLTIP_WRAP_SINGLE : TOOLTIP_WRAP_MULTI);
            rebuildPositionTable();
            repackPositionRows();
        });
        return item;
    }

    private void addShowInEditorMenuItem(JPopupMenu popup, int modelRow) {
        String path = getRowValue(modelRow, LineItemPanelModel.FILE_COL_KEY);
        if (path.isEmpty()) return;
        JMenuItem item = new JMenuItem(tr("row.viewSource"), ToolbarIcons.menuViewSource());
        item.addActionListener(ae -> host.switchDetailCard(DETAIL_CARD_EDITOR));
        popup.add(item);
    }

    private JMenuItem makeIsoDocItem(String mtVal) {
        String mtNum = mtVal.substring(2);
        JMenuItem item = new JMenuItem(tr("row.isoDoc", mtVal), ToolbarIcons.menuIsoDoc());
        item.addActionListener(ae -> {
            try {
                Desktop.getDesktop().browse(new URI(
                    "https://www.iso20022.org/15022/uhb/finmt" + mtNum.toLowerCase() + ".htm"));
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this,
                    tr("browser.error", ex.getMessage()),
                    tr("common.error"), JOptionPane.ERROR_MESSAGE);
            }
        });
        return item;
    }

    private void showConversionError(RuntimeException ex) {
        JOptionPane.showMessageDialog(this, tr("setr027.error", ex.getMessage()),
            tr("common.error"), JOptionPane.ERROR_MESSAGE);
    }

    private JMenuItem makeConvertMt518Item(LineItem item, String mt) {
        JMenuItem mi = new JMenuItem(tr("row.convertMt518"));
        mi.setToolTipText(tr("row.convertMt518.tooltip", mt.substring(2)));
        mi.addActionListener(ae -> {
            try {
                com.mtanalyze.convert.Mt515ToMt518.Result r =
                    com.mtanalyze.convert.Mt515ToMt518.convertSettlementConfirmation(item.fullDisplaySequence().getTags(), mt);
                Setr027Dialog.show(this, tr("mt518.title", mt.substring(2)), r.block4(), r.warnings(), "mt518.txt");
            } catch (RuntimeException ex) {
                showConversionError(ex);
            }
        });
        return mi;
    }

    private JMenuItem makeConvertMt515Item(LineItem item, String mt) {
        JMenuItem mi = new JMenuItem(tr("row.convertMt515"));
        mi.setToolTipText(tr("row.convertMt515.tooltip", mt.substring(2)));
        mi.addActionListener(ae -> {
            try {
                com.mtanalyze.convert.Mt54xToMt515.Result r =
                    com.mtanalyze.convert.Mt54xToMt515.convert(item.fullDisplaySequence().getTags(), mt);
                Setr027Dialog.show(this, tr("mt515.title", mt.substring(2)), r.block4(), r.warnings(), "mt515.txt");
            } catch (RuntimeException ex) {
                showConversionError(ex);
            }
        });
        return mi;
    }

    private JMenuItem makeConvertSetr027Item(LineItem item) {
        JMenuItem mi = new JMenuItem(tr("row.convertSetr027"));
        mi.setToolTipText(tr("row.convertSetr027.tooltip"));
        mi.addActionListener(ae -> {
            try {
                Setr027Dialog.show(this,
                    com.mtanalyze.convert.Mt515ToSetr027.convert(item.fullDisplaySequence().getTags()));
            } catch (RuntimeException ex) {
                showConversionError(ex);
            }
        });
        return mi;
    }

    // -----------------------------------------------------------------------
    // Context-menu helpers – filter & search
    // -----------------------------------------------------------------------

    // -----------------------------------------------------------------------
    // Clipboard helpers
    // -----------------------------------------------------------------------

    private JMenuItem makeCopyCellItem(int viewRow, int viewCol) {
        JMenuItem item = new JMenuItem(tr("common.copy"), ToolbarIcons.menuCopy());
        item.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_C, Toolkit.getDefaultToolkit().getMenuShortcutKeyMask()));
        item.addActionListener(ae -> {
            Object value = lineItemTable.getValueAt(viewRow, viewCol);
            String text  = value != null ? value.toString() : "";
            Toolkit.getDefaultToolkit().getSystemClipboard()
                   .setContents(new StringSelection(text), null);
            host.setStatus(tr("status.cellCopied"));
        });
        return item;
    }

    private JMenuItem makeCopyTableItem() {
        JMenuItem item = new JMenuItem(tr("common.copyTable"), ToolbarIcons.menuCopyTable());
        item.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_T,
            Toolkit.getDefaultToolkit().getMenuShortcutKeyMask()));
        item.addActionListener(ae -> host.copyTable(lineItemTable));
        return item;
    }

    // -----------------------------------------------------------------------
    // Filter & search logic
    // -----------------------------------------------------------------------

    private void applyFinSearch(String query) {
        finSearchText = query.length() >= 3 ? query.toLowerCase(Locale.ROOT) : "";
        applyFinFilters();
    }

    private void navigateFinMatch(int direction) {
        int rowCount = lineItemTable.getRowCount();
        if (rowCount == 0) return;
        int current = lineItemTable.getSelectedRow();
        int next;
        if (current < 0) {
            next = direction > 0 ? 0 : rowCount - 1;
        } else {
            next = (current + direction + rowCount) % rowCount;
        }
        lineItemTable.setRowSelectionInterval(next, next);
        lineItemTable.scrollRectToVisible(lineItemTable.getCellRect(next, 0, true));
        lineItemTable.requestFocusInWindow();
    }

    private void applyFinFilters() {
        if (rowSorter == null) return;
        final String lq = finSearchText;
        final Map<Integer, Set<String>> dropFilters =
                columnFilterRow != null ? columnFilterRow.getActiveFilters() : Collections.emptyMap();

        boolean anyFilter = !dropFilters.isEmpty();

        if (lq.isEmpty() && !anyFilter) {
            rowSorter.setRowFilter(null);
            if (finMatchLabel != null) finMatchLabel.setText("  ");
            setFinNavEnabled(false);
        } else {
            applyActiveFinFilter(lq, dropFilters);
        }
        lineItemTable.repaint();
    }

    private void applyActiveFinFilter(String lq, Map<Integer, Set<String>> dropFilters) {
        rowSorter.setRowFilter(new RowFilter<LineItemTableModel, Integer>() {
            @Override
            public boolean include(Entry<? extends LineItemTableModel, ? extends Integer> e) {
                return FilterSupport.passesDropFilter(e, dropFilters)
                    && passesTextSearch(e, lq);
            }
        });
        int n = rowSorter.getViewRowCount();
        setFinNavEnabled(n > 0 && !lq.isEmpty());
        if (finMatchLabel != null) {
            finMatchLabel.setText(n == 0
                ? "<html><font color='red'>" + tr("search.noMatches") + "</font></html>"
                : tr("search.matches", n));
        }
    }

    private void setFinNavEnabled(boolean enabled) {
        if (finPrevBtn != null) { finPrevBtn.setEnabled(enabled); finNextBtn.setEnabled(enabled); }
    }

    @SuppressWarnings("java:S4968")
    private static boolean passesTextSearch(
            RowFilter.Entry<? extends LineItemTableModel, ? extends Integer> e, String lq) {
        if (lq.isEmpty()) return true;
        for (int i = 0; i < e.getValueCount(); i++) {
            Object v = e.getValue(i);
            if (v != null && v.toString().toLowerCase(Locale.ROOT).contains(lq)) return true;
        }
        return false;
    }

    public void clearAllFilters() {
        if (columnFilterRow  != null) columnFilterRow.clearAll();
    }

    // -----------------------------------------------------------------------
    // Column order / prefs
    // -----------------------------------------------------------------------

    private void syncColumnOrder() {
        int n = lineItemTable.getColumnModel().getColumnCount();
        if (n == 0) return;
        List<ColumnDef> active = model.columnDefs();
        List<ColumnDef> reordered = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            String lbl = String.valueOf(lineItemTable.getColumnModel().getColumn(i).getHeaderValue());
            for (ColumnDef cd : active)
                if (cd.isVisible() && cd.label.equals(lbl)) { reordered.add(cd); break; }
        }
        active.stream().filter(cd -> !cd.isVisible()).forEach(reordered::add);
        active.clear(); active.addAll(reordered);
        saveColumnPrefs();
    }

    public ColumnDef visibleColumnDefAt(int viewIndex) {
        int count = 0;
        for (ColumnDef cd : model.columnDefs()) {
            if (cd.isVisible()) {
                if (count == viewIndex) return cd;
                count++;
            }
        }
        return null;
    }

    private void saveColumnPrefs() {
        StringBuilder order = new StringBuilder();
        StringBuilder vis   = new StringBuilder();
        for (ColumnDef cd : model.columnDefs()) {
            if (order.length() > 0) { order.append('\n'); vis.append('\n'); }
            order.append(cd.key.replace('\t', '|'));
            vis.append(cd.isVisible() ? '1' : '0');
        }
        putChunked(prefKeys.colOrder(), order.toString());
        putChunked(prefKeys.colVis(),   vis.toString());
    }

    /** Splits {@code value} across {@code baseKey}, {@code baseKey.1}, ... to stay under
     *  {@link Preferences#MAX_VALUE_LENGTH}, which {@link Preferences#put} would otherwise reject. */
    private void putChunked(String baseKey, String value) {
        int len = value.length();
        int chunkCount = 0;
        for (int start = 0; start < len || chunkCount == 0; start += Preferences.MAX_VALUE_LENGTH, chunkCount++) {
            String key = chunkCount == 0 ? baseKey : baseKey + "." + chunkCount;
            prefs.put(key, value.substring(start, Math.min(start + Preferences.MAX_VALUE_LENGTH, len)));
        }
        for (int i = chunkCount; prefs.get(baseKey + "." + i, null) != null; i++) {
            prefs.remove(baseKey + "." + i);
        }
    }

    private String getChunked(String baseKey) {
        StringBuilder sb = new StringBuilder(prefs.get(baseKey, ""));
        for (int i = 1; ; i++) {
            String chunk = prefs.get(baseKey + "." + i, null);
            if (chunk == null) break;
            sb.append(chunk);
        }
        return sb.toString();
    }

    public void applyColumnPrefs() {
        String orderPref = getChunked(prefKeys.colOrder());
        String visPref   = getChunked(prefKeys.colVis());
        if (orderPref.isEmpty()) return;
        String[] savedKeys = orderPref.split("\n", -1);
        String[] savedVis  = visPref.split("\n", -1);
        List<ColumnDef> cols = new ArrayList<>(model.columnDefs());
        Map<String, ColumnDef> byKey = new LinkedHashMap<>();
        for (ColumnDef cd : cols) byKey.put(cd.key, cd);
        List<ColumnDef> ordered = new ArrayList<>(cols.size());
        for (int i = 0; i < savedKeys.length; i++) {
            ColumnDef cd = byKey.remove(savedKeys[i].replace('|', '\t'));
            if (cd == null) continue;
            if (i < savedVis.length) cd.setVisible("1".equals(savedVis[i]));
            ordered.add(cd);
        }
        ordered.addAll(byKey.values());
        cols.clear(); cols.addAll(ordered);
    }

    /** Hides every currently visible column that has no non-blank value in the currently filtered rows. */
    private void hideEmptyColumns() {
        int rowCount = lineItemTable.getRowCount();
        if (rowCount == 0) return;
        List<ColumnDef> visibleDefs = model.columnDefs().stream().filter(ColumnDef::isVisible).collect(Collectors.toList());
        boolean changed = false;
        for (int modelCol = 0; modelCol < visibleDefs.size(); modelCol++) {
            boolean hasValue = false;
            for (int viewRow = 0; viewRow < rowCount; viewRow++) {
                int modelRow = lineItemTable.convertRowIndexToModel(viewRow);
                Object val = lineItemTableModel.getValueAt(modelRow, modelCol);
                if (val != null && !val.toString().trim().isEmpty()) { hasValue = true; break; }
            }
            if (!hasValue) { visibleDefs.get(modelCol).setVisible(false); changed = true; }
        }
        if (!changed) return;
        rebuildPositionTable();
        saveColumnPrefs();
    }

    public void rebuildPositionTable() {
        List<ColumnDef> activeDefs = model.columnDefs();
        List<Map<String, String>> activeRows = model.getRowData();
        List<ColumnDef> visible = activeDefs.stream().filter(ColumnDef::isVisible).collect(Collectors.toList());
        lineItemTableModel.update(visible);
        configureTableColumns(visible);
        TableColumnModel tcm = lineItemTable.getColumnModel();
        Map<String, Set<String>> savedDropFilters = columnFilterRow != null
                ? columnFilterRow.getActiveFiltersByKey() : Collections.emptyMap();
        if (columnFilterRow != null) {
            columnFilterRow.rebuild(tcm, visible, activeRows);
            if (!savedDropFilters.isEmpty()) columnFilterRow.applyActiveFiltersByKey(savedDropFilters);
        }
        if (finSearchField  != null) applyFinSearch(finSearchField.getText());
    }

    private void configureTableColumns(List<ColumnDef> visible) {
        for (int i = 0; i < visible.size(); i++) {
            TableColumn col = lineItemTable.getColumnModel().getColumn(i);
            col.setPreferredWidth(visible.get(i).qualifier.isEmpty() ? 110 : 140);
            col.setCellRenderer(new PositionCellTooltipRenderer(
                    () -> finSearchText, visible.get(i), () -> singleLineMode, dict));
        }
    }

    public static TableColumnModelListener columnMarginListener(Runnable r) {
        return new TableColumnModelListener() {
            @Override public void columnAdded(TableColumnModelEvent e)   { /* not needed */ }
            @Override public void columnRemoved(TableColumnModelEvent e) { /* not needed */ }
            @Override public void columnMoved(TableColumnModelEvent e)   { /* not needed */ }
            @Override public void columnSelectionChanged(javax.swing.event.ListSelectionEvent e) { /* not needed */ }
            @Override public void columnMarginChanged(ChangeEvent e)     { r.run(); }
        };
    }

    private void repackPositionRows() {
        if (lineItemTable == null) return;
        if (singleLineMode) {
            for (int vr = 0; vr < lineItemTable.getRowCount(); vr++)
                lineItemTable.setRowHeight(vr, 22);
            return;
        }
        FontMetrics fm  = lineItemTable.getFontMetrics(lineItemTable.getFont());
        int lineH       = fm.getHeight();
        int colCount    = lineItemTable.getColumnCount();
        for (int vr = 0; vr < lineItemTable.getRowCount(); vr++) {
            int maxLines = 1;
            for (int vc = 0; vc < colCount; vc++) {
                Object val = lineItemTable.getValueAt(vr, vc);
                String text = val != null ? val.toString() : "";
                if (text.contains("\n")) maxLines = Math.max(maxLines, countLines(text));
            }
            lineItemTable.setRowHeight(vr, Math.max(22, maxLines * lineH + 4));
        }
    }

    private static int countLines(String text) {
        int n = 1;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') n++;
        return n;
    }

    // -----------------------------------------------------------------------
    // Data model – delegates to LineItemPanelModel
    // -----------------------------------------------------------------------

    public void clear()                                                    { model.clear(); }

    /** Clears the Find/search field; the document listener resets the filter and match label. */
    public void clearSearch() {
        if (finSearchField != null) finSearchField.setText("");
    }

    public void loadBatch(List<SwiftMessage> msgs, List<ColumnDef> cols)   { model.loadBatch(msgs, cols); }
    public void mergeBatch(List<SwiftMessage> msgs, List<ColumnDef> cols)  { model.mergeBatch(msgs, cols); }

    // -----------------------------------------------------------------------
    // Data-access helpers (called by the main app)
    // -----------------------------------------------------------------------

    public JTable                    getTable()                              { return lineItemTable; }
    public JTextField                getSearchField()                        { return finSearchField; }
    public List<SwiftMessage>        getLoadedMessages()                    { return model.getLoadedMessages(); }
    public SwiftMessage              getMessageForRow(int r)                { return model.getMessageForRow(r); }
    public com.mtanalyze.model.LineItem getLineItemForRow(int r)                 { return model.getLineItemForRow(r); }
    public String                    getRowValue(int r, String key)         { return model.getRowValue(r, key); }

    // -----------------------------------------------------------------------
    // Static helpers
    // -----------------------------------------------------------------------

    private String buildColumnHeaderTooltip(ColumnDef cd) {
        String tagDesc  = dict.tagDescription(cd.tagName);
        String qualDesc = cd.qualifier.isEmpty() ? null
                        : dict.qualifierDescription(cd.qualifier);
        String desc;
        if (tagDesc != null && qualDesc != null) desc = tagDesc + " | " + qualDesc;
        else if (tagDesc  != null) desc = tagDesc;
        else if (qualDesc != null) desc = qualDesc;
        else return "<html><body style='width:300px'>" + cd.label + "</body></html>";
        return "<html><body style='width:300px'><b>" + cd.label + "</b><br>" + desc + "</body></html>";
    }

    public static void addSearchListener(JTextField field, java.util.function.Consumer<String> onSearch) {
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e)  { onSearch.accept(field.getText()); }
            @Override public void removeUpdate(DocumentEvent e)  { onSearch.accept(field.getText()); }
            @Override public void changedUpdate(DocumentEvent e) { /* NOP */ }
        });
    }

    // -----------------------------------------------------------------------
    // Cell renderers
    // -----------------------------------------------------------------------

    private static class PositionCellTooltipRenderer extends HighlightCellRenderer {
        private final transient ColumnDef columnDef;
        private final transient java.util.function.Supplier<Boolean> singleLine;
        private final transient HintDictionary dict;

        PositionCellTooltipRenderer(java.util.function.Supplier<String> searchText,
                                    ColumnDef columnDef,
                                    java.util.function.Supplier<Boolean> singleLine,
                                    HintDictionary dict) {
            super(searchText);
            this.columnDef  = columnDef;
            this.singleLine = singleLine;
            this.dict       = dict;
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean isSelected, boolean hasFocus, int row, int col) {
            Object display = value;
            if (Boolean.TRUE.equals(singleLine.get()) && value != null) {
                String s = value.toString();
                int nl = s.indexOf('\n');
                if (nl >= 0) display = s.substring(0, nl);
            }
            super.getTableCellRendererComponent(table, display, isSelected, hasFocus, row, col);
            String raw = value != null ? value.toString() : "";
            String desc;
            if ("PSET".equalsIgnoreCase(columnDef.qualifier)) {
                desc = dict.psetDescription(raw);
                if (desc == null) desc = dict.qualifierValueDescription(columnDef.qualifier, raw);
            } else {
                desc = columnDef.qualifier.isEmpty() ? null
                        : dict.qualifierValueDescription(columnDef.qualifier, raw);
            }
            String rawTip = raw.isEmpty() ? null : raw;
            String tip = desc != null ? desc : rawTip;
            setToolTipText(tip);
            return this;
        }
    }

    public static class HighlightCellRenderer extends DefaultTableCellRenderer {
        private final transient java.util.function.Supplier<String> searchText;

        public HighlightCellRenderer(java.util.function.Supplier<String> searchText) {
            this.searchText = searchText;
            setVerticalAlignment(SwingConstants.TOP);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean isSelected, boolean hasFocus, int row, int col) {
            super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, col);
            String st   = searchText.get();
            String text = value != null ? value.toString() : "";
            if (!st.isEmpty() && text.toLowerCase(Locale.ROOT).contains(st)) {
                setText("<html>" + highlight(text, st) + "</html>");
            } else if (text.contains("\n")) {
                setText("<html>" + esc(text) + "</html>");
            } else {
                setText(text);
            }
            return this;
        }

        private static String highlight(String text, String query) {
            StringBuilder sb = new StringBuilder();
            String lower = text.toLowerCase(Locale.ROOT);
            int pos = 0;
            int idx;
            while ((idx = lower.indexOf(query, pos)) >= 0) {
                sb.append(esc(text.substring(pos, idx)));
                sb.append("<span style='background:#FFD700;color:#111111'>");
                sb.append(esc(text.substring(idx, idx + query.length())));
                sb.append("</span>");
                pos = idx + query.length();
            }
            sb.append(esc(text.substring(pos)));
            return sb.toString();
        }

        static String esc(String s) {
            return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                    .replace("\n", "<br>");
        }

        public static String resolveValueTooltip(JTable table, String value, int viewRow,
                                                  HintDictionary dict) {
            if (value.isEmpty()) return null;
            int modelRow = table.convertRowIndexToModel(viewRow);
            int compIdx = indexOfColumn(table, tr("tag.col.component"));
            if (compIdx >= 0) {
                Object comp = table.getModel().getValueAt(modelRow, compIdx);
                if (comp != null && !comp.toString().isEmpty()) {
                    String desc = dict.qualifierValueDescription(comp.toString(), value);
                    if (desc != null) return desc;
                }
            }
            int qualIdx = indexOfColumn(table, tr("tag.col.qualifier"));
            if (qualIdx < 0) return null;
            Object qual = table.getModel().getValueAt(modelRow, qualIdx);
            if (qual == null || qual.toString().isEmpty()) return null;
            return dict.qualifierValueDescription(qual.toString(), value);
        }

        static int indexOfColumn(JTable table, String name) {
            for (int c = 0; c < table.getColumnCount(); c++)
                if (name.equals(table.getColumnName(c))) return c;
            return -1;
        }
    }
}