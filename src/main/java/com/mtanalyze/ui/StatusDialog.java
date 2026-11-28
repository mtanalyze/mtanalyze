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

import com.mtanalyze.parser.Mt567Builder;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Asks for the processing status and the reason of an MT 567 status advice. */
final class StatusDialog {

    private static final String TITLE = "Create MT 567";
    private static final String[] STATUSES = {
        "PACK - accepted for further processing", "PEND - pending", "REJT - rejected"};
    private static final Pattern CODE = Pattern.compile("[A-Z0-9]{4}");
    /** SWIFT character set x. */
    private static final Pattern NARRATIVE = Pattern.compile("[A-Za-z0-9/\\-?:().,'+ ]*");
    private static final int LINE_LENGTH = 35;
    private static final int MAX_LINES = 6;

    private StatusDialog() {}

    /** Returns {@code null} if cancelled. Asks again until the entries are usable. */
    static Mt567Builder.Status show(Component owner) {
        JComboBox<String> status = new JComboBox<>(STATUSES);
        status.setEditable(true);
        JTextField reason = new JTextField(6);
        JTextField narrative = new JTextField(30);
        JPanel form = new JPanel(new GridLayout(0, 2, 6, 6));
        form.add(new JLabel("Status:"));      form.add(status);
        form.add(new JLabel("Reason code:")); form.add(reason);
        form.add(new JLabel("Narrative:"));   form.add(narrative);

        while (JOptionPane.showConfirmDialog(owner, new Object[]{"Status of the instruction:", form},
                TITLE, JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE) == JOptionPane.OK_OPTION) {
            // an entry of the list is "CODE - description", a typed entry just the code
            String code = String.valueOf(status.getEditor().getItem()).split(" - ")[0].trim().toUpperCase(Locale.ROOT);
            String reasonCode = reason.getText().trim().toUpperCase(Locale.ROOT);
            String text = narrative.getText().trim();
            List<String> lines = wrap(text);
            String problem = check(code, reasonCode, text, lines);
            if (problem == null) return new Mt567Builder.Status(code, reasonCode, lines);
            JOptionPane.showMessageDialog(owner, problem, TITLE, JOptionPane.WARNING_MESSAGE);
        }
        return null;
    }

    /** The message to show for unusable entries, or {@code null} if they are fine. */
    static String check(String code, String reasonCode, String narrative, List<String> lines) {
        if (!CODE.matcher(code).matches()) return "The status code has four letters or digits.";
        if (!reasonCode.isEmpty() && !CODE.matcher(reasonCode).matches())
            return "The reason code has four letters or digits.";
        if (reasonCode.isEmpty() && ("PEND".equals(code) || "REJT".equals(code) || !narrative.isEmpty()))
            return "Enter a reason code. It is needed for PEND, REJT and for a narrative.";
        if (!NARRATIVE.matcher(narrative).matches())
            return "The narrative may only contain letters, digits, spaces and / - ? : ( ) . , ' +";
        if (lines.size() > MAX_LINES) return "The narrative is too long (6 lines of 35 characters).";
        // such a line would be read as a new field or as the end of the text block
        if (lines.stream().skip(1).anyMatch(l -> l.startsWith(":") || l.startsWith("-")))
            return "A narrative line must not start with ':' or '-'. Please rephrase.";
        return null;
    }

    /** Splits {@code text} into lines of at most 35 characters, at spaces where possible. */
    static List<String> wrap(String text) {
        List<String> lines = new ArrayList<>();
        String rest = text.trim();
        while (rest.length() > LINE_LENGTH) {
            int cut = rest.lastIndexOf(' ', LINE_LENGTH);
            if (cut <= 0) cut = LINE_LENGTH;
            lines.add(rest.substring(0, cut).trim());
            rest = rest.substring(cut).trim();
        }
        if (!rest.isEmpty()) lines.add(rest);
        return lines;
    }
}
