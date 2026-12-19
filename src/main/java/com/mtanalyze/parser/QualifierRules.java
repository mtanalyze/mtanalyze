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

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The codes a qualifier may have, by message type, sequence, tag and qualifier, from
 * {@code dict_qualifier_rules.csv} (columns {@code mt;sequence;tag;qualifier;codes}).
 * An empty mt or sequence matches any; the most specific row wins. A qualifier without a row
 * is not checked. Used for the validation findings only.
 */
public final class QualifierRules {

    private final Map<String, Set<String>> rules = new HashMap<>();

    public QualifierRules() {
        HintDictionary.loadCsvFromFileOrResource("/dict_qualifier_rules.csv", 5, this::register);
    }

    private void register(String[] c) {
        Set<String> codes = new HashSet<>();
        for (String code : c[4].split("\\|")) {
            if (!code.trim().isEmpty()) codes.add(code.trim().toUpperCase());
        }
        rules.put(key(c[0], c[1], c[2], c[3]), codes);
    }

    private static String key(String mt, String sequence, String tag, String qualifier) {
        return mt.trim() + '\t' + sequence.trim().toUpperCase() + '\t' + tag.trim().toUpperCase()
                + '\t' + qualifier.trim().toUpperCase();
    }

    /**
     * The allowed codes of the qualifier in that place; empty when no row covers it, which means the
     * qualifier is not checked.
     * {@code mt} is the three digits ("535"), {@code sequence} the innermost open sequence.
     */
    public Set<String> allowedCodes(String mt, String sequence, String tag, String qualifier) {
        for (String m : Arrays.asList(mt, "")) {
            for (String s : Arrays.asList(sequence, "")) {
                Set<String> codes = rules.get(key(m, s, tag, qualifier));
                if (codes != null) return Collections.unmodifiableSet(codes);
            }
        }
        return Collections.emptySet();
    }
}
