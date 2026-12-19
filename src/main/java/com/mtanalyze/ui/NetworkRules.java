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

import com.prowidesoftware.swift.model.Tag;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The network validated rules of the MT 536 (Statement of Transactions) and the MT 535 (Statement of
 * Holdings). The message is read as a tree of sequences by its {@code :16R:} / {@code :16S:} tags:
 * {@code GENL} (A, with {@code LINK} A1), {@code SUBSAFE} (B), {@code FIN} (B1), {@code TRAN} (B1a, with
 * {@code LINK} B1a1 and {@code TRANSDET} B1a2, which holds {@code SETPRTY} B1a2B).
 */
final class NetworkRules {

    /** Receives a finding: the index of the tag it is about, the message key and its arguments. */
    interface Reporter {
        void report(int tagIndex, String key, Object... args);
    }

    private static final String LINK = "LINK";
    private static final String TRANSDET = "TRANSDET";
    private static final String SETPRTY = "SETPRTY";
    private static final String CSHPRTY = "CSHPRTY";
    private static final String PENACUR = "PENACUR";
    private static final String CONFPRTY = "CONFPRTY";
    private static final Pattern QUALIFIER = Pattern.compile("^:([A-Z0-9]{4})/");
    private static final List<String> PARTIES = Arrays.asList(
            "BUYR", "DEAG", "DECU", "DEI1", "DEI2", "PSET", "REAG", "RECU", "REI1", "REI2", "SELL");
    /** Qualifier and the qualifier that must be present with it, in the order of the chains. */
    private static final String[][] CHAINS = {
            {"DEI2", "DEI1"}, {"DEI1", "DECU"}, {"DECU", "SELL"},
            {"REI2", "REI1"}, {"REI1", "RECU"}, {"RECU", "BUYR"}};

    /** A sequence: the tags that belong to it directly and its subsequences. */
    private static final class Seq {
        private final String name;
        private final int start;
        private final List<Integer> tags = new ArrayList<>();
        private final List<Seq> children = new ArrayList<>();

        private Seq(String name, int start) {
            this.name = name;
            this.start = start;
        }

        private List<Seq> children(String childName) {
            List<Seq> found = new ArrayList<>();
            for (Seq c : children) if (c.name.equals(childName)) found.add(c);
            return found;
        }
    }

    private final List<Tag> all;
    private final Reporter reporter;
    private final boolean statementOfHoldings;

    private NetworkRules(List<Tag> tags, Reporter reporter, boolean statementOfHoldings) {
        this.all = tags;
        this.reporter = reporter;
        this.statementOfHoldings = statementOfHoldings;
    }

    /** The rules of the message type {@code mt} ("535" or "536"); other types are not checked. */
    static void check(String mt, List<Tag> tags, Reporter reporter) {
        if ("537".equals(mt)) {
            new NetworkRules(tags, reporter, false).run537();
        } else if ("515".equals(mt)) {
            new NetworkRules(tags, reporter, false).run515();
        } else if ("536".equals(mt) || "535".equals(mt)) new NetworkRules(tags, reporter, "535".equals(mt)).run();
    }

    private void run() {
        checkMessage(tree());
    }

    private void run537() {
        checkPenaltyStatement(tree());
    }

    private void run515() {
        check515(tree());
    }

    private Seq tree() {
        Seq root = new Seq("", -1);
        Deque<Seq> open = new ArrayDeque<>();
        open.push(root);
        for (int i = 0; i < all.size(); i++) {
            Tag tag = all.get(i);
            Seq top = open.getFirst();
            if ("16R".equals(tag.getName())) {
                Seq s = new Seq(value(tag), i);
                top.children.add(s);
                open.push(s);
            } else if ("16S".equals(tag.getName())) {
                if (open.size() > 1) open.pop();
            } else {
                top.tags.add(i);
            }
        }
        return root;
    }

    /** The first of the sequences, or null. */
    private static Seq first(List<Seq> sequences) {
        return sequences.isEmpty() ? null : sequences.get(0);
    }

    /** Whether any of the sequences has the field. */
    private boolean anyHas(List<Seq> sequences, String number, String qualifier) {
        for (Seq s : sequences) {
            if (has(s, number, qualifier)) return true;
        }
        return false;
    }

