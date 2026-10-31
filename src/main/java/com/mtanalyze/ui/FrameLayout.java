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

import com.mtanalyze.ui.view.PanelDecor;

import javax.swing.*;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.util.function.Consumer;

/** Static factory helpers for common frame layout patterns. */
public final class FrameLayout {

    private FrameLayout() {}

    /**
     * Wires copy/cut/paste actions from {@code src} onto pre-created menu items,
     * then passes each item to {@code addItem} (e.g. {@code menu::add}).
     */
    public static void wireTextMenuItems(JTextComponent src, boolean hasSel,
                                         JMenuItem copy, JMenuItem cut, JMenuItem paste,
                                         Consumer<JMenuItem> addItem) {
        copy.setEnabled(hasSel);
        cut.setEnabled(hasSel);
        copy.addActionListener(e -> src.copy());
        cut.addActionListener(e -> src.cut());
        paste.addActionListener(e -> src.paste());
        addItem.accept(copy);
        addItem.accept(cut);
        addItem.accept(paste);
    }

    /** Icon-only toolbar button that looks flat (no border / fill). */
    public static JButton makeNavButton(Icon icon, String tooltip) {
        JButton btn = new JButton(icon);
        btn.setToolTipText(tooltip);
        btn.setBorderPainted(false);
        btn.setContentAreaFilled(false);
        btn.setFocusPainted(false);
        btn.setPreferredSize(new Dimension(28, 28));
        return btn;
    }

    // -----------------------------------------------------------------------
    // Detail card wrappers
    // -----------------------------------------------------------------------

    /** Puts {@code content} below a slim right-aligned header row holding {@code buttons}. */
    public static JPanel withHeaderButtons(JComponent content, JButton... buttons) {
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 2));
        btns.setOpaque(false);
        for (JButton b : buttons) btns.add(b);

        JPanel wrapper = new JPanel(new BorderLayout(0, 0));
        wrapper.add(PanelDecor.buildSectionHeader(btns), BorderLayout.NORTH);
        wrapper.add(content, BorderLayout.CENTER);
        return wrapper;
    }
}