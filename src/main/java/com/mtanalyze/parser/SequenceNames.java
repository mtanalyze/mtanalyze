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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sequence designators ({@code A}, {@code A1}, {@code B1a}, {@code E1} ...) of one MT type,
 * taken from the sequence classes of the Prowide message object ({@code MT547.SequenceE1} and so on).
 * A sequence is identified by its 16R name and the designator of its parent sequence, because the
 * same 16R name (e.g. {@code LINK}) can occur at several places of one message type.
 */
public final class SequenceNames {

    /** Used when the message type is unknown to Prowide: sequences keep their 16R name. */
    public static final SequenceNames NONE = new SequenceNames(new HashMap<>());

    private static final Map<Class<?>, SequenceNames> CACHE = new ConcurrentHashMap<>();

    /** 16R name to the designators of all sequences with that name. */
    private final Map<String, List<String>> byName;

    private SequenceNames(Map<String, List<String>> byName) {
        this.byName = byName;
    }

    public static SequenceNames forMessage(AbstractMT mt) {
        return CACHE.computeIfAbsent(mt.getClass(), SequenceNames::read);
    }

    private static SequenceNames read(Class<?> mtClass) {
        Map<String, List<String>> byName = new HashMap<>();
        for (Class<?> nested : mtClass.getDeclaredClasses()) {
            String simple = nested.getSimpleName();
            if (!simple.startsWith("Sequence")) continue;
            try {
                String name = (String) nested.getField("START_END_16RS").get(null);
                byName.computeIfAbsent(name, k -> new ArrayList<>()).add(simple.substring("Sequence".length()));
            } catch (ReflectiveOperationException | ClassCastException ex) {
                // not a sequence class with a 16R name - ignore
            }
        }
        return byName.isEmpty() ? NONE : new SequenceNames(byName);
    }

    /**
     * Designator of the sequence opened by {@code :16R:name} inside the sequence {@code parent}
     * ({@code ""} for the top level). Falls back to the 16R name if the message type does not define it.
     */
    public String designator(String parent, String name) {
        List<String> candidates = byName.get(name);
        if (candidates == null) return name;
        for (String d : candidates)
            if (parentOf(d).equals(parent)) return d;
        return candidates.size() == 1 ? candidates.get(0) : name;
    }

    /** The designator without its last part: {@code B1a2A} gives {@code B1a2}, {@code E1} gives {@code E}. */
    static String parentOf(String designator) {
        int i = designator.length() - 1;
        if (Character.isDigit(designator.charAt(i))) {
            while (i > 0 && Character.isDigit(designator.charAt(i - 1))) i--;
        }
        return designator.substring(0, i);
    }

    /** Designator of the enclosing sequence for every data tag of {@code block4} ({@code ""} outside sequences). */
    public Map<Tag, String> designatorsByTag(SwiftTagListBlock block4) {
        Map<Tag, String> result = new IdentityHashMap<>();
        Deque<String> stack = new ArrayDeque<>();
        for (Tag t : block4.getTags()) {
            if ("16R".equals(t.getName())) {
                stack.push(designator(stack.isEmpty() ? "" : stack.peek(), value(t)));
            } else if ("16S".equals(t.getName())) {
                if (!stack.isEmpty()) stack.pop();
            } else {
                result.put(t, stack.isEmpty() ? "" : stack.peek());
            }
        }
        return result;
    }

    private static String value(Tag t) {
        return t.getValue() != null ? t.getValue().trim() : "";
    }
}