    private void checkMessage(Seq root) {
        List<Seq> subsafes = root.children("SUBSAFE");
        Seq a = first(root.children("GENL"));
        if (a == null) return;
        String acti = code(a, "17B", "ACTI");
        boolean activity = "Y".equals(acti);

        // C1
        if ("N".equals(acti) && !subsafes.isEmpty()) {
            reporter.report(subsafes.get(0).start, "format.errors.nvr.c1.no");
        } else if (activity && subsafes.isEmpty()) {
            reporter.report(a.start, "format.errors.nvr.c1.must");
        }
        // cancellation
        checkCancellation(a);
        if (statementOfHoldings) checkAccounting(a, subsafes);
        // C11
        checkAlternateId(a, "A");
        // C7, C8, C11, C12 per sequence B
        boolean cons = "Y".equals(code(a, "17B", "CONS"));
        if (activity) {
            for (Seq b : subsafes) checkSubsafe(b, cons);
        }
    }

    /** C7, C8, C11 and C12 of one sequence B, and what is below it. */
    private void checkSubsafe(Seq b, boolean cons) {
        if (cons) requireConsolidated(b);
        boolean none = "N".equals(code(b, "17B", "ACTI"));
        List<Seq> fins = b.children("FIN");
        if (none && !fins.isEmpty()) reporter.report(fins.get(0).start, "format.errors.nvr.c8.no");
        else if (!none && fins.isEmpty()) reporter.report(b.start, "format.errors.nvr.c8.must");
        checkAlternateId(b, "B");
        checkRepeated(b, "SAFE", "94");
        for (Seq fin : fins) checkInstrument(fin);
        if (statementOfHoldings) checkBalances(b);
    }

    private void requireConsolidated(Seq b) {
        if (!has(b, "97", null)) reporter.report(b.start, "format.errors.nvr.c7", "97a");
        if (!has(b, "17B", "ACTI")) reporter.report(b.start, "format.errors.nvr.c7", "17B::ACTI");
    }

    private void checkInstrument(Seq fin) {
        if (statementOfHoldings) {
            checkFinancialInstrument(fin);
        } else {
            for (Seq tran : fin.children("TRAN")) checkTransaction(tran);
        }
    }

    /** C5: with a cancellation exactly one linkage has {@code :20C::PREV}, the others have not. */
    private void checkCancellation(Seq a) {
        if (!"CANC".equals(trimmedValue(a))) return;
        List<Seq> links = a.children(LINK);
        if (links.isEmpty()) {
            reporter.report(a.start, "format.errors.nvr.c5.none");
            return;
        }
        checkOneReference(links, "PREV", "format.errors.nvr.c5.count", "format.errors.nvr.c5.other", a.start);
    }

    /** 535 C2: an accounting statement needs at least one B1 in sequence B. */
    private void checkAccounting(Seq a, List<Seq> subsafes) {
        List<Integer> stty = indexes(a, "22F", "STTY");
        if (stty.isEmpty() || !"ACCT".equals(code(a, "22F", "STTY")) || !scheme(all.get(stty.get(0))).isEmpty()) return;
        for (Seq b : subsafes) {
            if (!b.children("FIN").isEmpty()) return;
        }
        if (!subsafes.isEmpty()) reporter.report(subsafes.get(0).start, "format.errors.nvr535.c2");
    }

    private boolean accounting() {
        for (Tag t : all) {
            if ("22F".equals(t.getName()) && "STTY".equals(qualifier(t)) && "ACCT".equals(secondPart(t))) return true;
        }
        return false;
    }

    /** 535 C3 and C10 of one B1. */
    private void checkFinancialInstrument(Seq fin) {
        if (accounting()) requirePrices(fin);
        List<Integer> aggr = indexes(fin, "93B", "AGGR");
        if (aggr.size() >= 2 && lacksFamtAndAmor(aggr, true)) reporter.report(aggr.get(1), "format.errors.nvr535.c10");
    }

    private void requirePrices(Seq fin) {
        List<Seq> balances = fin.children("SUBBAL");
        if (balances.isEmpty()) {
            requirePriceAndValue(fin);
        } else {
            for (Seq bal : balances) requirePriceAndValue(bal);
        }
    }

