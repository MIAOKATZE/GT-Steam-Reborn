// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.lore;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.Arrays;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class CourtSignalTest {

    @Test
    void distantVictimsOnlyReceiveTheirOwnCancelEvenIfTheyAreInALaterBatch() {
        CourtSignal.Subject[] subjects = new CourtSignal.Subject[CourtSignal.CAPACITY + 3];
        for (int i = 0; i < subjects.length; i++) {
            subjects[i] = new CourtSignal.Subject(i, new UUID(0, i), i, 60, 2, 1.62F, 48, 0);
        }
        var actors = Arrays.asList(subjects);
        for (CourtSignal.Subject s : actors) {
            assertSame(s, CourtSignal.distantRelease(CourtSignal.CANCEL, actors, s.entity(), s.id()));
            assertNull(CourtSignal.distantRelease(CourtSignal.STRIKE, actors, s.entity(), s.id()));
            assertNull(CourtSignal.distantRelease(CourtSignal.STOP, actors, s.entity(), s.id()));
            assertNull(CourtSignal.distantRelease(CourtSignal.CANCEL, actors, s.entity() + 1, s.id()));
            assertNull(CourtSignal.distantRelease(CourtSignal.CANCEL, actors, s.entity(), new UUID(1, s.entity())));
        }
    }
}
