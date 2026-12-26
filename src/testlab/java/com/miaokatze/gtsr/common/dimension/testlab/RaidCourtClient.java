// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;

import com.miaokatze.gtsr.client.encounter.EncounterSignals;
import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.architecture.RuinsArchitecture;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterStructure;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntitySealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntityUnsealedChest;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Drive a real client's movement keys. The route is in tree-local coordinates, independent of seed and trunk height.
 */
@SideOnly(Side.CLIENT)
final class RaidCourtClient {

    private final Minecraft mc = Minecraft.getMinecraft();
    private final List<int[]> path = new ArrayList<>();
    private final RaidCourtAim aim = RaidSync.TREE && RaidSync.WATCH.equals(System.getProperty(RaidSync.KEY + "actor"))
        ? new RaidCourtAim()
        : null;
    private int previous, x, z, waypoint, arrived, cast;
    private int clicked, targetY, retry;
    private long lampStart;

    private void local(int room, int u, int v) {
        double angle = room * Math.PI / 4;
        double cos = Math.cos(angle), sin = Math.sin(angle);
        path.add(
            new int[] { (int) Math.round(112 * cos) + (int) Math.round(u * cos - v * sin),
                (int) Math.round(112 * sin) + (int) Math.round(u * sin + v * cos) });
    }

    private void route(int step) {
        path.clear();
        waypoint = arrived = cast = 0;
        if (RaidSync.TREE_FOCUS && step == 81) {
            path.add(new int[] { -18, 0 });
            return;
        }
        if (step == 71) path.add(new int[] { -42, 0 });
        if (step == 72) path.add(new int[] { 94, 0 });
        if (step == 86) {
            path.add(new int[] { -7, 0 });
            path.add(new int[] { 12, 0 });
        }
        if (step == 73) {
            local(0, -15, -7);
            local(0, -6, -7);
            local(0, -6, 0);
            local(0, 0, 0);
        }
        if (step >= 74 && step <= 81) {
            int prev = step - 74;
            local(prev, 5, 6);
            local(prev, 5, 19);
            local(prev, -4, 23);
            if (prev < 7) {
                local(prev + 1, -4, -23);
                local(prev + 1, 5, -19);
                local(prev + 1, 5, -8);
                if (prev == 0) {
                    local(1, -2, -8);
                    local(1, -2, 0);
                } else local(prev + 1, 2, 0);
            } else {
                for (int[] p : new int[][] { { 59, -56 }, { 26, -86 }, { -36, -86 }, { -76, -46 }, { -76, 0 },
                    { -55, 0 }, { -18, 0 } }) path.add(p);
            }
        }
    }

