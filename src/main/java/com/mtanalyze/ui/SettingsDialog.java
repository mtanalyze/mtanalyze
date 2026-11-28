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
import java.awt.*;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.prefs.Preferences;

final class SettingsDialog {

    private static final String INVALID_INPUT = "Invalid Input";

    private SettingsDialog() {}

    static final class Config {
        private final ThemeConfig theme;
        private final SystemKeys system;

        Config(ThemeConfig theme,
                SystemKeys system) {
            this.theme = theme;
            this.system = system;
        }

        static final class SystemKeys {
            private final Supplier<String> getSender;
            private final Supplier<String> getReceiver;
            private final Supplier<Integer> getMaxEntries;
            private final Saver save;

            SystemKeys(Supplier<String> getSender,
                    Supplier<String> getReceiver,
                    Supplier<Integer> getMaxEntries,
                    Saver save) {
                this.getSender = getSender;
                this.getReceiver = getReceiver;
                this.getMaxEntries = getMaxEntries;
                this.save = save;
            }
        }

        @FunctionalInterface
        interface Saver {
            void save(String sender, String receiver, int maxEntries);
        }

        static final class ThemeConfig {
            private final Consumer<String> onChange;

            ThemeConfig(Consumer<String> onChange) {
                this.onChange = onChange;
            }
        }
    }

    private static final class FormFields {
        private final JTextField sender;
        private final JTextField receiver;
        private final JTextField maxEntries;

        private FormFields(JTextField sender,
                JTextField receiver,
                JTextField maxEntries) {
            this.sender = sender;
            this.receiver = receiver;
            this.maxEntries = maxEntries;
        }
    }

    static void show(Frame owner, Preferences prefs, Config cfg) {

        JDialog dlg = new JDialog(owner, "Settings", true);
        dlg.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);

        String currentTheme = prefs.get(MtAnalyzeFrame.PREF_THEME, MtAnalyzeFrame.THEME_DARK);
        JCheckBox darkModeCheck = new JCheckBox("Dark Mode", MtAnalyzeFrame.isDarkTheme(currentTheme));

        FormFields fields = new FormFields(
                new JTextField(cfg.system.getSender.get(), 14),
                new JTextField(cfg.system.getReceiver.get(), 14),
                new JTextField(String.valueOf(cfg.system.getMaxEntries.get()), 6));

        JButton ok     = new JButton("OK");
        JButton cancel = new JButton("Cancel");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 8));
        buttons.add(ok);
        buttons.add(cancel);

        ok.addActionListener(e -> {
            if (!saveSettings(dlg, cfg, fields)) return;
            String newTheme = darkModeCheck.isSelected() ? MtAnalyzeFrame.THEME_DARK : MtAnalyzeFrame.THEME_LIGHT;
            prefs.put(MtAnalyzeFrame.PREF_THEME, newTheme);
            cfg.theme.onChange.accept(newTheme);
            dlg.dispose();
        });
        cancel.addActionListener(e -> dlg.dispose());

        dlg.getRootPane().setDefaultButton(ok);
        dlg.setLayout(new BorderLayout());
        dlg.add(buildGeneralPanel(darkModeCheck, fields), BorderLayout.CENTER);
        dlg.add(buttons, BorderLayout.SOUTH);
        dlg.pack();
        dlg.setLocationRelativeTo(owner);
        dlg.setVisible(true);
    }

    private static JPanel buildGeneralPanel(JCheckBox darkModeCheck, FormFields fields) {
        FormPanel fp = new FormPanel();
        JPanel form = fp.panel;
        GridBagConstraints lc = fp.lc;
        GridBagConstraints fc = fp.fc;

        addSectionSeparator(form, 0, "Appearance");
        FormPanel.addRow(form, lc, fc, 1, "", darkModeCheck);

        addSectionSeparator(form, 2, "Import Limits");
        FormPanel.addRow(form, lc, fc, 3, "Max. entries:", fields.maxEntries);

        addSectionSeparator(form, 4, "Defaults for pasted Block 4");
        FormPanel.addRow(form, lc, fc, 5, "Sender BIC:",   fields.sender);
        FormPanel.addRow(form, lc, fc, 6, "Receiver BIC:", fields.receiver);

        return form;
    }

    // -----------------------------------------------------------------------
    // Validation / saving
    // -----------------------------------------------------------------------

    private static boolean saveSettings(JDialog dlg, Config cfg, FormFields fields) {
        String sender   = fields.sender.getText().trim().toUpperCase(Locale.ROOT);
        String receiver = fields.receiver.getText().trim().toUpperCase(Locale.ROOT);

        String bicError = validateBic(sender, receiver);
        if (bicError != null) {
            JOptionPane.showMessageDialog(dlg, bicError, INVALID_INPUT, JOptionPane.WARNING_MESSAGE);
            return false;
        }
        Integer maxEntries = parsePositiveInt(fields.maxEntries.getText().trim());
        if (maxEntries == null) {
            JOptionPane.showMessageDialog(dlg, "Max. entries must be a positive whole number.",
                    INVALID_INPUT, JOptionPane.WARNING_MESSAGE);
            return false;
        }

        cfg.system.save.save(sender, receiver, maxEntries);
        return true;
    }

    private static Integer parsePositiveInt(String s) {
        try {
            int v = Integer.parseInt(s);
            return v > 0 ? v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String validateBic(String sender, String receiver) {
        String err = checkBic("Sender BIC", sender);
        return err != null ? err : checkBic("Receiver BIC", receiver);
    }

    private static String checkBic(String label, String bic) {
        if (bic.isEmpty()) return null;
        if (bic.length() != 8 && bic.length() != 11)
            return label + " must be 8 or 11 characters (or leave empty for default).";
        if (!bic.matches("[A-Z0-9]+"))
            return label + " must contain only uppercase letters and digits.";
        return null;
    }

    private static void addSectionSeparator(JPanel form, int row, String title) {
        GridBagConstraints sc = new GridBagConstraints();
        sc.gridx = 0; sc.gridy = row; sc.gridwidth = 2;
        sc.fill = GridBagConstraints.HORIZONTAL;
        sc.insets = new Insets(10, 0, 2, 0);
        JLabel sep = new JLabel(title);
        sep.setFont(sep.getFont().deriveFont(Font.BOLD));
        sep.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0,
                UIManager.getColor("Separator.foreground")));
        form.add(sep, sc);
    }
}
