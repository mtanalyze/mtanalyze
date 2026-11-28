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
package com.mtanalyze.parser;

import com.prowidesoftware.swift.model.SwiftTagListBlock;
import com.prowidesoftware.swift.model.Tag;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

import static com.mtanalyze.parser.Fields.line;
import static com.mtanalyze.parser.Fields.text;
import static com.mtanalyze.parser.Fields.value;

/**
 * Builds the MT 567 status advice for an MT 565 corporate action instruction. Taken over from the
 * MT 565: the references {@code CORP} and {@code COAF}, the event type {@code CAEV}, and as
 * corporate action details the option ({@code CAON}, {@code CAOP}), the account owner and account,
 * the security ({@code 35B}) and the instructed quantity. The advice links to the instruction by
 * its {@code SEME}. A cancellation ({@code 23G:CANC}) is answered with a cancellation status.
 * The status and its reason are supplied by the caller.
 */
public final class Mt567Builder {

    private Mt567Builder() {}

    /** The processing status to report. */
    public static final class Status {
        private final String code;
        private final String reasonCode;
        private final List<String> narrative;

        /**
         * @param code       status code of {@code 25D::IPRC}, for example {@code PACK}
         * @param reasonCode reason code of {@code 24B}, or empty for no reason sequence
         * @param narrative  lines of {@code 70D::REAS}, may be empty; only used with a reason code
         */
        public Status(String code, String reasonCode, List<String> narrative) {
            this.code = code;
            this.reasonCode = reasonCode;
            this.narrative = new ArrayList<>(narrative);
        }
    }

    /** The text block of the status advice, without the <code>&#123;4:</code> frame. */
    public static String build(SwiftTagListBlock instruction, Status status, Date created) {
        Instruction source = Instruction.read(instruction);
        StringBuilder b = new StringBuilder();
        line(b, ":16R:GENL");
        source.eventReferences.forEach(l -> line(b, l));
        line(b, ":20C::SEME//S" + new SimpleDateFormat("yyMMddHHmmss", Locale.ROOT).format(created));
        line(b, source.cancellation ? ":23G:CAST" : ":23G:INST");
        if (source.eventType != null) line(b, source.eventType);
        if (source.reference != null) {
            line(b, ":16R:LINK");
            line(b, ":13A::LINK//565");
            line(b, ":20C::RELA//" + source.reference);
            line(b, ":16S:LINK");
        }
        appendStatus(b, status);
        line(b, ":16S:GENL");

        line(b, ":16R:CADETL");
        source.option.forEach(l -> line(b, l));
        source.account.forEach(l -> line(b, l));
        source.security.forEach(l -> line(b, l));
        source.quantity.forEach(l -> line(b, l));
        line(b, ":16S:CADETL");
        return b.toString();
    }

    private static void appendStatus(StringBuilder b, Status status) {
        line(b, ":16R:STAT");
        line(b, ":25D::IPRC//" + status.code);
        if (!status.reasonCode.isEmpty()) {
            line(b, ":16R:REAS");
            line(b, ":24B::" + status.code + "//" + status.reasonCode);
            if (!status.narrative.isEmpty()) line(b, ":70D::REAS//" + String.join("\n", status.narrative));
            line(b, ":16S:REAS");
        }
        line(b, ":16S:STAT");
    }

    /** The parts of the MT 565 that are taken over. */
    private static final class Instruction {
        final List<String> eventReferences = new ArrayList<>();
        final List<String> option   = new ArrayList<>();
        final List<String> account  = new ArrayList<>();
        final List<String> security = new ArrayList<>();
        final List<String> quantity = new ArrayList<>();
        String eventType;
        String reference;
        boolean cancellation;

        static Instruction read(SwiftTagListBlock block4) {
            Instruction result = new Instruction();
            Deque<String> path = new ArrayDeque<>();
            for (Tag t : block4.getTags()) {
                if ("16R".equals(t.getName())) path.addLast(value(t));
                else if ("16S".equals(t.getName())) path.pollLast();
                else if (!path.isEmpty()) result.add(t, path.peekLast());
            }
            return result;
        }

        /** @param sequence name of the innermost sequence of {@code t} */
        private void add(Tag t, String sequence) {
            if ("GENL".equals(sequence)) addGeneral(t);
            else if ("USECU".equals(sequence) && "35B".equals(t.getName())) security.add(text(t));
            else if ("ACCTINFO".equals(sequence) && (t.getName().startsWith("95") || t.getName().startsWith("97")))
                account.add(text(t));
            else if ("CAINST".equals(sequence)) addElection(t);
        }

        private void addGeneral(Tag t) {
            String value = value(t);
            if (value.startsWith(":CORP//") || value.startsWith(":COAF//")) eventReferences.add(text(t));
            else if (value.startsWith(":CAEV/")) eventType = text(t);
            else if (value.startsWith(":SEME//")) reference = value.substring(":SEME//".length());
            else if ("23G".equals(t.getName())) cancellation = value.startsWith("CANC");
        }

        private void addElection(Tag t) {
            String value = value(t);
            if (value.startsWith(":CAON/") || value.startsWith(":CAOP/")) option.add(text(t));
            else if (value.startsWith(":QINS/")) quantity.add(text(t));
        }
    }
}