    private void requirePriceAndValue(Seq s) {
        if (!has(s, "90", null)) reporter.report(s.start, "format.errors.nvr535.c3", "90a");
        if (!has(s, "19A", "HOLD")) reporter.report(s.start, "format.errors.nvr535.c3", "19A::HOLD");
    }

    /**
     * Whether the tags are not exactly two, one with the type FAMT and one with AMOR. With {@code skipScheme}
     * a tag that has a data source scheme counts as neither.
     */
    private boolean lacksFamtAndAmor(List<Integer> indexes, boolean skipScheme) {
        if (indexes.size() != 2) return true;
        List<String> types = new ArrayList<>();
        for (int i : indexes) types.add(skipScheme && !scheme(all.get(i)).isEmpty() ? "" : secondPart(all.get(i)));
        return !types.contains("FAMT") || !types.contains("AMOR");
    }

    /** 535 C7, C8, C9 and C12 of the sub-balances of one sequence B. */
    private void checkBalances(Seq b) {
        boolean placeInB = has(b, "94", null);
        for (Seq fin : b.children("FIN")) {
            for (Seq bal : fin.children("SUBBAL")) checkBalance(bal, placeInB);
        }
    }

    private void checkBalance(Seq bal, boolean placeInB) {
        boolean aggr = has(bal, "93", "AGGR");
        boolean safe = has(bal, "94", "SAFE");
        if (placeInB) {
            for (int i : indexes(bal, "93", "AGGR")) reporter.report(i, "format.errors.nvr535.c7", "93a::AGGR");
            for (int i : indexes(bal, "94", "SAFE")) reporter.report(i, "format.errors.nvr535.c7", "94a::SAFE");
        }
        if (aggr && !safe) reporter.report(indexes(bal, "93", "AGGR").get(0), "format.errors.nvr535.c8");
        if (!aggr) checkAvailability(bal);
        checkRepeated(bal, "PLED", "94");
        checkRepeated(bal, "SAFE", "94");
    }

    /** C9: availability needs an aggregate balance in the same sub-balance. */
    private void checkAvailability(Seq bal) {
        List<Integer> at = indexes(bal, "93", "AVAI");
        if (at.isEmpty()) at = indexes(bal, "93", "NAVL");
        if (!at.isEmpty()) reporter.report(at.get(0), "format.errors.nvr535.c9");
    }

    /** Exactly one of the linkages has {@code :20C::qualifier}, none of the others. */
    private void checkOneReference(List<Seq> links, String qualifier, String missingKey, String otherKey, int fallback) {
        int found = 0;
        for (Seq link : links) {
            if (has(link, "20C", qualifier)) {
                found++;
                if (found > 1) reporter.report(link.start, otherKey, qualifier);
            }
        }
        if (found == 0) reporter.report(links.isEmpty() ? fallback : links.get(0).start, missingKey, qualifier);
    }

    private void checkTransaction(Seq tran) {
        // C10
        List<Seq> links = tran.children(LINK);
        checkOneReference(links, "RELA", "format.errors.nvr.c10.count", "format.errors.nvr.c10.other", tran.start);
        for (Seq det : tran.children(TRANSDET)) checkTransactionDetail(det);
    }

    private void checkTransactionDetail(Seq det) {
        // C2
        if ("APMT".equals(code(det, "22H", "PAYM")) && !has(det, "19", "PSTA")) {
            reporter.report(det.start, "format.errors.nvr.c2");
        }
        // C9
        checkPostingQuantity(det, "format.errors.nvr.c9");
        // C12
        checkRepeated(det, "CLEA", "94");
        checkRepeated(det, "SAFE", "94");
        checkRepeated(det, "TRAD", "94");
        checkParties(det);
    }

    /** C9: {@code :36B::PSTA} at most twice, then once FAMT and once AMOR. */
    private void checkPostingQuantity(Seq det, String key) {
        List<Integer> psta = indexes(det, "36B", "PSTA");
        if (psta.size() >= 2 && lacksFamtAndAmor(psta, false)) reporter.report(psta.get(1), key);
    }

