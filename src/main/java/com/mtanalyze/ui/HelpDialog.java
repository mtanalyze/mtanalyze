/*
 * Copyright 2026 Centerscout GmbH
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
import java.awt.*;
import java.awt.event.KeyEvent;

/**
 * Modal help dialog — opened via Help &gt; Help... or by pressing F1.
 * Describes keyboard shortcuts, the Filter Row and the Quick Filter.
 */
public final class HelpDialog {

    private HelpDialog() {}

    public static void show(JFrame owner) {
        JDialog dlg = new JDialog(owner, "MT Analyze Help", true);
        dlg.setLayout(new BorderLayout());
        dlg.add(buildEditorPane(), BorderLayout.CENTER);
        dlg.add(buildCloseButton(dlg), BorderLayout.SOUTH);
        dlg.pack();
        dlg.setLocationRelativeTo(owner);
        registerEscapeKey(dlg);
        dlg.setVisible(true);
    }

    // -----------------------------------------------------------------------
    // Dialog assembly
    // -----------------------------------------------------------------------

    private static JScrollPane buildEditorPane() {
        JEditorPane ep = new JEditorPane("text/html", buildHtml());
        ep.setEditable(false);
        ep.setCaretPosition(0);
        Color panelBg = UIManager.getColor("Panel.background");
        if (panelBg != null) ep.setBackground(panelBg);
        JScrollPane scroll = new JScrollPane(ep);
        scroll.setPreferredSize(new Dimension(660, 560));
        scroll.setBorder(null);
        return scroll;
    }

