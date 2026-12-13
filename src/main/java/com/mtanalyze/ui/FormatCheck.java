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

import com.mtanalyze.parser.TagPatterns;
import com.prowidesoftware.swift.model.SwiftBlock1;
import com.prowidesoftware.swift.model.SwiftBlock2;
import com.prowidesoftware.swift.model.SwiftBlock4;
import com.prowidesoftware.swift.model.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * The checks of a message while it is loaded: the lengths of the header blocks 1 and 2 and the
 * format of every Block 4 field that {@link TagPatterns} has a rule for, and for an MT535 the
 * place of safekeeping of every holding. A finding does not keep the message from being loaded.
 */
final class FormatCheck {

    /** Block 1: F01 + LT(12) + session(4) + sequence(6). */
    private static final int B1_LENGTH = 25;
    /** Block 2 input: I + MT(3) + LT(12) + priority(1) [+ monitoring(1) + obsolescence(3)]. */
    private static final int B2_INPUT_MIN = 17;
    private static final int B2_INPUT_MAX = 21;
    /** Block 2 output: O + MT(3) + input time(4) + MIR(28) + output date(6) + time(4) + priority(1). */
    private static final int B2_OUTPUT_LENGTH = 47;

    private static final TagPatterns PATTERNS = new TagPatterns();

    private FormatCheck() {}

    /** The findings in {@code message}, each starting with {@code where}. */
    static List<String> check(com.prowidesoftware.swift.model.SwiftMessage message, String where) {
        List<String> findings = new ArrayList<>();
        SwiftBlock1 b1 = message.getBlock1();
        if (b1 != null) checkLength(findings, where, "Block 1", b1.getValue(), B1_LENGTH, B1_LENGTH);
        SwiftBlock2 b2 = message.getBlock2();
        if (b2 != null) {
            int min = b2.isInput() ? B2_INPUT_MIN : B2_OUTPUT_LENGTH;
            int max = b2.isInput() ? B2_INPUT_MAX : B2_OUTPUT_LENGTH;
            checkLength(findings, where, "Block 2", b2.getValue(), min, max);
        }
        SwiftBlock4 b4 = message.getBlock4();
        if (b4 != null) {
            for (Tag tag : b4.getTags()) checkTag(findings, where, tag);
            if (b2 != null && "535".equals(b2.getMessageType())) {
                checkSafekeepingPlaces(findings, where, b4.getTags());
            }
        }
        return findings;
    }

    /** A holding (sequence FIN) of an MT535 while its tags are read. */
    private static final class Holding {
        private String instrument = "";
        private boolean placeGiven;
        private boolean inBalance;
        private boolean balancePlaceGiven;
        private int balances;
        private int balancesWithPlace;

        private boolean complete() {
            return placeGiven || balances > 0 && balances == balancesWithPlace;
        }
    }

    /**
     * The T+1 recommendation: every holding names its place of safekeeping in {@code :94F::SAFE},
     * either for the whole holding or in each of its sub-balances (sequence SUBBAL).
     */
    private static void checkSafekeepingPlaces(List<String> findings, String where, List<Tag> tags) {
        Holding holding = null;
        int number = 0;
        for (Tag tag : tags) {
            String name = tag.getName();
            String value = tag.getValue() == null ? "" : tag.getValue().trim();
            if ("16R".equals(name) && "FIN".equals(value)) {
                holding = new Holding();
                number++;
            } else if (holding != null && "16S".equals(name) && "FIN".equals(value)) {
                report(findings, where, holding, number);
                holding = null;
            } else if (holding != null) {
                read(holding, name, value);
            }
        }
        if (holding != null) report(findings, where, holding, number);   // FIN was not closed
    }

    private static void read(Holding holding, String name, String value) {
        if ("35B".equals(name)) {
            holding.instrument = value.split("\r?\n", 2)[0];
        } else if ("16R".equals(name) && "SUBBAL".equals(value)) {
            holding.inBalance = true;
            holding.balancePlaceGiven = false;
            holding.balances++;
        } else if ("16S".equals(name) && "SUBBAL".equals(value)) {
            holding.inBalance = false;
            if (holding.balancePlaceGiven) holding.balancesWithPlace++;
        } else if ("94F".equals(name) && value.startsWith(":SAFE/")) {
            if (holding.inBalance) holding.balancePlaceGiven = true;
            else holding.placeGiven = true;
        }
    }

    private static void report(List<String> findings, String where, Holding holding, int number) {
        if (holding.complete()) return;
        String instrument = holding.instrument.isEmpty() ? "FIN " + number : holding.instrument;
        findings.add(tr("format.errors.safekeeping", where, instrument));
    }

    private static void checkTag(List<String> findings, String where, Tag tag) {
        TagPatterns.Rule rule = PATTERNS.rule(tag.getName());
        if (rule == null || PATTERNS.isValid(tag.getName(), tag.getValue())) return;
        String value = tag.getValue() == null ? "" : tag.getValue().replace("\r", "").replace("\n", " / ");
        findings.add(tr("format.errors.tag", where, tag.getName(), value, rule.format()));
    }

    private static void checkLength(List<String> findings, String where, String block, String value,
                                    int min, int max) {
        int length = value == null ? 0 : value.length();
        if (length >= min && length <= max) return;
        String expected = min == max ? String.valueOf(min) : min + "-" + max;
        findings.add(tr("format.errors.header", where, block, length, expected));
    }
}