    /** The qualifier of a party field (95a) at that tag index if it is one of {@code allowed}, else null. */
    private String partyQualifier(int index, List<String> allowed) {
        Tag tag = all.get(index);
        if (!tag.getName().startsWith("95")) return null;
        String q = qualifier(tag);
        return allowed.contains(q) ? q : null;
    }

    /** C3, C4 and C6 over the settlement parties of one transaction detail. */
    private void checkParties(Seq det) {
        List<Seq> parties = det.children(SETPRTY);
        List<String> present = new ArrayList<>();
        for (Seq p : parties) checkParty(p, present);
        for (String[] chain : CHAINS) {
            if (present.contains(chain[0]) && !present.contains(chain[1])) reportChain(parties, chain);
        }
    }

    /** C3 (no qualifier twice) and C6 (no account with the place of settlement) of one settlement party. */
    private void checkParty(Seq p, List<String> present) {
        boolean pset = false;
        for (int i : p.tags) {
            String q = partyQualifier(i, PARTIES);
            if (q == null) continue;
            if (present.contains(q)) reporter.report(i, "format.errors.nvr.c3", q);
            present.add(q);
            pset |= "PSET".equals(q);
        }
        if (!pset) return;
        for (int i : p.tags) {
            if (all.get(i).getName().startsWith("97")) reporter.report(i, "format.errors.nvr.c6");
        }
    }

    /** C4: the party {@code chain[0]} is there without {@code chain[1]}. */
    private void reportChain(List<Seq> parties, String[] chain) {
        for (Seq p : parties) {
            for (int i : p.tags) {
                if (all.get(i).getName().startsWith("95") && chain[0].equals(qualifier(all.get(i)))) {
                    reporter.report(i, "format.errors.nvr.c4", chain[0], chain[1]);
                }
            }
        }
    }

    /** C11: {@code :95L::ALTE} needs {@code :95a::ACOW} in the same sequence. */
    private void checkAlternateId(Seq s, String letter) {
        List<Integer> alte = indexes(s, "95", "ALTE");
        if (!alte.isEmpty() && !has(s, "95", "ACOW")) reporter.report(alte.get(0), "format.errors.nvr.c11", letter);
    }

    /** C12: a field {@code :tag a::qualifier} at most twice; when twice, exactly one with format option L. */
    private void checkRepeated(Seq s, String qualifier, String tagNumber) {
        List<Integer> found = indexes(s, tagNumber, qualifier);
        if (found.size() < 2) return;
        int withL = 0;
        for (int i : found) {
            if (all.get(i).getName().endsWith("L")) withL++;
        }
        if (found.size() > 2 || withL != 1) {
            // the colons are added singly: "a::" on its own would read as an IPv6 address
            reporter.report(found.get(1), "format.errors.nvr.c12", tagNumber + "a" + ':' + ':' + qualifier);
        }
    }

    // ---- MT 537 ----

    /** Every subsequence named {@code name} below {@code s}, at any depth. */
    private static List<Seq> descendants(Seq s, String name) {
        List<Seq> found = new ArrayList<>();
        for (Seq c : s.children) {
            if (c.name.equals(name)) found.add(c);
            found.addAll(descendants(c, name));
        }
        return found;
    }

    /** The 25D of a status and the reasons (24B) it may be used with; only the reasons of the table are checked. */
    private static final String[][] STATUS_B = {
            {"CAND", "IPRC//CAND"}, {"CANP", "IPRC//CANP"}, {"CGEN", "IPRC//CGEN"}, {"PACK", "IPRC//PACK"},
            {"NMAT", "MTCH//NMAT", "INMH//NMAT"}, {"PEND", "SETT//PEND"}, {"PENF", "SETT//PENF"},
            {"REPR", "IPRC//REPR"}, {"PPRC", "IPRC//PPRC"}};
    private static final String[][] STATUS_D = {{"NMAT", "MTCH//NMAT"}, {"PENF", "SETT//PEND", "SETT//PENF"}};

    private void checkPenaltyStatement(Seq root) {
        Seq a = first(root.children("GENL"));
        if (a == null) return;
        boolean activity = "Y".equals(code(a, "17B", "ACTI"));
        String type = code(a, "22H", "STST");
        checkSections537(root, a, activity, type);   // C1
        checkCancellation(a);                       // C6
        checkAlternateId(a, "A");                   // C11
        checkPenaltyDates(root, a, activity, type); // C16, C17, C18
        for (Seq stat : root.children("STAT")) checkStatus537(stat);
        for (Seq trans : root.children("TRANS")) checkTransactions537(trans);
        for (Seq d : root.children("PENA")) checkPenalty(d);
    }

