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

import com.mtanalyze.convert.Setr027ToMt515;
import com.mtanalyze.model.SwiftMessage;
import com.prowidesoftware.swift.io.RJEReader;
import com.prowidesoftware.swift.model.mt.AbstractMT;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;

/**
 * Reads RJE content ({@code $}-separated messages) from a file or from pasted text
 * into an {@link ImportBatch}. Stops once {@code maxEntries} line items are loaded.
 */
final class RjeImporter {

    private static final String SEVERE_PREFIX = "[SEVERE ] ";

    private static final String DEFAULT_BIC = "BANKBEBBAXXX";

    private RjeImporter() {}

    static ImportBatch fromFile(File file, int maxEntries) throws IOException {
        try (Reader in = new InputStreamReader(Files.newInputStream(file.toPath()), StandardCharsets.UTF_8)) {
            return read(in, file, maxEntries);
        }
    }

    static ImportBatch fromText(String text, int maxEntries) {
        return read(new StringReader(text), null, maxEntries);
    }

    /** Direction of a message seen from the own institution. */
    enum Direction {
        INPUT("direction.input"), OUTPUT("direction.output");

        private final String key;

        Direction(String key) { this.key = key; }

        @Override public String toString() { return tr(key); }
    }

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyMMdd");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");

    /**
     * Wraps a bare Block 4 (optionally still enclosed in {@code {4:} ... {@code -}}) into a complete
     * message with a synthetic header built from the given BICs.
     * <p>
     * An input message carries the sender in Block 1 and the receiver in Block 2
     * ({@code {2:I536RECEIVERXXXXN}}). An output message carries the receiver in Block 1 and the
     * sender in the message input reference (MIR) of Block 2, stamped with the current date and time
     * ({@code {2:O536HHMMYYMMDDSENDERXXXXX0000000000YYMMDDHHMMN}}).
     */
    static String wrapBlock4(String text, String mtType, String sender, String receiver, Direction direction) {
        StringBuilder body = new StringBuilder();
        for (String line : text.split("\r?\n")) body.append(line.trim()).append('\n');
        String b4 = body.toString().trim();
        if (b4.startsWith("{4:")) b4 = b4.substring(3).trim();
        if (b4.endsWith("-}")) b4 = b4.substring(0, b4.length() - 2).trim();
        String header;
        if (direction == Direction.OUTPUT) {
            LocalDateTime now = LocalDateTime.now(ZoneId.systemDefault());   // FIN headers carry local time
            String date = DATE.format(now);
            String time = TIME.format(now);
            header = "{1:F01" + padBic(receiver) + "0000000000}"
                   + "{2:O" + mtType + time + date + padBic(sender) + "0000000000" + date + time + "N}";
        } else {
            header = "{1:F01" + padBic(sender) + "0000000000}"
                   + "{2:I" + mtType + padBic(receiver) + "N}";
        }
        return header + "{4:" + '\n' + b4 + '\n' + "-}";
    }

    /**
     * Parses the given messages again after applying {@code transform} to the text of each;
     * every message keeps the file it was loaded from.
     */
    static ImportBatch reparse(List<SwiftMessage> messages, UnaryOperator<String> transform, int maxEntries) {
        ImportBatch batch = new ImportBatch();
        try (ProwideLogCapture cap = ProwideLogCapture.start()) {
            for (SwiftMessage msg : messages) {
                if (batch.entryCount >= maxEntries) { batch.limitReached = true; break; }
                parseRecordInto(transform.apply(msg.raw().message()).trim(), batch, msg.sourceFile());
            }
            batch.prowideLog.addAll(cap.stop());
        }
        return batch;
    }

    private static ImportBatch read(Reader in, File file, int maxEntries) {
        ImportBatch batch = new ImportBatch();
        try (ProwideLogCapture cap = ProwideLogCapture.start()) {
            try {
                String all = readAll(in);
                if (Setr027ToMt515.isSetr027(all)) {
                    readSetr027(all, batch, file);
                    batch.prowideLog.addAll(cap.stop());
                    return batch;
                }
                in = new StringReader(all);
            } catch (IOException ex) {
                batch.errors++;
                batch.prowideLog.add(SEVERE_PREFIX + ex.getMessage());
                batch.prowideLog.addAll(cap.stop());
                return batch;
            }
            Iterator<String> messages = new RJEReader(in);
            while (messages.hasNext() && !batch.limitReached) {
                String message = messages.next();
                if (message.trim().isEmpty()) continue;
                if (batch.entryCount >= maxEntries) batch.limitReached = true;
                else parseRecordInto(message.trim(), batch, file);
            }
            batch.prowideLog.addAll(cap.stop());
        }
        return batch;
    }

    private static String readAll(Reader in) throws IOException {
        StringBuilder sb = new StringBuilder();
        char[] buf = new char[8192];
        int n;
        while ((n = in.read(buf)) >= 0) sb.append(buf, 0, n);
        return sb.toString();
    }

    /** An ISO 20022 setr.027 is converted to an MT 515 and then parsed like any other message. */
    private static void readSetr027(String xml, ImportBatch batch, File file) {
        try {
            Setr027ToMt515.Result r = Setr027ToMt515.convert(xml);
            for (String w : r.warnings()) batch.prowideLog.add("[WARNING] setr.027: " + w);
            parseRecordInto(wrapBlock4(r.block4(), "515", null, null, Direction.OUTPUT), batch, file);
        } catch (IllegalArgumentException ex) {
            batch.errors++;
            batch.prowideLog.add(SEVERE_PREFIX + ex.getMessage());
        }
    }

    private static void parseRecordInto(String message, ImportBatch batch, File file) {
        try {
            AbstractMT mt = AbstractMT.parse(message);
            if (mt == null) { batch.errors++; return; }
            SwiftMessage msg = new SwiftMessage(mt, file);
            int rows = LineItemPanelModel.parseAndDecorate(msg, batch.knownKeys, batch.columnDefs).size();
            if (rows == 0) {
                batch.errors++;
                batch.prowideLog.add("[WARNING] " + tr("import.skipped", msg.mtType()));
                return;
            }
            batch.messages.add(msg);
            batch.entryCount += rows;
            batch.totalParsed++;
            String where = (file != null ? file.getName() + " " : "") + "#" + batch.totalParsed;
            batch.formatErrors.addAll(FormatCheck.check(msg, where));
        } catch (Exception ex) {
            batch.errors++;
            String text = ex.getMessage();
            if (text != null && !text.trim().isEmpty())
                batch.prowideLog.add(SEVERE_PREFIX + text);
        }
    }

    /**
     * Pads a BIC to the 12 characters of a logical terminal address: empty gives a default,
     * BIC8 gets {@code AXXX}, BIC11 gets {@code A} after the 8th character.
     */
    private static String padBic(String bic) {
        if (bic == null || bic.trim().isEmpty()) return DEFAULT_BIC;
        StringBuilder b = new StringBuilder(bic.trim().toUpperCase(Locale.ROOT));
        if (b.length() == 8)  return b + "AXXX";
        if (b.length() == 11) return b.substring(0, 8) + "A" + b.substring(8);
        if (b.length() >= 12) return b.substring(0, 12);
        while (b.length() < 12) b.append("X");
        return b.toString();
    }
}
