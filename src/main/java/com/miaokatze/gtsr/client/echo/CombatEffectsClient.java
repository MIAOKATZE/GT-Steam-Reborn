// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.network.INetHandler;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.opengl.GL11;

import com.github.bsideup.jabel.Desugar;
import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtsr.client.echo.BossFieldMesh.Style;
import com.miaokatze.gtsr.client.encounter.CubeRuneParticle;
import com.miaokatze.gtsr.client.encounter.TechniqueMaterial;
import com.miaokatze.gtsr.client.encounter.WorldRadiance;
import com.miaokatze.gtsr.client.network.ClientRecipientIdentity;
import com.miaokatze.gtsr.client.weapons.PortableWeaponClient;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoCombatProjectile;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.TechniqueSlots;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionRenderer;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
public final class CombatEffectsClient
    implements CombatEffects.Receiver, net.minecraft.client.resources.IResourceManagerReloadListener {

    @Desugar
    private record CastKey(UUID source, int sequence) {}

    private final Map<CastKey, Visual> active = new java.util.LinkedHashMap<>();
    private final BossFieldMesh mesh = new BossFieldMesh(this::floor);
    private final BlockMotionRenderer blocks = new BlockMotionRenderer();
    private int probesLeft = ArenaSurface.PROBES_PER_TICK;
    private WorldClient world;
    private ClientRecipientIdentity.Audience audience;
    private final Map<UUID, Integer> latest = new java.util.LinkedHashMap<>();
    private final double[] particlePoint = new double[2];
    private static final java.util.List<BattlefieldLayer> LAYERS = new java.util.ArrayList<>();
    private final BattlefieldScenes scenery = new BattlefieldScenes();
    private static boolean registered;
    private static int sceneDraws, sceneVertices, sceneDropped, sceneTiles;

    /** Last world pass. These do not include the independent attack telegraphs or Core's contact tiles. */
    public static int sceneDraws() {
        return sceneDraws;
    }

    public static int shadedDraws() {
        return TechniqueMaterial.RUIN.uses();
    }

    public static int sceneVertices() {
        return sceneVertices;
    }

    public static int sceneDropped() {
        return sceneDropped;
    }

    public static int sceneTiles() {
        return sceneTiles;
    }

    /** Called during client setup only. Each accepted edge is dispatched independently of render frequency. */
    public static void layer(BattlefieldLayer layer) {
        if (!LAYERS.contains(layer)) LAYERS.add(layer);
    }

    /** Replayed edges carry the remainder only. Normalise the clock span without changing their remaining time. */
    static int span(Style boss, int skill, CombatEffects.Signal s, int left) {
        if (boss == Style.MIRROR && s.direction != 2) {
            int contact = ObserverClock.contact(skill, 0);
            return s.stage == 0 ? contact : ObserverClock.end(skill) - contact;
        }
        if (boss == Style.COURT) {
            if (skill == CourtClock.FOLD)
                return s.stage == 0 ? CourtClock.FOLD_START : CourtClock.end(CourtClock.FOLD) - CourtClock.FOLD_START;
            if (s.stage == 0) return Math.max(left, CourtClock.zoneContact(skill, s.sequence & 31));
        }
        if (boss == Style.HIVE) return HiveClock.span(skill, s.direction, s.stage);
        if (boss == Style.FOUNDRY && skill >= 3 && skill <= 10) return s.stage == 0 ? FoundryClock.contact(skill, 0)
            : FoundryClock.end(skill) - FoundryClock.contact(skill, 0);
        if (boss == Style.FOUNDRY && (skill == 1 || skill == 2 || skill == FoundryClock.SUNDER)) {
            if (s.stage == 0)
                return FoundryClock.contact(skill, s.direction) - FoundryClock.warning(skill, s.direction);
            return skill == 2 ? FoundryClock.CHARGE_STEPS + 1 : 10;
        }
        if (s.stage == 0) {
            if (boss == Style.ROYAL && skill == EntitySilentKing.SKILL_THRONE) return RoyalGravity.FIRST;
            if (boss == Style.ROYAL && skill == EntitySilentKing.SKILL_VERDICT) {
                int beat = (s.sequence & 31) / 4;
                return RoyalGravity.verdict(beat) - RoyalGravity.warning(beat);
            }
        }
        return left;
    }

    private static final class Visual {

        final CombatEffects.Signal signal;
        final Style boss;
        final SquadMark mark;
        final int skill, duration, windup;
        final boolean external;
        ArenaSurface surface;
        CombatGeometry swept;
        boolean passed, sampled, resample, touching;
        int settling = -1;
        int left;

        Visual(CombatEffects.Signal s, Entity source) {
            signal = s;
            left = s.duration;
            if (source instanceof EntitySilentKing) {
                boss = Style.ROYAL;
                skill = s.skill != 0 ? s.skill : ((EntitySilentKing) source).getSkillId();
            } else if (source instanceof EntityOldEcho) {
                EntityOldEcho echo = (EntityOldEcho) source;
                EchoKind kind = echo.getKind();
                boss = kind == EchoKind.DC02 ? Style.FOUNDRY
                    : kind == EchoKind.DC08 ? Style.HIVE
                        : kind == EchoKind.DO02 ? Style.MIRROR : kind == EchoKind.DO01 ? Style.COURT : null;
                skill = s.skill != 0 ? s.skill : echo.getSkillId();
            } else {
                boss = null;
                skill = 0;
            }
            mark = boss == null ? SquadMark.forAttack(
                source instanceof EntityOldEcho mob ? mob.getKind() : null,
                s.geometry,
                source instanceof EchoCombatProjectile) : null;
            external = boss == Style.MIRROR || boss == Style.COURT && skill != CourtClock.FOLD
                || boss == Style.FOUNDRY && skill >= 3 && skill <= 10
                || boss == Style.ROYAL && skill != EntitySilentKing.SKILL_THRONE
                    && skill != EntitySilentKing.SKILL_VERDICT;
            boolean folded = boss == Style.COURT && skill == CourtClock.FOLD && s.stage == 0;
            if (folded) left = Math.min(left, CourtClock.FOLD_START);
            duration = span(boss, skill, s, left);
            windup = external ? 0
                : boss == Style.COURT ? CourtClock.FREEZE
                    : boss != Style.ROYAL ? 0 : skill == EntitySilentKing.SKILL_THRONE ? ArenaSurface.DRIFT : 9;
        }

        void sync(EntitySilentKing king) {
            if (king.getSkillId() != skill) return;
            boolean warning = signal.stage == 0;
            int tick = king.getSkillTicks();
            if (skill == EntitySilentKing.SKILL_THRONE)
                left = RoyalGravity.remaining(signal.sequence, warning, duration, tick);
            else {
                int contact = RoyalGravity.verdict((signal.sequence & 31) / 4);
                left = duration - Math.max(0, tick - contact + (warning ? duration : 0));
            }
        }

        void court(EntityOldEcho echo) {
            if (echo.getSkillId() != skill) return;
            int contact = CourtClock.zoneContact(skill, signal.sequence & 31);
            if (contact < 0) return;
            int elapsed = echo.getSkillTicks() - contact;
            int remaining = signal.stage == 0 ? -elapsed : duration - Math.max(0, elapsed);
            left = Math.min(sampled ? left + 1 : signal.duration, remaining);
        }

        void mirror(EntityOldEcho echo) {
            if (echo.getSkillId() != skill) return;
            if (signal.direction == 2) return;
            int contact = ObserverClock.contact(skill, 0);
            if (contact < 0) return;
            int elapsed = echo.getSkillTicks() - contact;
            left = Math.min(duration, signal.stage == 0 ? -elapsed : duration - Math.max(0, elapsed));
        }

        void hive(EntityOldEcho echo) {
            if (echo.getSkillId() != skill) return;
            int tick = HiveClock.beat(skill, signal.sequence, signal.direction);
            int contact = HiveClock.contact(skill, tick);
            if (contact < 0) return;
            int elapsed = echo.getSkillTicks() - contact;
            left = Math.min(signal.duration, signal.stage == 0 ? -elapsed : duration - Math.max(0, elapsed));
        }

        void foundry(EntityOldEcho echo) {
            touching = false;
            if (settling >= 0 || echo.getSkillId() != skill) return;
            int contact = FoundryClock.contact(skill, signal.direction);
            if (contact < 0) return;
            int elapsed = echo.getSkillTicks() - contact;
            left = Math.min(signal.duration, signal.stage == 0 ? -elapsed : duration - Math.max(0, elapsed));
            // The watcher can reach contact one frame before the impact packet. These two hits keep their
            // original footprint. Never substitute the long warning lane for the moving shoulder.
            if (signal.stage == 0 && elapsed == 0 && skill != 2 && FoundryContact.accepts(skill, signal.geometry)) {
                touching = true;
                left = 1;
            }
            if (skill != 2 || signal.stage != 1) return;
            if (elapsed >= duration) return;
            swept = ArenaSurface.sweep(signal.geometry, echo.lastTickPosX, echo.lastTickPosZ, echo.posX, echo.posZ);
            if (swept != null && surface != null) surface.advanceCharge(swept, duration - left);
        }

        /** Remove the hot strip immediately. Only previously displaced paving may finish its return. */
        boolean brake() {
            if (boss != Style.FOUNDRY || skill != 2 || signal.stage != 1 || surface == null) return false;
            swept = null;
            if (settling < 0) settling = ArenaSurface.TRACK_RETURN;
            return true;
        }
    }

    public static void register() {
        if (registered) return;
        registered = true;
        CombatEffectsClient c = new CombatEffectsClient();
        CombatEffects.receiver = c;
        MinecraftForge.EVENT_BUS.register(c);
        MinecraftForge.EVENT_BUS.register(new WorldRadiance());
        FMLCommonHandler.instance()
            .bus()
            .register(c);
        net.minecraft.client.resources.IResourceManager manager = Minecraft.getMinecraft()
            .getResourceManager();
        if (manager instanceof net.minecraft.client.resources.IReloadableResourceManager)
            ((net.minecraft.client.resources.IReloadableResourceManager) manager).registerReloadListener(c);
    }

    public void onResourceManagerReload(net.minecraft.client.resources.IResourceManager manager) {
        Minecraft mc = Minecraft.getMinecraft();
        // A loader may notify from a worker. Program deletion and live surface replacement both own GL state.
        if (!mc.func_152345_ab()) {
            mc.func_152344_a(() -> reloadEffects(mc));
            return;
        }
        reloadEffects(mc);
    }

    private void reloadEffects(Minecraft mc) {
        TechniqueMaterial.reload();
        if (world == null || world != mc.theWorld || mc.thePlayer == null || audience != null && !audience.current()) {
            reset(null);
            return;
        }
        // In-world resource changes replace icons, not the cast, its sounds, or its last accepted sequence.
        scenery.reload(world);
        for (Visual v : active.values()) {
            if (v.surface != null) {
                v.surface = null;
                v.resample = true;
            }
        }
    }

    private void reset(WorldClient next) {
        active.clear();
        scenery.clear();
        sceneDraws = sceneVertices = sceneDropped = sceneTiles = 0;
        for (BattlefieldLayer layer : LAYERS) layer.reset();
        latest.clear();
        probesLeft = ArenaSurface.PROBES_PER_TICK;
        stamp++;
        world = next;
        audience = null;
    }

    @Override
    public void receive(final CombatEffects.Signal s, INetHandler source) {
        final ClientRecipientIdentity.Audience recipient = ClientRecipientIdentity
            .capture(source, s.dimension, s.player);
        if (recipient == null) return;
        final Minecraft mc = Minecraft.getMinecraft();
        mc.func_152344_a(new Runnable() {

            public void run() {
                if (!recipient.current()) return;
                WorldClient received = mc.theWorld;
                Entity e = received.getEntityByID(s.entity);
                if (e == null || !e.getUniqueID()
                    .equals(s.source) || e.isDead || !TechniqueSlots.matches(e, s.skill)) return;
                if (audience == null || !audience.current()) {
                    reset(received);
                    audience = recipient;
                }
                if (e instanceof EntitySilentKing && s.skill == EntitySilentKing.SKILL_VERDICT
                    && (s.sequence & 31) / 4 >= 5) return;
                CastKey key = new CastKey(s.source, s.sequence);
                Visual old = active.get(key);
                Integer last = latest.get(s.source);
                int serial = s.sequence / 32;
                if (last != null && serial < last && (old == null || s.stage == 0)) return;
                if (last == null || serial > last) {
                    if (latest.size() >= 128 && last == null) latest.remove(
                        latest.keySet()
                            .iterator()
                            .next());
                    latest.put(s.source, serial);
                }
                if (old != null && old.signal.stage > s.stage) return;
                if (e instanceof EntitySilentKing && s.stage == 0 && s.direction == CombatEffects.GRAVITY_REPLAY) {
                    scenery.receive(e, s);
                    return;
                }
                if (s.stage == 2 && s.duration == 0) {
                    if (old == null || !old.brake()) active.remove(key);
                } else {
                    if (active.size() >= 128 && old == null) return;
                    if (s.stage == 0 && old != null && old.boss == Style.COURT) return;
                    if (s.stage == 1 && old != null && old.signal.stage == 1) return;
                    Visual v = new Visual(s, e);
                    boolean slam = BossFieldMesh.throneSlam(v.boss, v.skill, s.sequence);
                    if (slam && s.stage == 0) return;
                    if (v.boss != null && s.stage == 1 && s.duration > 0) {
                        // A late tracker must not replay contact feedback from an earlier frame.
                        if (s.duration == v.duration
                            && !(v.boss == Style.ROYAL && v.skill == EntitySilentKing.SKILL_VERDICT
                                && (s.sequence & 31) == RoyalGravity.PRISON_SLOT))
                            com.miaokatze.gtsr.client.encounter.BattleCamera.strike(mc, s);
                        if (!slam && !v.external) {
                            if (old != null && (old.surface != null || old.sampled)) v.surface = old.surface;
                            else capture(mc, v);
                        }
                    }
                    active.put(key, v);
                }
                scenery.receive(e, s);
                for (BattlefieldLayer layer : LAYERS) layer.receive(e, s);
            }
        });
    }

    private void capture(Minecraft mc, Visual v) {
        // A moving tile is part of the contact. ArenaSurface quarters its budget on minimal particles.
        if (probesLeft == 0 || v.external
            || v.boss == Style.HIVE && v.skill != HiveClock.SPORE && v.skill != 3 && v.skill != 4 && v.skill != 14
            || v.boss == Style.COURT && v.skill == CourtClock.FOLD
            || v.boss == Style.FOUNDRY && v.skill == FoundryClock.SUNDER
            || v.boss == Style.ROYAL && v.skill == EntitySilentKing.SKILL_VERDICT
                && (v.signal.sequence & 31) == RoyalGravity.PRISON_SLOT)
            return;
        int available = ArenaSurface.MAX_TILES;
        boolean verdict = v.boss == Style.ROYAL && v.skill == EntitySilentKing.SKILL_VERDICT;
        boolean share = v.boss == Style.FOUNDRY;
        ArenaSurface[] peers = verdict ? new ArenaSurface[4] : share ? new ArenaSurface[2] : null;
        int peer = 0;
        for (Visual current : active.values()) {
            if (current.surface == null) continue;
            available -= current.surface.size;
            if (share && peer < peers.length && current.signal.source.equals(v.signal.source))
                peers[peer++] = current.surface;
            if (!verdict || !current.signal.source.equals(v.signal.source)) continue;
            if (verdict && current.skill == v.skill && current.signal.sequence / 4 == v.signal.sequence / 4)
                peers[current.signal.sequence & 3] = current.surface;
        }
        if (available <= 0) return;
        Entity eye = mc.renderViewEntity == null ? mc.thePlayer : mc.renderViewEntity;
        ArenaSurface surface = new ArenaSurface(
            v.boss,
            Math.min(probesLeft, available),
            mc.gameSettings.particleSetting);
        surface.capture(world, eye, v.signal, v.skill, peers);
        probesLeft -= surface.probes;
        if (surface.size > 0) v.surface = surface;
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || world == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (world != mc.theWorld || mc.thePlayer == null || audience != null && !audience.current()) {
            reset(null);
            return;
        }
        if (mc.isGamePaused()) return;
        probesLeft = ArenaSurface.PROBES_PER_TICK;
        if (!scenery.empty()) probesLeft -= scenery.tick(mc, Math.min(32, probesLeft));
        if (active.isEmpty()) return;
        stamp++;
        int budget = 48;
        Iterator<Visual> it = active.values()
            .iterator();
        while (it.hasNext()) {
            Visual v = it.next();
            Entity e = world.getEntityByID(v.signal.entity);
            int before = v.left;
            if (v.windup > 0 && e instanceof EntitySilentKing king) v.sync(king);
            if (v.boss == Style.FOUNDRY && e instanceof EntityOldEcho foundry) v.foundry(foundry);
            if (v.boss == Style.HIVE && e instanceof EntityOldEcho hive) v.hive(hive);
            if (v.boss == Style.MIRROR && e instanceof EntityOldEcho mirror) v.mirror(mirror);
            if (v.boss == Style.COURT && e instanceof EntityOldEcho court) v.court(court);
            // Outside the signal radius even a still-tracked boss cannot send a cancellation.
            if (--v.left < 0 && v.settling < 0) v.brake();
            if ((v.settling < 0 ? v.left < 0 : v.settling-- == 0) || e == null
                || e.isDead
                || mc.thePlayer.getDistanceSqToEntity(e) > CombatEffects.RANGE_SQUARED
                || !e.getUniqueID()
                    .equals(v.signal.source)) {
                it.remove();
                continue;
            }
            if (v.external) continue;
            if (v.resample && probesLeft > 0) {
                capture(mc, v);
                v.resample = false;
            }
            if (v.swept != null && !v.passed)
                v.passed = com.miaokatze.gtsr.client.encounter.BattleCamera.charge(mc, v.signal.entity, v.swept);
            if (v.boss == Style.COURT) {
                if (!v.sampled && v.signal.stage == 0 && v.left < CourtClock.FREEZE) {
                    v.sampled = true;
                    capture(mc, v);
                }
                continue;
            }
            if (v.windup > 0) {
                if (v.signal.stage == 0 && before > v.windup && v.left <= v.windup) capture(mc, v);
                continue;
            }
            if (v.boss == Style.FOUNDRY || v.boss == Style.HIVE || budget <= 0) continue;
            CombatGeometry g = v.signal.geometry;
            if (mc.thePlayer.getDistanceSq(g.x, g.y, g.z) > 64 * 64) continue;
            int age = v.duration - v.left;
            boolean warning = v.signal.stage == 0, impact = v.signal.stage == 1 || (v.signal.stage == 2 && age < 8);
            if (warning ? age % 6 != 0 : impact ? age % 2 != 0 : age % 6 != 0) continue;
            // Royal combinations can land again in 12 ticks. Never carry their dust across the next beat.
            boolean dust = v.boss == Style.ROYAL && impact;
            if (dust && (age > 6 || v.left < 1
                || mc.gameSettings.particleSetting == 2
                || mc.thePlayer.isUsingItem()
                || PortableWeaponClient.focusProgress() > 0)) continue;
            if (v.mark != null && (warning || age >= 4 || mc.gameSettings.particleSetting == 2)) continue;
            int count = Math.min(
                budget,
                v.mark != null ? 3 >> mc.gameSettings.particleSetting
                    : warning ? 2 : dust ? 4 >> mc.gameSettings.particleSetting : impact ? 6 : 1);
            for (int i = 0; i < count; i++) {
                double u = ((v.signal.sequence * 7L + age * 3L + i * 11L) & 255) / 256D;
                double[] pos = particlePoint;
                point(g, u, g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN ? .5 : .55, pos);
                double y = CombatGeometry.groundY(world, pos[0], g.y + 2, pos[1]);
                if (dust && (Math.abs(y - g.y) > 1 || mc.thePlayer.getDistanceSq(pos[0], y, pos[1]) < 4)) continue;
                double angle = u * Math.PI * 2;
                int tint = v.mark != null ? (i % 3 == 0 ? v.mark.light : v.mark.edge)
                    : i % 3 == 0 ? v.boss.light : v.boss.edge;
                CubeRuneParticle.emit(
                    world,
                    pos[0],
                    y + (v.mark != null ? .18 : warning ? .25 : dust ? .16 : impact ? .8 : .5),
                    pos[1],
                    impact ? Math.cos(angle) * .035 : 0,
                    warning ? .008 : .045,
                    impact ? Math.sin(angle) * .035 : 0,
                    v.mark != null ? .07 : warning ? .055 : dust ? .10 : impact ? .16 : .07,
                    (tint >> 16) / 255F,
                    (tint >> 8 & 255) / 255F,
                    (tint & 255) / 255F,
                    v.mark != null ? Math.min(v.left, 5)
                        : dust ? Math.min(v.left, 6) : warning ? 16 : impact ? 24 : 14);
                budget--;
            }
        }
    }

    private static final int MAX_VERTICES = 16384;
    private int verticesLeft;
    // Direct-mapped, bounded collision samples shared by all frames in one tick.
    private static final int CACHE_SIZE = 4096;
    private final long[] columnKeys = new long[CACHE_SIZE];
    private final double[] bases = new double[CACHE_SIZE], tops = new double[CACHE_SIZE];
    private final int[] stamps = new int[CACHE_SIZE];
    private int stamp = 1;

    @SubscribeEvent
    public void render(RenderWorldLastEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if ((sceneDraws | sceneDropped | sceneTiles) != 0) sceneDraws = sceneVertices = sceneDropped = sceneTiles = 0;
        if (active.isEmpty() && scenery.empty() || audience == null || !audience.current()) return;
        double p = event.partialTicks, ox = RenderManager.renderPosX, oy = RenderManager.renderPosY,
            oz = RenderManager.renderPosZ;
        if (!scenery.empty()) {
            RuinBatch batch = scenery.render(mc, ox, oy, oz, event.partialTicks);
            sceneDraws = batch.vertices() > 0 ? 1 : 0;
            sceneVertices = batch.vertices();
            sceneDropped = batch.dropped;
            sceneTiles = batch.tiles;
        }
        if (active.isEmpty()) return;
        if (!LAYERS.isEmpty()) for (Visual v : active.values()) {
            Entity source = world.getEntityByID(v.signal.entity);
            if (source == null || source.isDead || !v.signal.source.equals(source.getUniqueID())) continue;
            for (BattlefieldLayer layer : LAYERS) layer.render(source, v.signal, ox, oy, oz, event.partialTicks);
        }
        mesh.eye(ox + ActiveRenderInfo.objectX, oy + ActiveRenderInfo.objectY, oz + ActiveRenderInfo.objectZ);
        verticesLeft = MAX_VERTICES;
        try (com.miaokatze.gtsr.client.encounter.GlScope scope = new com.miaokatze.gtsr.client.encounter.GlScope()) {
            com.miaokatze.gtsr.client.encounter.FineRuneRenderer.unlit();
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            // Resolve imminent zones before decorative impacts and ordinary encounters.
            GL11.glShadeModel(GL11.GL_SMOOTH);
            int reserved = bosses(mc, p, true, false);
            reserved += bosses(mc, p, false, false);
            blocks.begin(mc, event.partialTicks, ox, oy, oz, verticesLeft);
            boolean shadows = false;
            try {
                for (Visual v : active.values()) {
                    if (v.surface == null) continue;
                    v.surface.emit(blocks, (v.signal.stage == 0 ? 0 : v.duration) - v.left + p);
                    shadows |= v.windup > 0 || v.boss == Style.FOUNDRY;
                }
            } finally {
                verticesLeft -= blocks.end();
            }
            if (shadows && verticesLeft > 0) {
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                GL11.glDisable(GL11.GL_ALPHA_TEST);
                GL11.glBegin(GL11.GL_TRIANGLES);
                try {
                    for (Visual v : active.values()) {
                        if (v.surface == null || v.windup == 0 && v.boss != Style.FOUNDRY) continue;
                        verticesLeft -= v.surface
                            .drawShadows((v.signal.stage == 0 ? 0 : v.duration) - v.left + p, verticesLeft);
                    }
                } finally {
                    GL11.glEnd();
                }
            }
            if (reserved > 0) {
                // Depth-test against the moving wood. The new inner rim takes precedence over the spent disk.
                verticesLeft += reserved;
                bosses(mc, p, false, true);
                bosses(mc, p, true, true);
            }
            if (verticesLeft > 0) squad(mc, p, true);
            if (verticesLeft > 0) squad(mc, p, false);
        }
    }

    private void squad(Minecraft mc, double partial, boolean warning) {
        for (Visual v : active.values()) {
            if (v.mark == null || (v.signal.stage == 0) != warning) continue;
            CombatGeometry g = v.signal.geometry;
            double distance = mc.thePlayer.getDistanceSq(g.x, g.y, g.z);
            if (distance > 128 * 128 || verticesLeft < 72) continue;
            boolean compact = distance > 36 * 36 || verticesLeft < SquadMark.LIMIT || active.size() > 8;
            mesh.squad(v.mark, g, v.signal.stage, Math.max(0, v.duration - v.left + partial), v.duration, compact);
            if (mesh.size == 0 || mesh.size > verticesLeft) continue;
            verticesLeft -= mesh.size;
            if (mesh.solid > 0) draw(0, mesh.solid, GL11.GL_ONE_MINUS_SRC_ALPHA);
            if (mesh.solid < mesh.size) draw(mesh.solid, mesh.size, GL11.GL_ONE);
        }
    }

    private int bosses(Minecraft mc, double partial, boolean warning, boolean afterBlocks) {
        int reserved = 0;
        for (Visual v : active.values()) {
            CombatEffects.Signal s = v.signal;
            if (v.boss == null || v.external || (s.stage == 0) != warning) continue;
            boolean metal = v.boss == Style.FOUNDRY && (s.stage == 1 || v.touching)
                && FoundryContact.accepts(v.skill, s.geometry);
            // A translucent rupture drawn before opaque, rising tiles disappears even above their top faces.
            boolean deferred = metal || v.boss == Style.HIVE && v.skill == HiveClock.SPORE && s.stage == 1
                || v.windup > 0 && (v.boss != Style.ROYAL || v.skill != EntitySilentKing.SKILL_THRONE);
            if (afterBlocks && !deferred) continue;
            Entity source = world.getEntityByID(s.entity);
            if (source == null || source.isDead || !s.source.equals(source.getUniqueID())) continue;
            CombatGeometry g = s.geometry;
            // A long cross-cut can start far behind a player standing in its middle.
            double d = Math.min(mc.thePlayer.getDistanceSqToEntity(source), mc.thePlayer.getDistanceSq(g.x, g.y, g.z));
            if (d > 128 * 128 || verticesLeft < BossFieldMesh.COMPACT_LIMIT) continue;
            boolean fold = v.boss == Style.COURT && v.skill == CourtClock.FOLD;
            double step = partial;
            if (fold && warning && source instanceof EntityOldEcho echo) step = echo.courtPartial((float) partial);
            double age = Math.max(0, v.duration - v.left + step);
            if (fold && !warning && age >= CourtClock.FOLD_LAST - CourtClock.FOLD_START + 2) continue;
            boolean compact = d > 52 * 52 || verticesLeft < BossFieldMesh.LIMIT
                || active.size() > 8
                || metal && mc.gameSettings.particleSetting == 2
                || v.boss == Style.ROYAL && v.skill == EntitySilentKing.SKILL_VERDICT && active.size() > 6;
            if (deferred && !afterBlocks) {
                int count = compact ? BossFieldMesh.COMPACT_LIMIT : BossFieldMesh.LIMIT;
                verticesLeft -= count;
                reserved += count;
                continue;
            }
            boolean decorated = warning && !compact && mc.gameSettings.particleSetting != 2;
            if (v.boss == Style.COURT) {
                double clock = Math.max(0, age - 1);
                if (fold) g = CreaseScene.footprint(g, warning, clock);
                mesh.build(v.boss, g, v.skill, s.stage, clock, v.duration, compact, s.sequence);
                if (mesh.size > 0 && mesh.size <= verticesLeft) {
                    verticesLeft -= mesh.size;
                    int rim = decorated && fold ? drawInlay(v, g, clock) : 0;
                    draw(rim, mesh.size, GL11.GL_ONE_MINUS_SRC_ALPHA);
                }
                continue;
            }
            if (v.boss == Style.HIVE) {
                double clock = Math.max(0, age - 1);
                if (v.skill != HiveClock.SPORE) HiveField.build(mesh, (EntityOldEcho) source, s, clock, compact);
                else mesh.build(v.boss, g, v.skill, s.stage, clock, v.duration, compact, s.sequence);
                if (mesh.size > 0 && mesh.size <= verticesLeft) {
                    verticesLeft -= mesh.size;
                    int rim = decorated && v.skill == HiveClock.SPORE ? drawInlay(v, g, clock) : 0;
                    draw(rim, mesh.size, GL11.GL_ONE_MINUS_SRC_ALPHA);
                }
                if (v.skill == HiveClock.SPORE && s.stage <= 1) {
                    double tick = HiveClock.contact(v.skill, s.direction) + clock - (warning ? v.duration : 0);
                    boolean low = compact || mc.gameSettings.particleSetting == 2;
                    verticesLeft -= com.miaokatze.gtsr.client.encounter.EchoProjectileRenderer
                        .mortar(g, s.direction, tick, !warning, low, verticesLeft);
                }
                continue;
            }
            if (v.boss == Style.FOUNDRY) {
                if (v.skill == 2 && !warning) {
                    if (v.swept == null) continue;
                    g = v.swept;
                }
                double clock = v.touching ? 0 : Math.max(0, age - 1);
                mesh.build(v.boss, g, v.skill, metal ? 1 : s.stage, clock, v.duration, compact, s.sequence);
                if (mesh.size > 0 && mesh.size <= verticesLeft) {
                    verticesLeft -= mesh.size;
                    int lit = metal ? mesh.solid : mesh.size;
                    int rim = decorated && !metal && FoundryContact.accepts(v.skill, g) ? drawInlay(v, g, clock) : 0;
                    draw(rim, lit, GL11.GL_ONE_MINUS_SRC_ALPHA);
                    if (lit < mesh.size) draw(lit, mesh.size, GL11.GL_ONE);
                }
                continue;
            }
            if (v.boss == Style.ROYAL) {
                if (v.skill == EntitySilentKing.SKILL_VERDICT)
                    mesh.build(v.boss, g, v.skill, s.stage, Math.max(0, age - 1), v.duration, compact, s.sequence);
                else mesh.gravity(
                    g,
                    s.sequence,
                    s.stage,
                    Math.max(0, age - 1),
                    v.duration,
                    compact,
                    mc.gameSettings.particleSetting);
                if (mesh.size > 0 && mesh.size <= verticesLeft) {
                    verticesLeft -= mesh.size;
                    draw(0, mesh.size, GL11.GL_ONE_MINUS_SRC_ALPHA);
                }
            }
        }
        return reserved;
    }

    /** Only the floor band is engraved. Its boundary and every impact keep their fixed colours on both paths. */
    private int drawInlay(Visual v, CombatGeometry g, double age) {
        if (mesh.fill == 0 || !TechniqueMaterial.floor(
            v.boss.ordinal(),
            v.boss.light,
            g.x - RenderManager.renderPosX,
            g.z - RenderManager.renderPosZ,
            age,
            v.duration)) return 0;
        try {
            draw(0, mesh.fill, GL11.GL_ONE_MINUS_SRC_ALPHA);
            return mesh.fill;
        } finally {
            ShaderProgram.unbind();
        }
    }

    private void draw(int first, int end, int destination) {
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, destination);
        GL11.glBegin(GL11.GL_TRIANGLES);
        try {
            for (int i = first; i < end; i++) {
                int c = mesh.rgb[i];
                GL11.glColor4f((c >> 16) / 255F, (c >> 8 & 255) / 255F, (c & 255) / 255F, mesh.alpha[i]);
                // Subtract in doubles before the compatibility pipeline narrows vertices to floats.
                GL11.glVertex3d(
                    mesh.x[i] - RenderManager.renderPosX,
                    mesh.y[i] - RenderManager.renderPosY,
                    mesh.z[i] - RenderManager.renderPosZ);
            }
        } finally {
            GL11.glEnd();
        }
    }

    private double floor(double x, double y, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        long key = ((long) bx << 32) ^ (bz & 0xffffffffL);
        // Keep a royal wall's two adjacent probe heights from evicting each other on every vertex.
        int slot = (bx * 151 + bz + (int) y * 509) & (CACHE_SIZE - 1);
        if (stamps[slot] != stamp || columnKeys[slot] != key || bases[slot] != y) {
            columnKeys[slot] = key;
            bases[slot] = y;
            tops[slot] = CombatGeometry.groundY(world, x, y + 2, z);
            stamps[slot] = stamp;
        }
        return tops[slot];
    }

    static void point(CombatGeometry g, double u, double v, double[] out) {
        if (g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN) {
            double dx = g.tx - g.x, dz = g.tz - g.z, len = Math.max(.001, Math.sqrt(dx * dx + dz * dz));
            out[0] = g.x + dx * u - dz / len * g.radius * v;
            out[1] = g.z + dz * u + dx / len * g.radius * v;
            return;
        }
        if (g.shape == CombatGeometry.CONE) u = Math.max(0, Math.min(1, u));
        double angle = g.shape == CombatGeometry.CONE ? Math.atan2(g.tz - g.z, g.tx - g.x) + (u - .5) * Math.PI / 2
            : u * Math.PI * 2;
        double radius = g.inner + (g.radius - g.inner) * v;
        out[0] = g.x + Math.cos(angle) * radius;
        out[1] = g.z + Math.sin(angle) * radius;
    }
}
