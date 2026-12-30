// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

/** Native server fixtures. The king has its own entity and runs in SilentKingSkillContracts. */
public final class BossSkillContracts {

    private BossSkillContracts() {}

    public static void verify() throws Exception {
        FoundrySkillContracts.verify();
        HiveCombatContracts.verify();
        ObserverContracts.verify();
        CourtSkillContracts.verify();
        System.out.println("BOSS TIMELINE PASS 51 echo techniques across four arenas");
    }
}
