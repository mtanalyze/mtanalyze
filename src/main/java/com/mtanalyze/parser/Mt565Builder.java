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
import java.util.Collections;
import java.util.Deque;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.mtanalyze.parser.Fields.line;
import static com.mtanalyze.parser.Fields.text;
import static com.mtanalyze.parser.Fields.value;

/**
 * Builds the MT 565 corporate action instruction for one option ({@code CAOPTN}) of an MT 564
 * notification. Taken over from the MT 564: the references {@code CORP} and {@code COAF}, the event
 * type {@code CAEV}, the underlying security ({@code 35B} and {@code FIA}), the account owner of the
 * chosen account, and the option number and code ({@code CAON}, {@code CAOP}). The instruction links
 * to the notification by its {@code SEME}. Account and quantity are supplied by the caller.
 */
public final class Mt565Builder {

    private static final String ACCOUNT_PREFIX = ":97A::SAFE//";
    private static final String ACCOUNT_SEQUENCE = "ACCTINFO";
    /** {@code :93B::ELIG//UNIT/1000,} - type and quantity; a negative balance ({@code N}) does not match. */
    private static final Pattern ELIGIBLE = Pattern.compile(":ELIG//(\\w{4})/(\\d+,\\d*)");

    private Mt565Builder() {}

    /** A safekeeping account named in an {@code ACCTINFO} sequence of the MT 564. */
    public static final class Account {
        private final List<String> ownerLines = new ArrayList<>();
        private String accountLine;
        private String quantityType = "";
        private String quantity = "";

        /** The account number for {@code 97A}, otherwise the whole field. */
        public String name() {
            return accountLine.startsWith(ACCOUNT_PREFIX) ? accountLine.substring(ACCOUNT_PREFIX.length()) : accountLine;
        }
        /** Type ({@code UNIT}, {@code FAMT} ...) of the eligible balance, empty if none is given. */
        public String eligibleType()     { return quantityType; }
        /** Eligible balance, empty if none is given. */
        public String eligibleQuantity() { return quantity; }

        @Override public String toString() { return name(); }
    }

    /** The accounts of the MT 564; a general reference to all accounts ({@code GENR}) is left out. */
    public static List<Account> accounts(SwiftTagListBlock block4) {
        List<Account> result = new ArrayList<>();
        Account current = null;   // ACCTINFO has no subsequences
        for (Tag t : block4.getTags()) {
            if (isAccountBoundary(t, "16R")) {
                current = new Account();
            } else if (isAccountBoundary(t, "16S")) {
                if (current != null && current.accountLine != null) result.add(current);
                current = null;
            } else if (current != null) {
                readAccountTag(t, current);
            }
        }
        return Collections.unmodifiableList(result);
    }

    /** True for the {@code 16R} or {@code 16S} tag, as named, of an {@code ACCTINFO} sequence. */
    private static boolean isAccountBoundary(Tag t, String tagName) {
        return tagName.equals(t.getName()) && ACCOUNT_SEQUENCE.equals(value(t));
    }

    private static void readAccountTag(Tag t, Account account) {
        String value = value(t);
        if (t.getName().startsWith("95")) {
            account.ownerLines.add(text(t));
        } else if (t.getName().startsWith("97") && value.startsWith(":SAFE/") && !value.endsWith("GENR")) {
            account.accountLine = text(t);
        } else if (t.getName().startsWith("93")) {
            Matcher m = ELIGIBLE.matcher(value);
            if (m.matches()) {
                account.quantityType = m.group(1);
                account.quantity = m.group(2);
            }
        }
    }

    /**
     * The text block of the instruction, without the <code>&#123;4:</code> frame.
     * @param notification block 4 of the MT 564
     * @param option       the {@code CAOPTN} sequence to instruct, including its 16R and 16S
     * @param account      one of {@link #accounts} or {@code null} if the account was entered by hand
     * @param accountName  the safekeeping account, used if {@code account} is {@code null}
     * @param quantity     type and quantity, for example {@code UNIT/100,}
     */
    public static String build(SwiftTagListBlock notification, SwiftTagListBlock option,
                               Account account, String accountName, String quantity, Date created) {
        StringBuilder b = new StringBuilder();
        appendGeneral(b, notification, new SimpleDateFormat("yyMMddHHmmss", Locale.ROOT).format(created));

        line(b, ":16R:USECU");
        appendSecurity(b, notification);
        line(b, ":16R:ACCTINFO");
        if (account != null) {
            account.ownerLines.forEach(l -> line(b, l));
            line(b, account.accountLine);
        } else {
            line(b, ACCOUNT_PREFIX + accountName);
        }
        line(b, ":16S:ACCTINFO");
        line(b, ":16S:USECU");

        line(b, ":16R:CAINST");
        appendOption(b, option);
        line(b, ":36B::QINS//" + quantity);
        line(b, ":16S:CAINST");
        return b.toString();
    }

    private static void appendGeneral(StringBuilder b, SwiftTagListBlock notification, String timestamp) {
        List<String> eventReferences = new ArrayList<>();
        String eventType = null;
        String notificationReference = null;
        Deque<String> path = new ArrayDeque<>();
        for (Tag t : notification.getTags()) {
            if ("16R".equals(t.getName())) path.addLast(value(t));
            else if ("16S".equals(t.getName())) path.pollLast();
            else if ("GENL".equals(path.peekLast())) {
                String value = value(t);
                if (value.startsWith(":CORP//") || value.startsWith(":COAF//")) eventReferences.add(text(t));
                else if (value.startsWith(":CAEV/")) eventType = text(t);
                else if (value.startsWith(":SEME//")) notificationReference = value.substring(":SEME//".length());
            }
        }
        line(b, ":16R:GENL");
        eventReferences.forEach(l -> line(b, l));
        line(b, ":20C::SEME//I" + timestamp);
        line(b, ":23G:INST");
        if (eventType != null) line(b, eventType);
        if (notificationReference != null) {
            line(b, ":16R:LINK");
            line(b, ":13A::LINK//564");
            line(b, ":20C::PREV//" + notificationReference);
            line(b, ":16S:LINK");
        }
        line(b, ":16S:GENL");
    }

    /** {@code 35B} and the {@code FIA} sequence of {@code USECU}. */
    private static void appendSecurity(StringBuilder b, SwiftTagListBlock notification) {
        Deque<String> path = new ArrayDeque<>();
        for (Tag t : notification.getTags()) {
            if ("16R".equals(t.getName())) path.addLast(value(t));
            boolean inSecurity = "USECU".equals(path.peekFirst());
            if (inSecurity && ("FIA".equals(path.peekLast())
                    || ("USECU".equals(path.peekLast()) && "35B".equals(t.getName())))) {
                line(b, text(t));
            }
            if ("16S".equals(t.getName())) path.pollLast();
        }
    }

    /** {@code CAON} and {@code CAOP} of the option itself, not of its movements. */
    private static void appendOption(StringBuilder b, SwiftTagListBlock option) {
        int depth = 0;
        for (Tag t : option.getTags()) {
            if ("16R".equals(t.getName())) depth++;
            else if ("16S".equals(t.getName())) depth--;
            else if (depth == 1 && (value(t).startsWith(":CAON/") || value(t).startsWith(":CAOP/"))) line(b, text(t));
        }
    }
}
