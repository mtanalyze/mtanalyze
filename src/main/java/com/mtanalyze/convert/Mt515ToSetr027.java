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
import com.prowidesoftware.swift.model.mx.MxSetr02700105;
import com.prowidesoftware.swift.model.mx.dic.*;

import javax.xml.datatype.DatatypeFactory;
import javax.xml.datatype.XMLGregorianCalendar;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Maps the block 4 of an MT 515 (Client Confirmation of Purchase or Sale) to an ISO 20022
 * {@code setr.027.001.05} (SecuritiesTradeConfirmation).
 *
 * <p>The mapping follows the Standards MT November 2026 specification of the MT 515 and the
 * Standards MX message reference guide of setr.027.001.05. Everything that has no counterpart in
 * the target message, or that could not be converted, is reported in {@link Result#warnings()}
 * instead of being dropped silently.
 */
public final class Mt515ToSetr027 {

    /** Qualifier line {@code :QUAL/[DSS/]value}. */
    private static final Pattern QUALIFIED = Pattern.compile("^:([A-Z0-9]{4})/([A-Z0-9]{0,8})/(.*)$", Pattern.DOTALL);

    /** Settlement chain, from the delivering agent outwards (rule C5); position + 1 is the party number in setr.027. */
    static final List<String> DELIVERERS = Collections.unmodifiableList(Arrays.asList("DEAG", "SELL", "DECU", "DEI1", "DEI2"));
    /** Settlement chain, from the receiving agent outwards (rule C5). */
    static final List<String> RECEIVERS = Collections.unmodifiableList(Arrays.asList("REAG", "BUYR", "RECU", "REI1", "REI2"));

    /** 22F::TRTR codes whose name differs between MT and TradeType3Code: MT code to ISO 20022 code. */
    static final Map<String, String> TRADE_TYPES = codes("BASK", "BSKT", "PALL", "PRAL");

    /** 98B::SETT codes whose name differs between MT and SettlementDate5Code: MT code to ISO 20022 code. */
    static final Map<String, String> SETTLEMENT_DATES = codes(
        "NEDA", "NXTD", "TPL1", "TONE", "TPL2", "TTWO", "TPL3", "TTRE", "TPL4", "TFOR", "TPL5", "TFIV",
        "SEOP", "SELL", "WIDI", "WHID");

    private static Map<String, String> codes(String... pairs) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) m.put(pairs[i], pairs[i + 1]);
        return Collections.unmodifiableMap(m);
    }

    /** One MT 19A qualifier and the OtherAmounts16 element it maps to. */
    static final class AmountField {
        final String qualifier;
        final Function<OtherAmounts16, AmountAndDirection29> get;
        final BiConsumer<OtherAmounts16, AmountAndDirection29> set;

        AmountField(String qualifier, Function<OtherAmounts16, AmountAndDirection29> get,
                    BiConsumer<OtherAmounts16, AmountAndDirection29> set) {
            this.qualifier = qualifier;
            this.get = get;
            this.set = set;
        }
    }

    /**
     * 19A amounts other than DEAL, ACRU, SETT and RESU, which go to {@code OthrAmts}. The pairing
     * follows the names of the qualifiers in the MT 515 field 19A and of the elements in OtherAmounts16.
     */
    static final List<AmountField> OTHER_AMOUNTS = Collections.unmodifiableList(Arrays.asList(
        new AmountField("ACCA", OtherAmounts16::getAcrdCptlstnAmt,  OtherAmounts16::setAcrdCptlstnAmt),
        new AmountField("ANTO", OtherAmounts16::getNetGnLoss,       OtherAmounts16::setNetGnLoss),
        new AmountField("CHAR", OtherAmounts16::getChrgsFees,       OtherAmounts16::setChrgsFees),
        new AmountField("COAX", OtherAmounts16::getCsmptnTax,       OtherAmounts16::setCsmptnTax),
        new AmountField("COUN", OtherAmounts16::getCtryNtlFdrlTax,  OtherAmounts16::setCtryNtlFdrlTax),
        new AmountField("EXEC", OtherAmounts16::getExctgBrkrAmt,    OtherAmounts16::setExctgBrkrAmt),
        new AmountField("ISDI", OtherAmounts16::getIsseDscntAllwnc, OtherAmounts16::setIsseDscntAllwnc),
        new AmountField("LADT", OtherAmounts16::getLclTaxCtrySpcfc1, OtherAmounts16::setLclTaxCtrySpcfc1),
        new AmountField("LEVY", OtherAmounts16::getPmtLevyTax,      OtherAmounts16::setPmtLevyTax),
        new AmountField("LIDT", OtherAmounts16::getLclTaxCtrySpcfc2, OtherAmounts16::setLclTaxCtrySpcfc2),
        new AmountField("LOCL", OtherAmounts16::getLclTax,          OtherAmounts16::setLclTax),
        new AmountField("LOCO", OtherAmounts16::getLclBrkrComssn,   OtherAmounts16::setLclBrkrComssn),
        new AmountField("LOTE", OtherAmounts16::getLclTaxCtrySpcfc3, OtherAmounts16::setLclTaxCtrySpcfc3),
        new AmountField("LYDT", OtherAmounts16::getLclTaxCtrySpcfc4, OtherAmounts16::setLclTaxCtrySpcfc4),
        new AmountField("MACO", OtherAmounts16::getMtchgConfFee,    OtherAmounts16::setMtchgConfFee),
        new AmountField("MARG", OtherAmounts16::getMrgn,            OtherAmounts16::setMrgn),
        new AmountField("OCMT", OtherAmounts16::getOrgnlCcyAmt,     OtherAmounts16::setOrgnlCcyAmt),
        new AmountField("OTHR", OtherAmounts16::getOthr,            OtherAmounts16::setOthr),
        new AmountField("PRDF", OtherAmounts16::getDiffInPric,      OtherAmounts16::setDiffInPric),
        new AmountField("REGF", OtherAmounts16::getRgltryAmt,       OtherAmounts16::setRgltryAmt),
        new AmountField("REMU", OtherAmounts16::getRmnrtnAmt,       OtherAmounts16::setRmnrtnAmt),
        new AmountField("SPCN", OtherAmounts16::getSpclCncssn,      OtherAmounts16::setSpclCncssn),
        new AmountField("STAM", OtherAmounts16::getStmpDty,         OtherAmounts16::setStmpDty),
        new AmountField("STEX", OtherAmounts16::getStockXchgTax,    OtherAmounts16::setStockXchgTax),
        new AmountField("TRAN", OtherAmounts16::getTrfTax,          OtherAmounts16::setTrfTax),
        new AmountField("TRAX", OtherAmounts16::getTxTax,           OtherAmounts16::setTxTax),
        new AmountField("VATA", OtherAmounts16::getValAddedTax,     OtherAmounts16::setValAddedTax),
        new AmountField("WITH", OtherAmounts16::getWhldgTax,        OtherAmounts16::setWhldgTax)));

    /** "19A::", written piecewise because that text is also a valid IPv6 address. */
    private static final String AMOUNT_FIELD = "19A" + ':' + ':';

    /** A date-time of the message with the time zone offset the writer appended (group 1 is kept, then the closing tag). */
    private static final Pattern ZONE_OFFSET = Pattern.compile(
        "(<[A-Za-z0-9]+:DtTm>" + "\\d{4}-\\d{2}-\\d{2}T" + "\\d{2}" + ':' + "\\d{2}" + ':' + "\\d{2})"
        + "(?:Z|[+-]" + "\\d{2}" + ':' + "\\d{2})(</)");

    private Mt515ToSetr027() {}

    /** The generated XML together with everything that was not or only approximately converted. */
    public static final class Result {
        private final String xml;
        private final List<String> warnings;

        Result(String xml, List<String> warnings) {
            this.xml = xml;
            this.warnings = Collections.unmodifiableList(warnings);
        }

        public String xml()             { return xml; }
        public List<String> warnings()  { return warnings; }
    }

    /** One CONFPRTY or SETPRTY occurrence. */
    private static final class Party {
        String role = "";
        String bic;
        String safekeeping;
        String capacity;
    }

    /**
     * Converts the tags of an MT 515 block 4.
     *
     * @throws IllegalArgumentException if the tags contain no trade data to convert
     */
    public static Result convert(List<Tag> tags) {
        Converter c = new Converter();
        for (Tag tag : tags) c.accept(tag);
        return c.finish();
    }

    /** Sequences that repeat fields of the confirmation and must not replace the confirmed trade data. */
    private static final List<String> NESTED = Collections.unmodifiableList(
        Arrays.asList("PAFILL", "FIA", "DIGPAYSETT"));

    /** The state of one conversion: the message being built and the position in the block 4. */
    private static final class Converter {
        final List<String> warnings = new ArrayList<>();
        final SecuritiesTradeConfirmationV05 conf = new SecuritiesTradeConfirmationV05();
        final Order24 trade = new Order24();
        final ConfirmationParties6 confParties = new ConfirmationParties6();
        final SettlementParties59 dlvr = new SettlementParties59();
        final SettlementParties59 rcvg = new SettlementParties59();
        final OtherAmounts16 otherAmounts = new OtherAmounts16();
        final List<String> path = new ArrayList<>();
        final Set<String> skipped = new HashSet<>();
        /** 17B flags of the current AMT subsequence. */
        final Map<String, Boolean> flags = new HashMap<>();
        int otherCount;
        Linkages76 link;
        Party party;
        String buySell;
        boolean sawTrade;
        DateAndDateTime1Choice amtValue;
        String amtQual;

        Converter() {
            conf.setTradDtls(trade);
        }

        void accept(Tag tag) {
            String name = tag.getName();
            String value = tag.getValue() == null ? "" : tag.getValue();
            if ("16R".equals(name)) startSequence(value.trim());
            else if ("16S".equals(name)) endSequence(value.trim());
            else if (!skipNested()) field(name, value);
        }

        Result finish() {
            if (!sawTrade) throw new IllegalArgumentException("no MT 515 trade data found");
            requireMandatory(conf, trade, confParties, warnings);
            conf.getConfPties().add(confParties);
            if (otherCount > 0) conf.getOthrAmts().add(otherAmounts);
            if (hasParties(dlvr)) conf.setDlvrgSttlmPties(dlvr);
            if (hasParties(rcvg)) conf.setRcvgSttlmPties(rcvg);
            MxSetr02700105 mx = new MxSetr02700105();
            mx.setSctiesTradConf(conf);
            return new Result(withoutZoneOffset(mx.message()), warnings);
        }

        private boolean skipNested() {
            for (String n : NESTED) {
                if (path.contains(n)) {
                    if (skipped.add(n)) warnings.add("Subsequence " + n + " is not converted");
                    return true;
                }
            }
            return false;
        }

        private void startSequence(String seq) {
            path.add(seq);
            switch (seq) {
                case "LINK": link = new Linkages76(); break;
                case "CONFPRTY":
                case "SETPRTY": party = new Party(); break;
                case "AMT": flags.clear(); amtValue = null; amtQual = null; break;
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
            if (link != null && link.getRef() != null) conf.getRefs().add(link);
            link = null;
        }

        private void endConfirmationParty() {
            if (party != null) addConfirmationParty(conf, confParties, party);
            party = null;
        }

        private void endSettlementParty() {
            if (party != null) addSettlementParty(dlvr, rcvg, party);
            party = null;
        }

        private void endAmount() {
            if (amtValue != null && "SETT".equals(amtQual) && conf.getSttlmAmt() != null)
                conf.getSttlmAmt().setValDt(amtValue);
        }

        private void field(String name, String value) {
            Matcher m = QUALIFIED.matcher(value);
            boolean qualified = m.matches();
            String qual = qualified ? m.group(1) : "";
            String rest = (qualified ? m.group(3) : value).trim();
            String where = path.isEmpty() ? "" : path.get(path.size() - 1);
            switch (name) {
                case "20C":
                case "20U": reference(name, qual, rest); break;
                case "13A": messageNumber(rest, false); break;
                case "13B": messageNumber(rest, true); break;
                case "23G": function(rest); break;
                case "22F": indicator(qual, rest); break;
                case "22H": buyOrSell(qual, rest); break;
                case "98A":
                case "98B":
                case "98C":
                case "98E": date(name, qual, where, rest); break;
                case "90A":
                case "90B": dealPrice(name, qual, rest); break;
                case "99A": daysAccrued(qual, rest); break;
                case "94B": placeOfTrade(qual, rest); break;
                case "36B": quantity(qual, rest); break;
                case "35B": financialInstrument(where, value); break;
                case "95P": partyBic(qual, rest); break;
                case "95Q":
                case "95R": partyRole(qual); break;
                case "97A": safekeeping(qual, rest); break;
                case "17B": flags.put(qual, "Y".equals(rest)); break;
                case "19A": amtQual = qual; amount(qual, rest); break;
                default: break;
            }
        }

        private void dealPrice(String name, String qual, String rest) {
            if ("DEAL".equals(qual)) mapPrice(trade, rest, "90B".equals(name), warnings);
        }

        private void placeOfTrade(String qual, String rest) {
            if ("TRAD".equals(qual)) mapPlaceOfTrade(trade, rest, warnings);
        }

        private void financialInstrument(String where, String value) {
            if ("CONFDET".equals(where) || where.isEmpty()) conf.setFinInstrmId(instrument(value, warnings));
        }

        private void partyBic(String qual, String rest) {
            if (party == null) return;
            party.role = qual;
            party.bic = rest;
        }

        /** 95Q and 95R carry no BIC: the party is left out. */
        private void partyRole(String qual) {
            if (party != null) party.role = qual;
        }

        private void safekeeping(String qual, String rest) {
            if (party != null && "SAFE".equals(qual)) party.safekeeping = rest;
        }

        private void reference(String field, String qual, String rest) {
            if ("SEME".equals(qual)) {
                TransactiontIdentification4 id = new TransactiontIdentification4();
                id.setTxId(rest);
                conf.setId(id);
            } else if (link != null) {
                mapLinkReference(link, trade, field, qual, rest);
            }
        }

        private void messageNumber(String rest, boolean longNumber) {
            if (link == null) return;
            DocumentNumber17Choice nb = new DocumentNumber17Choice();
            if (longNumber) nb.setLngNb(rest);
            else nb.setShrtNb(rest);
            link.setMsgNb(nb);
        }

        private void function(String rest) {
            if (!"NEWM".equals(rest))
                warnings.add("23G function " + rest + " not mapped (setr.027 has no message function)");
        }

        private void indicator(String qual, String rest) {
            if ("SETR".equals(qual)) settlementType(rest);
            else if ("TRCA".equals(qual) && party != null) party.capacity = rest;
            else if ("TRTR".equals(qual)) tradeType(rest);
        }

        private void settlementType(String rest) {
            try {
                SettlementTransactionType3Choice tp = new SettlementTransactionType3Choice();
                tp.setCd(SettlementTransactionType7Code.fromValue(rest));
                settlement(conf).setSttlmTxTp(tp);
            } catch (IllegalArgumentException e) {
                // code without counterpart in SettlementTransactionType7Code
            }
        }

        private void tradeType(String code) {
            try {
                TradeType4Choice tt = new TradeType4Choice();
                tt.setCd(TradeType3Code.fromValue(TRADE_TYPES.getOrDefault(code, code)));
                trade.setTradTxTp(tt);
            } catch (IllegalArgumentException e) {
                // code without counterpart in TradeType3Code
            }
        }

        private void buyOrSell(String qual, String rest) {
            if ("BUSE".equals(qual)) {
                buySell = rest;
                if ("BUYI".equals(rest) || "SELL".equals(rest)) trade.setSd(Side3Code.fromValue(rest));
                sawTrade = true;
            } else if ("PAYM".equals(qual)) {
                try {
                    trade.setPmt(DeliveryReceiptType2Code.fromValue(rest));
                } catch (IllegalArgumentException e) {
                    // code without counterpart in DeliveryReceiptType2Code
                }
            }
        }

        private void date(String field, String qual, String where, String rest) {
            if ("VALU".equals(qual) && "AMT".equals(where)) amtValue = valueDate(field, rest, warnings);
            else sawTrade |= mapDate(trade, field, qual, rest, warnings);
        }

        private void daysAccrued(String qual, String rest) {
            if (!"DAAC".equals(qual)) return;
            BigDecimal days = number(rest);
            if (days != null) trade.setNbOfDaysAcrd(days);
            else warnings.add("99A::DAAC//" + rest + " is not a number");
        }

        private void quantity(String qual, String rest) {
            if (!"CONF".equals(qual)) return;
            mapQuantity(trade, rest, warnings);
            sawTrade = true;
        }

        /**
         * 19A: {@code :SETT//EUR4101518,03}; a leading {@code N} marks a negative amount. The 17B flags of
         * the same subsequence refine it: ACRU and STAM state what the settlement amount includes, ODDL
         * and REMU belong to the deal amount.
         */
        private void amount(String qual, String v) {
            boolean negative = v.startsWith("N");
            String body = negative ? v.substring(1) : v;
            BigDecimal amt = body.length() > 3 ? number(body.substring(3)) : null;
            if (amt == null) {
                warnings.add(AMOUNT_FIELD + qual + "//" + v + " is not an amount");
                return;
            }
            if (negative) warnings.add(AMOUNT_FIELD + qual + " is negative: the sign is not carried over");
            String cur = body.substring(0, 3);
            if ("SETT".equals(qual)) settlementAmount(cur, amt);
            else otherAmount(qual, cur, amt);
        }

        private void settlementAmount(String cur, BigDecimal amt) {
            ActiveCurrencyAndAmount a = new ActiveCurrencyAndAmount();
            a.setCcy(cur);
            a.setValue(amt);
            AmountAndDirection28 s = new AmountAndDirection28();
            s.setAmt(a);
            if (buySell != null) s.setCdtDbtInd("SELL".equals(buySell) ? CreditDebitCode.CRDT : CreditDebitCode.DBIT);
            if (flags.containsKey("ACRU")) s.setAcrdIntrstInd(flags.get("ACRU"));
            if (flags.containsKey("STAM")) s.setStmpDtyInd(flags.get("STAM"));
            conf.setSttlmAmt(s);
        }

        private void otherAmount(String qual, String cur, BigDecimal amt) {
            ActiveOrHistoricCurrencyAndAmount a = new ActiveOrHistoricCurrencyAndAmount();
            a.setCcy(cur);
            a.setValue(amt);
            AmountAndDirection29 d = new AmountAndDirection29();
            d.setAmt(a);
            if ("DEAL".equals(qual)) {
                trade.setGrssTradAmt(d);
                dealFlags();
            } else if ("ACRU".equals(qual)) {
                trade.setAcrdIntrstAmt(d);
            } else {
                addOtherAmount(qual, d);
            }
        }

        private void dealFlags() {
            if (flags.containsKey("ODDL")) { otherAmounts.setOddLotFee(flags.get("ODDL")); otherCount++; }
            if (flags.containsKey("REMU")) { otherAmounts.setRmnrtnAmtReq(flags.get("REMU")); otherCount++; }
        }

        private void addOtherAmount(String qual, AmountAndDirection29 d) {
            for (AmountField f : OTHER_AMOUNTS) {
                if (f.qualifier.equals(qual)) {
                    if (f.get.apply(otherAmounts) != null)
                        warnings.add(AMOUNT_FIELD + qual + " occurs more than once, only the last is kept");
                    f.set.accept(otherAmounts, d);
                    otherCount++;
                    return;
                }
            }
        }

        /**
         * The trade time of an MT 515 (98C) is the local time of the place of trade (rule
         * TradeDateTimeUTCRule), without an offset. The Prowide writer appends the offset of this
         * computer's time zone, which would state something that is not known, so it is removed.
         */
        private static String withoutZoneOffset(String xml) {
            return ZONE_OFFSET.matcher(xml).replaceAll("$1$2");
        }

        // -----------------------------------------------------------------------
        // Field mappings
        // -----------------------------------------------------------------------

        private static SettlementDetails213 settlement(SecuritiesTradeConfirmationV05 conf) {
            if (conf.getSttlmParams() == null) conf.setSttlmParams(new SettlementDetails213());
            return conf.getSttlmParams();
        }

        /** 20C/20U qualifiers of a linkage and the reference element they map to (the others are handled in code). */
        private static void linkReference(IdentificationReference15Choice ref, String qual, String v, boolean uti) {
            if (uti) { ref.setUnqTxIdr(v); return; }
            switch (qual) {
                case "RELA": ref.setInstgPtyTxId(v); break;
                case "TRRF": ref.setExctgPtyTxId(v); break;
                case "COMM": ref.setCmonId(v); break;
                case "INDX": ref.setIndxId(v); break;
                case "BMRB": ref.setBlckId(v); break;
                case "ALMR": ref.setAllcnId(v); break;
                case "COLR": ref.setCollTxId(v); break;
                case "MAST": ref.setPoolId(v); break;
                default: throw new IllegalArgumentException(qual);
            }
        }

        /**
         * A reference of a LINK subsequence. LIST goes to the order's list identification, the
         * other qualifiers to the {@code Ref} choice of the linkage; PREV, PROG, BASK and ISSU have no
         * counterpart there.
         */
        private static void mapLinkReference(Linkages76 link, Order24 trade, String field, String qual, String v) {
            if ("RELA".equals(qual) && "NONREF".equals(v)) return;
            if ("LIST".equals(qual)) { trade.getListId().add(v); return; }
            IdentificationReference15Choice ref = new IdentificationReference15Choice();
            try {
                linkReference(ref, qual, v, "20U".equals(field));
            } catch (IllegalArgumentException e) {
                return;   // no reference element for PREV, PROG, BASK, ISSU
            }
            link.setRef(ref);
        }

        /**
         * 98A {@code :TRAD//20031120}, 98C {@code :TRAD//20031120173900}, 98E with UTC indicator and 98B with a
         * date code. Returns whether a date was set.
         */
        private static boolean mapDate(Order24 trade, String field, String qual, String v, List<String> w) {
            boolean trad = "TRAD".equals(qual);
            if (!trad && !"SETT".equals(qual)) return false;
            return "98B".equals(field) ? mapDateCode(trade, trad, v) : mapDateValue(trade, trad, field, v, w);
        }

        /** 98B: {@code TRAD//VARI} or a settlement date code; codes without counterpart are left out. */
        private static boolean mapDateCode(Order24 trade, boolean trad, String v) {
            if (trad) {
                if (!"VARI".equals(v)) return false;
                TradingDateCode2Choice code = new TradingDateCode2Choice();
                code.setCd(TradingDate1Code.VARI);
                TradeDate7Choice td = new TradeDate7Choice();
                td.setVal(code);
                trade.setTradDt(td);
                return true;
            }
            try {
                SettlementDateCode12Choice code = new SettlementDateCode12Choice();
                code.setCd(SettlementDate5Code.fromValue(SETTLEMENT_DATES.getOrDefault(v, v)));
                SettlementDate16Choice sd = new SettlementDate16Choice();
                sd.setCd(code);
                trade.setSttlmDt(sd);
                return true;
            } catch (IllegalArgumentException e) {
                return false;   // code without counterpart in SettlementDate5Code
            }
        }

        private static boolean mapDateValue(Order24 trade, boolean trad, String field, String v, List<String> w) {
            DateAndDateTime1Choice dt = valueDate(field, v, w);
            if (dt == null) return false;
            if (trad) {
                TradeDate7Choice td = new TradeDate7Choice();
                td.setDt(dt);
                trade.setTradDt(td);
            } else {
                SettlementDate16Choice sd = new SettlementDate16Choice();
                sd.setDt(dt);
                trade.setSttlmDt(sd);
            }
            return true;
        }

        /** A date or date/time of a 98A, 98C or 98E field; a UTC indicator of a 98E is not carried over. */
        private static DateAndDateTime1Choice valueDate(String field, String v, List<String> w) {
            boolean withTime = "98C".equals(field) || "98E".equals(field);
            String text = v;
            if ("98E".equals(field)) {
                w.add("98E UTC indicator of " + v + " is not carried over: the time is the local time of the place of trade");
                text = v.split("[,/]")[0];
            }
            XMLGregorianCalendar cal = calendar(text, withTime);
            if (cal == null) {
                w.add(field + "//" + v + " is not a valid date");
                return null;
            }
            DateAndDateTime1Choice dt = new DateAndDateTime1Choice();
            if (withTime) {
                dt.setDtTm(cal);
            } else {
                dt.setDt(cal);
            }
            return dt;
        }

        /**
         * {@code PRCT/101,79} (percentage) or {@code ACTU/EUR101,5} (absolute). The MT price type is
         * a code of the same name in {@code PriceValueType7Code} (PRCT, ACTU, DISC, PREM, YIEL).
         */
        private static void mapPrice(Order24 trade, String v, boolean absolute, List<String> w) {
            String[] p = v.split("/", 2);
            if (p.length < 2) {
                w.add("90::DEAL//" + v + " not mapped");
                return;
            }
            PriceRateOrAmount3Choice val = absolute ? absolutePrice(p[1], v, w) : ratePrice(p[1], v, w);
            if (val == null) return;
            Price14 price = new Price14();
            try {
                price.setTp(PriceValueType7Code.fromValue(p[0]));
            } catch (IllegalArgumentException e) {
                // price type without counterpart in PriceValueType7Code: the price is kept without a type
            }
            price.setVal(val);
            trade.setDealPric(price);
        }

        private static PriceRateOrAmount3Choice ratePrice(String text, String v, List<String> w) {
            BigDecimal rate = number(text);
            if (rate == null) {
                w.add("90A::DEAL//" + v + " is not a number");
                return null;
            }
            PriceRateOrAmount3Choice val = new PriceRateOrAmount3Choice();
            val.setRate(rate);
            return val;
        }

        private static PriceRateOrAmount3Choice absolutePrice(String text, String v, List<String> w) {
            boolean hasCurrency = text.length() >= 3;
            BigDecimal amt = number(text.length() > 3 ? text.substring(3) : "");
            if (amt == null) {
                w.add("90B::DEAL//" + v + " is not an amount");
                return null;
            }
            ActiveOrHistoricCurrencyAnd13DecimalAmount a = new ActiveOrHistoricCurrencyAnd13DecimalAmount();
            a.setCcy(hasCurrency ? text.substring(0, 3) : "");
            a.setValue(amt);
            PriceRateOrAmount3Choice val = new PriceRateOrAmount3Choice();
            val.setAmt(a);
            return val;
        }

        /**
         * {@code 94B::TRAD//OTCO/GMTS}, {@code EXCH/XETR} or {@code VARI}. An exchange is identified by
         * its MIC, an OTC market by a description of the system (rules C31 and C41). PRIM and SECM have
         * no counterpart in MarketType6Code.
         */
        private static void mapPlaceOfTrade(Order24 trade, String v, List<String> w) {
            String[] p = v.split("/", 2);
            MarketType6Code code;
            try {
                code = MarketType6Code.fromValue(p[0]);
            } catch (IllegalArgumentException e) {
                return;   // PRIM and SECM have no counterpart in MarketType6Code
            }
            MarketType18Choice tp = new MarketType18Choice();
            tp.setCd(code);
            MarketIdentification93 place = new MarketIdentification93();
            place.setTp(tp);
            String id = p.length == 2 ? p[1].trim() : "";
            if (!id.isEmpty()) place.setId(marketIdentification(code, id));
            else if (code == MarketType6Code.EXCH) w.add("94B::TRAD//EXCH without MIC: setr.027 requires a MIC for an exchange");
            trade.setPlcOfTrad(place);
        }

        /** An exchange is identified by its MIC, any other market by a description. */
        private static MarketIdentification3Choice marketIdentification(MarketType6Code code, String id) {
            MarketIdentification3Choice mi = new MarketIdentification3Choice();
            if (code == MarketType6Code.EXCH) mi.setMktIdrCd(id.split("/")[0]);
            else mi.setDesc(id);
            return mi;
        }

        /** {@code FAMT/4000000,}, {@code UNIT/100,} or {@code AMOR/1000,}. */
        private static void mapQuantity(Order24 trade, String v, List<String> w) {
            String[] p = v.split("/", 2);
            BigDecimal qty = p.length == 2 ? number(p[1]) : null;
            if (qty == null) { w.add("36B::CONF//" + v + " is not a quantity"); return; }
            FinancialInstrumentQuantity1Choice q = new FinancialInstrumentQuantity1Choice();
            if ("FAMT".equals(p[0])) q.setFaceAmt(qty);
            else if ("UNIT".equals(p[0])) q.setUnit(qty);
            else if ("AMOR".equals(p[0])) q.setAmtsdVal(qty);
            else return;
            Quantity6Choice choice = new Quantity6Choice();
            choice.setQty(q);
            trade.setConfQty(choice);
        }

        /** {@code ISIN DE0002029378} plus free-text description lines. */
        private static SecurityIdentification19 instrument(String value, List<String> w) {
            SecurityIdentification19 id = new SecurityIdentification19();
            String[] lines = value.split("\\r?\\n");
            String first = lines[0].trim();
            if (first.startsWith("ISIN ")) {
                id.setISIN(first.substring(5).trim());
            } else {
                w.add("35B has no ISIN: " + first);
            }
            StringBuilder desc = new StringBuilder();
            for (int i = 1; i < lines.length; i++) {
                if (lines[i].startsWith("/")) continue;
                if (desc.length() > 0) desc.append(' ');
                desc.append(lines[i].trim());
            }
            if (desc.length() > 0) id.setDesc(desc.toString().replaceAll("\\s+", " "));
            return id;
        }

        /** Reports what setr.027 requires but the MT 515 did not provide. */
        private static void requireMandatory(SecuritiesTradeConfirmationV05 conf, Order24 trade,
                                             ConfirmationParties6 parties, List<String> w) {
            if (trade.getSd() == null) w.add("TradDtls/Sd is required in setr.027 (22H::BUSE missing)");
            if (trade.getTradDt() == null) w.add("TradDtls/TradDt is required in setr.027 (98::TRAD missing)");
            if (trade.getSttlmDt() == null) w.add("TradDtls/SttlmDt is required in setr.027 (98::SETT missing)");
            if (trade.getConfQty() == null) w.add("TradDtls/ConfQty is required in setr.027 (36B::CONF missing)");
            if (trade.getDealPric() == null) w.add("TradDtls/DealPric is required in setr.027 (90::DEAL missing)");
            if (conf.getFinInstrmId() == null) w.add("FinInstrmId is required in setr.027 (35B missing)");
            if (parties.getBuyr() == null && parties.getSellr() == null)
                w.add("ConfPties needs at least a buyer or a seller in this conversion");
        }

        private static void addConfirmationParty(SecuritiesTradeConfirmationV05 conf, ConfirmationParties6 out,
                                                  Party p) {
            if (p.bic == null) return;
            PartyIdentification117Choice id = new PartyIdentification117Choice();
            id.setAnyBIC(p.bic);
            if ("INVE".equals(p.role)) {
                // The underlying investor and its safekeeping account belong to OtherBusinessParties/Investor.
                PartyIdentificationAndAccount150 inv = new PartyIdentificationAndAccount150();
                inv.setId(id);
                if (p.safekeeping != null) inv.setSfkpgAcct(p.safekeeping);
                if (conf.getOthrBizPties() == null) conf.setOthrBizPties(new OtherParties32());
                conf.getOthrBizPties().getInvstr().add(inv);
                return;
            }
            ConfirmationPartyDetails7 d = new ConfirmationPartyDetails7();
            d.setId(id);
            if (p.capacity != null) {
                try {
                    TradingPartyCapacity4Choice cap = new TradingPartyCapacity4Choice();
                    cap.setCd(TradingCapacity4Code.fromValue(p.capacity));
                    d.setTradgPtyCpcty(cap);
                } catch (IllegalArgumentException e) {
                    // capacity without counterpart in TradingCapacity4Code
                }
            }
            // 97A::SAFE of a buyer or seller has no field in ConfirmationPartyDetails7; nothing to do about it.
            if ("BUYR".equals(p.role)) out.setBuyr(d);
            else if ("SELL".equals(p.role)) out.setSellr(d);
        }

        /**
         * SETPRTY: PSET is the depository of both chains; the delivering chain DEAG, SELL, DECU, DEI1,
         * DEI2 and the receiving chain REAG, BUYR, RECU, REI1, REI2 fill Party1 to Party5 in that order
         * (rule C5 of the MT 515 requires the chain to be complete from the agent outwards, rules C36 to
         * C39 of setr.027 the same for the parties).
         */
        private static void addSettlementParty(SettlementParties59 dlvr, SettlementParties59 rcvg, Party p) {
            if (p.bic == null) return;
            if ("PSET".equals(p.role)) {
                dlvr.setDpstry(depository(p.bic));
                rcvg.setDpstry(depository(p.bic));
                return;
            }
            int pos = DELIVERERS.indexOf(p.role);
            SettlementParties59 target = dlvr;
            if (pos < 0) { pos = RECEIVERS.indexOf(p.role); target = rcvg; }
            if (pos < 0) return;
            PartyIdentification117Choice id = new PartyIdentification117Choice();
            id.setAnyBIC(p.bic);
            PartyIdentificationAndAccount155 a = new PartyIdentificationAndAccount155();
            a.setId(id);
            if (p.safekeeping != null) a.setSfkpgAcct(p.safekeeping);
            switch (pos) {
                case 0: target.setPty1(a); break;
                case 1: target.setPty2(a); break;
                case 2: target.setPty3(a); break;
                case 3: target.setPty4(a); break;
                default: target.setPty5(a); break;
            }
        }

        private static PartyIdentification118 depository(String bic) {
            PartyIdentification116Choice id = new PartyIdentification116Choice();
            id.setAnyBIC(bic);
            PartyIdentification118 dep = new PartyIdentification118();
            dep.setId(id);
            return dep;
        }

        private static boolean hasParties(SettlementParties59 s) {
            return s.getDpstry() != null || s.getPty1() != null || s.getPty2() != null || s.getPty3() != null
                    || s.getPty4() != null || s.getPty5() != null;}

        // -----------------------------------------------------------------------
        // Value helpers
        // -----------------------------------------------------------------------

        /** SWIFT decimal with a comma, e.g. {@code 4071600,} or {@code 101,79}; a leading {@code N} is a minus sign. */
        private static BigDecimal number(String s) {
            try {
                String t = s.trim();
                boolean negative = t.startsWith("N");
                BigDecimal n = new BigDecimal((negative ? t.substring(1) : t).replace(',', '.'));
                return negative ? n.negate() : n;
            } catch (NumberFormatException e) {
                return null;
            }
        }

        private static XMLGregorianCalendar calendar(String v, boolean withTime) {
            try {
                if (!withTime && v.matches("\\d{8}")) {
                    return DatatypeFactory.newInstance().newXMLGregorianCalendar(
                            v.substring(0, 4) + "-" + v.substring(4, 6) + "-" + v.substring(6, 8));
                }
                if (withTime && v.matches("\\d{14}")) {
                    return DatatypeFactory.newInstance().newXMLGregorianCalendar(
                            v.substring(0, 4) + "-" + v.substring(4, 6) + "-" + v.substring(6, 8) + "T"
                            + v.substring(8, 10) + ":" + v.substring(10, 12) + ":" + v.substring(12, 14));
                }
            } catch (Exception e) {
                // falls through: invalid calendar value
            }
            return null;
        }
    }
}
