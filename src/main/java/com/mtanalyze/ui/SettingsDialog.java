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


import com.mtanalyze.config.CopyFormat;
import com.mtanalyze.config.SystemConfig;
import com.mtanalyze.util.I18n;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.prefs.Preferences;

final class SettingsDialog {

    private static final String INVALID_INPUT = tr("settings.invalid");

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
            private final Supplier<List<String>> getBics;
            private final Supplier<CopyFormat> getCopyFormat;
            private final Supplier<String> getLanguage;
            private final Saver save;

            SystemKeys(Supplier<String> getSender,
                    Supplier<String> getReceiver,
                    Supplier<List<String>> getBics,
                    Supplier<CopyFormat> getCopyFormat,
                    Supplier<String> getLanguage,
                    Saver save) {
                this.getSender = getSender;
                this.getReceiver = getReceiver;
                this.getBics = getBics;
                this.getCopyFormat = getCopyFormat;
                this.getLanguage = getLanguage;
                this.save = save;
            }
        }

        @FunctionalInterface
        interface Saver {
            void save(String sender, String receiver, List<String> bics, CopyFormat copyFormat, String language);
        }

        static final class ThemeConfig {
            private final Consumer<String> onChange;

            ThemeConfig(Consumer<String> onChange) {
                this.onChange = onChange;
            }
        }
    }

    private static final class FormFields {
        private final DefaultListModel<String> bics = new DefaultListModel<>();
        private final JComboBox<String> sender;
        private final JComboBox<String> receiver;
        private final JComboBox<CopyFormat.DecimalSeparator> decimalSeparator =
                new JComboBox<>(CopyFormat.DecimalSeparator.values());
        private final JComboBox<I18n.Language> language = new JComboBox<>(I18n.Language.values());

        private FormFields(List<String> bicList, String sender, String receiver, CopyFormat copyFormat, String languageCode) {
            language.setSelectedItem(I18n.Language.of(languageCode));
            decimalSeparator.setSelectedItem(copyFormat.decimal());
            for (String b : bicList) bics.addElement(b);
            this.sender   = bicCombo(bicList, sender);
            this.receiver = bicCombo(bicList, receiver);
        }

        /** Shows the edited list in both combos, keeping what each one shows. */
        void syncCombos() {
            List<String> list = new ArrayList<>();
            for (int i = 0; i < bics.size(); i++) list.add(bics.get(i));
            refill(sender, list);
            refill(receiver, list);
        }

        private static void refill(JComboBox<String> combo, List<String> list) {
            String current = comboText(combo);
            combo.removeAllItems();
            combo.addItem("");
            for (String b : list) combo.addItem(b);
            combo.setSelectedItem(current);
        }
    }

    /** An editable combo of the listed BICs; the empty entry stands for the default BIC. */
    static JComboBox<String> bicCombo(List<String> bics, String selected) {
        JComboBox<String> combo = new JComboBox<>();
        combo.addItem("");
        for (String b : bics) combo.addItem(b);
        combo.setEditable(true);
        combo.setSelectedItem(selected == null ? "" : selected);
        combo.setPrototypeDisplayValue("XXXXXXXXXXXXXX");
        return combo;
    }

    /** The valid BICs among {@code typed} that are not yet in {@code list}, in order and without duplicates. */
    static List<String> newBics(List<String> list, String... typed) {
        LinkedHashSet<String> found = new LinkedHashSet<>();
        for (String bic : typed) {
            if (bic != null && !bic.isEmpty() && checkBic("", bic) == null && !list.contains(bic)) found.add(bic);
        }
        return new ArrayList<>(found);
    }

    /** Asks whether to add the given BICs to the BIC list of the Settings; {@code true} for yes. */
    static boolean confirmAddBics(Component owner, List<String> bics) {
        return JOptionPane.showConfirmDialog(owner,
                tr("bics.add.message", bics.size(), String.join(", ", bics)),
                tr("bics.add.title"), JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE)
            == JOptionPane.YES_OPTION;
    }

    /** The text a {@link #bicCombo} shows, typed or selected, trimmed and upper-case. */
    static String comboText(JComboBox<String> combo) {
        Object v = combo.isEditable() ? combo.getEditor().getItem() : combo.getSelectedItem();
        return v == null ? "" : v.toString().trim().toUpperCase(Locale.ROOT);
    }

    static void show(Frame owner, Preferences prefs, Config cfg) {

        JDialog dlg = new JDialog(owner, tr("settings.title"), true);
        dlg.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);

        String currentTheme = prefs.get(MtAnalyzeFrame.PREF_THEME, MtAnalyzeFrame.THEME_DARK);
        JCheckBox darkModeCheck = new JCheckBox(tr("settings.darkMode"), MtAnalyzeFrame.isDarkTheme(currentTheme));

        FormFields fields = new FormFields(cfg.system.getBics.get(),
                cfg.system.getSender.get(), cfg.system.getReceiver.get(), cfg.system.getCopyFormat.get(),
                cfg.system.getLanguage.get());

        JButton ok     = new JButton(tr("common.ok"));
        JButton cancel = new JButton(tr("common.cancel"));
        JPanel okCancel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 8));
        okCancel.add(ok);
        okCancel.add(cancel);

        JButton restore = new JButton(tr("settings.restoreDefaults"));
        restore.setToolTipText(tr("settings.restoreDefaults.tooltip"));
        restore.addActionListener(e -> restoreDefaults(darkModeCheck, fields));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 8));
        left.add(restore);

        JPanel buttons = new JPanel(new BorderLayout());
        buttons.add(left, BorderLayout.WEST);
        buttons.add(okCancel, BorderLayout.EAST);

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
        dlg.add(buildGeneralPanel(dlg, darkModeCheck, fields), BorderLayout.CENTER);
        dlg.add(buttons, BorderLayout.SOUTH);
        dlg.pack();
        dlg.setLocationRelativeTo(owner);
        dlg.setVisible(true);
    }

    /**
     * Puts the defaults into the dialog: system language, dark theme, the default BIC list, no default
     * sender and receiver, decimal comma. Nothing is saved until OK; Cancel keeps the current settings.
     */
    private static void restoreDefaults(JCheckBox darkModeCheck, FormFields fields) {
        fields.language.setSelectedItem(I18n.Language.SYSTEM);
        darkModeCheck.setSelected(MtAnalyzeFrame.isDarkTheme(MtAnalyzeFrame.THEME_DARK));
        fields.bics.clear();
        for (String b : SystemConfig.DEFAULT_BICS) fields.bics.addElement(b);
        fields.syncCombos();
        fields.sender.setSelectedItem("");
        fields.receiver.setSelectedItem("");
        fields.decimalSeparator.setSelectedItem(CopyFormat.DecimalSeparator.COMMA);
    }

    private static JPanel buildGeneralPanel(JDialog dlg, JCheckBox darkModeCheck, FormFields fields) {
        FormPanel fp = new FormPanel();
        JPanel form = fp.panel;
        GridBagConstraints lc = fp.lc;
        GridBagConstraints fc = fp.fc;

        addSectionSeparator(form, 0, tr("settings.appearance"));
        FormPanel.addRow(form, lc, fc, 1, tr("settings.language"), fields.language);
        FormPanel.addRow(form, lc, fc, 2, "", darkModeCheck);

        addSectionSeparator(form, 3, tr("settings.bics"));
        lc.anchor = GridBagConstraints.NORTHWEST;
        FormPanel.addRow(form, lc, fc, 4, tr("settings.bicList"), buildBicListPanel(dlg, fields));
        lc.anchor = GridBagConstraints.WEST;

        addSectionSeparator(form, 5, tr("settings.pasteDefaults"));
        FormPanel.addRow(form, lc, fc, 6, tr("paste.sender"),   fields.sender);
        FormPanel.addRow(form, lc, fc, 7, tr("paste.receiver"), fields.receiver);

        addSectionSeparator(form, 8, tr("settings.copyTable"));
        FormPanel.addRow(form, lc, fc, 9, tr("settings.decimal"), fields.decimalSeparator);

        return form;
    }

    /** The editable BIC list: type a BIC and Add it, or select entries and Remove them. */
    private static JPanel buildBicListPanel(JDialog dlg, FormFields fields) {
        JList<String> list = new JList<>(fields.bics);
        list.setVisibleRowCount(8);
        JScrollPane scroll = new JScrollPane(list);

        JTextField input = new JTextField(12);
        JButton add    = new JButton(tr("settings.add"));
        JButton remove = new JButton(tr("settings.remove"));
        remove.setEnabled(false);
        list.addListSelectionListener(e -> remove.setEnabled(!list.isSelectionEmpty()));

        Runnable addBic = () -> {
            String bic = input.getText().trim().toUpperCase(Locale.ROOT);
            if (bic.isEmpty()) return;
            String err = checkBic(tr("settings.bic"), bic);
            if (err != null) {
                JOptionPane.showMessageDialog(dlg, err, INVALID_INPUT, JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (!fields.bics.contains(bic)) fields.bics.addElement(bic);
            list.setSelectedValue(bic, true);
            input.setText("");
            fields.syncCombos();
        };
        add.addActionListener(e -> addBic.run());
        input.addActionListener(e -> addBic.run());   // Enter in the field adds instead of closing the dialog
        remove.addActionListener(e -> {
            for (String b : list.getSelectedValuesList()) fields.bics.removeElement(b);
            fields.syncCombos();
        });

        JPanel inputRow = new JPanel(new BorderLayout(4, 0));
        inputRow.add(input, BorderLayout.CENTER);
        JPanel btns = new JPanel(new GridLayout(1, 2, 4, 0));
        btns.add(add);
        btns.add(remove);
        inputRow.add(btns, BorderLayout.EAST);

        JPanel panel = new JPanel(new BorderLayout(0, 4));
        panel.add(scroll, BorderLayout.CENTER);
        panel.add(inputRow, BorderLayout.SOUTH);
        return panel;
    }

    // -----------------------------------------------------------------------
    // Validation / saving
    // -----------------------------------------------------------------------

    private static boolean saveSettings(JDialog dlg, Config cfg, FormFields fields) {
        String sender   = comboText(fields.sender);
        String receiver = comboText(fields.receiver);

        String bicError = validateBic(sender, receiver);
        if (bicError != null) {
            JOptionPane.showMessageDialog(dlg, bicError, INVALID_INPUT, JOptionPane.WARNING_MESSAGE);
            return false;
        }

        List<String> bics = new ArrayList<>();
        for (int i = 0; i < fields.bics.size(); i++) bics.add(fields.bics.get(i));
        List<String> added = newBics(bics, sender, receiver);
        if (!added.isEmpty() && confirmAddBics(dlg, added)) bics.addAll(added);
        CopyFormat copyFormat = new CopyFormat((CopyFormat.DecimalSeparator) fields.decimalSeparator.getSelectedItem());
        I18n.Language selected = (I18n.Language) fields.language.getSelectedItem();
        String language = selected != null ? selected.code() : I18n.Language.SYSTEM.code();
        boolean languageChanged = !language.equals(cfg.system.getLanguage.get());
        cfg.system.save.save(sender, receiver, bics, copyFormat, language);
        if (languageChanged)
            JOptionPane.showMessageDialog(dlg, tr("settings.restart"), tr("settings.restart.title"),
                    JOptionPane.INFORMATION_MESSAGE);
        return true;
    }

    private static String validateBic(String sender, String receiver) {
        String err = checkBic(tr("settings.senderBic"), sender);
        return err != null ? err : checkBic(tr("settings.receiverBic"), receiver);
    }

    private static String checkBic(String label, String bic) {
        if (bic.isEmpty()) return null;
        if (bic.length() != 8 && bic.length() != 11)
            return tr("settings.bicLength", label);
        if (!bic.matches("[A-Z0-9]+"))
            return tr("settings.bicChars", label);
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
