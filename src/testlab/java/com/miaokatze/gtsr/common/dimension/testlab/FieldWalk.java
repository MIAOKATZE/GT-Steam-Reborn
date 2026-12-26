// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.play.client.C0BPacketEntityAction;
import net.minecraft.pathfinding.PathEntity;
import net.minecraft.pathfinding.PathPoint;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.WorldServer;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityResidualOathguard;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterStructure;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntitySealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterData;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterPlanner;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSite;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterWorldgen;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.TileRemasterNode;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Survival walks from generated entrances. Record assisted guard trials and pit clearance separately. */
@SideOnly(Side.CLIENT)
final class FieldWalk {

    int number, capture;
    String site;
    String[] goals;
    boolean hatch, guardTrial, clearPit;
    private CombatAudition audition;
    private List<String> pitHits;

    static FieldWalk listen(JsonObject json) {
        FieldWalk walk = parse(json);
        boolean foundry = walk.number == 1 && "fallen_foundry".equals(walk.site);
        require(foundry || walk.number == 3 && "forgotten_lake_court".equals(walk.site), "Unexpected audition");
        walk.audition = new CombatAudition(foundry);
        walk.capture = foundry ? 320 : 150;
        return walk;
    }

    static FieldWalk sentry(RaidArena court) {
        FieldWalk walk = new FieldWalk();
        walk.number = 3;
        walk.site = "forgotten_lake_court";
        walk.audition = new CombatAudition(court);
        walk.capture = 150;
        return walk;
    }

    private int groundedSneakTicks;
    private transient volatile boolean crouched;
    private transient int unacknowledged;
    private transient boolean sentAction;
    private volatile boolean usedClientAction;
    private List<String> platforms;
    private transient int previous = -1;
    private static final int ROOM = 7;
    private FieldBrood brood;
    private transient volatile Stop watch;
    private List<String> seals;

    private transient RemasterPlanner.NearestSearch search;
    private transient RemasterSite anchor;
    private transient RaidArena lake;
    private transient int cx, cz, loaded, index, retries, steps, still, searchTicks;
    private transient PathEntity path;
    private transient int[] start;
    private transient double lastX, lastY, lastZ;
    private transient int linger;
    private transient volatile int clip = -1;
    private transient final List<Stop> stops = new ArrayList<>();
    private transient volatile Stop next, reading;
    private transient Stop clicked;
    private transient volatile boolean sneak;
    private transient int waiting;
    private transient volatile boolean arrived;
    private transient volatile int reached;
    private transient int pictured;

    static FieldWalk parse(JsonObject json) {
        FieldWalk walk = new Gson().fromJson(json, FieldWalk.class);
        require(
            walk.number > 0 && walk.number <= 76
                && walk.site != null
                && walk.site.matches("[a-z0-9_]+")
                && walk.goals != null
                && walk.goals.length >= 1
                && walk.goals.length <= 12
                && walk.capture >= 0
                && walk.capture <= 160,
            "Invalid route");
        require(!walk.hatch || walk.number == 2 && "subsided_factory".equals(walk.site), "Wrong nursery");
        require(!walk.clearPit || walk.hatch, "Only the factory hatch trial may clear its pit");
        require(!walk.guardTrial || "forgotten_lake_court".equals(walk.site), "Wrong tree guard trial");
        return walk;
    }

    private static final class Stop {

        final int x, y, z;
        int[] block;
        boolean elite;
        String audit;
        final String name;
        final double range;

        Stop(int[] pos, String name, double range) {
            x = pos[0];
            y = pos[1];
            z = pos[2];
            this.name = name;
            this.range = range;
        }

        boolean reached(EntityPlayer actor) {
            return Math.abs(actor.boundingBox.minY - y) <= 1.2
                && Math.hypot(actor.posX - x - .5, actor.posZ - z - .5) <= range;
        }
    }

