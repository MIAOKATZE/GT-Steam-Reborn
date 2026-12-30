// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
