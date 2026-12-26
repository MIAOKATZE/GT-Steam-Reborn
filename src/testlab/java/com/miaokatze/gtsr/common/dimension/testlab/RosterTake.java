// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Vec3;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** All offsets use the player's start. The selected skill is an observation, never a command to the AI. */
@SideOnly(Side.CLIENT)
final class RosterTake {

    private static final Gson JSON = new Gson();
    private static final int MELEE = 2048;
    String kind, partner;
    int skill = 1, before = 8, end;
    double range, lift;
    double[] eye, look, ally;
    float pitch;
    int partnerDelay;
    boolean cover, wounded;
    int fireAt = -1, burst, cutAt = -1;
    int stepAt = -1, until;
    String step;
    private transient int movement, fired = -1;
    private transient boolean struck;
    transient volatile int leadId = -1, allyId = -1;

    private static EchoKind live(String code) {
        EchoKind k = EchoKind.byCode(code);
        require(k.isMinor() && k.code.equals(code), "Expected an active minor echo");
        return k;
    }

    static RosterTake parse(JsonObject row) {
        RosterTake shot = JSON.fromJson(row, RosterTake.class);
        EchoKind main = live(shot.kind);
        require(shot.skill == 1 || main == EchoKind.DI11 && shot.skill == 2, "Unknown echo skill");
        require(shot.before == 8 && shot.end >= 24 && shot.end <= 180, "Invalid roster clocks");
        require(
            shot.range >= 1 && shot.range <= 14 && shot.lift >= 0 && shot.lift <= (main.flies() ? 2 : 0),
            "Invalid lead position");
        require(Math.abs(shot.pitch) <= 80, "Invalid pitch");
        if (shot.partner != null) {
            require(
                live(shot.partner) != main && shot.ally != null
                    && shot.ally.length == 2
                    && Math.abs(shot.ally[0]) <= 10
                    && shot.ally[1] >= -14
                    && shot.ally[1] <= 8
                    && shot.partnerDelay >= 0
                    && shot.partnerDelay < shot.end,
                "Invalid support position");
        }
        // Detached cameras must not own aim while the native firearm is active.
        require(shot.eye == null || shot.fireAt < 0, "Keep the armed player's own camera");
        if (shot.eye != null) {
            check(shot.eye);
            check(shot.look);
            require(Math.hypot(shot.eye[0] - shot.look[0], shot.eye[2] - shot.look[2]) >= 1, "Bad view");
        }
        require(
            shot.fireAt >= -1 && shot.burst >= 0
                && shot.burst <= 28
                && (shot.fireAt >= 0) == (shot.burst > 0)
                && shot.fireAt + shot.burst < shot.end,
            "Invalid burst");
        require(shot.cutAt == -1 || shot.fireAt < 0 && shot.cutAt >= 0 && shot.cutAt < shot.end, "Invalid strike");
        require(!shot.wounded || main == EchoKind.DI04 && shot.fireAt >= 0, "Unexpected wound");
        if (shot.step != null) {
            shot.movement = switch (shot.step) {
                case "forward" -> 1;
                case "back" -> 2;
                case "left" -> 4;
                case "right" -> 8;
                default -> throw new IllegalArgumentException("Invalid footwork");
            };
            require(shot.stepAt >= 0 && shot.until > shot.stepAt && shot.until <= shot.end, "Invalid footwork");
        }
        return shot;
    }

    private static void check(double[] v) {
        require(
            v != null && v.length == 3 && Math.abs(v[0]) <= 14 && v[1] > 0 && v[1] <= 12 && v[2] >= -16 && v[2] <= 10,
            "Bad roster camera");
    }

    Path open(Path root, int index) throws Exception {
        Path folder = Files.createDirectory(root.resolve(String.format(Locale.ROOT, "take-%02d-s%02d", index, skill)));
        Files.write(
            folder.resolve("shot.json"),
            JSON.toJson(this)
                .getBytes(StandardCharsets.UTF_8));
        return folder;
    }

    EntityOldEcho observed(Minecraft mc) {
        return mc.theWorld.getEntityByID(leadId) instanceof EntityOldEcho e && e.getKind().code.equals(kind) ? e : null;
    }

    private transient int start = Integer.MIN_VALUE;

    int input(Minecraft mc, EntityOldEcho lead, int cast) {
        if (lead == null || !lead.isEntityAlive()) return 0;
        if (start == Integer.MIN_VALUE) {
            if (lead.getSkillId() != skill) return 0;
            start = cast - lead.getSkillTicks();
        }
        int age = cast - start;
        int mask = age >= stepAt && age < until ? movement : 0;
        if (fireAt >= 0 && age >= fireAt) {
            if (fired < 0) fired = cast;
            if (cast - fired < burst) mask |= RoyalTake.FIRE;
        }
        if (cutAt >= 0 && !struck && age >= cutAt && lead.getSkillId() == skill) {
            // A spectator eye is independent of the actor's ray. Use the player's actual vanilla reach.
            Vec3 origin = mc.thePlayer.getPosition(1);
            Vec3 ray = mc.thePlayer.getLook(1);
            Vec3 end = origin.addVector(ray.xCoord * 3, ray.yCoord * 3, ray.zCoord * 3);
            if (lead.boundingBox.calculateIntercept(origin, end) != null && mc.thePlayer.canEntityBeSeen(lead)) {
                mc.thePlayer.swingItem();
                mc.playerController.attackEntity(mc.thePlayer, lead);
                struck = true;
                mask |= MELEE;
            }
        }
        return mask;
    }
}
