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

import com.prowidesoftware.swift.model.Tag;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Derives the block 4 of an MT 515 (Client Confirmation of Purchase or Sale) from a settlement
 * confirmation MT 544, 545, 546 or 547 (Standards MT November 2026, category 5 volume 3).
 *
 * <p>The four confirmations share one structure: trade details, the financial instrument and
 * account, and the settlement details with the settlement chain and the amounts. The side of the
 * trade follows from the message type: MT 544 and MT 545 confirm a receipt (the account owner
 * bought), MT 546 and MT 547 a delivery (the account owner sold). MT 544 and MT 546 are free of
 * payment, MT 545 and MT 547 against payment.
 *
 * <p>The MT 515 is a trade confirmation, the MT 54x a settlement confirmation, so the result is a
 * derivation: what an MT 515 requires but the source does not carry is reported in
 * {@link Result#warnings()}.
 */
public final class Mt54xToMt515 {

    private static final Pattern QUALIFIED = Pattern.compile("^:([A-Z0-9]{4})/([A-Z0-9]{0,8})/(.*)$", Pattern.DOTALL);

    /** 20a qualifiers of a linkage that the MT 515 knows. */
    private static final Set<String> LINK_QUALIFIERS = new HashSet<>(Arrays.asList(
        "RELA", "PREV", "MAST", "BASK", "INDX", "LIST", "PROG", "TRRF", "COMM", "COLR", "ISSU", "BMRB", "ALMR"));

    /** 17B qualifiers of the amounts of an MT 515. */
    private static final Set<String> FLAG_QUALIFIERS = new HashSet<>(Arrays.asList("ACRU", "EXEC", "STAM"));

    /** 36B qualifiers of the settled quantity, in order of preference. */
    private static final List<String> QUANTITIES = Collections.unmodifiableList(Arrays.asList("ESTT", "PSTT", "RSTT"));

    private static final String TRADDET = "TRADDET";

    private Mt54xToMt515() {}

    /** The MT 515 block 4 text together with everything that was only derived or is missing. */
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

    /** Whether the message type, for example {@code MT545}, is converted by this class. */
    public static boolean supports(String mt) {
        return mt != null && mt.matches("MT54[4-7]");
    }

    /** One LINK subsequence of the source. */
    private static final class Link {
        String number;      // 13A::LINK
        String reference;   // 20C or 20U line with a qualifier of the MT 515
    }

    /** One SETPRTY subsequence of the source. */
    private static final class Party {
        String role;
        String bic;
        String safekeeping;
    }

    /** One AMT subsequence of the source. */
    private static final class Amount {
        final List<String> flags = new ArrayList<>();
        String line;
        String qualifier;
        String valueDate;
    }

    /**
     * Converts the tags of an MT 544, 545, 546 or 547 block 4.
     *
     * @param mt the message type, for example {@code MT545}
     * @throws IllegalArgumentException for another message type
     */
    public static Result convert(List<Tag> tags, String mt) {
        if (!supports(mt)) throw new IllegalArgumentException("not an MT 544 to MT 547: " + mt);
        Converter c = new Converter("MT544".equals(mt) || "MT545".equals(mt), "MT545".equals(mt) || "MT547".equals(mt));
        for (Tag tag : tags) c.accept(tag);
        return c.finish();
    }

    /** The state of one conversion: what was read from the source and the position in its block 4. */
    private static final class Converter {
        final boolean receive;
        final boolean againstPayment;
        final List<String> warnings = new ArrayList<>();
        final List<String> path = new ArrayList<>();
        final Map<String, String> quantities = new LinkedHashMap<>();
        final Map<String, String> dates = new LinkedHashMap<>();
        final List<Link> links = new ArrayList<>();
        final List<Party> parties = new ArrayList<>();
        final List<Amount> amounts = new ArrayList<>();
        String seme;
        String function = "NEWM";
        String settlementType;
        String redeSide;
        String payment;
        String dealPrice;
        String daac;
        String place;
        String instrument;
        String accountOwner;
        String safekeeping;
        Link link;
        Party party;
        Amount amount;

        Converter(boolean receive, boolean againstPayment) {
            this.receive = receive;
            this.againstPayment = againstPayment;
        }

        void accept(Tag tag) {
            String name = tag.getName();
            String value = tag.getValue() == null ? "" : tag.getValue();
            if ("16R".equals(name)) startSequence(value.trim());
            else if ("16S".equals(name)) endSequence(value.trim());
            else field(name, value);
        }

        private void startSequence(String seq) {
            path.add(seq);
            switch (seq) {
                case "LINK": link = new Link(); break;
                case "SETPRTY": party = new Party(); break;
                case "AMT": amount = new Amount(); break;
                default: break;
            }
        }

        private void endSequence(String seq) {
            switch (seq) {
                case "LINK":
                    if (link != null && link.reference != null) links.add(link);
                    link = null;
                    break;
                case "SETPRTY":
                    if (party != null && party.bic != null) parties.add(party);
                    party = null;
                    break;
                case "AMT":
                    if (amount != null && amount.line != null) amounts.add(amount);
                    amount = null;
                    break;
                default: break;
            }
            if (!path.isEmpty()) path.remove(path.size() - 1);
        }

        private void field(String name, String value) {
            String where = path.isEmpty() ? "" : path.get(path.size() - 1);
            Matcher m = QUALIFIED.matcher(value);
            boolean qualified = m.matches();
            String qual = qualified ? m.group(1) : "";
            String rest = (qualified ? m.group(3) : value).trim();
            switch (name) {
                case "20C":
                case "20U": reference(name, where, qual, rest); break;
                case "13A": linkNumber(name, qual, rest); break;
                case "23G": function = rest.split("/")[0]; break;
                case "22F": settlementType(where, qual, rest); break;
                case "22H": indicator(qual, rest); break;
                case "98A":
                case "98B":
                case "98C":
                case "98E": date(name, where, qual, rest); break;
                case "90A":
                case "90B":
                case "99A":
                case "94B": tradeDetail(name, where, qual, rest); break;
                case "35B": financialInstrument(where, value); break;
                case "36B": quantity(name, where, qual, rest); break;
                case "95P": partyBic(where, qual, rest); break;
                case "97A": account(where, qual, rest); break;
                case "17B": amountFlag(name, qual, rest); break;
                case "19A": amountLine(name, qual, rest); break;
                default: break;
            }
        }

        private void linkNumber(String name, String qual, String rest) {
            if (link != null && "LINK".equals(qual)) link.number = line(name, qual, rest);
        }

        private void settlementType(String where, String qual, String rest) {
            if ("SETDET".equals(where) && "SETR".equals(qual)) settlementType = rest;
        }

        /** 90a::DEAL, 99A::DAAC and 94B::TRAD of the trade details. */
        private void tradeDetail(String name, String where, String qual, String rest) {
            if (!TRADDET.equals(where)) return;
            if ("DEAL".equals(qual)) dealPrice = line(name, qual, rest);
            else if ("DAAC".equals(qual)) daac = line(name, qual, rest);
            else if ("TRAD".equals(qual) && "94B".equals(name)) place = line(name, qual, rest);
        }

        private void financialInstrument(String where, String value) {
            if (TRADDET.equals(where)) instrument = value;
        }

        private void quantity(String name, String where, String qual, String rest) {
            if ("FIAC".equals(where) && QUANTITIES.contains(qual)) quantities.put(qual, line(name, "CONF", rest));
        }

        private void amountFlag(String name, String qual, String rest) {
            if (amount != null && FLAG_QUALIFIERS.contains(qual)) amount.flags.add(line(name, qual, rest));
        }

        private void amountLine(String name, String qual, String rest) {
            if (amount == null || !isAmountQualifier(qual)) return;
            amount.qualifier = qual;
            amount.line = line(name, qual, rest);
        }

        private void reference(String name, String where, String qual, String rest) {
            if ("GENL".equals(where) && "SEME".equals(qual)) seme = rest;
            else if (link != null && LINK_QUALIFIERS.contains(qual)) link.reference = line(name, qual, rest);
        }

        private void indicator(String qual, String rest) {
            if ("REDE".equals(qual)) redeSide = rest;
            else if ("PAYM".equals(qual)) payment = rest;
        }

        private void date(String name, String where, String qual, String rest) {
            boolean tradeDate = TRADDET.equals(where) && ("TRAD".equals(qual) || "SETT".equals(qual) || "ESET".equals(qual));
            if (tradeDate) dates.put(qual, line(name, "ESET".equals(qual) ? "SETT" : qual, rest));
            else if ("AMT".equals(where) && amount != null && "VALU".equals(qual) && !"98B".equals(name))
                amount.valueDate = line(name, qual, rest);
        }

        private void partyBic(String where, String qual, String rest) {
            if ("FIAC".equals(where) && "ACOW".equals(qual)) {
                accountOwner = rest;
            } else if (party != null) {
                party.role = qual;
                party.bic = rest;
            }
        }

        private void account(String where, String qual, String rest) {
            if (!"SAFE".equals(qual)) return;
            if ("FIAC".equals(where)) safekeeping = rest;
            else if (party != null) party.safekeeping = rest;
        }

        Result finish() {
            StringBuilder b = new StringBuilder();
            genl(b);
            confdet(b);
            setdet(b);
            return new Result(b.toString(), warnings);
        }

        private void genl(StringBuilder b) {
            b.append(":16R:GENL\n");
            if (seme != null) b.append(line("20C", "SEME", seme)).append('\n');
            else warnings.add("20C::SEME missing in the source");
            if ("CANC".equals(function)) {
                b.append(":23G:CANC\n");
            } else {
                if (!"NEWM".equals(function))
                    warnings.add("23G function " + function + " has no counterpart in the MT 515, NEWM written");
                b.append(":23G:NEWM\n");
            }
            // 22F::TRTR is mandatory in the MT 515; a settlement confirmation says nothing about the trade type.
            b.append(":22F::TRTR//TRAD\n");
            if (links.isEmpty()) b.append(":16R:LINK\n:20C::RELA//NONREF\n:16S:LINK\n");
            for (Link l : links) {
                b.append(":16R:LINK\n");
                if (l.number != null) b.append(l.number).append('\n');
                b.append(l.reference).append("\n:16S:LINK\n");
            }
            b.append(":16S:GENL\n");
        }

        private void confdet(StringBuilder b) {
            b.append(":16R:CONFDET\n");
            requireLine(b, dates.get("TRAD"), "98a::TRAD (trade date)");
            // The contractual settlement date is preferred; the effective one is the fallback.
            requireLine(b, dates.get("SETT"), "98a::SETT (settlement date)");
            requireLine(b, dealPrice, "90a::DEAL (deal price)");
            if (daac != null) b.append(daac).append('\n');
            if (place != null) b.append(place).append('\n');
            b.append(":22H::BUSE//").append(side()).append('\n');
            String defaultPayment = againstPayment ? "APMT" : "FREE";
            b.append(":22H::PAYM//").append(payment != null ? payment : defaultPayment).append('\n');
            confirmationParties(b);
            requireLine(b, quantity(), "36B quantity");
            requireLine(b, instrument == null ? null : ":35B:" + instrument.trim(), "35B");
            b.append(":16S:CONFDET\n");
        }

        private void requireLine(StringBuilder b, String text, String what) {
            if (text != null) b.append(text).append('\n');
            else warnings.add(what + " missing in the source, required in the MT 515");
        }

        private String side() {
            boolean buyer = redeSide != null ? !"DELI".equals(redeSide) : receive;
            return buyer ? "BUYI" : "SELL";
        }

        private String quantity() {
            for (String q : QUANTITIES) {
                if (quantities.containsKey(q)) return quantities.get(q);
            }
            return null;
        }

        private void confirmationParties(StringBuilder b) {
            for (String role : new String[] {"SELL", "BUYR"}) {
                for (Party p : parties) {
                    if (role.equals(p.role)) b.append(":16R:CONFPRTY\n:95P::").append(role).append("//").append(p.bic).append("\n:16S:CONFPRTY\n");
                }
            }
            if (accountOwner == null) {
                warnings.add("95a::ACOW (account owner) missing in the source: the MT 515 requires the underlying fund or client (95a::INVE)");
                return;
            }
            b.append(":16R:CONFPRTY\n:95P::INVE//").append(accountOwner).append('\n');
            if (safekeeping != null) b.append(":97A::SAFE//").append(safekeeping).append('\n');
            b.append(":16S:CONFPRTY\n");
        }

        private void setdet(StringBuilder b) {
            b.append(":16R:SETDET\n");
            if (settlementType != null) b.append(":22F::SETR//").append(settlementType).append('\n');
            else warnings.add("22F::SETR missing in the source, required in the MT 515");
            for (Party p : parties) {
                if ("PSET".equals(p.role)) b.append(":16R:SETPRTY\n:95P::PSET//").append(p.bic).append("\n:16S:SETPRTY\n");
            }
            chain(b, parties, Mt515ToSetr027.DELIVERERS);
            chain(b, parties, Mt515ToSetr027.RECEIVERS);
            boolean hasSettlement = false;
            for (Amount a : amounts) {
                hasSettlement |= "SETT".equals(a.qualifier);
                b.append(":16R:AMT\n");
                for (String f : a.flags) b.append(f).append('\n');
                b.append(a.line).append('\n');
                if (a.valueDate != null) b.append(a.valueDate).append('\n');
                b.append(":16S:AMT\n");
            }
            if (againstPayment && !hasSettlement) warnings.add("19A::SETT (settlement amount) missing in the source");
            b.append(":16S:SETDET\n");
        }

        /** The 19A qualifiers of the MT 515: ACRU, DEAL, SETT and the other amounts. */
        private static boolean isAmountQualifier(String qual) {
            if ("ACRU".equals(qual) || "DEAL".equals(qual) || "SETT".equals(qual)) return true;
            for (Mt515ToSetr027.AmountField f : Mt515ToSetr027.OTHER_AMOUNTS) if (f.qualifier.equals(qual)) return true;
            return false;
        }

        /** The settlement parties of one chain, from the agent outwards; SELL and BUYR belong to both messages. */
        private static void chain(StringBuilder b, List<Party> parties, List<String> roles) {
            for (String role : roles) {
                for (Party p : parties) {
                    if (!role.equals(p.role)) continue;
                    b.append(":16R:SETPRTY\n:95P::").append(role).append("//").append(p.bic).append('\n');
                    if (p.safekeeping != null) b.append(":97A::SAFE//").append(p.safekeeping).append('\n');
                    b.append(":16S:SETPRTY\n");
                }
            }
        }

        /** {@code :98A::TRAD//20031120} for the field name, qualifier and value. */
        private static String line(String name, String qual, String value) {
            return ":" + name + "::" + qual + "//" + value;
        }
    }
}
