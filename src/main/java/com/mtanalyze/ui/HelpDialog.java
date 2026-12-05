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

import com.mtanalyze.util.I18n;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Modal help dialog — opened via Help &gt; Help... or by pressing F1.
 * Describes keyboard shortcuts, the Filter Row.
 */
public final class HelpDialog {

    private HelpDialog() {}

    public static void show(JFrame owner) {
        JDialog dlg = new JDialog(owner, tr("help.title"), true);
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
        JButton closeBtn = new JButton(tr("common.close"));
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

    /** The help text in the language of the user interface, from {@code /i18n/help_<language>.html}. */
    private static String buildHtml() {
        String name = "/i18n/help_" + I18n.locale().getLanguage() + ".html";
        InputStream in = HelpDialog.class.getResourceAsStream(name);
        if (in == null) in = HelpDialog.class.getResourceAsStream("/i18n/help_en.html");
        StringBuilder body = new StringBuilder();
        if (in != null) {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) body.append(line).append('\n');
            } catch (IOException e) {
                body.append(e.getMessage());
            }
        }
        return "<html><head></head><body>" + body + "</body></html>";
    }
}
