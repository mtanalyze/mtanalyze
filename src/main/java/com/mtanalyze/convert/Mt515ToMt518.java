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
package com.mtanalyze.convert;

import com.prowidesoftware.swift.model.SwiftMessage;
import com.prowidesoftware.swift.model.Tag;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Derives the block 4 of an MT 518 (Market-Side Securities Trade Confirmation) from an MT 515
 * (Client Confirmation of Purchase or Sale) or an MT 544 to MT 547, following the Standards MT November 2026
 * specifications of both messages.
 *
 * <p>The two messages describe the same trade and are built alike, so most fields are carried over
 * unchanged. The differences follow the MT 518 specification: the settlement amount moves from
 * the amounts subsequence into the confirmation details (rule C2), a message without linkage has
 * no {@code RELA//NONREF} placeholder, and amounts and flags the MT 518 does not know are left out.
 * What the MT 518 requires but the MT 515 does not carry is reported in {@link Result#warnings()}.
 */
public final class Mt515ToMt518 {

    private static final Pattern QUALIFIED = Pattern.compile("^:([A-Z0-9]{4})/([A-Z0-9]{0,8})/(.*)$", Pattern.DOTALL);

    /** 20a qualifiers of a linkage in the MT 518. */
    private static final Set<String> LINK_QUALIFIERS = new HashSet<>(Arrays.asList(
        "ALMR", "BASK", "COMM", "INDX", "ISSU", "MAST", "PREV", "RELA", "TRRF"));

    /** 19A qualifiers of the amounts subsequence of the MT 518 (the settlement amount is in the confirmation details). */
    private static final Set<String> AMOUNTS = new HashSet<>(Arrays.asList(
        "ACCA", "ACRU", "AKTI", "ANTO", "BAKL", "CBCH", "CHAR", "COUN", "CREB", "DSCA", "EQUL", "EXEC", "LADT",
        "LEVY", "LOCL", "LOTE", "LYDT", "MARG", "OCMT", "PRMA", "REFD", "RESU", "SHIP", "STAM", "SUBS", "TRAN",
        "TRAX", "WITH"));

    /** 17B qualifiers of the amounts subsequence of the MT 518. */
    private static final Set<String> FLAGS = new HashSet<>(Arrays.asList("ACRU", "EXEC", "STAM", "RSCH"));

    /** Party roles of the confirmation parties that both messages share. */
    private static final Set<String> CONFIRMATION_ROLES = new HashSet<>(Arrays.asList("BUYR", "SELL", "INVE"));

    private static final String CONFDET = "CONFDET";

    private Mt515ToMt518() {}

    /** The MT 518 block 4 text together with everything that is missing or only derived. */
    public static final class Result {
        private final String block4;
        private final List<String> warnings;

        Result(String block4, List<String> warnings) {
            this.block4 = block4;
            this.warnings = Collections.unmodifiableList(warnings);
        }

        public String block4()          { return block4; }
        public List<String> warnings()  { return warnings; }
    }

    private static final class Party {
        String role;
        String bic;
        String safekeeping;
        String capacity;
    }

    private static final class Amount {
        final List<String> flags = new ArrayList<>();
        String exchangeRate;
        String valueDate;
        String qualifier;
        String line;
    }

    private static final class Link {
        String number;
        String reference;
        boolean previous;
    }

    /**
     * Derives an MT 518 from an MT 544, 545, 546 or 547 settlement confirmation, by way of the MT 515
     * derived in {@link Mt54xToMt515}. Warnings of that first step are kept only where information is
     * lost (the function of the message); what the MT 518 requires is checked on the MT 515 that
     * results, which carries the side, the payment indicator and the trade type of the first step.
     *
     * @param mt the message type, for example {@code MT545}
     */
    public static Result convertSettlementConfirmation(List<Tag> tags, String mt) {
        Mt54xToMt515.Result mt515 = Mt54xToMt515.convert(tags, mt);
        String full = "{1:F01XXXXXXXXAXXX0000000000}{2:O5151200000101XXXXXXXXAXXX00000000000001011200N}{4:\n"
                + mt515.block4() + "-}";
        Result r;
        try {
            r = convert(SwiftMessage.parse(full).getBlock4().getTags());
        } catch (java.io.IOException e) {
            throw new IllegalArgumentException("derived MT 515 cannot be read: " + e.getMessage(), e);
        }
        List<String> w = new ArrayList<>();
        for (String s : mt515.warnings()) if (s.startsWith("23G")) w.add(s);
        w.addAll(r.warnings());
        return new Result(r.block4(), w);
    }

    /**
     * Converts the tags of an MT 515 block 4.
     *
     * @throws IllegalArgumentException if the tags contain no MT 515 confirmation details
     */
    public static Result convert(List<Tag> tags) {
        Converter c = new Converter();
        for (Tag tag : tags) c.accept(tag);
        return c.finish();
    }

    /** The state of one conversion: what was read from the MT 515 and the position in its block 4. */
    private static final class Converter {
        final List<String> warnings = new ArrayList<>();
        final List<String> path = new ArrayList<>();
        final List<String> dates = new ArrayList<>();
        final List<Link> links = new ArrayList<>();
        final List<Party> confirmationParties = new ArrayList<>();
        final List<Party> settlementParties = new ArrayList<>();
        final List<Amount> amounts = new ArrayList<>();
        String seme;
        String function = "NEWM";
        String prep;
        String trtr;
        String settlementType;
        String buse;
        String paym;
        String price;
        String daac;
        String place;
        String quantity;
        String instrument;
        String settlementAmount;
        boolean sawTradeDate;
        boolean sawDetails;
        Link link;
        Party party;
        Amount amount;

        void accept(Tag tag) {
            String name = tag.getName();
            String value = tag.getValue() == null ? "" : tag.getValue();
            if ("16R".equals(name)) startSequence(value.trim());
            else if ("16S".equals(name)) endSequence(value.trim());
            // Instrument attributes, partial fills and digital payment details repeat fields of the confirmation.
            else if (!isNested()) field(name, value);
        }

        private boolean isNested() {
            return path.contains("FIA") || path.contains("PAFILL") || path.contains("DIGPAYSETT");
        }

        private void startSequence(String seq) {
            path.add(seq);
            switch (seq) {
                case CONFDET: sawDetails = true; break;
                case "LINK": link = new Link(); break;
                case "CONFPRTY":
                case "SETPRTY": party = new Party(); break;
                case "AMT": amount = new Amount(); break;
                default: break;
            }
        }

        private void endSequence(String seq) {
            switch (seq) {
                case "LINK": endLink(); break;
                case "CONFPRTY": endConfirmationParty(); break;
                case "SETPRTY": endSettlementParty(); break;
                case "AMT": endAmount(); break;
                default: break;
            }
            if (!path.isEmpty()) path.remove(path.size() - 1);
        }

        private void endLink() {
            if (link != null && link.reference != null) links.add(link);
            link = null;
        }

        private void endConfirmationParty() {
            if (party != null && party.bic != null && CONFIRMATION_ROLES.contains(party.role)) confirmationParties.add(party);
            party = null;
        }

        private void endSettlementParty() {
            if (party != null && party.bic != null) settlementParties.add(party);
            party = null;
        }

        private void endAmount() {
            if (amount != null && "SETT".equals(amount.qualifier)) settlementAmount = amount.line;
            else if (amount != null && amount.line != null) amounts.add(amount);
            amount = null;
        }

        private void field(String name, String value) {
            Matcher m = QUALIFIED.matcher(value);
            boolean qualified = m.matches();
            String qual = qualified ? m.group(1) : "";
            String rest = (qualified ? m.group(3) : value).trim();
            String where = path.isEmpty() ? "" : path.get(path.size() - 1);
            String raw = ":" + name + ":" + value.trim();
            switch (name) {
                case "20C":
                case "20U": reference(where, qual, rest, raw); break;
                case "13A":
                case "13B": linkNumber(qual, raw); break;
                case "23G": function = value.trim(); break;
                case "98A":
                case "98B":
                case "98C":
                case "98E": date(name, where, qual, raw); break;
                case "22F": indicatorF(where, qual, raw); break;
                case "22H": indicatorH(qual, raw); break;
                case "90A":
                case "90B":
                case "99A":
                case "94B":
                case "36B":
                case "35B": tradeDetail(name, where, qual, raw); break;
                case "95P": partyBic(qual, rest); break;
                case "97A": safekeeping(qual, raw); break;
                case "17B": amountFlag(qual, raw); break;
                case "92B": exchangeRate(qual, raw); break;
                case "19A": amountLine(qual, raw); break;
                default: break;
            }
        }

        private void linkNumber(String qual, String raw) {
            if (link != null && "LINK".equals(qual)) link.number = raw;
        }

        /** 90a::DEAL, 99A::DAAC, 94B::TRAD, 36B::CONF and 35B of the confirmation details. */
        private void tradeDetail(String name, String where, String qual, String raw) {
            if (!CONFDET.equals(where)) return;
            if ("35B".equals(name)) instrument = raw;
            else if ("DEAL".equals(qual)) price = raw;
            else if ("DAAC".equals(qual)) daac = raw;
            else if ("TRAD".equals(qual) && "94B".equals(name)) place = raw;
            else if ("CONF".equals(qual)) quantity = raw;
        }

        private void partyBic(String qual, String rest) {
            if (party == null) return;
            party.role = qual;
            party.bic = rest;
        }

        private void safekeeping(String qual, String raw) {
            if (party != null && "SAFE".equals(qual)) party.safekeeping = raw;
        }

        private void amountFlag(String qual, String raw) {
            if (amount != null && FLAGS.contains(qual)) amount.flags.add(raw);
        }

        private void exchangeRate(String qual, String raw) {
            if (amount != null && "EXCH".equals(qual)) amount.exchangeRate = raw;
        }

        private void reference(String where, String qual, String rest, String raw) {
            if ("GENL".equals(where) && "SEME".equals(qual)) {
                seme = raw;
            } else if (link != null && LINK_QUALIFIERS.contains(qual) && !"NONREF".equals(rest)) {
                link.reference = raw;
                link.previous = "PREV".equals(qual);
            }
        }

        private void date(String name, String where, String qual, String raw) {
            if ("GENL".equals(where) && "PREP".equals(qual)) {
                prep = raw;
            } else if (CONFDET.equals(where) && ("TRAD".equals(qual) || "SETT".equals(qual))) {
                dates.add(raw);
                sawTradeDate |= "TRAD".equals(qual);
            } else if ("AMT".equals(where) && amount != null && "VALU".equals(qual) && !"98B".equals(name)) {
                amount.valueDate = raw;
            }
        }

        private void indicatorF(String where, String qual, String raw) {
            if ("GENL".equals(where) && "TRTR".equals(qual)) trtr = raw;
            else if ("SETDET".equals(where) && "SETR".equals(qual)) settlementType = raw;
            else if (party != null && "TRCA".equals(qual)) party.capacity = raw;
        }

        private void indicatorH(String qual, String raw) {
            if ("BUSE".equals(qual)) buse = raw;
            else if ("PAYM".equals(qual)) paym = raw;
        }

        private void amountLine(String qual, String raw) {
            if (amount == null) return;
            amount.qualifier = qual;
            if ("SETT".equals(qual) || AMOUNTS.contains(qual)) amount.line = raw;
        }

        Result finish() {
            if (!sawDetails) throw new IllegalArgumentException("no MT 515 confirmation details found");
            StringBuilder b = new StringBuilder();
            genl(b);
            confdet(b);
            setdet(b);
            return new Result(b.toString(), warnings);
        }

        private void genl(StringBuilder b) {
            b.append(":16R:GENL\n");
            if (seme != null) b.append(seme).append('\n');
            else warnings.add("20C::SEME missing in the source");
            b.append(":23G:").append(function).append('\n');
            if (prep != null) b.append(prep).append('\n');
            requireLine(b, trtr, "22F::TRTR");
            boolean previous = false;
            for (Link l : links) {
                b.append(":16R:LINK\n");
                if (l.number != null) b.append(l.number).append('\n');
                b.append(l.reference).append("\n:16S:LINK\n");
                previous |= l.previous;
            }
            if (function.startsWith("CANC") && !previous)
                warnings.add("A cancellation needs a linkage with 20C::PREV (rule C3 of the MT 518)");
            b.append(":16S:GENL\n");
        }

        private void requireLine(StringBuilder b, String text, String what) {
            if (text != null) b.append(text).append('\n');
            else warnings.add(what + " missing in the source, required in the MT 518");
        }

        private void confdet(StringBuilder b) {
            b.append(":16R:CONFDET\n");
            for (String d : dates) b.append(d).append('\n');
            if (!sawTradeDate) warnings.add("98a::TRAD (trade date) missing in the source, required in the MT 518");
            requireLine(b, price, "90a::DEAL (deal price)");
            if (daac != null) b.append(daac).append('\n');
            if (place != null) b.append(place).append('\n');
            if (settlementAmount != null) b.append(settlementAmount).append('\n');
            requireLine(b, buse, "22H::BUSE");
            requireLine(b, paym, "22H::PAYM");
            if (confirmationParties.isEmpty())
                warnings.add("No confirmation party (BUYR, SELL or INVE) in the source, required in the MT 518");
            for (Party p : confirmationParties) appendConfirmationParty(b, p);
            requireLine(b, quantity, "36B::CONF");
            requireLine(b, instrument, "35B");
            b.append(":16S:CONFDET\n");
        }

        private void appendConfirmationParty(StringBuilder b, Party p) {
            b.append(":16R:CONFPRTY\n:95P::").append(p.role).append("//").append(p.bic).append('\n');
            if (p.safekeeping != null) b.append(p.safekeeping).append('\n');
            if (p.capacity != null) b.append(p.capacity).append('\n');
            b.append(":16S:CONFPRTY\n");
        }

        private void setdet(StringBuilder b) {
            if (settlementType == null) return;
            b.append(":16R:SETDET\n").append(settlementType).append('\n');
            for (Party p : settlementParties) {
                b.append(":16R:SETPRTY\n:95P::").append(p.role).append("//").append(p.bic).append('\n');
                // rule C6: no account for the place of settlement
                if (p.safekeeping != null && !"PSET".equals(p.role)) b.append(p.safekeeping).append('\n');
                b.append(":16S:SETPRTY\n");
            }
            for (Amount a : amounts) appendAmount(b, a);
            b.append(":16S:SETDET\n");
        }

        private void appendAmount(StringBuilder b, Amount a) {
            b.append(":16R:AMT\n");
            for (String f : a.flags) b.append(f).append('\n');
            b.append(a.line).append('\n');
            if (a.valueDate != null) b.append(a.valueDate).append('\n');
            // rule C1: an exchange rate goes with the resulting amount, and only with it
            if (a.exchangeRate != null && "RESU".equals(a.qualifier)) b.append(a.exchangeRate).append('\n');
            b.append(":16S:AMT\n");
        }
    }
}
