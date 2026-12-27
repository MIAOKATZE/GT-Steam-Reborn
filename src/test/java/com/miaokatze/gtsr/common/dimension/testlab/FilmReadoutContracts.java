// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.set;

import net.minecraft.entity.player.EntityPlayer;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;

/** Both the paired recorder and the integrated server read the very same active caster. */
public final class FilmReadoutContracts {

    private FilmReadoutContracts() {}

    public static void court(EntityOldEcho boss, EntityPlayer actor) throws Exception {
        FilmStage recorder = new FilmStage("do-01");
        Object combat = get(boss, "court");
        set(recorder, "combat", combat);
        set(recorder, "echo", boss);
        recorder.boss = boss;
        int tick = boss.getSkillTicks();
        var trace = recorder.footprints();
        var row = recorder.judgment(tick, actor)
            .split("\t", -1);
        check(trace.length == 1 && trace[0] == get(combat, "basis"), "court telegraph identity");
        check(row.length == 6 && Integer.parseInt(row[2]) == boss.courtSentences(actor), "verdict column");
        check(Integer.parseInt(row[3]) == boss.getSkillId() && Integer.parseInt(row[4]) == tick, "cast clock");
        if (boss.getSkillId() == 0) {
            check(trace[0] == null && row[5].isEmpty(), "idle caster retained a plane");
        } else {
            var g = trace[0];
            check(g != null && row[5].equals(g.x + "," + g.y + "," + g.z + "," + g.tx + "," + g.tz), "anchor row");
        }
    }
}
