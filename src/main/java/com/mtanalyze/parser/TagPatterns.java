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

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Regex patterns per SWIFT tag id (e.g. {@code 20C}, {@code 98A}) used to check whether a tag's
 * content is well-formed. Loaded from {@code dict_tag_patterns.csv} (columns {@code tag;pattern;format});
 * a file {@code ~/.mtanalyze/dict_tag_patterns.csv} overrides the built-in resource.
 * Patterns may use the tokens {@code <x> <c> <a> <n> <d>} and must match the whole tag value.
 */
public final class TagPatterns {

    /** The pattern a tag value has to match and the SWIFT format it stands for. */
    public static final class Rule {
        private final Pattern pattern;
        private final String format;

        private Rule(Pattern pattern, String format) {
            this.pattern = pattern;
            this.format = format;
        }

        public String format() { return format; }
    }

    private static final String RESOURCE = "dict_tag_patterns.csv";
    private final Map<String, Rule> rules = new HashMap<>();

    public TagPatterns() {
        File userFile = new File(System.getProperty("user.home"), ".mtanalyze/" + RESOURCE);
        try (InputStream in = userFile.isFile()
                ? Files.newInputStream(userFile.toPath())
                : TagPatterns.class.getResourceAsStream("/" + RESOURCE)) {
            if (in != null) load(in);
        } catch (IOException | UncheckedIOException ex) {
            Logger.getLogger(TagPatterns.class.getName()).log(Level.WARNING, ex, () -> "Cannot read " + RESOURCE);
        }
    }

    private void load(InputStream in) throws IOException {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            br.lines().skip(1).forEach(this::loadRule);   // the first line is the header
        }
    }

    private void loadRule(String line) {
        if (line.trim().isEmpty() || line.startsWith("#")) return;
        String[] c = line.split(";", 3);
        if (c.length < 2) return;
        try {
            Pattern p = Pattern.compile(expand(c[1].trim()), Pattern.DOTALL);
            rules.put(c[0].trim().toUpperCase(Locale.ROOT), new Rule(p, c.length > 2 ? c[2].trim() : ""));
        } catch (PatternSyntaxException ex) {
            Logger.getLogger(TagPatterns.class.getName()).log(Level.WARNING, ex, () -> "Invalid pattern: " + line);
        }
    }

    private static String expand(String p) {
        return p.replace("<x>", "[A-Za-z0-9/\\-?:().,'+ ]")
                .replace("<c>", "[A-Z0-9]")
                .replace("<a>", "[A-Z]")
                .replace("<n>", "[0-9]")
                .replace("<d>", "[0-9]*,[0-9]*");
    }

    /** The rule for a tag id, or {@code null} if none is defined. */
    public Rule rule(String tag) { return tag == null ? null : rules.get(tag.toUpperCase(Locale.ROOT)); }

    /** Whether the value (line breaks normalised to {@code \n}) matches; true if no rule is defined. */
    public boolean isValid(String tag, String value) {
        Rule r = rule(tag);
        if (r == null) return true;
        String v = value == null ? "" : value.replace("\r\n", "\n").replace('\r', '\n').trim();
        return r.pattern.matcher(v).matches();
    }
}
