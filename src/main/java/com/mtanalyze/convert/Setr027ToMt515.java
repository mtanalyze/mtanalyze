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

import com.prowidesoftware.swift.model.mx.MxSetr02700105;
import com.prowidesoftware.swift.model.mx.dic.*;

import javax.xml.datatype.XMLGregorianCalendar;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Maps an ISO 20022 {@code setr.027.001.05} (SecuritiesTradeConfirmation) back to the block 4 of
 * an MT 515, so that a pasted or loaded setr.027 can be analysed like any other message.
 * It is the counterpart of {@link Mt515ToSetr027}; content without an MT 515 field is reported
 * in {@link Result#warnings()}.
 */
public final class Setr027ToMt515 {

    private static final String LINK_START = ":16R:LINK";
    private static final String LINK_END = ":16S:LINK";

    private static final int DESC_LINE = 35;
    private static final int DESC_LINES = 4;

    private Setr027ToMt515() {}

    /** The MT 515 block 4 text together with everything that could not be converted. */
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

    /** Whether the text is an XML document of a setr.027 message (any version). */
    public static boolean isSetr027(String text) {
        if (text == null) return false;
        String t = text.trim();
        return t.startsWith("<") && t.contains("urn:iso:std:iso:20022:tech:xsd:setr.027.");
    }

    /**
     * Converts a setr.027 XML document.
     *
     * @throws IllegalArgumentException if the XML is not a readable setr.027.001.05
     */
    public static Result convert(String xml) {
        // A setr.027 has no document type declaration; refusing one rules out external entities (XXE).
        if (xml.contains("<!DOCTYPE") || xml.contains("<!ENTITY"))
            throw new IllegalArgumentException("setr.027 must not contain a DOCTYPE or ENTITY declaration");
        MxSetr02700105 mx;
        try {
            mx = MxSetr02700105.parse(xml);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("setr.027 could not be read: " + e.getMessage(), e);
        }
        if (mx == null || mx.getSctiesTradConf() == null)
            throw new IllegalArgumentException("setr.027.001.05 expected (SctiesTradConf missing)");
        SecuritiesTradeConfirmationV05 conf = mx.getSctiesTradConf();
        Order24 trade = conf.getTradDtls() != null ? conf.getTradDtls() : new Order24();
        List<String> w = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        generalInformation(b, w, conf, trade);
        confirmationDetails(b, w, conf, trade);
        settlementDetails(b, w, conf, trade);
        return new Result(b.toString(), w);
    }

    // -----------------------------------------------------------------------
    // Sequences
    // -----------------------------------------------------------------------

    private static void generalInformation(StringBuilder b, List<String> w, SecuritiesTradeConfirmationV05 conf,
                                           Order24 trade) {
        line(b, ":16R:GENL");
        if (conf.getId() != null && conf.getId().getTxId() != null)
            line(b, ":20C::SEME//" + conf.getId().getTxId());
        else
            w.add("Id/TxId missing: MT 515 requires 20C::SEME");
        line(b, ":23G:NEWM");
        line(b, ":22F::TRTR//" + tradeType(trade, w));
        boolean anyLink = false;
        for (Linkages76 l : conf.getRefs()) anyLink |= link(b, l);
        for (String id : trade.getListId()) linkage(b, ":20C::LIST//" + id);
        if (!anyLink && trade.getListId().isEmpty()) linkage(b, ":20C::RELA//NONREF");
        line(b, ":16S:GENL");
    }

    /** 22F::TRTR is mandatory in the MT 515; TRAD is a regular executed trade, which setr.027 confirms. */
    private static String tradeType(Order24 trade, List<String> w) {
        if (trade.getTradTxTp() == null || trade.getTradTxTp().getCd() == null) {
            w.add("TradTxTp missing: 22F::TRTR//TRAD assumed (mandatory in the MT 515)");
            return "TRAD";
        }
        String code = mtCode(Mt515ToSetr027.TRADE_TYPES, trade.getTradTxTp().getCd().value(), null);
        if (code.matches("BASK|EMTR|INDX|LIST|PALL|PROG|TRAD")) return code;
        w.add("TradTxTp " + code + " has no MT 515 code, 22F::TRTR//TRAD written");
        return "TRAD";
    }

    /** The MT code for an ISO 20022 code, where the names differ; {@code skip} is a key that is never chosen. */
    private static String mtCode(java.util.Map<String, String> codes, String isoCode, String skip) {
        for (java.util.Map.Entry<String, String> e : codes.entrySet()) {
            if (e.getValue().equals(isoCode) && !e.getKey().equals(skip)) return e.getKey();
        }
        return isoCode;
    }

    private static void confirmationDetails(StringBuilder b, List<String> w, SecuritiesTradeConfirmationV05 conf,
                                            Order24 trade) {
        line(b, ":16R:CONFDET");
        tradeDate(b, trade.getTradDt());
        settlementDate(b, trade.getSttlmDt(), w);
        price(b, trade.getDealPric(), w);
        if (trade.getNbOfDaysAcrd() != null)
            line(b, ":99A::DAAC//" + pad3(trade.getNbOfDaysAcrd()));
        placeOfTrade(b, trade.getPlcOfTrad());
        buyOrSell(b, w, trade.getSd());
        if (trade.getPmt() != null) line(b, ":22H::PAYM//" + trade.getPmt().value());
        for (ConfirmationParties6 cp : conf.getConfPties()) {
            confParty(b, "SELL", cp.getSellr());
            investors(b, conf.getOthrBizPties());
            confParty(b, "BUYR", cp.getBuyr());
        }
        if (conf.getOthrBizPties() == null || conf.getOthrBizPties().getInvstr().isEmpty())
            w.add("OthrBizPties/Invstr missing: the MT 515 requires the underlying fund or client (95a::INVE)");
        quantity(b, trade.getConfQty(), w);
        instrument(b, conf.getFinInstrmId(), w);
        line(b, ":16S:CONFDET");
    }

    private static void buyOrSell(StringBuilder b, List<String> w, Side3Code side) {
        if (side == null) {
            w.add("TradDtls/Sd missing: MT 515 requires 22H::BUSE");
        } else if ("BUYI".equals(side.value()) || "SELL".equals(side.value())) {
            line(b, ":22H::BUSE//" + side.value());
        } else {
            w.add("Sd " + side.value() + " has no MT 515 code (BUYI/SELL)");
        }
    }

    private static void settlementDetails(StringBuilder b, List<String> w, SecuritiesTradeConfirmationV05 conf,
                                          Order24 trade) {
        line(b, ":16R:SETDET");
        SettlementDetails213 params = conf.getSttlmParams();
        if (params != null && params.getSttlmTxTp() != null && params.getSttlmTxTp().getCd() != null)
            line(b, ":22F::SETR//" + params.getSttlmTxTp().getCd().value());
        else
            w.add("SttlmParams/SttlmTxTp missing: MT 515 requires 22F::SETR");
        settlementParties(b, conf.getDlvrgSttlmPties(), conf.getRcvgSttlmPties());
        amounts(b, conf, trade);
        line(b, ":16S:SETDET");
    }

    private static void amounts(StringBuilder b, SecuritiesTradeConfirmationV05 conf, Order24 trade) {
        amount(b, "ACRU", amountOf(trade.getAcrdIntrstAmt()));
        OtherAmounts16 firstOther = conf.getOthrAmts().isEmpty() ? null : conf.getOthrAmts().get(0);
        dealAmount(b, amountOf(trade.getGrssTradAmt()), dealFlags(firstOther));
        for (OtherAmounts16 other : conf.getOthrAmts()) {
            for (Mt515ToSetr027.AmountField f : Mt515ToSetr027.OTHER_AMOUNTS) {
                amount(b, f.qualifier, amountOf(f.get.apply(other)));
            }
        }
        settlementAmount(b, conf.getSttlmAmt());
    }

    private static ActiveOrHistoricCurrencyAndAmount amountOf(AmountAndDirection29 d) {
        return d != null ? d.getAmt() : null;
    }

    private static List<String> dealFlags(OtherAmounts16 other) {
        List<String> flags = new ArrayList<>();
        if (other == null) return flags;
        if (other.isOddLotFee() != null) flags.add(flag("ODDL", other.isOddLotFee()));
        if (other.isRmnrtnAmtReq() != null) flags.add(flag("REMU", other.isRmnrtnAmtReq()));
        return flags;
    }

    private static void settlementAmount(StringBuilder b, AmountAndDirection28 sett) {
        if (sett == null || sett.getAmt() == null) return;
        List<String> flags = new ArrayList<>();
        if (sett.isAcrdIntrstInd() != null) flags.add(flag("ACRU", sett.isAcrdIntrstInd()));
        if (sett.isStmpDtyInd() != null) flags.add(flag("STAM", sett.isStmpDtyInd()));
        amount(b, "SETT", sett.getAmt().getCcy(), sett.getAmt().getValue(), flags, valueDate(sett.getValDt()));
    }

    // -----------------------------------------------------------------------
    // Fields
    // -----------------------------------------------------------------------

    private static void tradeDate(StringBuilder b, TradeDate7Choice t) {
        if (t == null) return;
        if (t.getDt() != null) {
            tradeDateValue(b, t.getDt());
        } else if (t.getVal() != null && t.getVal().getCd() != null) {
            line(b, ":98B::TRAD//" + t.getVal().getCd().value());   // VARI
        }
    }

    private static void settlementDate(StringBuilder b, SettlementDate16Choice s, List<String> w) {
        if (s == null) return;
        if (s.getDt() != null) {
            XMLGregorianCalendar day = s.getDt().getDtTm() != null ? s.getDt().getDtTm() : s.getDt().getDt();
            if (s.getDt().getDtTm() != null) w.add("SttlmDt as date-time reduced to a date");
            line(b, ":98A::SETT//" + ymd(day));
        } else if (s.getCd() != null && s.getCd().getCd() != null) {
            line(b, ":98B::SETT//" + mtCode(Mt515ToSetr027.SETTLEMENT_DATES, s.getCd().getCd().value(), "TPL1"));
        }
    }

    private static void tradeDateValue(StringBuilder b, DateAndDateTime1Choice d) {
        if (d.getDtTm() != null) {
            XMLGregorianCalendar c = d.getDtTm();
            line(b, ":98C::TRAD//" + ymd(c) + two(c.getHour()) + two(c.getMinute()) + two(c.getSecond()));
        } else if (d.getDt() != null) {
            line(b, ":98A::TRAD//" + ymd(d.getDt()));
        }
    }

    /** A linkage: the message number as 13A, the reference with the qualifier it came from. */
    private static boolean link(StringBuilder b, Linkages76 l) {
        String[] ref = reference(l.getRef());
        if (ref.length == 0) return false;   // no reference with an MT 515 qualifier
        String number = shortNumber(l);
        line(b, LINK_START);
        if (number != null) line(b, ":13A::LINK//" + number);
        line(b, ref[0] + "::" + ref[1] + "//" + ref[2]);
        line(b, LINK_END);
        return true;
    }

    private static void linkage(StringBuilder b, String referenceLine) {
        line(b, LINK_START);
        line(b, referenceLine);
        line(b, LINK_END);
    }

    /** Field, qualifier and value of the reference of a linkage; empty if there is none. */
    private static String[] reference(IdentificationReference15Choice r) {
        if (r == null) return new String[0];
        String[][] pairs = {
            {"RELA", r.getInstgPtyTxId()}, {"TRRF", r.getExctgPtyTxId()}, {"COMM", r.getCmonId()},
            {"INDX", r.getIndxId()}, {"BMRB", r.getBlckId()}, {"ALMR", r.getAllcnId()},
            {"COLR", r.getCollTxId()}, {"MAST", r.getPoolId()}};
        String[] found = new String[0];
        for (String[] p : pairs) {
            if (p[1] != null) found = new String[] {":20C", p[0], p[1]};
        }
        if (found.length == 0 && r.getUnqTxIdr() != null) found = new String[] {":20U", "TRRF", r.getUnqTxIdr()};
        return found;
    }

    private static String shortNumber(Linkages76 l) {
        if (l.getMsgNb() == null || l.getMsgNb().getShrtNb() == null) return null;
        String number = l.getMsgNb().getShrtNb();
        if (!number.matches("[0-9A-Za-z]{3}")) return null;
        return number;
    }

    /** The price type is the MT code of the same name: PRCT, DISC, PREM, YIEL for 90A, ACTU, DISC, PREM for 90B. */
    private static void price(StringBuilder b, Price14 p, List<String> w) {
        if (p == null || p.getVal() == null) return;
        PriceRateOrAmount3Choice v = p.getVal();
        String tp = p.getTp() != null ? p.getTp().value() : null;
        if (v.getRate() != null) {
            String code = priceType(tp, "PRCT|DISC|PREM|YIEL", "PRCT", "90A", w);
            line(b, ":90A::DEAL//" + code + "/" + swift(v.getRate()));
        } else if (v.getAmt() != null) {
            String code = priceType(tp, "ACTU|DISC|PREM", "ACTU", "90B", w);
            line(b, ":90B::DEAL//" + code + "/" + v.getAmt().getCcy() + swift(v.getAmt().getValue()));
        }
    }

    private static String priceType(String tp, String allowed, String fallback, String field, List<String> w) {
        if (tp == null) return fallback;
        if (tp.matches(allowed)) return tp;
        w.add("DealPric type " + tp + " written as " + fallback + " (" + field + "::DEAL)");
        return fallback;
    }

    private static void placeOfTrade(StringBuilder b, MarketIdentification93 place) {
        if (place == null || place.getTp() == null || place.getTp().getCd() == null) return;
        String id = marketId(place.getId());
        String suffix = id != null ? "/" + id : "";
        line(b, ":94B::TRAD//" + place.getTp().getCd().value() + suffix);
    }

    private static String marketId(MarketIdentification3Choice mi) {
        if (mi == null) return null;
        return mi.getMktIdrCd() != null ? mi.getMktIdrCd() : mi.getDesc();
    }

    private static void investors(StringBuilder b, OtherParties32 other) {
        if (other == null) return;
        for (PartyIdentificationAndAccount150 inv : other.getInvstr()) {
            if (inv.getId() != null && inv.getId().getAnyBIC() != null) {
                line(b, ":16R:CONFPRTY");
                line(b, ":95P::INVE//" + inv.getId().getAnyBIC());
                if (inv.getSfkpgAcct() != null) line(b, ":97A::SAFE//" + inv.getSfkpgAcct());
                line(b, ":16S:CONFPRTY");
            }
        }
    }

    private static void confParty(StringBuilder b, String role, ConfirmationPartyDetails7 d) {
        if (d == null || d.getId() == null || d.getId().getAnyBIC() == null) return;
        line(b, ":16R:CONFPRTY");
        line(b, ":95P::" + role + "//" + d.getId().getAnyBIC());
        if (d.getTradgPtyCpcty() != null && d.getTradgPtyCpcty().getCd() != null)
            line(b, ":22F::TRCA//" + d.getTradgPtyCpcty().getCd().value());
        line(b, ":16S:CONFPRTY");
    }

    private static void quantity(StringBuilder b, Quantity6Choice q, List<String> w) {
        FinancialInstrumentQuantity1Choice qty = q != null ? q.getQty() : null;
        if (qty == null) { w.add("TradDtls/ConfQty/Qty missing: MT 515 requires 36B::CONF"); return; }
        if (qty.getFaceAmt() != null) line(b, ":36B::CONF//FAMT/" + swift(qty.getFaceAmt()));
        else if (qty.getUnit() != null) line(b, ":36B::CONF//UNIT/" + swift(qty.getUnit()));
        else if (qty.getAmtsdVal() != null) line(b, ":36B::CONF//AMOR/" + swift(qty.getAmtsdVal()));
    }

    private static void instrument(StringBuilder b, SecurityIdentification19 id, List<String> w) {
        if (id == null || id.getISIN() == null) {
            w.add("FinInstrmId/ISIN missing: MT 515 requires 35B");
            return;
        }
        line(b, ":35B:ISIN " + id.getISIN());
        String desc = id.getDesc();
        if (desc == null || desc.trim().isEmpty()) return;
        String rest = desc.trim().replaceAll("\\s+", " ");
        for (int i = 0; i < DESC_LINES && !rest.isEmpty(); i++) {
            int cut = Math.min(DESC_LINE, rest.length());
            line(b, rest.substring(0, cut));
            rest = rest.substring(cut).trim();
        }
        if (!rest.isEmpty()) w.add("FinInstrmId/Desc longer than 4 x 35 characters, truncated");
    }

    /** PSET once, then the delivering and receiving chains: Party1 to Party5 are DEAG, SELL, DECU, DEI1, DEI2 and REAG, BUYR, RECU, REI1, REI2. */
    private static void settlementParties(StringBuilder b, SettlementParties59 dlvr, SettlementParties59 rcvg) {
        String pset = depository(dlvr);
        if (pset == null) pset = depository(rcvg);
        if (pset != null) {
            line(b, ":16R:SETPRTY");
            line(b, ":95P::PSET//" + pset);
            line(b, ":16S:SETPRTY");
        }
        side(b, dlvr, Mt515ToSetr027.DELIVERERS);
        side(b, rcvg, Mt515ToSetr027.RECEIVERS);
    }

    private static void side(StringBuilder b, SettlementParties59 s, List<String> roles) {
        if (s == null) return;
        PartyIdentificationAndAccount155[] p = {s.getPty1(), s.getPty2(), s.getPty3(), s.getPty4(), s.getPty5()};
        for (int i = 0; i < p.length; i++) {
            if (hasBic(p[i])) settlementParty(b, roles.get(i), p[i]);
        }
    }

    private static boolean hasBic(PartyIdentificationAndAccount155 party) {
        return party != null && party.getId() != null && party.getId().getAnyBIC() != null;
    }

    private static void settlementParty(StringBuilder b, String role, PartyIdentificationAndAccount155 party) {
        line(b, ":16R:SETPRTY");
        line(b, ":95P::" + role + "//" + party.getId().getAnyBIC());
        if (party.getSfkpgAcct() != null) line(b, ":97A::SAFE//" + party.getSfkpgAcct());
        line(b, ":16S:SETPRTY");
    }

    private static String depository(SettlementParties59 s) {
        if (s == null || s.getDpstry() == null || s.getDpstry().getId() == null) return null;
        return s.getDpstry().getId().getAnyBIC();
    }

    private static void amount(StringBuilder b, String qual, ActiveOrHistoricCurrencyAndAmount a) {
        if (a != null) amount(b, qual, a.getCcy(), a.getValue(), Collections.emptyList(), null);
    }

    private static void dealAmount(StringBuilder b, ActiveOrHistoricCurrencyAndAmount a, List<String> flags) {
        if (a != null) amount(b, "DEAL", a.getCcy(), a.getValue(), flags, null);
    }

    /** One AMT subsequence: the 17B flags, the 19A amount and an optional 98a::VALU. */
    private static void amount(StringBuilder b, String qual, String ccy, BigDecimal value, List<String> flags,
                               String valu) {
        if (ccy == null || value == null) return;
        line(b, ":16R:AMT");
        for (String f : flags) line(b, f);
        line(b, ":19A::" + qual + "//" + ccy + swift(value));
        if (valu != null) line(b, valu);
        line(b, ":16S:AMT");
    }

    private static String flag(String qual, boolean on) {
        String value = on ? "Y" : "N";
        return ":17B::" + qual + "//" + value;
    }

    private static String valueDate(DateAndDateTime1Choice d) {
        if (d == null) return null;
        if (d.getDtTm() != null) {
            XMLGregorianCalendar c = d.getDtTm();
            return ":98C::VALU//" + ymd(c) + two(c.getHour()) + two(c.getMinute()) + two(c.getSecond());
        }
        if (d.getDt() == null) return null;
        return ":98A::VALU//" + ymd(d.getDt());
    }

    // -----------------------------------------------------------------------
    // Formatting
    // -----------------------------------------------------------------------

    private static void line(StringBuilder b, String s) { b.append(s).append('\n'); }


    /** SWIFT decimal: comma instead of the point, and a trailing comma for whole numbers. */
    private static String swift(BigDecimal v) {
        String s = v.stripTrailingZeros().toPlainString();
        if (s.indexOf('.') < 0) return s + ",";
        return s.replace('.', ',');
    }

    private static String pad3(BigDecimal v) {
        String s = v.stripTrailingZeros().toPlainString();
        if (s.matches("\\d{1,2}")) return ("000" + s).substring(s.length());
        return s.replace('.', ',');
    }

    private static String ymd(XMLGregorianCalendar c) {
        return String.format("%04d%02d%02d", c.getYear(), c.getMonth(), c.getDay());
    }

    private static String two(int n) { return String.format("%02d", n); }
}