    boolean locate(WorldServer world, Map<String, Object> report) {
        require(++searchTicks <= 1600, "Site lookup timeout");
        if (audition != null) {
            start = audition.start(world, report);
            return start != null;
        }
        if (site.equals("forgotten_lake_court")) {
            if (lake == null) {
                lake = new RaidArena();
                lake.locate(world, RaidArena.Arena.KING);
            }
            if (!lake.prepare(report)) return false;
            int[] a = lake.anchor();
            if (guardTrial) {
                int[] dims = ForgottenLakeEncounterStructure.encounterDimensions(world, a[0], a[2]);
                int[] room = ForgottenLakeEncounterStructure.platform(a[0], a[2], dims[0], dims[1], ROOM);
                if (loaded < 16) {
                    RaidServer.load(world, (room[0] >> 4) + loaded % 4 - 1, (room[2] >> 4) + loaded / 4 - 1);
                    loaded++;
                    return false;
                }
                start = ForgottenLakeEncounterStructure.platformEntrance(a[0], a[2], dims[0], dims[1], ROOM);
                room[1]++;
                stops.add(new Stop(room, "last-platform", 9.5));
                platforms = new ArrayList<>();
                return true;
            }
            start = new int[] { a[0] - 34, a[1], a[2] };
            stops.add(new Stop(new int[] { a[0] - 8, a[1], a[2] }, "king", 1.2));
            return true;
        }
        if (anchor == null) {
            if (search == null) search = RemasterPlanner
                .beginNearest(world.getSeed(), site, 0, 0, 16, candidate -> RemasterWorldgen.allowed(world, candidate));
            long limit = System.nanoTime() + 4000000L;
            while (!search.done() && System.nanoTime() < limit) search.step();
            if (!search.done()) return false;
            anchor = search.result();
            require(anchor != null, "Missing site " + site);
            start = new int[] { anchor.entryX(), anchor.entryY(), anchor.entryZ() };
            if (number >= 65) start[2] -= 2;
            cx = start[0] >> 4;
            cz = start[2] >> 4;
            report.put("owner" + number, anchor.id());
        }
        if (loaded < 16) {
            RaidServer.load(world, cx + loaded % 4 - 1, cz + loaded / 4 - 1);
            loaded++;
            return false;
        }
        for (String name : goals) {
            if ("ruin_ticket_hall-record".equals(name)) {
                // Walk around the 1.5-block queue rails. Vanilla treats the custom rails as a jump.
                for (int[] cell : new int[][] { { 1, 18 }, { 13, 18 }, { 13, 16 } }) stops.add(
                    new Stop(
                        new int[] { anchor.x + cell[0], anchor.y + 1, anchor.z + cell[1] },
                        "queue-" + cell[0] + "-" + cell[1],
                        .22));
            }
            // The native pathfinder cannot reach the weaving console 40 blocks below the surface in
            // one query. Follow the authored switchbacks to the receiving floor, then the pit ramp.
            if ("weaving-log".equals(name)) {
                factoryRoute(0, 4, 12);
                factoryRoute(1, 2, 6);
            } else if ("factory-boss".equals(name)) factoryRoute(2, 0, 2);
            if (name.equals("@return")) {
                stops.add(new Stop(start, name, .8));
                continue;
            }
            String audit = name;
            if ("@public".equals(name) || "@vault".equals(name)) {
                require(number == 55 && "pressure_registry".equals(site), "Wrong seal trial");
                if (seals == null) seals = new ArrayList<>();
                name = FieldSeals.pick(anchor, "@vault".equals(audit));
            }
            JsonObject node = null;
            for (JsonObject candidate : RemasterRuntime.nodes(anchor))
                if (name.equals(RemasterRuntime.string(candidate, "id", ""))) node = candidate;
            for (JsonElement raw : RemasterRuntime.array(anchor.plan().metadata, "spawns")) {
                JsonObject candidate = raw.getAsJsonObject();
                if (name.equals(RemasterRuntime.string(candidate, "id", ""))) node = candidate;
            }
            require(node != null, "Missing landmark " + name);
            int[] target = RemasterRuntime.nodePosition(world, anchor, node);
            require(target != null, "No runtime coordinates for " + name);
            int[] at = target.clone();
            boolean elite = "boss".equals(RemasterRuntime.string(node, "role", ""));
            double radius = elite ? (hatch ? 13 : 6) : 2;
            if (node.has("approach") && node.get("approach")
                .isJsonArray()) {
                int[] delta = { anchor.x, anchor.y, anchor.z };
                for (int i = 0; i < 3; i++) target[i] = delta[i] + node.getAsJsonArray("approach")
                    .get(i)
                    .getAsInt();
                radius = .8;
            }
            Stop stop = new Stop(target, name, radius);
            stop.block = at;
            stop.audit = audit;
            stop.elite = elite;
            stops.add(stop);
        }
        return true;
    }

    private void factoryRoute(int section, int from, int to) {
        com.google.gson.JsonArray route = RemasterRuntime.array(anchor.plan().metadata, "routes")
            .get(section)
            .getAsJsonArray();
        for (int i = from; i <= to; i++) {
            com.google.gson.JsonArray point = route.get(i)
                .getAsJsonArray();
            int[] at = { anchor.x + point.get(0)
                .getAsInt(), anchor.y
                    + point.get(1)
                        .getAsInt()
                    + 1,
                anchor.z + point.get(2)
                    .getAsInt() };
            stops.add(new Stop(at, "passage-" + section + "-" + i, 1.25));
        }
    }