    /** C1: the sequences STAT, TRANS and PENA are there when the statement type and activity call for them. */
    private void checkSections537(Seq root, Seq a, boolean activity, String type) {
        String[][] wanted = {{"STAT", "STAT"}, {"TRANS", "TRAN"}, {"PENA", "PENA"}};
        for (String[] w : wanted) {
            List<Seq> found = root.children(w[0]);
            boolean mandatory = activity && w[1].equals(type);
            if (!found.isEmpty() && !mandatory) reporter.report(found.get(0).start, "format.errors.nvr537.c1.no", w[0]);
            else if (found.isEmpty() && mandatory) reporter.report(a.start, "format.errors.nvr537.c1.must", w[0]);
        }
    }

    /** C16, C17 and C18. */
    private void checkPenaltyDates(Seq root, Seq a, boolean activity, String type) {
        boolean pena = "PENA".equals(type);
        if ("PENA".equals(trimmedValue(a)) && !pena) reporter.report(a.start, "format.errors.nvr537.c16");
        if (pena && "MNTH".equals(code(a, "22F", "SFRE")) && activity) {
            for (Seq d : root.children("PENA")) checkMonthlyPenalty(d);
        }
    }

    private void checkMonthlyPenalty(Seq d) {
        if (!has(d, "69", "STAT")) reporter.report(d.start, "format.errors.nvr537.c17");
        for (Seq cur : d.children(PENACUR)) {
            if (!has(cur, "98", "PAYD")) reporter.report(cur.start, "format.errors.nvr537.c18");
        }
    }

    /** C8 and C10 of a status sequence and its transactions. */
    private void checkStatus537(Seq stat) {
        checkReasons(stat, STATUS_B);   // C8
        for (Seq tran : stat.children("TRAN")) {
            checkOneReference(tran.children(LINK), "RELA",
                    "format.errors.nvr.c10.count", "format.errors.nvr.c10.other", tran.start);   // C10
            for (Seq det : tran.children(TRANSDET)) checkDetails537(det, "format.errors.nvr.c9");
        }
    }

    private void checkTransactions537(Seq trans) {
        checkOneReference(trans.children(LINK), "RELA",
                "format.errors.nvr537.c10c.count", "format.errors.nvr537.c10c.other", trans.start);
        for (Seq det : trans.children(TRANSDET)) checkDetails537(det, "format.errors.nvr537.c9c");
        for (Seq status : trans.children("STAT")) checkReasons(status, STATUS_B);
    }

    private void checkPenalty(Seq d) {
        checkPenaltyAlternateId(d, "95P::ASDP", "ASDP", "ALTE");
        for (Seq cur : d.children(PENACUR)) {
            for (Seq count : cur.children("PENACOUNT")) checkPenaltyCount(count);
        }
    }

    private void checkPenaltyCount(Seq count) {
        checkPenaltyAlternateId(count, "95a::ASDP", "ASDP", "ALTE");
        checkPenaltyAlternateId(count, "95a::REPA", "REPA", "ALRP");
        if (!has(count, "95", "ASDP") && !has(count, "95", "REPA")) {
            reporter.report(count.start, "format.errors.nvr537.c14");
        }
        for (Seq det : count.children("PENDET")) checkPenaltyDetails(det);
    }

    /** C2, C3, C4, C5, C7, C9 and C12 of one transaction detail (B2b or C2). */
    private void checkDetails537(Seq det, String quantityKey) {
        checkPayment(det);
        checkPostingQuantity(det, quantityKey);
        checkRepeated(det, "CLEA", "94");
        checkRepeated(det, "SAFE", "94");
        checkRepeated(det, "TRAD", "94");
        checkParties(det);
        checkAgent(det);
    }

    /** The agent that must be among the settlement parties: the receiving agent for a delivery and the other way round. */
    private void checkAgent(Seq det) {
        List<Seq> parties = det.children(SETPRTY);
        String agent = expectedAgent(code(det, "22H", "REDE"));
        if (agent != null && !parties.isEmpty() && !anyHas(parties, "95", agent)) {
            reporter.report(det.start, "format.errors.nvr537.c4", agent);
        }
    }

