// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui.mui2.hub;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.set;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.util.Locale;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.LongRange;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodNode;

import com.miaokatze.gtsr.common.terminal.CacheHubTerminalData.CacheNodeInfo;

/** Guards historical commit bf28ae79 (hub text formatting, unit suffixes, and header ellipsis contract). */
class HubClientTextFormattingPropertyTest {

    @Property(tries = 200)
    void amountFormatsNonNegativeValuesWithExpectedSuffix(
        @ForAll @LongRange(min = 0, max = 100_000_000_000L) long value) {
        String formatted = HubClientText.amount(value);
        assertFalse(formatted.isEmpty());
        if (value >= 1_000_000_000L) {
            assertEquals(String.format(Locale.ROOT, "%.1fG", value / 1_000_000_000d), formatted);
            assertTrue(formatted.endsWith("G"));
        } else if (value >= 1_000_000L) {
            assertEquals(String.format(Locale.ROOT, "%.1fM", value / 1_000_000d), formatted);
            assertTrue(formatted.endsWith("M"));
        } else if (value >= 1_000L) {
            assertEquals(String.format(Locale.ROOT, "%.1fK", value / 1_000d), formatted);
            assertTrue(formatted.endsWith("K"));
        } else {
            assertEquals(Long.toString(value), formatted);
        }
    }

    @Property(tries = 200)
    void negativeAmountsRenderVerbatimWithoutSuffix(@ForAll @LongRange(min = -1_000_000_000L, max = -1L) long value) {
        assertEquals(Long.toString(value), HubClientText.amount(value));
    }

    @Property(tries = 200)
    void nonEmptyRowNameTakesPrecedenceAndNullRowUsesEmDash(@ForAll String rawName) throws Exception {
        assertEquals("\u2014", HubClientText.name(null));
        if (rawName.isEmpty()) return;
        CacheNodeInfo info = allocate(CacheNodeInfo.class);
        set(info, "name", rawName);
        set(info, "type", "steam");
        HubTerminalViewState.Row row = new HubTerminalViewState.Row(info, null);
        assertEquals(rawName, HubClientText.name(row));
    }

    @Example
    void clientHeaderLineUsesEllipsisConstant() throws Exception {
        ClassNode node = new ClassNode();
        try (InputStream in = HubClientText.class.getResourceAsStream("HubClientText.class")) {
            assertNotNull(in);
            new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        MethodNode method = node.methods.stream()
            .filter(m -> "clientHeaderLine".equals(m.name))
            .findFirst()
            .orElse(null);
        assertNotNull(method);
        boolean foundEllipsis = false;
        for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (insn instanceof LdcInsnNode ldc && "\u2026".equals(ldc.cst)) {
                foundEllipsis = true;
                break;
            }
        }
        assertTrue(foundEllipsis);
    }
}