    private static boolean supported(WorldServer w, EntityPlayer actor, double x, double y, double z) {
        AxisAlignedBB body = AxisAlignedBB.getBoundingBox(x - .3, y + .002, z - .3, x + .3, y + 1.8, z + .3);
        return w.getCollidingBoundingBoxes(actor, body)
            .isEmpty()
            && !w.getCollidingBoundingBoxes(actor, body.getOffsetBoundingBox(0, -.08, 0))
                .isEmpty();
    }

    void transfer(EntityPlayerMP actor, WorldServer w) {
        double x = start[0] + .5, z = start[2] + .5;
        // Enter outside the arrival shield radius, then check support at the actual listening point.
        // Keep both transfers in one tick, as in RaidServer. No capability flags are changed.
        boolean guard = audition != null && number == 3;
        if (audition != null) {
            TestLabCommand.transfer(actor, w, x + 8, start[1] + 1, z, 0, 0);
            RaidServer.load(w, start[0] >> 4, start[2] >> 4);
        }
        for (double dy : new double[] { 0, -.5, .5, -1, 1, -1.5, 1.5, -2, 2 }) {
            double y = start[1] + dy;
            if (!supported(w, actor, x, y, z)) continue;
            TestLabCommand.transfer(actor, w, x, y, z, guard ? 180 : 0, 0);
            lastX = x;
            lastY = y;
            lastZ = z;
            return;
        }
        throw new IllegalStateException("Blocked entry " + site + " at " + x + "," + start[1] + "," + z);
    }

    boolean awaitingShield(EntityPlayerMP actor) {
        return audition != null && actor.capabilities.disableDamage;
    }

    boolean atEntry(EntityPlayer p) {
        return Math.hypot(p.posX - start[0] - .5, p.posZ - start[2] - .5) < 1.2
            && Math.abs(p.boundingBox.minY - start[1]) < 2.1;
    }

    private void path(EntityPlayerMP actor, Stop stop) {
        // The native search may yield a partial route to a long hall. Replan from its end, never warp.
        int radius = MathHelper
            .clamp_int((int) Math.ceil(Math.hypot(stop.x - actor.posX, stop.z - actor.posZ)) + 5, 10, 84);
        path = actor.worldObj.getEntityPathToXYZ(actor, stop.x, stop.y, stop.z, radius, false, false, false, true);
        require(path != null, "No walkable path toward " + stop.name);
    }

    boolean step(EntityPlayerMP actor, WorldServer w) {
        if (audition != null) {
            clip++;
            if (clip >= capture) return arrived = true;
            audition.sample(actor, w, clip);
            return false;
        }
        if (clip >= 0) clip++;
        if (arrived) {
            require(capture == 0 || clip >= 0, "Missing arrival clip " + site);
            return ++linger >= 18 && clip >= capture - 1;
        }
        require(++steps < (number == 2 ? 6000 : number == 1 ? 4000 : 1750), "Walk deadline");
        double delta = Math.hypot(actor.posX - lastX, actor.posZ - lastZ);
        require(delta < 3 && Math.abs(actor.boundingBox.minY - lastY) <= 3, "Discontinuous travel");
        lastX = actor.posX;
        lastY = actor.boundingBox.minY;
        lastZ = actor.posZ;
        Stop stop = stops.get(index);
        if (!hatch && capture > 0
            && clip < 0
            && Math.hypot(stop.x + .5 - lastX, stop.z + .5 - lastZ) <= Math.max(9, stop.range)) clip = 0;
        if (stop.reached(actor) && supported(w, actor, lastX, lastY, lastZ)) {
            next = null;
            reached = index + 1;
            if (!observe(actor, w, stop)) return false;
            reading = null;
            sneak = false;
            waiting = 0;
            if (++index == stops.size()) arrived = true;
            retries = still = 0;
            path = null;
            return false;
        }
        reading = null;
        sneak = false;
        if (delta >= .035) still = 0;
        if (++still > 35) {
            require(++retries <= 2, "Blocked approaching " + stop.name);
            path = null;
            still = 0;
        }
        if (path == null) path(actor, stop);
        while (!path.isFinished()) {
            PathPoint p = path.getPathPointFromIndex(path.getCurrentPathIndex());
            Stop point = new Stop(new int[] { p.xCoord, p.yCoord, p.zCoord }, stop.name, .54);
            if (!point.reached(actor)) {
                next = point;
                return false;
            }
            path.incrementPathIndex();
        }
        // For a one-block partial result, wait for real movement before another potentially expensive query.
        next = stop;
        if (Math.hypot(stop.x + .5 - lastX, stop.z + .5 - lastZ) > 3 && delta >= .035) path = null;
        return false;
    }