    private static String expectedAgent(String rede) {
        if ("DELI".equals(rede)) return "REAG";
        return "RECE".equals(rede) ? "DEAG" : null;
    }

    /** C2: against payment needs a posting amount. */
    private void checkPayment(Seq s) {
        if ("APMT".equals(code(s, "22H", "PAYM")) && !has(s, "19", "PSTA")) reporter.report(s.start, "format.errors.nvr.c2");
    }

    /** C8: the 24B of each reason must fit a 25D of the status around it, unless that 25D has a data source scheme. */
    private void checkReasons(Seq status, String[][] table) {
        List<Integer> d25 = indexes(status, "25D", null);
        if (anyScheme(d25)) return;
        for (Seq reason : status.children("REAS")) {
            for (int i : indexes(reason, "24B", null)) checkReasonCode(i, d25, table);
        }
    }

    private boolean anyScheme(List<Integer> indexes) {
        for (int i : indexes) {
            if (!scheme(all.get(i)).isEmpty()) return true;
        }
        return false;
    }

    private void checkReasonCode(int index, List<Integer> d25, String[][] table) {
        String reasonCode = secondPart(all.get(index));
        for (String[] row : table) {
            if (row[0].equals(reasonCode) && !fitsStatus(row, d25)) {
                reporter.report(index, "format.errors.nvr537.c8", reasonCode);
            }
        }
    }

    /** Whether one of the 25D matches a status of the table row (the codes after the reason). */
    private boolean fitsStatus(String[] row, List<Integer> d25) {
        for (int d : d25) {
            String pair = qualifier(all.get(d)) + "//" + secondPart(all.get(d));
            for (int k = 1; k < row.length; k++) {
                if (row[k].equals(pair)) return true;
            }
        }
        return false;
    }

    /** C11 in D: {@code :95L::ALTE} needs the 95a of its pair in the same occurrence. */
    private void checkPenaltyAlternateId(Seq s, String label, String needed, String alternate) {
        List<Integer> alt = indexes(s, "95", alternate);
        if (!alt.isEmpty() && !has(s, "95", needed)) reporter.report(alt.get(0), "format.errors.nvr537.c11", alternate, label);
    }

    /** C13, C15, C2 and C8 of the penalty details. */
    private void checkPenaltyDetails(Seq det) {
        if ((has(det, "24B", null) || has(det, "70D", null)) && !has(det, "25D", null)) {
            reporter.report(det.start, "format.errors.nvr537.c15");
        }
        for (Seq rel : det.children("RELTRAN")) {
            for (Seq tran : rel.children("TRAN")) checkRelatedTransaction(tran);
        }
    }

    private void checkRelatedTransaction(Seq tran) {
        checkPayment(tran);
        if (has(tran, "95", null) && has(tran, "95", "ACOW") == has(tran, "95", "CACO")) {
            reporter.report(tran.start, "format.errors.nvr537.c13");
        }
        for (Seq status : tran.children("STAT")) checkReasons(status, STATUS_D);
    }

    // ---- MT 515 ----

    private static final List<String> PARTIES_D2 = Arrays.asList("ACCW", "BENM", "DEBT", "INTM", "PAYE");
    private static final List<String> PARTIES_E = Arrays.asList("EXCH", "MEOR", "MERE", "TRAG", "TRRE", "VEND");

