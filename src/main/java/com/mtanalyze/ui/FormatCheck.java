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

import com.mtanalyze.model.SwiftMessage;
import com.mtanalyze.parser.QualifierRules;
import com.mtanalyze.parser.TagPatterns;
import com.prowidesoftware.swift.model.SwiftBlock1;
import com.prowidesoftware.swift.model.SwiftBlock2;
import com.prowidesoftware.swift.model.SwiftBlock4;
import com.prowidesoftware.swift.model.Tag;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    private static final QualifierRules QUALIFIER_RULES = new QualifierRules();
    /** The message types whose qualifiers are checked and whose data source schemes are pointed out. */
    private static final Set<String> SCHEME_MESSAGES = new java.util.HashSet<>(java.util.Arrays.asList("535", "536", "537"));

    /** The qualifier, the issuer and the code at the start of a field value: {@code :SAFE//CUST}. */
    private static final Pattern QUALIFIED = Pattern.compile("^:([A-Z0-9]{4})/([^/\\r\\n]*)/([^/\\r\\n]*)");

    /** The start of a Block 4 field; no continuation line of a value starts like this. */
    private static final Pattern FIELD_START = Pattern.compile("^:\\d{2}[A-Z]?:");

    /** A place in a message: the line of its text, from 1, and how it is named in a finding. */
    private static final class Place {
        private final SwiftMessage message;
        private final int line;
        private final String label;

        private Place(SwiftMessage message, String where, int line) {
            this.message = message;
            this.line = line;
            this.label = tr("format.errors.at", where, String.valueOf(line));
        }
    }

    /** One finding: its text, which starts with the label of the place it is about. */
    static final class Finding {
        private final Place place;
        private final String text;

        private Finding(Place place, String text) {
            this.place = place;
            this.text = text;
        }

        SwiftMessage message() { return place.message; }
        int line()             { return place.line; }
        String label()         { return place.label; }
        String text()          { return text; }

        @Override public String toString() { return text; }
    }

    private FormatCheck() {}

    /**
     * The findings in {@code msg}, each starting with {@code where} and the line of the message
     * as the source view shows it.
     */
    static List<Finding> check(SwiftMessage msg, String where) {
        com.prowidesoftware.swift.model.SwiftMessage message = msg.raw().getSwiftMessage();
        List<Finding> findings = new ArrayList<>();
        Place header = new Place(msg, where, 1);
        checkHeaders(findings, header, message.getBlock1(), message.getBlock2());
        SwiftBlock4 b4 = message.getBlock4();
        if (b4 != null) checkBlock4(findings, msg, where, header, message.getBlock2(), b4);
        return findings;
    }

    private static void checkHeaders(List<Finding> findings, Place header, SwiftBlock1 b1, SwiftBlock2 b2) {
        if (b1 != null) checkLength(findings, header, "Block 1", b1.getValue(), B1_LENGTH, B1_LENGTH);
        if (b2 == null) return;
        int min = b2.isInput() ? B2_INPUT_MIN : B2_OUTPUT_LENGTH;
        int max = b2.isInput() ? B2_INPUT_MAX : B2_OUTPUT_LENGTH;
        checkLength(findings, header, "Block 2", b2.getValue(), min, max);
    }

    /** The fields of Block 4, then the rules that need the message type from Block 2. */
    private static void checkBlock4(List<Finding> findings, SwiftMessage msg, String where, Place header,
                                    SwiftBlock2 b2, SwiftBlock4 b4) {
        List<Tag> tags = b4.getTags();
        List<Integer> lines = fieldLines(msg.raw().message());
        List<Place> places = new ArrayList<>(tags.size());
        for (int i = 0; i < tags.size(); i++) {
            places.add(i < lines.size() ? new Place(msg, where, lines.get(i)) : header);
            checkTag(findings, places.get(i), tags.get(i));
        }
        if (b2 == null) return;
        String mt = b2.getMessageType();
        if ("535".equals(mt)) checkSafekeepingPlaces(findings, places, tags);
        checkQualifiers(findings, mt, places, tags);
        NetworkRules.check(mt, tags, (index, key, args) -> addNetworkFinding(findings, places, index, key, args));
    }

    private static void addNetworkFinding(List<Finding> findings, List<Place> places, int index, String key,
                                          Object[] args) {
        Place place = places.get(Math.max(index, 0));
        Object[] all = new Object[args.length + 1];
        all[0] = place.label;
        System.arraycopy(args, 0, all, 1, args.length);
        findings.add(new Finding(place, tr(key, all)));
    }

    /** A holding (sequence FIN) of an MT535 while its tags are read. */
    private static final class Holding {
        private String instrument = "";
        /** Where the holding is: its 35B, or its start when it has none. */
        private Place place;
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
    private static void checkSafekeepingPlaces(List<Finding> findings, List<Place> places, List<Tag> tags) {
        Holding holding = null;
        int number = 0;
        for (int i = 0; i < tags.size(); i++) {
            Tag tag = tags.get(i);
            String name = tag.getName();
            String value = tag.getValue() == null ? "" : tag.getValue().trim();
            if ("16R".equals(name) && "FIN".equals(value)) {
                holding = new Holding();
                holding.place = places.get(i);
                number++;
            } else if (holding != null && "16S".equals(name) && "FIN".equals(value)) {
                report(findings, holding, number);
                holding = null;
            } else if (holding != null) {
                if ("35B".equals(name)) holding.place = places.get(i);
                read(holding, name, value);
            }
        }
        if (holding != null) report(findings, holding, number);   // FIN was not closed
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

    private static void report(List<Finding> findings, Holding holding, int number) {
        if (holding.complete()) return;
        String instrument = holding.instrument.isEmpty() ? "FIN " + number : holding.instrument;
        findings.add(new Finding(holding.place,
                tr("format.errors.safekeeping", holding.place.label, instrument)));
    }

    /**
     * The qualifier codes of a field, by message type, innermost sequence, tag and qualifier
     * ({@link QualifierRules}); only for the message types that have rows.
     */
    private static void checkQualifiers(List<Finding> findings, String mt, List<Place> places, List<Tag> tags) {
        if (!SCHEME_MESSAGES.contains(mt)) return;
        Deque<String> sequences = new ArrayDeque<>();
        for (int i = 0; i < tags.size(); i++) {
            Tag tag = tags.get(i);
            String name = tag.getName();
            String value = tag.getValue() == null ? "" : tag.getValue().trim();
            if ("16R".equals(name)) {
                sequences.push(value);
            } else if ("16S".equals(name)) {
                if (!sequences.isEmpty()) sequences.pop();
            } else {
                checkQualifier(findings, places.get(i), mt, sequences.isEmpty() ? "" : sequences.peek(), name, value);
            }
        }
    }

    /** {@code :QUAL//CODE} of a field; a code with a data source scheme ({@code :QUAL/SCHEME/CODE}) is not checked, the scheme is reported. */
    private static void checkQualifier(List<Finding> findings, Place place, String mt, String sequence,
                                       String name, String value) {
        Matcher m = QUALIFIED.matcher(value);
        if (!m.find()) return;
        String scheme = m.group(2).trim();
        if (!scheme.isEmpty()) {
            TagPatterns.Rule rule = PATTERNS.rule(name);
            if (rule != null && rule.format().contains("[8c]")) {   // a mandatory scheme is nothing to point out
                findings.add(new Finding(place, tr("format.errors.scheme", place.label, name, m.group(1), scheme, m.group(3))));
            }
            return;
        }
        Set<String> allowed = QUALIFIER_RULES.allowedCodes(mt, sequence, name, m.group(1));
        if (allowed.isEmpty()) return;
        String code = m.group(3);
        if (allowed.contains(code.toUpperCase())) return;
        findings.add(new Finding(place, tr("format.errors.qualifier", place.label, name, m.group(1), code,
                String.join(", ", new java.util.TreeSet<>(allowed)))));
    }

    /** The line numbers, from 1, on which the fields of Block 4 start. */
    private static List<Integer> fieldLines(String text) {
        List<Integer> numbers = new ArrayList<>();
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (FIELD_START.matcher(lines[i]).find()) numbers.add(i + 1);
        }
        return numbers;
    }

    private static void checkTag(List<Finding> findings, Place place, Tag tag) {
        TagPatterns.Rule rule = PATTERNS.rule(tag.getName());
        if (rule == null || PATTERNS.isValid(tag.getName(), tag.getValue())) return;
        String value = tag.getValue() == null ? "" : tag.getValue().replace("\r", "").replace("\n", " / ");
        findings.add(new Finding(place, tr("format.errors.tag", place.label, tag.getName(), value, rule.format())));
    }

    private static void checkLength(List<Finding> findings, Place place, String block, String value,
                                    int min, int max) {
        int length = value == null ? 0 : value.length();
        if (length >= min && length <= max) return;
        String expected = min == max ? String.valueOf(min) : min + "-" + max;
        findings.add(new Finding(place, tr("format.errors.header", place.label, block, length, expected)));
    }
}