    // As in RaidCourt, assist individual attacks only after reaching the room. Never change the saved bits.
    private boolean guard(EntityPlayerMP actor, WorldServer world) {
        require(++waiting <= 200, "Guard trial timed out");
        ForgottenLakeEncounterData data = ForgottenLakeEncounterData.get(world);
        String owner = lake.owner();
        int remaining = data.remaining(owner), fallen = 0;
        int[] totals = new int[8];
        for (int room = 0; room < totals.length; room++) {
            int count = data.guardCount(owner, room);
            for (int n = 0; n < count; n++) if (!data.guardDead(owner, room, n)) totals[room]++;
            boolean clear = data.platformCleared(owner, room);
            require(clear == (totals[room] == 0), "Incorrect platform lock " + room);
            if (room == ROOM) fallen = count - totals[room];
            else require(count == totals[room] && !clear, "Neighbouring platform changed " + room);
        }
        require(
            remaining == 32 - fallen
                && (previous < 0 ? remaining == 32 : remaining == previous || remaining == previous - 1),
            "Non-sequential tree guard deaths");
        if (remaining != previous) {
            platforms.add(
                "tick=" + steps
                    + " remaining="
                    + remaining
                    + " rooms="
                    + java.util.Arrays.toString(totals)
                    + " cleared="
                    + data.platformCleared(owner, ROOM));
            previous = remaining;
        }
        if (data.platformCleared(owner, ROOM)) return true;
        if (waiting % 10 == 0) for (Object item : new ArrayList<>(world.loadedEntityList))
            if (item instanceof EntityResidualOathguard guard && guard.isEntityAlive()
                && owner.equals(guard.getEncounterId())
                && guard.getPlatformId() == ROOM
                && guard.attackEntityFrom(DamageSource.causePlayerDamage(actor), 100000F)) break;
        return false;
    }

    private boolean observe(EntityPlayerMP actor, WorldServer world, Stop stop) {
        if (guardTrial) return guard(actor, world);
        if (stop.block == null) return true;
        int[] at = stop.block;
        boolean factory = "subsided_factory".equals(site);
        boolean foundry = "fallen_foundry".equals(site);
        if (stop.elite) {
            if (!factory && !foundry) return true;
            if (hatch) {
                watch = stop;
                crouched = actor.isSneaking();
                if (crouched && actor.onGround) groundedSneakTicks++;
            }
            if (RemasterRuntime.bossReady(world, anchor.id())) {
                if (!hatch) return true;
                sneak = false;
                if (brood == null) brood = new FieldBrood();
                boolean ready = brood.inspect(world, at);
                if (clip < 0 && brood.started()) clip = 0;
                return ready;
            }
            require(
                factory && ++waiting <= 360,
                "No industrial wake confirmation, observed grounded crouch ticks " + groundedSneakTicks);
            if (clearPit && waiting % 10 == 1) clearPit(actor, world, at);
            sneak = true;
            return false;
        }
        Object tile = world.getTileEntity(at[0], at[1], at[2]);
        if (seals != null) {
            if (stop.audit.startsWith("@") || stop.audit.startsWith("pressure_registry-cage-"))
                seals.add(FieldSeals.inspect(anchor, world, stop.name, stop.audit, tile));
            return true;
        }
        if (number >= 65) {
            require(
                tile instanceof TileEntitySealedChest chest && anchor.id()
                    .equals(chest.getRemasterSite()) && stop.name.equals(chest.getRemasterNode()),
                "Unbound cache " + stop.name);
        } else {
            require(
                tile instanceof TileRemasterNode station && anchor.id()
                    .equals(station.siteId) && stop.name.equals(station.nodeId),
                "Unbound station " + stop.name);
        }
        if (factory || foundry) {
            if (RemasterData.get(world)
                .state(anchor.id())
                .getInteger("industrialAwakening") > (factory ? 0 : index)) return true;
            require(++waiting <= 100, "No interaction acknowledgement " + stop.name);
            reading = stop;
            return false;
        }
        return true;
    }