    private static JPanel buildCloseButton(JDialog dlg) {
        JButton closeBtn = new JButton("Close");
        closeBtn.addActionListener(e -> dlg.dispose());
        JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 8));
        south.add(closeBtn);
        return south;
    }

    private static void registerEscapeKey(JDialog dlg) {
        dlg.getRootPane().registerKeyboardAction(
            e -> dlg.dispose(),
            KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
            JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    // -----------------------------------------------------------------------
    // HTML assembly
    // -----------------------------------------------------------------------

    private static String buildHtml() {


        return "<html><head>" /* + buildCss(fgHex, bgHex, codeBg, divider, ff, fs) */ + "</head><body>"
            + buildOverviewSection()
            + buildShortcutsSection()
            + buildTabsSection()
            + buildFilterRowSection()
            + buildQuickFilterSection()
            + buildContextMenuSection()
            + "</body></html>";
    }

    private static String buildOverviewSection() {
        return "<h2>Overview</h2>"
            + "<p>MT Analyze reads SWIFT messages from <b>RJE files</b> (complete messages separated by "
            + "<code>$</code>) and shows them as a table of <b>line items</b>: each repeating line item sequence "
            + "of a statement (e.g. one <code>TRAN</code> of an MT 536) becomes one row. Messages without such a "
            + "sequence (e.g. settlement instructions and confirmations) are shown as a single row for the whole message.</p>"
            + "<table>"
            + "<tr><th>Action</th><th>How</th></tr>"
            + "<tr><td>Load into a new tab</td><td><b>File &gt; Open...</b></td></tr>"
            + "<tr><td>Add to the current tab</td><td>Right-click &gt; <b>Append...</b> (also in the <b>Edit</b> menu), "
                + "or drop RJE files onto the table</td></tr>"
            + "<tr><td>Add pasted text</td><td><b>Ctrl+V</b> / right-click &gt; <b>Paste</b> — RJE text, or a bare Block 4 (you choose the message type; the "
                + "header uses the message type and BICs you confirm; the BICs default to the Settings)</td></tr>"
            + "</table>"
            + "<p>Supported are statements of MT 530, 535, 536, 537, 564, 567, 569, 940 and 950 as well as "
            + "other messages with a <code>TRAN</code> sequence (several line items per statement), and "
            + "MT 509, 514-518, 527, 540-548, 558, 565, 566, 568 and 578 (one line item per message). "
            + "Other message types are skipped and reported in the Notifications panel.</p>"
            + "<hr/>";
    }

    private static String buildShortcutsSection() {
        return "<h2>Keyboard Shortcuts</h2>"
            + "<table>"
            + "<tr><th>Key</th><th>Action</th></tr>"
            + "<tr><td><code>Ctrl+N</code></td><td>New — open an empty tab</td></tr>"
            + "<tr><td><code>Ctrl+O</code></td><td>Open... — load an RJE file into a new tab</td></tr>"
            + "<tr><td><code>Ctrl+W</code></td><td>Close — close the active tab</td></tr>"
            + "<tr><td><code>Ctrl+Q</code></td><td>Exit the application</td></tr>"
            + "<tr><td><code>Ctrl+F</code></td><td>Focus the MT Entries search field (search only applies to that view)</td></tr>"
            + "<tr><td><code>Ctrl+D</code></td><td>Show / hide the active tab's Detail panel</td></tr>"
            + "<tr><td><code>Ctrl+3</code></td><td>Show Notifications in the Detail panel</td></tr>"
            + "<tr><td><code>Ctrl+4</code></td><td>Show Tags in the Detail panel</td></tr>"
            + "<tr><td><code>Ctrl+5</code></td><td>Show Diff in the Detail panel</td></tr>"
            + "<tr><td><code>Ctrl+6</code></td><td>Show Source in the Detail panel</td></tr>"
            + "<tr><td><code>Ctrl+7</code></td><td>Show Components in the Detail panel</td></tr>"
            + "<tr><td><code>Ctrl+C</code></td><td>Copy selected cell value to clipboard</td></tr>"
            + "<tr><td><code>Ctrl+X</code></td><td>Cut selected text (text fields only)</td></tr>"
            + "<tr><td><code>Ctrl+V</code></td><td>Paste (text fields), or open the paste dialog to append RJE text or a Block 4</td></tr>"
            + "<tr><td><code>Ctrl+T</code></td><td>Copy Table — copy headers and all visible rows as tab-separated values</td></tr>"
            + "<tr><td><code>F1</code></td><td>Open this help dialog</td></tr>"
            + "<tr><td><code>Esc</code></td><td>Close this dialog</td></tr>"
            + "</table>"
            + "<p><i>On macOS, <code>Cmd</code> is used in place of <code>Ctrl</code> for these shortcuts.</i></p>"
            + "<hr/>";
    }

    private static String buildTabsSection() {
        return "<h2>Tabs</h2>"
            + "<p>Each tab is an independent workspace with its own MT Entries table, filters, "
            + "column layout and Detail panel. Click <b>+</b> at the end of the tab strip or press "
            + "<code>Ctrl+N</code> for an empty tab; <b>File &gt; Open...</b> "
            + "always loads into a new tab, while <b>Append</b> "
            + "applies to the active tab. Close a tab with <b>File &gt; Close</b> (<code>Ctrl+W</code>) "
            + "or the <b>×</b> on the tab itself; closing the last tab opens a fresh empty one.</p>"
            + "<hr/>";
    }

    private static String buildFilterRowSection() {
        return "<h2>Filter Row</h2>"
            + "<p>A dropdown button row sits directly below the table header, one button per column. "
            + "Click a button to open an Excel-style checkbox list of all distinct values in that column. "
            + "Tick one or more values to restrict the table to matching rows. "
            + "Select <b>(All)</b> to clear the filter for that column. "
            + "Active columns show a count badge (e.g. <code>2 ✓</code>) on their button.</p>"
            + "<p><b>Right-click</b> any Filter Row button to open a context menu:</p>"
            + "<table>"
            + "<tr><th>Item</th><th>Description</th></tr>"
            + "<tr><td><b>Convert to Quick Filter</b></td>"
                + "<td>Converts all active dropdown selections into Quick Filter expressions "
                + "(e.g. EUR and USD become <code>=EUR+=USD</code>), writes them into the Quick Filter "
                + "fields, and clears the dropdown filter. Disabled when no dropdown filter is active.</td></tr>"
            + "</table>"
            + "<hr/>";
    }

    private static String buildQuickFilterSection() {
        return "<h2>Quick Filter</h2>"
            + "<p>A row of yellow text fields below the Filter Row, one per column. "
            + "Type an expression and press <b>Tab</b>, <b>Enter</b>, or click elsewhere to apply. "
            + "Clear a field to remove that column's filter. "
            + "Matching is case-insensitive.</p>"
            + buildQuickFilterTable()
            + "<p>Combine multiple values with <code>+</code> for <b>OR</b> logic within one field:<br/>"
            + "&nbsp;&nbsp;<code>=EUR+GBP</code> &nbsp;— cell is EUR or GBP<br/>"
            + "&nbsp;&nbsp;<code>^DE+^AT</code> &nbsp;— begins with DE or AT<br/>"
            + "Expressions in different columns are always combined with <b>AND</b> — "
            + "a row must satisfy every filtered column.</p>"
            + "<hr/>";
    }

    private static String buildQuickFilterTable() {
        return "<table>"
            + "<tr><th>Expression</th><th>Meaning</th></tr>"
            + "<tr><td><code>value</code></td><td>Contains (default)</td></tr>"
            + "<tr><td><code>=value</code></td><td>Equal</td></tr>"
            + "<tr><td><code>=</code></td><td>Empty (field has no value)</td></tr>"
            + "<tr><td><code>!=value</code> &nbsp;or&nbsp; <code>!value</code> &nbsp;or&nbsp; <code>&lt;&gt;value</code></td>"
                + "<td>Not equal</td></tr>"
            + "<tr><td><code>!=</code></td><td>Not empty (field has any value)</td></tr>"
            + "<tr><td><code>^value</code></td><td>Begins with</td></tr>"
            + "<tr><td><code>$value</code></td><td>Ends with</td></tr>"
            + "<tr><td><code>%value</code></td><td>Contains</td></tr>"
            + "<tr><td><code>!^value</code></td><td>Does not begin with</td></tr>"
            + "<tr><td><code>!%value</code></td><td>Does not contain</td></tr>"
            + "<tr><td><code>&lt;value</code> &nbsp;/&nbsp; <code>&gt;value</code></td>"
                + "<td>Less / greater than</td></tr>"
            + "<tr><td><code>&lt;=value</code> &nbsp;/&nbsp; <code>&gt;=value</code></td>"
                + "<td>Less / greater or equal</td></tr>"
            + "<tr><td><code>lo-hi</code></td><td>Between lo and hi (inclusive)</td></tr>"
            + "</table>";
    }

    private static String buildContextMenuSection() {
        return "<h2>Context Menus (right-click)</h2>"
            + "<h3>Entries Table — cell</h3>"
            + "<table>"
            + "<tr><th>Item</th><th>Description</th></tr>"
            + "<tr><td><b>Copy</b></td><td>Copies the clicked cell's text to the clipboard</td></tr>"
            + "<tr><td><b>Copy Table</b></td>"
                + "<td>Copies headers and all visible rows as tab-separated values — paste directly into Excel</td></tr>"
            + "<tr><td><b>Paste</b></td><td>Open the paste dialog to append RJE text or a Block 4 to the current view</td></tr>"
            + "<tr><td><b>Append...</b></td><td>Append the messages of an RJE file to the current view</td></tr>"
            + "<tr><td><b>Goto Tag</b></td>"
                + "<td>Selects and scrolls to the corresponding tag row in the detail panel. "
                + "Also triggered by <b>double-click</b> on a cell. "
                + "The correct occurrence is resolved automatically when the same tag appears multiple times.</td></tr>"
            + "<tr><td><b>View Source</b></td><td>Show the message's source text in the Detail panel</td></tr>"
            + "<tr><td><b>Lookup ISO 15022 Doku</b></td><td>Open the ISO 15022 documentation of the message type in the browser</td></tr>"
            + "<tr><td><b>Multi-line Rows</b></td><td>Toggle between multi-line and single-line rows</td></tr>"
            + "<tr><td><b>Add to Quick Filter</b></td><td>Append the clicked cell's value to the Quick Filter of its column</td></tr>"
            + "<tr><td><b>Clear All Filters</b></td><td>Clear all dropdown and Quick Filters</td></tr>"
            + "</table>"
            + "<h3>Entries Table — column header</h3>"
            + "<table>"
            + "<tr><th>Item</th><th>Description</th></tr>"
            + "<tr><td><b>↑ Sort ascending / ↓ Sort descending</b></td><td>Sort the table by this column</td></tr>"
            + "<tr><td><b>✕ Clear sort</b></td><td>Remove all sort keys</td></tr>"
            + "<tr><td><b>⇤ Move to Start</b></td><td>Move this column to the first position</td></tr>"
            + "<tr><td><b>Hide Column</b></td><td>Hide this column</td></tr>"
            + "<tr><td><b>Hide Empty Columns</b></td><td>Hide all columns without any value</td></tr>"
            + "<tr><td><b>Show/Hide Columns…</b></td><td>Open the column chooser</td></tr>"
            + "</table>"
            + "<h3>Filter Row button</h3>"
            + "<table>"
            + "<tr><th>Item</th><th>Description</th></tr>"
            + "<tr><td><b>Convert to Quick Filter</b></td>"
                + "<td>Convert all active dropdown selections to Quick Filter expressions and clear the dropdown filter</td></tr>"
            + "<tr><td><b>Clear Auto Filter</b></td><td>Clear all dropdown selections</td></tr>"
            + "</table>"
            + "<h3>Quick Filter field</h3>"
            + "<table>"
            + "<tr><th>Item</th><th>Description</th></tr>"
            + "<tr><td><b>Copy / Cut / Paste</b></td><td>Edit the text of the field</td></tr>"
            + "<tr><td><b>Clear Quick Filter</b></td><td>Clear all Quick Filter fields</td></tr>"
            + "</table>"
            + "<h3>Detail Panel — cell</h3>"
            + "<table>"
            + "<tr><th>Item</th><th>Description</th></tr>"
            + "<tr><td><b>Copy</b></td><td>Copies the clicked cell's text to the clipboard</td></tr>"
            + "<tr><td><b>Copy Table</b></td><td>Copies the full detail view as tab-separated values</td></tr>"
            + "<tr><td><b>Add to Quick Filter</b></td><td>Append the value to the Quick Filter of the matching column (needs a qualifier)</td></tr>"
            + "</table>";
    }
}