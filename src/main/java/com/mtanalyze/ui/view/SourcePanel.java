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
import com.prowidesoftware.swift.model.Tag;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.function.Function;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class SourcePanel extends RoundedPanel implements LineItemListener {

    private static final Pattern HL_BLOCK = Pattern.compile(
        "\\{[0-9A-Z]+:[^}\n]*}|-}");
    private static final Pattern HL_TAG = Pattern.compile(
        "^:[^:\n]+:", Pattern.MULTILINE);
    /** A tag line start, or the line "-}" that ends Block 4. */
    private static final Pattern TAG_OR_END = Pattern.compile(
        "^(?::([^:\n]+):|-})", Pattern.MULTILINE);
    private static final Pattern HL_QUALIFIER = Pattern.compile(
        ":[A-Z0-9]{4}//");

    private static final Color HL_COLOR_BLOCK = new Color(0x9B59B6);
    private static final Color HL_COLOR_TAG   = new Color(0x2585D4);
    private static final Color HL_COLOR_QUAL  = new Color(0x1A9E8E);

    private static final Highlighter.HighlightPainter PAINTER_MATCH =
            new DefaultHighlighter.DefaultHighlightPainter(new Color(255, 220, 0));
    private static final Highlighter.HighlightPainter PAINTER_ERROR =
        new DefaultHighlighter.DefaultHighlightPainter(new Color(201, 64, 64, 80));
    private static final Highlighter.HighlightPainter PAINTER_GOTO =
            new DefaultHighlighter.DefaultHighlightPainter(new Color(37, 133, 212, 90));
    private static final Highlighter.HighlightPainter PAINTER_CURRENT =
            new DefaultHighlighter.DefaultHighlightPainter(new Color(255, 140, 0));

    private final JTextPane      textPane;
    private final JTextField     searchField;
    private final JLabel         matchLabel;
    private final JButton        prevBtn;
    private final JButton        nextBtn;
    private final List<Object>   matchTags   = new ArrayList<>();
    private final List<Integer>  matchStarts = new ArrayList<>();
    private final transient List<Object> errorTags = new ArrayList<>();
    private transient Function<SwiftMessage, Collection<Integer>> errorLines = m -> Collections.emptyList();
    private transient Object gotoTag;
    private int currentMatch = -1;

    public SourcePanel() {
        super(new BorderLayout(4, 4));
        setBorder(new EmptyBorder(6, 6, 6, 6));

        textPane = new JTextPane() {
            @Override public boolean getScrollableTracksViewportWidth() { return false; }
        };
        textPane.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        textPane.setEditable(false);
        textPane.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed (MouseEvent e) { if (e.isPopupTrigger()) showPopup(e); }
            @Override public void mouseReleased(MouseEvent e) { if (e.isPopupTrigger()) showPopup(e); }
            private void showPopup(MouseEvent e) {
                int menuMask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMask();
                boolean hasSel = textPane.getSelectedText() != null && !textPane.getSelectedText().isEmpty();
                JMenuItem copyItem      = new JMenuItem(tr("common.copy"));
                JMenuItem selectAllItem = new JMenuItem(tr("common.selectAll"));
                copyItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_C, menuMask));
                selectAllItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_A, menuMask));
                copyItem.setEnabled(hasSel);
                copyItem.addActionListener(ae -> textPane.copy());
                selectAllItem.addActionListener(ae -> textPane.selectAll());
                JPopupMenu popup = new JPopupMenu();
                popup.add(copyItem);
                popup.add(selectAllItem);
                popup.show(e.getComponent(), e.getX(), e.getY());
            }
        });
        add(new JScrollPane(textPane), BorderLayout.CENTER);

        // ── Search bar ────────────────────────────────────────────────────
        searchField = new JTextField(18);
        searchField.putClientProperty("JTextField.placeholderText", tr("source.search"));
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e)  { SwingUtilities.invokeLater(() -> runSearch(true)); }
            @Override public void removeUpdate(DocumentEvent e)  { SwingUtilities.invokeLater(() -> runSearch(true)); }
            @Override public void changedUpdate(DocumentEvent e) { /* style changes don't affect search */ }
        });
        searchField.addActionListener(e -> navigateNext());

        prevBtn = makeNavBtn("▲", tr("source.prev"));
        nextBtn = makeNavBtn("▼", tr("source.next"));
        prevBtn.addActionListener(e -> navigatePrev());
        nextBtn.addActionListener(e -> navigateNext());
        prevBtn.setEnabled(false);
        nextBtn.setEnabled(false);

        matchLabel = new JLabel("  ");
        matchLabel.setFont(matchLabel.getFont().deriveFont(11f));
        matchLabel.setBorder(new EmptyBorder(0, 4, 0, 0));

        JPanel searchBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 2));
        searchBar.add(searchField);
        searchBar.add(prevBtn);
        searchBar.add(nextBtn);
        searchBar.add(matchLabel);
        add(searchBar, BorderLayout.SOUTH);

        // Shift+Enter in search field → prev
        searchField.getInputMap().put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, java.awt.event.InputEvent.SHIFT_DOWN_MASK),
                "prevMatch");
        searchField.getActionMap().put("prevMatch", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { navigatePrev(); }
        });

        // Ctrl/Cmd+F anywhere in the panel → focus search field
        KeyStroke ctrlF = KeyStroke.getKeyStroke(KeyEvent.VK_F,
                Toolkit.getDefaultToolkit().getMenuShortcutKeyMask());
        textPane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(ctrlF, "focusSearch");
        textPane.getActionMap().put("focusSearch", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) {
                searchField.requestFocusInWindow();
                searchField.selectAll();
            }
        });
    }

    /** Which lines of a message, counted from 1, have a finding; these are marked. */
    public void setErrorLines(Function<SwiftMessage, Collection<Integer>> errorLines) {
        this.errorLines = errorLines;
    }

    private void showMessage(SwiftMessage message) {
        showMessage(message.raw().message());
        String text = documentText();
        for (int line : errorLines.apply(message)) {
            int start = lineStart(text, line);
            int eol = text.indexOf('\n', start);
            try {
                errorTags.add(textPane.getHighlighter()
                        .addHighlight(start, eol < 0 ? text.length() : eol, PAINTER_ERROR));
            } catch (BadLocationException ignored) { /* positions come from document text */ }
        }
    }

    private void clearErrorHighlights() {
        for (Object tag : errorTags) textPane.getHighlighter().removeHighlight(tag);
        errorTags.clear();
    }

    private String documentText() {
        try {
            return textPane.getDocument().getText(0, textPane.getDocument().getLength());
        } catch (BadLocationException e) {
            throw new IllegalStateException(e);   // the whole document is always a valid range
        }
    }

    /** Where the given line, counted from 1, starts; the last line when there are fewer. */
    private static int lineStart(String text, int line) {
        int start = 0;
        for (int i = 1; i < line && text.indexOf('\n', start) >= 0; i++) start = text.indexOf('\n', start) + 1;
        return start;
    }

    public void showMessage(String rawText) {
        clearGotoHighlight();
        clearErrorHighlights();
        textPane.setText(rawText);
        textPane.setCaretPosition(0);
        SwingUtilities.invokeLater(() -> {
            applyHighlighting();
            runSearch(false);
        });
    }

    /**
     * Selects and scrolls to the source line of one tag of a line item.
     *
     * @param tagIndex index of the tag within {@code item.fullDisplaySequence()}: the tags of the
     *                 parent context first, then those of the line item's own sequence
     */
    public void selectTag(LineItem item, int tagIndex) {
        String text;
        try {
            text = textPane.getDocument().getText(0, textPane.getDocument().getLength());
        } catch (BadLocationException e) { return; }
        List<TagEntry> entries = parseTagEntries(text);
        List<Tag> parent = item.parentContext().getTags();
        List<Tag> own    = item.sequence().getTags();

        int ownStart = findRun(entries, own);
        int target;
        if (tagIndex >= parent.size()) {
            target = ownStart >= 0 ? ownStart + tagIndex - parent.size()
                                   : indexOf(entries, own.get(tagIndex - parent.size()));
        } else {
            // parent tags precede the line item: take the closest match before it
            target = lastIndexOf(entries, parent.get(tagIndex), ownStart >= 0 ? ownStart : entries.size());
        }
        if (target < 0 || target >= entries.size()) return;

        select(text, entries.get(target).start());
    }

    /** Shows {@code message} with the given line of its text, counted from 1, selected. */
    public void showLine(SwiftMessage message, int line) {
        showMessage(message);
        String text = documentText();
        select(text, lineStart(text, line));
    }

    /** Selects, highlights and scrolls to the line starting at {@code start}. */
    private void select(String text, int start) {
        int eol = text.indexOf('\n', start);
        int end = eol < 0 ? text.length() : eol;
        // after the card switch and panel expansion have been laid out
        SwingUtilities.invokeLater(() -> {
            textPane.requestFocusInWindow();
            textPane.select(start, end);
            // a text component without focus does not paint its selection
            textPane.getCaret().setSelectionVisible(true);
            highlightGotoLine(start, end);
            scrollToCentered(start);
        });
    }

    private void highlightGotoLine(int start, int end) {
        clearGotoHighlight();
        try {
            gotoTag = textPane.getHighlighter().addHighlight(start, end, PAINTER_GOTO);
        } catch (BadLocationException ignored) { /* positions come from document text */ }
    }

    private void clearGotoHighlight() {
        if (gotoTag != null) textPane.getHighlighter().removeHighlight(gotoTag);
        gotoTag = null;
    }

    private void scrollToCentered(int pos) {
        try {
            java.awt.geom.Rectangle2D r = textPane.modelToView(pos);
            if (r == null) return;
            Rectangle line = r.getBounds();
            Rectangle vis  = textPane.getVisibleRect();
            line.y     -= Math.max(0, (vis.height - line.height) / 2);
            line.height = Math.max(line.height, vis.height);
            textPane.scrollRectToVisible(line);
        } catch (BadLocationException ignored) { /* position comes from document text */ }
    }

    /** A tag line of Block 4: where it starts in the document, its name and its whitespace-normalized value. */
    private static final class TagEntry {
        private final int start;
        private final String name;
        private final String value;

        private TagEntry(int start,
                String name,
                String value) {
            this.start = start;
            this.name = name;
            this.value = value;
        }

        int start() { return start; }
        String name() { return name; }
        String value() { return value; }
    }

    private static List<TagEntry> parseTagEntries(String text) {
        List<TagEntry> entries = new ArrayList<>();
        Matcher m = TAG_OR_END.matcher(text);
        int start = -1;
        String name = null;
        int valueStart = 0;
        while (m.find()) {
            if (name != null) entries.add(new TagEntry(start, name, normalize(text.substring(valueStart, m.start()))));
            name = m.group(1);
            start = m.start();
            valueStart = m.end();
        }
        if (name != null) entries.add(new TagEntry(start, name, normalize(text.substring(valueStart))));
        return entries;
    }

    private static String normalize(String s) { return s == null ? "" : s.trim().replaceAll("\\s+", " "); }

    private static boolean matches(TagEntry e, Tag t) {
        return e.name().equals(t.getName()) && e.value().equals(normalize(t.getValue()));
    }

    /** Position of the first run of entries equal to {@code tags}, or -1. */
    private static int findRun(List<TagEntry> entries, List<Tag> tags) {
        if (tags.isEmpty()) return -1;
        for (int i = 0; i + tags.size() <= entries.size(); i++) {
            int k = 0;
            while (k < tags.size() && matches(entries.get(i + k), tags.get(k))) k++;
            if (k == tags.size()) return i;
        }
        return -1;
    }

    private static int indexOf(List<TagEntry> entries, Tag t) {
        for (int i = 0; i < entries.size(); i++) if (matches(entries.get(i), t)) return i;
        return -1;
    }

    private static int lastIndexOf(List<TagEntry> entries, Tag t, int before) {
        for (int i = Math.min(before, entries.size()) - 1; i >= 0; i--) if (matches(entries.get(i), t)) return i;
        return -1;
    }

    public void clear() {
        clearGotoHighlight();
        clearErrorHighlights();
        textPane.setText("");
        clearSearchHighlights();
        matchStarts.clear();
        matchLabel.setText("  ");
        prevBtn.setEnabled(false);
        nextBtn.setEnabled(false);
    }

    // -----------------------------------------------------------------------
    // LineItemListener
    // -----------------------------------------------------------------------

    @Override public void onSingleLineItem(LineItem entry, SwiftMessage message) { showMessage(message); }
    @Override public void onMultipleLineItems(List<LineItem> entries)           { clear(); }
    @Override public void onDeselect()                                     { clear(); }

    // -----------------------------------------------------------------------
    // Search
    // -----------------------------------------------------------------------

    private void runSearch(boolean resetIndex) {
        clearSearchHighlights();
        matchStarts.clear();
        String query = searchField.getText();
        if (query.isEmpty()) {
            matchLabel.setText("  ");
            prevBtn.setEnabled(false);
            nextBtn.setEnabled(false);
            return;
        }
        String text;
        try {
            int len = textPane.getDocument().getLength();
            text = textPane.getDocument().getText(0, len);
        } catch (BadLocationException e) { return; }

        String lq = query.toLowerCase(Locale.ROOT);
        String lt = text.toLowerCase(Locale.ROOT);
        int idx = 0;
        while ((idx = lt.indexOf(lq, idx)) >= 0) {
            matchStarts.add(idx);
            idx += lq.length();
        }
        if (matchStarts.isEmpty()) {
            currentMatch = -1;
            matchLabel.setText("0 / 0");
            prevBtn.setEnabled(false);
            nextBtn.setEnabled(false);
            return;
        }
        if (resetIndex || currentMatch < 0) currentMatch = 0;
        else currentMatch = Math.min(currentMatch, matchStarts.size() - 1);
        applySearchHighlights(query.length());
    }

    private void navigateNext() {
        if (matchStarts.isEmpty()) return;
        currentMatch = (currentMatch + 1) % matchStarts.size();
        applySearchHighlights(searchField.getText().length());
    }

    private void navigatePrev() {
        if (matchStarts.isEmpty()) return;
        currentMatch = (currentMatch - 1 + matchStarts.size()) % matchStarts.size();
        applySearchHighlights(searchField.getText().length());
    }

    private void applySearchHighlights(int qlen) {
        clearSearchHighlights();
        Highlighter hl = textPane.getHighlighter();
        for (int i = 0; i < matchStarts.size(); i++) {
            int start = matchStarts.get(i);
            try {
                matchTags.add(hl.addHighlight(start, start + qlen,
                        i == currentMatch ? PAINTER_CURRENT : PAINTER_MATCH));
            } catch (BadLocationException ignored) { /* positions come from document text */ }
        }
        if (currentMatch >= 0 && currentMatch < matchStarts.size()) {
            try {
                java.awt.geom.Rectangle2D r = textPane.modelToView(matchStarts.get(currentMatch));
                if (r != null) textPane.scrollRectToVisible(r.getBounds());
            } catch (BadLocationException ignored) { /* positions come from document text */ }
        }
        matchLabel.setText((currentMatch + 1) + " / " + matchStarts.size());
        prevBtn.setEnabled(true);
        nextBtn.setEnabled(true);
    }

    private void clearSearchHighlights() {
        Highlighter hl = textPane.getHighlighter();
        for (Object tag : matchTags) hl.removeHighlight(tag);
        matchTags.clear();
    }

    private static JButton makeNavBtn(String text, String tooltip) {
        JButton btn = new JButton(text);
        btn.setToolTipText(tooltip);
        btn.setMargin(new Insets(1, 5, 1, 5));
        btn.setFocusable(false);
        return btn;
    }

    // -----------------------------------------------------------------------
    // SWIFT syntax highlighting
    // -----------------------------------------------------------------------

    private void applyHighlighting() {
        StyledDocument doc = textPane.getStyledDocument();
        int len = doc.getLength();
        if (len == 0) return;
        try {
            String text = doc.getText(0, len);

            SimpleAttributeSet base = new SimpleAttributeSet();
            StyleConstants.setFontFamily(base, Font.MONOSPACED);
            StyleConstants.setFontSize(base, 12);
            StyleConstants.setBold(base, false);
            doc.setCharacterAttributes(0, len, base, true);

            applyIndentation(doc, text, len);

            SimpleAttributeSet bold = new SimpleAttributeSet();
            StyleConstants.setBold(bold, true);
            Matcher mt = HL_TAG.matcher(text);
            while (mt.find()) {
                int eol = text.indexOf('\n', mt.end());
                if (eol < 0) eol = len;
                if (eol > mt.end())
                    doc.setCharacterAttributes(mt.end(), eol - mt.end(), bold, false);
            }

            applyHl(doc, text, HL_BLOCK,     hlColor(HL_COLOR_BLOCK));
            applyHl(doc, text, HL_TAG,       hlColor(HL_COLOR_TAG));
            applyHl(doc, text, HL_QUALIFIER, hlColor(HL_COLOR_QUAL));
        } catch (BadLocationException ignored) { /* positions derived from document length */ }
    }

    private static void applyIndentation(StyledDocument doc, String text, int docLen) {
        int indent = 0;
        int pos = 0;
        for (String line : text.split("\n", -1)) {
            if (pos >= docLen) break;
            if (line.startsWith(":16S:") && indent > 0) indent--;
            SimpleAttributeSet para = new SimpleAttributeSet();
            StyleConstants.setLeftIndent(para, indent * 16f);
            StyleConstants.setFirstLineIndent(para, 0f);
            doc.setParagraphAttributes(pos, Math.max(1, line.length()), para, false);
            if (line.startsWith(":16R:")) indent++;
            pos += line.length() + 1;
        }
    }

    private static SimpleAttributeSet hlColor(Color c) {
        SimpleAttributeSet a = new SimpleAttributeSet();
        StyleConstants.setForeground(a, c);
        return a;
    }

    private static void applyHl(StyledDocument doc, String text, Pattern p, SimpleAttributeSet attrs) {
        Matcher m = p.matcher(text);
        while (m.find())
            doc.setCharacterAttributes(m.start(), m.end() - m.start(), attrs, false);
    }
}