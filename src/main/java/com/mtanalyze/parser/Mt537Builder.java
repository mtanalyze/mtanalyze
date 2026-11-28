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
import com.prowidesoftware.swift.model.mt.AbstractMT;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.mtanalyze.parser.Fields.line;
import static com.mtanalyze.parser.Fields.text;
import static com.mtanalyze.parser.Fields.value;

/**
 * Builds MT 537 statements of pending transactions from MT 548 status advices.
 * Each MT 548 becomes one {@code TRANS} sequence:
 * <ul>
 *   <li>the {@code LINK} sequences of {@code GENL} stay {@code LINK}</li>
 *   <li>{@code SETTRAN} becomes {@code TRANSDET}, including its {@code SETPRTY} sequences</li>
 *   <li>the {@code STAT} sequences (with {@code REAS}) are taken over unchanged</li>
 * </ul>
 * The safekeeping account of {@code SETTRAN} moves to {@code GENL}. As a statement covers one
 * account, one MT 537 is built per sender, receiver and safekeeping account.
 * Penalties ({@code PENA}) and {@code ADDINFO} are not taken over.
 */
public final class Mt537Builder {

    private static final String NO_ACCOUNT = ":97A::SAFE//NONREF";

    private Mt537Builder() {}

    /** One MT 537: the BICs for its header and its text block without the <code>&#123;4:</code> frame. */
    public static final class Statement {
        private final String sender;
        private final String receiver;
        private final String block4;

        private Statement(String sender, String receiver, String block4) {
            this.sender = sender;
            this.receiver = receiver;
            this.block4 = block4;
        }

        public String sender()   { return sender; }
        public String receiver() { return receiver; }
        public String block4()   { return block4; }
    }

    public static List<Statement> build(List<AbstractMT> advices, Date created) {
        Map<String, Group> groups = new LinkedHashMap<>();
        for (AbstractMT mt : advices) {
            Advice advice = Advice.read(mt.getSwiftMessage().getBlock4());
            String key = mt.getSender() + '\n' + mt.getReceiver() + '\n' + advice.account;
            groups.computeIfAbsent(key, k -> new Group(mt.getSender(), mt.getReceiver(), advice.account))
                  .advices.add(advice);
        }

        String reference = "P" + new SimpleDateFormat("yyMMddHHmmss", Locale.ROOT).format(created);
        String date = new SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(created);
        List<Statement> result = new ArrayList<>();
        for (Group g : groups.values())
            result.add(new Statement(g.sender, g.receiver, g.block4(reference + "-" + (result.size() + 1), date)));
        return result;
    }

    /** The MT 548 advices that go into one statement. */
    private static final class Group {
        final String sender;
        final String receiver;
        final String account;
        final List<Advice> advices = new ArrayList<>();

        Group(String sender, String receiver, String account) {
            this.sender = sender;
            this.receiver = receiver;
            this.account = account;
        }

        String block4(String reference, String date) {
            StringBuilder b = new StringBuilder();
            line(b, ":16R:GENL");
            line(b, ":28E:1/ONLY");
            line(b, ":20C::SEME//" + reference);
            line(b, ":23G:NEWM");
            line(b, ":98A::STAT//" + date);
            line(b, ":22F::SFRE//ADHO");
            line(b, ":22F::CODE//COMP");
            line(b, account);
            line(b, ":17B::ACTI//Y");
            line(b, ":16S:GENL");
            for (Advice a : advices) {
                line(b, ":16R:TRANS");
                b.append(a.links);
                if (a.details.length() > 0) {
                    line(b, ":16R:TRANSDET");
                    b.append(a.details);
                    line(b, ":16S:TRANSDET");
                }
                b.append(a.statuses);
                line(b, ":16S:TRANS");
            }
            return b.toString();
        }
    }

    /** The parts of one MT 548 that are taken over. */
    private static final class Advice {
        final StringBuilder links    = new StringBuilder();
        final StringBuilder details  = new StringBuilder();
        final StringBuilder statuses = new StringBuilder();
        String account = NO_ACCOUNT;

        static Advice read(SwiftTagListBlock block4) {
            Advice advice = new Advice();
            Deque<String> path = new ArrayDeque<>();   // enclosing 16R names, outermost first
            for (Tag t : block4.getTags()) {
                boolean open = "16R".equals(t.getName());
                if (open) path.addLast(value(t));
                advice.add(t, path);
                if ("16S".equals(t.getName())) path.pollLast();
            }
            return advice;
        }

        private void add(Tag t, Deque<String> path) {
            String top = path.peekFirst();
            if ("SETTRAN".equals(top)) {
                addDetail(t, path.size());
            } else if ("GENL".equals(top) && path.size() > 1) {
                String sub = second(path);
                if ("LINK".equals(sub)) line(links, text(t));
                else if ("STAT".equals(sub)) line(statuses, text(t));
            }
        }

        private void addDetail(Tag t, int depth) {
            boolean frame = depth == 1 && ("16R".equals(t.getName()) || "16S".equals(t.getName()));
            if (frame) return;
            if (depth == 1 && t.getName().startsWith("97") && value(t).startsWith(":SAFE/")) account = text(t);
            else line(details, text(t));
        }

        private static String second(Deque<String> path) {
            java.util.Iterator<String> it = path.iterator();
            it.next();
            return it.next();
        }
    }
}