    boolean tick(int step, int ticks, boolean pilot, Map<String, Object> report) throws Exception {
        if (!(mc.theWorld.provider instanceof WorldProviderProsperityRuins)) return false;
        var p = mc.thePlayer;
        boolean scoped = step == 84 && !pilot;
        if (step != previous) {
            previous = step;
            route(step);
            if (scoped) aim.start(report);
            else {
                // The dimension grants a book on arrival. Keep the view clear without removing anyone's items.
                for (int slot = 8; slot >= 0; slot--) {
                    if (p.inventory.getStackInSlot(slot) == null) {
                        p.inventory.currentItem = slot;
                        break;
                    }
                }
            }
        }
        if (step == 70) {
            // Let EnderCore's first-visit fireworks clear the camera inside the trunk.
            if (!p.onGround || ticks < (RaidSync.TREE_FOCUS ? 300 : 40)) return false;
            x = MathHelper.floor_double(p.posX) + (RaidSync.TREE_FOCUS ? 12 : pilot ? 102 : 100);
            z = MathHelper.floor_double(p.posZ) - (pilot ? 0 : 2);
            report.put("origin", new int[] { x, z });
            return true;
        }
        if (step == RaidSync.TREE_RETURN) return useLamp(ticks, pilot, report);
        if (step == 86 && !pilot) return openTreasury(ticks, report);
        if (step <= 81 || step == 86) {
            if (!pilot) return ticks > 50;
            if (step == 86 && ticks < 50) return false;
            if (waypoint >= path.size()) {
                stop();
                return ++arrived > 14 && p.onGround;
            }
            int[] to = path.get(waypoint);
            double dx = x + to[0] + .5 - p.posX, dz = z + to[1] + .5 - p.posZ;
            if (Math.hypot(dx, dz) < .75) {
                waypoint++;
                stop();
                return false;
            }
            // Look up the two long flights. Turn on the landing before walking through a narrow doorway.
            double u = p.posX - x;
            boolean ascent = step == 72 && (u >= -38 && u < 16 || u >= 27 && u < 88);
            float pitch = ascent ? -27 : step <= 72 || step == 81 ? -7 : 3;
            float turn = MathHelper.wrapAngleTo180_float((float) Math.toDegrees(Math.atan2(-dx, dz)) - p.rotationYaw);
            p.rotationYaw += MathHelper.clamp_float(turn, -18, 18);
            p.rotationPitch += MathHelper.clamp_float(pitch - p.rotationPitch, -3, 3);
            boolean walk = Math.abs(turn) <= 18;
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindForward.getKeyCode(), walk);
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindJump.getKeyCode(), walk && p.isCollidedHorizontally);
            if (ticks % 20 == 0) {
                report.put("waypoint", waypoint);
                report.put("where", new double[] { p.posX - x, p.boundingBox.minY, p.posZ - z });
            }
            return false;
        }
        SceneBossSignal signal = EncounterSignals.scene();
        if (signal == null || signal.kind != SceneBossSignal.KING
            || signal.state != 2
            || !(mc.theWorld.getEntityByID(signal.entity) instanceof EntitySilentKing king)) return false;
        look(king.posX - p.posX, king.posZ - p.posZ, scoped ? 2 : -11);
        int expected = BossVitality.layers((86 - step) * BossVitality.KING / 4F, BossVitality.LAYER);
        if (king.getCombatPhase() != step - 81 || signal.layers() != expected) return false;
        if (signal.skill > 0 && cast == 0) {
            cast = ticks;
            report.put("skill", signal.skill);
            report.put("phase", king.getCombatPhase());
            report.put("layers", signal.layers());
        }
        return (!scoped || aim.captured()) && cast != 0 && ticks - cast >= 116;
    }

    private boolean useLamp(int ticks, boolean pilot, Map<String, Object> report) {
        var player = mc.thePlayer;
        if (lampStart != 0) {
            int[] goal = ForgottenLakeEncounterStructure.platform(x, z, 0, 0, 7);
            if (!player.onGround || Math.abs(player.posX - goal[0] - .5) > 2.01
                || Math.abs(player.posZ - goal[2] - .5) > 2.01) return false;
            if (++arrived == 1) {
                report.put("returnMs", (System.nanoTime() - lampStart) / 1000000L);
                report.put("room", 8);
            }
            return arrived >= 24;
        }
        int side = pilot ? -1 : 1;
        look(0, side, 3);
        MovingObjectPosition hit = mc.objectMouseOver;
        if (ticks < 30 || !player.onGround
            || hit == null
            || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK
            || hit.blockX != x - 45
            || hit.blockZ != z + side * 4
            || mc.theWorld.getBlock(hit.blockX, hit.blockY, hit.blockZ) != RuinsArchitecture.get("amber_lamp"))
            return false;
        for (int slot = 0; slot < 9; slot++) {
            if (player.inventory.getStackInSlot(slot) != null) continue;
            player.inventory.currentItem = slot;
            // The empty-hand click sends C08 even when there is no local activation. Only a real arrival counts.
            lampStart = System.nanoTime();
            mc.playerController.onPlayerRightClick(
                player,
                mc.theWorld,
                null,
                hit.blockX,
                hit.blockY,
                hit.blockZ,
                hit.sideHit,
                hit.hitVec);
            player.swingItem();
            return false;
        }
        throw new IllegalStateException("No free hand for the root lamp");
    }

    private boolean openTreasury(int ticks, Map<String, Object> report) {
        if (clicked == 9) return true;
        int[] c = ForgottenLakeEncounterStructure.throneChestPosition(x, z, 0, 0, clicked);
        if (targetY != 0 && mc.theWorld.getTileEntity(c[0], targetY, c[2]) instanceof TileEntityUnsealedChest) {
            report.put("clicked", ++clicked);
            targetY = retry = 0;
            return clicked == 9;
        }
        var player = mc.thePlayer;
        if (Math.abs(player.posX - c[0] + 2.5) > .25 || Math.abs(player.posZ - c[2] - .5) > .25) return false;
        look(3, 0, 24);
        MovingObjectPosition hit = mc.objectMouseOver;
        if (!player.onGround || ticks < retry
            || hit == null
            || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK
            || hit.blockX != c[0]
            || hit.blockZ != c[2]
            || !(mc.theWorld.getTileEntity(hit.blockX, hit.blockY, hit.blockZ) instanceof TileEntitySealedChest box)
            || !box.isSealReady()
            || box.getOpeningTicks() >= 0) return false;
        if (mc.playerController.onPlayerRightClick(
            player,
            mc.theWorld,
            player.getHeldItem(),
            hit.blockX,
            hit.blockY,
            hit.blockZ,
            hit.sideHit,
            hit.hitVec)) {
            player.swingItem();
            targetY = hit.blockY;
        }
        retry = ticks + 20;
        return false;
    }

    private void look(double dx, double dz, float pitch) {
        var p = mc.thePlayer;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        p.rotationYaw += MathHelper.wrapAngleTo180_float(yaw - p.rotationYaw);
        p.rotationPitch = pitch;
    }

    void stop() {
        if (aim != null) aim.stop();
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindForward.getKeyCode(), false);
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindJump.getKeyCode(), false);
    }
}