    /**
     * The network validated rules of the MT 515 (Client Confirmation of Purchase or Sale): A {@code GENL}
     * (A1 {@code LINK}), B {@code ORDRDET}, C {@code CONFDET} (C2 {@code CONFPRTY}), D {@code SETDET}
     * (D1 {@code SETPRTY}, D2 {@code CSHPRTY}, D3 {@code AMT}) and E {@code OTHRPRTY}.
     */
    private void check515(Seq root) {
        List<Seq> confs = descendants(root, "CONFDET");
        List<Seq> setdets = descendants(root, "SETDET");
        List<Seq> others = descendants(root, "OTHRPRTY");
        Seq a = first(descendants(root, "GENL"));
        List<Seq> links = a == null ? new ArrayList<>() : a.children(LINK);
        List<Seq> amounts = new ArrayList<>();
        for (Seq d : setdets) amounts.addAll(descendants(d, "AMT"));

        checkExchangeRate(amounts);                  // C1
        checkSettlementAmount(confs, amounts);       // C2
        List<Integer> settlementAmounts = new ArrayList<>();
        for (Seq d3 : amounts) settlementAmounts.addAll(indexes(d3, "19A", "SETT"));
        if (a != null) checkCancellation(a);         // C3
        // C4, C5, C6
        for (Seq d : setdets) {
            checkParties(d);
            checkOnce(d.children(CSHPRTY), PARTIES_D2, new ArrayList<>());
        }
        checkOnce(others, PARTIES_E, new ArrayList<>());
        // C7, C8, C9, C10, C11, C12
        for (Seq c : confs) checkConfirmation(c, links, settlementAmounts);
        for (Seq b : descendants(root, "ORDRDET")) checkRepeated(b, "TRAD", "94");
        boolean vendor = anyHas(others, "95", "VEND");
        for (Seq d : setdets) checkSettlementDetails(d, vendor);
        for (Seq e : others) checkOtherParty(e);
    }

    /** C1: {@code :92B::EXCH} and {@code :19A::RESU} go together in each D3. */
    private void checkExchangeRate(List<Seq> amounts) {
        for (Seq d3 : amounts) {
            boolean exch = has(d3, "92B", "EXCH");
            boolean resu = has(d3, "19A", "RESU");
            if (exch && !resu) reporter.report(indexes(d3, "92B", "EXCH").get(0), "format.errors.nvr515.c1.must");
            else if (!exch && resu) reporter.report(indexes(d3, "19A", "RESU").get(0), "format.errors.nvr515.c1.no");
        }
    }

    /** C2: {@code :19A::SETT} in C excludes it in every D3. */
    private void checkSettlementAmount(List<Seq> confs, List<Seq> amounts) {
        if (!anyHas(confs, "19A", "SETT")) return;
        for (Seq d3 : amounts) {
            for (int i : indexes(d3, "19A", "SETT")) reporter.report(i, "format.errors.nvr515.c2");
        }
    }

    /** C7, C10, C11 and C12 of one C. */
    private void checkConfirmation(Seq c, List<Seq> links, List<Integer> settlementAmounts) {
        for (int i : indexes(c, "22H", "BUSE")) {
            if ("SWIT".equals(secondPart(all.get(i))) && !hasPreviousReference(links)) {
                reporter.report(i, "format.errors.nvr515.c7");
            }
        }
        checkBuySell(c, settlementAmounts);
        checkRepeated(c, "TRAD", "94");
        checkRepeated(c, "SAFE", "94");
        for (Seq p : c.children(CONFPRTY)) checkRepeated(p, "ALTE", "95");
    }

    /** C8 and C11 of one D. */
    private void checkSettlementDetails(Seq d, boolean vendor) {
        for (int i : indexes(d, "22F", "DBNM")) {
            if ("VEND".equals(secondPart(all.get(i))) && scheme(all.get(i)).isEmpty() && !vendor) {
                reporter.report(i, "format.errors.nvr515.c8");
            }
        }
        for (Seq p : d.children(SETPRTY)) checkRepeated(p, "ALTE", "95");
        for (Seq p : d.children(CSHPRTY)) checkRepeated(p, "ALTE", "95");
    }

    /** C9, C11 and C12 of one E. */
    private void checkOtherParty(Seq e) {
        for (String q : new String[] {"EXCH", "TRRE"}) {
            if (has(e, "95", q)) {
                for (int i : indexes(e, "97", null)) reporter.report(i, "format.errors.nvr515.c9", q);
            }
        }
        checkRepeated(e, "ALTE", "95");
        if (!hasAlternateL(e)) return;
        for (String q : new String[] {"MEOR", "MERE"}) {
            for (int i : indexes(e, "95", q)) reporter.report(i, "format.errors.nvr515.c12", q);
        }
    }

    private boolean hasAlternateL(Seq e) {
        boolean altL = false;
        for (int i : indexes(e, "95", "ALTE")) altL |= all.get(i).getName().endsWith("L");
        return altL;
    }

