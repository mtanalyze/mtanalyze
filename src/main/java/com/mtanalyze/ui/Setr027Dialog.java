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

import com.mtanalyze.convert.Mt515ToSetr027;
import com.mtanalyze.util.FileChoosers;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Shows the result of a message conversion (MT 515 to setr.027, MT 544 to 547 to MT 515), with copy and save. */
final class Setr027Dialog {

    private Setr027Dialog() {}

    static void show(Component parent, Mt515ToSetr027.Result result) {
        show(parent, tr("setr027.title"), result.xml(), result.warnings(), "setr.027.xml");
    }

    static void show(Component parent, String title, String text, java.util.List<String> warnings, String fileName) {
        Window owner = SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setLayout(new BorderLayout(8, 8));

        JTextArea area = new JTextArea(text, 24, 90);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        area.setEditable(false);
        area.setCaretPosition(0);
        dialog.add(new JScrollPane(area), BorderLayout.CENTER);

        JPanel south = new JPanel(new BorderLayout(8, 8));
        south.setBorder(new EmptyBorder(0, 8, 8, 8));
        if (!warnings.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (String w : warnings) sb.append("• ").append(w).append('\n');
            JTextArea warn = new JTextArea(sb.toString(), Math.min(6, warnings.size() + 1), 90);
            warn.setEditable(false);
            warn.setLineWrap(true);
            warn.setWrapStyleWord(true);
            JScrollPane sp = new JScrollPane(warn);
            sp.setBorder(BorderFactory.createTitledBorder(tr("setr027.warnings")));
            south.add(sp, BorderLayout.CENTER);
        }

        JButton copy  = new JButton(tr("common.copy"), ToolbarIcons.menuCopy());
        JButton save  = new JButton(tr("setr027.save"));
        JButton close = new JButton(tr("common.close"));
        copy.addActionListener(e ->
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null));
        save.addActionListener(e -> save(dialog, text, fileName));
        close.addActionListener(e -> dialog.dispose());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        buttons.add(copy);
        buttons.add(save);
        buttons.add(close);
        south.add(buttons, BorderLayout.SOUTH);
        dialog.add(south, BorderLayout.SOUTH);

        dialog.getRootPane().setDefaultButton(close);
        dialog.pack();
        dialog.setLocationRelativeTo(parent);
        dialog.setVisible(true);
    }

    private static void save(Component parent, String text, String fileName) {
        JFileChooser fc = FileChoosers.create();
        fc.setSelectedFile(new File(fileName));
        if (fc.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) return;
        try {
            Files.write(fc.getSelectedFile().toPath(), text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(parent, ex.getMessage(), tr("common.error"), JOptionPane.ERROR_MESSAGE);
        }
    }
}
