// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.base;

/** Rename requests only. Existing display.Name tags remain untouched on load. */
public final class WorkerNodeName {

    private static final int LIMIT = 24;

    private WorkerNodeName() {}

    public static String clean(String name) {
        if (name == null || name.isEmpty()) return "";
        StringBuilder result = new StringBuilder(LIMIT);
        for (int i = 0; i < name.length() && result.length() < LIMIT;) {
            int cp = name.codePointAt(i);
            int units = Character.charCount(cp);
            i += units;
            if (cp == '\u00a7' || (cp <= ' ' && result.length() == 0)) continue;
            if (units == 1 && Character.isSurrogate((char) cp)) continue;
            if (result.length() + units > LIMIT) break;
            result.appendCodePoint(cp);
        }
        return result.toString()
            .trim();
    }
}
