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

import com.mtanalyze.parser.Mt565Builder;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.regex.Pattern;

/** Asks for the safekeeping account and the quantity of an MT 565 instruction. */
final class InstructionDialog {

    private static final Pattern QUANTITY = Pattern.compile("\\d+(,\\d*)?");
    private static final String TITLE = "Create MT 565";

    private InstructionDialog() {}

    static final class Input {
        /** The account chosen from the MT 564, or {@code null} if one was typed in. */
        final Mt565Builder.Account account;
        final String accountName;
        /** Type and quantity as used in {@code 36B}, for example {@code UNIT/100,}. */
        final String quantity;

        private Input(Mt565Builder.Account account, String accountName, String quantity) {
            this.account = account;
            this.accountName = accountName;
            this.quantity = quantity;
        }
    }

    /** Returns {@code null} if cancelled. Asks again until both entries are usable. */
    static Input show(Component owner, String option, List<Mt565Builder.Account> accounts) {
        JComboBox<String> account = new JComboBox<>(accounts.stream().map(Mt565Builder.Account::name).toArray(String[]::new));
        account.setEditable(true);
        JComboBox<String> type = new JComboBox<>(new String[]{"UNIT", "FAMT", "AMOR"});
        type.setEditable(true);
        JTextField quantity = new JTextField(14);
        Runnable prefill = () -> {
            int i = account.getSelectedIndex();
            if (i < 0 || accounts.get(i).eligibleQuantity().isEmpty()) return;
            type.setSelectedItem(accounts.get(i).eligibleType());
            quantity.setText(accounts.get(i).eligibleQuantity());
        };
        account.addActionListener(e -> prefill.run());
        prefill.run();

        JPanel form = new JPanel(new GridLayout(0, 2, 6, 6));
        form.add(new JLabel("Safekeeping account:")); form.add(account);
        form.add(new JLabel("Quantity type:"));       form.add(type);
        form.add(new JLabel("Quantity:"));            form.add(quantity);

        while (JOptionPane.showConfirmDialog(owner, new Object[]{"Instruction for " + option + ":", form},
                TITLE, JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE) == JOptionPane.OK_OPTION) {
            String name = String.valueOf(account.getEditor().getItem()).trim();
            String number = quantity.getText().trim().replace('.', ',');
            if (!name.isEmpty() && QUANTITY.matcher(number).matches()) {
                Mt565Builder.Account chosen = accounts.stream().filter(a -> a.name().equals(name)).findFirst().orElse(null);
                if (number.indexOf(',') < 0) number += ",";
                return new Input(chosen, name, String.valueOf(type.getEditor().getItem()).trim() + "/" + number);
            }
            JOptionPane.showMessageDialog(owner,
                "Enter an account and a quantity without thousands separators, for example 1000 or 12,5.",
                TITLE, JOptionPane.WARNING_MESSAGE);
        }
        return null;
    }
}
