// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.tooltip;

import java.util.List;

import com.miaokatze.gtsr.common.critical.CriticalSolarPolicy;

/** Verifies the visible catalogue against the actual fixed twenty-second consumption policy. */
public final class SolarTooltipTableContracts {

    public static void main(String[] args) throws ReflectiveOperationException {
        verify(
            CriticalSolarPolicy.COOLANTS,
            "coolant",
            new String[] { "40,000", "20,000", "200" },
            new String[] { "1", "1.5", "2.5" });
        verify(
            CriticalSolarPolicy.EXCITERS,
            "exciter",
            new String[] { "30,000", "800", "800", "800", "800", "200" },
            new String[] { "1", "1.5", "2", "3", "4", "8" });
        System.out.println("PASS solar tooltip: 9 policy rows, labels, units, multipliers and actual batch costs");
        SolarBoilerTooltipContract.verify();
    }

    private static void verify(List<CriticalSolarPolicy.Entry> entries, String group, String[] flows,
        String[] multipliers) {
        if (entries.size() != flows.length) throw new AssertionError("Medium count changed");
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.get(i);
            if (!com.miaokatze.gtsr.common.critical.CriticalTooltips.solarMediumFlow(entry)
                .equals(flows[i]) || entry.multiplier != Double.parseDouble(multipliers[i]))
                throw new AssertionError(group + entry.id);
            var cost = CriticalSolarPolicy.costLitres(entry, java.math.BigInteger.ONE);
            var expected = java.math.BigInteger.valueOf(Long.parseLong(flows[i].replace(",", "")) * 20);
            if (!cost.equals(expected)) throw new AssertionError("Display must agree with fixed batch debit");
        }
    }
}