    private boolean hasPreviousReference(List<Seq> links) {
        for (Seq link : links) {
            if (has(link, "20C", "PREV")) return true;
        }
        return false;
    }

    /** C4 of the MT 515: none of the qualifiers appears more than once over all the sequences. */
    private void checkOnce(List<Seq> sequences, List<String> qualifiers, List<String> seen) {
        for (Seq s : sequences) {
            for (int i : s.tags) {
                String q = partyQualifier(i, qualifiers);
                if (q == null) continue;
                if (seen.contains(q)) reporter.report(i, "format.errors.nvr515.c4", q);
                seen.add(q);
            }
        }
    }

    /** C10: a repeated deal price, ordered quantity or settlement amount needs a buy/sell indicator FPOO, IPOO or IPPO. */
    private void checkBuySell(Seq c, List<Integer> settlementAmounts) {
        List<Integer> repeated = indexes(c, "90", "DEAL");
        String field = "90a::DEAL";
        if (repeated.size() < 2) {
            repeated = indexes(c, "36B", "ORDR");
            field = "36B::ORDR";
        }
        if (repeated.size() < 2) {
            repeated = settlementAmounts;
            field = "19A::SETT";
        }
        if (repeated.size() < 2) return;
        boolean ok = false;
        for (int i : indexes(c, "22H", "BUSE")) {
            String code = secondPart(all.get(i));
            ok |= "FPOO".equals(code) || "IPOO".equals(code) || "IPPO".equals(code);
        }
        if (!ok) reporter.report(repeated.get(1), "format.errors.nvr515.c10", field);
    }

    // ---- reading tags ----

    private static String value(Tag tag) {
        return tag.getValue() == null ? "" : tag.getValue().trim();
    }

    /** The value of the sequence's {@code :23G:} (first line, before an optional sub-function). */
    private String trimmedValue(Seq a) {
        for (int i : a.tags) {
            Tag tag = all.get(i);
            if ("23G".equals(tag.getName())) return value(tag).split("[\\r\\n/]", 2)[0];
        }
        return "";
    }

    /** The data source scheme of {@code :QUAL/SCHEME/CODE}, or {@code ""}. */
    private static String scheme(Tag tag) {
        String v = value(tag).split("\\r?\\n", 2)[0];
        int first = v.indexOf('/', 1);
        int second = first < 0 ? -1 : v.indexOf('/', first + 1);
        return second < 0 ? "" : v.substring(first + 1, second).trim();
    }

    private static String qualifier(Tag tag) {
        Matcher m = QUALIFIER.matcher(value(tag));
        return m.find() ? m.group(1) : "";
    }

    /** The code of {@code :QUAL//CODE} (the text after the second slash, to the end of the line). */
    private static String secondPart(Tag tag) {
        String v = value(tag).split("\\r?\\n", 2)[0];
        int first = v.indexOf('/', 1);
        int second = first < 0 ? -1 : v.indexOf('/', first + 1);
        if (second < 0) return "";
        String rest = v.substring(second + 1);
        int slash = rest.indexOf('/');
        return (slash < 0 ? rest : rest.substring(0, slash)).trim();
    }

    /** Indexes of the tags of {@code s} (not its subsequences) with that number (a letter option matches) and qualifier. */
    private List<Integer> indexes(Seq s, String number, String qualifier) {
        List<Integer> found = new ArrayList<>();
        for (int i : s.tags) {
            Tag tag = all.get(i);
            String name = tag.getName();
            boolean sameNumber = name.equals(number) || name.length() == number.length() + 1 && name.startsWith(number)
                    && number.length() == 2;
            if (!sameNumber) continue;
            if (qualifier == null || qualifier.equals(qualifier(tag))) found.add(i);
        }
        return found;
    }

    private boolean has(Seq s, String number, String qualifier) {
        return !indexes(s, number, qualifier).isEmpty();
    }

    /** The code of the first {@code :tag::QUAL//CODE} of the sequence, or {@code ""}. */
    private String code(Seq s, String number, String qualifier) {
        List<Integer> found = indexes(s, number, qualifier);
        return found.isEmpty() ? "" : secondPart(all.get(found.get(0)));
    }
}
