// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.base;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;

class WorkerNodeNamePropertyTest {

    private static final String FACE = "\uD83D\uDE00";

    @Provide
    Arbitrary<String> names() {
        return Arbitraries.of("x", "猫", "\u00a7", " ", "\t", "\u0000", FACE, "\uD83D", "\uDE00")
            .list()
            .ofMaxSize(80)
            .map(parts -> String.join("", parts));
    }

    @Example
    void cutBeforeAPairOrTrailingSpace() {
        String prefix = "abcdefghijklmnopqrstuvw";
        assertEquals(prefix, WorkerNodeName.clean(prefix + FACE));
        assertEquals(prefix, WorkerNodeName.clean(prefix + " b"));
        assertEquals("", WorkerNodeName.clean(null));
        assertEquals("a猫 b", WorkerNodeName.clean(" \u00a7a猫 b\t"));
    }

    @Property(tries = 200)
    void idempotentAndRoundTripsOnTheWire(@ForAll("names") String raw) {
        String clean = WorkerNodeName.clean(raw);
        assertTrue(clean.length() <= 24);
        assertFalse(clean.contains("\u00a7"));
        assertEquals(clean.trim(), clean);
        assertEquals(clean, WorkerNodeName.clean(clean));
        assertEquals(clean, new String(clean.getBytes(UTF_8), UTF_8));
    }

    @Property(tries = 200)
    void supplementaryCharactersAreAtomic(@ForAll @IntRange(min = 0, max = 0xFFFFF) int offset,
        @ForAll @IntRange(min = 0, max = 24) int width) {
        String prefix = "abcdefghijklmnopqrstuvwx".substring(0, width);
        String pair = new String(Character.toChars(0x10000 + offset));
        assertEquals(width <= 22 ? prefix + pair : prefix, WorkerNodeName.clean(prefix + pair + " "));
    }
}