    // Only minor defenders on the floor around this factory. Never touch the nest, its brood or the site ledger.
    private void clearPit(EntityPlayerMP player, WorldServer world, int[] at) {
        if (pitHits == null) pitHits = new ArrayList<>();
        for (Object item : new ArrayList<>(world.loadedEntityList)) {
            if (!(item instanceof EntityOldEcho unit) || !unit.isEntityAlive()
                || !unit.getKind()
                    .isMinor()
                || !anchor.id()
                    .equals(unit.getEncounterId())
                || Math.abs(unit.posY - at[1]) > 5
                || Math.hypot(unit.posX - at[0] - .5, unit.posZ - at[2] - .5) > 22) continue;
            if (unit.attackEntityFrom(DamageSource.causePlayerDamage(player), 100000F)) pitHits.add(
                "tick=" + steps + " " + unit.getKind().code + " id=" + unit.getEntityId() + " hp=" + unit.getHealth());
        }
    }

    private void read(Minecraft mc, Stop station) {
        int[] at = station.block;
        var p = mc.thePlayer;
        double x = at[0] + .5 - p.posX, y = at[1] + .5 - (p.boundingBox.minY + 1.62), z = at[2] + .5 - p.posZ;
        p.rotationYaw = (float) Math.toDegrees(Math.atan2(-x, z));
        p.rotationPitch = (float) -Math.toDegrees(Math.atan2(y, Math.hypot(x, z)));
        MovingObjectPosition hit = mc.objectMouseOver;
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK
            || hit.blockX != at[0]
            || hit.blockY != at[1]
            || hit.blockZ != at[2]
            || clicked == station) return;
        for (int slot = 8; slot >= 0; slot--) {
            if (p.inventory.getStackInSlot(slot) != null) continue;
            p.inventory.currentItem = slot;
            mc.playerController
                .onPlayerRightClick(p, mc.theWorld, null, hit.blockX, hit.blockY, hit.blockZ, hit.sideHit, hit.hitVec);
            p.swingItem();
            clicked = station;
            return;
        }
    }

    int keys(Minecraft mc) {
        EntityPlayer p = mc.thePlayer;
        if (p == null) return 0;
        if (audition != null) return audition.aim(p);
        Stop to = next;
        // On key conflicts use the normal client start/stop-sneaking messages. The server still
        // owns the stance, foot contact and every tick of the actual wake timer.
        if (sneak && !crouched && !sentAction && ++unacknowledged >= 10) {
            mc.thePlayer.sendQueue.addToSendQueue(new C0BPacketEntityAction(p, 1));
            usedClientAction = sentAction = true;
        } else if (!sneak && sentAction) {
            mc.thePlayer.sendQueue.addToSendQueue(new C0BPacketEntityAction(p, 2));
            sentAction = false;
        }
        if (arrived || mc.currentScreen != null) return 0;
        if (watch != null && to == null) {
            double dx = watch.x + .5 - p.posX, dz = watch.z + .5 - p.posZ;
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            p.rotationYaw += MathHelper.clamp_float(MathHelper.wrapAngleTo180_float(yaw - p.rotationYaw), -12, 12);
            p.rotationPitch = -4;
        }
        if (sneak) return 32;
        Stop station = reading;
        if (station != null) {
            read(mc, station);
            return 0;
        }
        if (to == null) return 0;
        double x = to.x + .5 - p.posX, z = to.z + .5 - p.posZ;
        float turn = MathHelper.wrapAngleTo180_float((float) Math.toDegrees(Math.atan2(-x, z)) - p.rotationYaw);
        p.rotationYaw += MathHelper.clamp_float(turn, -22, 22);
        double dy = to.y - p.boundingBox.minY;
        p.rotationPitch += MathHelper.clamp_float((dy > .6 ? -10 : dy < -.4 ? 23 : 5) - p.rotationPitch, -5, 5);
        if (Math.abs(turn) > 17) return 0;
        return 1 | ((dy > .6 || p.isCollidedHorizontally) && p.onGround ? 16 : 0);
    }

    String goal() {
        return arrived ? "arrived" : audition != null ? goals[0] : stops.get(index).name;
    }

    int landmark() {
        int n = reached;
        if (n <= pictured) return 0;
        pictured = n;
        return n;
    }

    // Trace-only walks retain a few first-person frames for the route review.
    private transient int sampleTick = -100;

    boolean record(int tick, EntityPlayer player) {
        if (capture > 0) return clip >= 0 && clip < capture;
        int interval = player.isCollidedHorizontally || !player.onGround ? 3 : 8;
        if (tick < 0 || tick - sampleTick < interval) return false;
        sampleTick = tick;
        return true;
    }
}
