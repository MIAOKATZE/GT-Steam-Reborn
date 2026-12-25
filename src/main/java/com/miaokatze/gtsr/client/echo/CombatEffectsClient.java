// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.echo;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.network.INetHandler;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.echo.BossFieldMesh.Style;
import com.miaokatze.gtsr.client.encounter.CubeRuneParticle;
import com.miaokatze.gtsr.client.encounter.RoyalCue;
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
import com.miaokatze.gtsr.common.dimension.prosperity.echo.MimeticClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalCrush;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalSilence;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionRenderer;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
public final class CombatEffectsClient
    implements CombatEffects.Receiver, net.minecraft.client.resources.IResourceManagerReloadListener {

    private final Map<String, Visual> active = new java.util.LinkedHashMap<>();
    private final BossFieldMesh mesh = new BossFieldMesh(this::floor);
    private final BossFloorShader floorShader = new BossFloorShader();
    private final BlockMotionRenderer blocks = new BlockMotionRenderer();
    private int probesLeft = ArenaSurface.PROBES_PER_TICK;
    private WorldClient world;
    private ClientRecipientIdentity.Audience audience;
    private final Map<java.util.UUID, Integer> latest = new java.util.LinkedHashMap<>();
    private final Map<java.util.UUID, Integer> latestMeteor = new java.util.LinkedHashMap<>();
    private final Map<java.util.UUID, Integer> meteorStages = new HashMap<>();
    private static boolean registered;
    private static final int METEOR_SIGNAL = 1900000000;
    private static final net.minecraft.util.ResourceLocation SIGIL = new net.minecraft.util.ResourceLocation(
        "gtsr:textures/fx/echo_attack_sigil.png");
    private static final float[][] COLORS = { { .75F, .43F, .22F }, { .25F, .66F, .51F }, { .95F, .68F, .23F },
        { .57F, .37F, .85F }, { .28F, .74F, 1F } };

    /** Fixed singer slots 1..5 correspond to chambers 0_5, 0_1, 1_5, 1_1, 0_0. */
    private static final int[] WAX = { 0xFFC46B, 0xFF8664, 0xFFEBA3, 0xEF86A8, 0x79DFDF };

    public static int hiveTint(int slot) {
        return slot < 1 || slot > WAX.length ? WAX[0] : WAX[slot - 1];
    }

    private static final class Visual {

        CombatEffects.Signal signal;
        final Style boss;
        final int skill, duration, windup;
        final boolean silence, meteor, spore;
        EntityOldEcho singer;
        ArenaSurface surface;
        CombatGeometry swept;
        boolean passed, averted, sampled;
        int settling = -1;
        int left;
        int releaseAge = Integer.MAX_VALUE;

        Visual(CombatEffects.Signal s, Entity source) {
            signal = s;
            spore = source instanceof EchoCombatProjectile bolt && bolt.isHiveSpore();
            left = spore ? Math.min(6, s.duration) : s.duration;
            if (source instanceof EntitySilentKing) {
                boss = Style.ROYAL;
                skill = s.skill != 0 ? s.skill : isMeteor(s.sequence) ? 3 : ((EntitySilentKing) source).getSkillId();
            } else if (source instanceof EntityOldEcho) {
                EntityOldEcho echo = (EntityOldEcho) source;
                EchoKind kind = echo.getKind();
                boss = kind == EchoKind.DC02 ? Style.FOUNDRY
                    : kind == EchoKind.DC08 ? Style.HIVE
                        : kind == EchoKind.DO02 ? Style.MIRROR : kind == EchoKind.DO01 ? Style.COURT : null;
                skill = s.skill != 0 ? s.skill : echo.getSkillId();
            } else {
                boss = spore ? Style.HIVE : null;
                skill = 0;
            }
            // Joining during pursuit must not restart the cast from the latest projected position.
            duration = boss == Style.COURT && s.stage == 0
                ? Math.max(left, CourtClock.zoneContact(skill, s.sequence & 31))
                : left;
            silence = boss == Style.ROYAL && skill == EntitySilentKing.SKILL_PULSE;
            meteor = boss == Style.ROYAL && isMeteor(s.sequence);
            windup = boss == Style.COURT ? CourtClock.FREEZE
                : boss == Style.MIRROR && skill != 6 ? ArenaSurface.SPLIT
                    : boss != Style.ROYAL ? 0
                        : meteor ? ArenaSurface.LOCKED
                            : skill == EntitySilentKing.SKILL_SHOCK ? 9
                                : skill == EntitySilentKing.SKILL_SWEEP ? 8
                                    : skill == EntitySilentKing.SKILL_SEAL ? 6
                                        : skill == EntitySilentKing.SKILL_ORBIT ? 7
                                            : skill == EntitySilentKing.SKILL_EDICT ? 8
                                                : skill == EntitySilentKing.SKILL_VERDICT ? 9
                                                    : skill == EntitySilentKing.SKILL_THRONE ? ArenaSurface.DRIFT
                                                        : skill == EntitySilentKing.SKILL_ECHO ? RoyalCrush.LOAD : 0;
        }

        void sync(EntitySilentKing king) {
            boolean warning = signal.stage == 0;
            if (meteor) {
                // A linked cut may occupy the ordinary cast clock while the meteor is still falling.
                if (warning && king.getMeteorTicks() >= 0)
                    left = Math.min(duration, EntitySilentKing.METEOR_IMPACT_TICKS - king.getMeteorTicks());
            } else if (king.getSkillId() == skill) {
                int tick = king.getSkillTicks();
                if (silence) left = RoyalSilence.remaining(signal.sequence, warning, duration, tick);
                else if (skill == EntitySilentKing.SKILL_ECHO)
                    left = RoyalCrush.remaining(signal.sequence, warning, duration, tick);
                else if (skill == EntitySilentKing.SKILL_THRONE)
                    left = RoyalGravity.remaining(signal.sequence, warning, duration, tick);
                else {
                    int contact = EntitySilentKing.impactTick(skill, (signal.sequence & 31) / 4);
                    left = duration - Math.max(0, tick - contact + (warning ? duration : 0));
                }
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
            int contact = MimeticClock.contact(skill, signal.direction);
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
            left = Math.min(duration, signal.stage == 0 ? -elapsed : duration - Math.max(0, elapsed));
            if (skill != HiveClock.CHORUS || signal.stage != 0
                || tick < 1
                || tick > HiveClock.VOICES
                || (echo.hiveVoiceMask() & 1 << (tick - 1)) == 0
                || singer != null) return;
            // Bind once per actual answer. Neither a missing worker nor a moving worker may change the locked ray.
            for (Object candidate : echo.worldObj.loadedEntityList) {
                if (candidate instanceof EntityOldEcho child && child.isEntityAlive()
                    && child.hiveVoice() == tick
                    && child.hiveSingerOf(signal.entity)) {
                    singer = child;
                    break;
                }
            }
        }

        void foundry(EntityOldEcho echo) {
            if (settling >= 0 || echo.getSkillId() != skill) return;
            int contact = FoundryClock.contact(skill, signal.direction);
            if (contact < 0) return;
            int elapsed = echo.getSkillTicks() - contact;
            left = Math.min(duration, signal.stage == 0 ? -elapsed : duration - Math.max(0, elapsed));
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
        FMLCommonHandler.instance()
            .bus()
            .register(c);
        net.minecraft.client.resources.IResourceManager manager = Minecraft.getMinecraft()
            .getResourceManager();
        if (manager instanceof net.minecraft.client.resources.IReloadableResourceManager)
            ((net.minecraft.client.resources.IReloadableResourceManager) manager).registerReloadListener(c);
    }

    public void onResourceManagerReload(net.minecraft.client.resources.IResourceManager manager) {
        floorShader.reset();
        reset(null);
    }

    private void reset(WorldClient next) {
        active.clear();
        latest.clear();
        latestMeteor.clear();
        meteorStages.clear();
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
                    .equals(s.source) || e.isDead) return;
                if (audience == null || !audience.current()) {
                    reset(received);
                    audience = recipient;
                }
                boolean meteor = isMeteor(s.sequence);
                if (meteor) {
                    Integer prior = latestMeteor.get(s.source);
                    if (prior != null && s.sequence < prior) return;
                    Integer priorStage = meteorStages.get(s.source);
                    if (prior != null && s.sequence == prior && priorStage != null && s.stage < priorStage) return;
                    if (prior == null || s.sequence > prior) {
                        if (latestMeteor.size() >= 128 && !latestMeteor.containsKey(s.source)) {
                            java.util.UUID expired = latestMeteor.keySet()
                                .iterator()
                                .next();
                            latestMeteor.remove(expired);
                            meteorStages.remove(expired);
                        }
                        latestMeteor.put(s.source, s.sequence);
                        meteorStages.put(s.source, s.stage);
                        // A newer cast supersedes only the older meteor of this source.
                        Iterator<Visual> existing = active.values()
                            .iterator();
                        while (existing.hasNext()) {
                            CombatEffects.Signal oldSignal = existing.next().signal;
                            if (oldSignal.source.equals(s.source) && isMeteor(oldSignal.sequence)) existing.remove();
                        }
                    }
                }
                if (meteor) meteorStages.put(s.source, s.stage);
                String key = s.source + ":" + s.sequence;
                Visual old = active.get(key);
                Integer last = latest.get(s.source);
                int serial = s.sequence / 32;
                if (!meteor && last != null && serial < last && (old == null || s.stage == 0)) return;
                if (!meteor && (last == null || serial > last)) {
                    if (latest.size() >= 128 && !latest.containsKey(s.source)) latest.remove(
                        latest.keySet()
                            .iterator()
                            .next());
                    latest.put(s.source, serial);
                }
                if (old != null && old.signal.stage > s.stage) return;
                if (s.stage == 2 && s.duration == 0) {
                    if (old == null || !old.brake()) active.remove(key);
                    if (e instanceof EntitySilentKing) RoyalCue.receive(mc, s);
                } else {
                    if (active.size() >= 128 && !active.containsKey(key)) return;
                    if (s.stage == 0 && old != null && old.boss == Style.COURT) {
                        // A moving plane has one identity. Never re-arm a frozen zone on a stale projection.
                        if (!old.sampled && s.direction == 1
                            && old.signal.direction == 1
                            && s.duration < old.signal.duration
                            && s.duration > CourtClock.FREEZE) {
                            old.signal = s;
                            old.left = Math.min(old.left, s.duration);
                        }
                        return;
                    }
                    Visual v = new Visual(s, e);
                    boolean slam = BossFieldMesh.throneSlam(v.boss, v.skill, s.sequence);
                    if (slam && s.stage == 0) return;
                    if (v.boss == Style.ROYAL && !meteor && s.stage < 2 && !linkRoyalBeat(v)) return;
                    if (s.stage == 1 && old != null && old.signal.stage == 1) return;
                    if (v.boss == Style.ROYAL) RoyalCue.receive(mc, s);
                    if (v.boss != null && !v.spore && s.stage == 1 && s.duration > 0) {
                        if (v.boss == Style.MIRROR && v.skill == 6) v.averted = !MimeticClock
                            .facing(e.posX - mc.thePlayer.posX, e.posZ - mc.thePlayer.posZ, mc.thePlayer.rotationYaw);
                        if (!v.averted) com.miaokatze.gtsr.client.encounter.BattleCamera.strike(mc, s);
                        if (!slam && !v.silence && !(v.boss == Style.MIRROR && v.skill == 6)) {
                            if (old != null && (old.surface != null || old.sampled)) v.surface = old.surface;
                            else capture(mc, v);
                        }
                    }
                    active.put(key, v);
                }
            }
        });
    }

    /** EntitySilentKing.effects reserves 32 slots per cast and four simultaneous fields per beat. */
    private boolean linkRoyalBeat(Visual incoming) {
        CombatEffects.Signal s = incoming.signal;
        Iterator<Visual> it = active.values()
            .iterator();
        while (it.hasNext()) {
            Visual other = it.next();
            CombatEffects.Signal seen = other.signal;
            if (seen.sequence / 32 != s.sequence / 32 || other.skill != incoming.skill || !s.source.equals(seen.source))
                continue;
            int delta = s.sequence / 4 - seen.sequence / 4;
            if (delta == 1 && s.stage == 0) {
                // A later warning can precede the impact it replaces. Retire only the obsolete warning.
                if (seen.stage == 0) it.remove();
                else if (seen.stage == 1) other.releaseAge = Math.min(other.releaseAge, other.duration - other.left);
            } else if (delta < 0) {
                if (s.stage == 0) return false;
                // Negative age means the next warning was already running when this impact arrived.
                if (delta == -1 && seen.stage == 0)
                    incoming.releaseAge = Math.min(incoming.releaseAge, other.left - other.duration);
            }
        }
        return true;
    }

    private void capture(Minecraft mc, Visual v) {
        // A moving tile is part of the contact. ArenaSurface quarters its budget on minimal particles.
        if (probesLeft == 0) return;
        int available = ArenaSurface.MAX_TILES;
        boolean verdict = v.boss == Style.ROYAL && v.skill == EntitySilentKing.SKILL_VERDICT;
        boolean seal = v.boss == Style.ROYAL && v.skill == EntitySilentKing.SKILL_SEAL;
        boolean share = v.boss == Style.FOUNDRY || v.boss == Style.MIRROR || v.boss == Style.COURT;
        ArenaSurface[] peers = verdict ? new ArenaSurface[4] : share ? new ArenaSurface[2] : null;
        int peer = 0;
        for (Visual current : active.values()) {
            if (current.surface == null) continue;
            available -= current.surface.size;
            if (v.boss == Style.MIRROR && current.signal.stage == 1 && current.left <= ArenaSurface.SPLIT) continue; // The
                                                                                                                     // same
                                                                                                                     // tracked
                                                                                                                     // step
                                                                                                                     // can
                                                                                                                     // be
                                                                                                                     // sampled
                                                                                                                     // again
                                                                                                                     // after
                                                                                                                     // the
                                                                                                                     // preceding
                                                                                                                     // split
                                                                                                                     // settles.
            if (share && peer < peers.length && current.signal.source.equals(v.signal.source))
                peers[peer++] = current.surface;
            if ((!seal && !verdict) || !current.signal.source.equals(v.signal.source)) continue;
            if (seal && current.meteor) peers = new ArenaSurface[] { current.surface };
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
        if (world != mc.theWorld || mc.thePlayer == null || !active.isEmpty() && !audience.current()) {
            reset(null);
            return;
        }
        if (mc.isGamePaused()) return;
        probesLeft = ArenaSurface.PROBES_PER_TICK;
        if (active.isEmpty()) return;
        stamp++;
        int budget = 48;
        Iterator<Visual> it = active.values()
            .iterator();
        while (it.hasNext()) {
            Visual v = it.next();
            Entity e = world.getEntityByID(v.signal.entity);
            int before = v.left;
            if ((v.windup > 0 || v.silence) && e instanceof EntitySilentKing king) v.sync(king);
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
                if (v.signal.stage == 0
                    && (v.meteor ? before >= v.windup && v.left < v.windup : before > v.windup && v.left <= v.windup))
                    capture(mc, v);
                continue;
            }
            if (v.silence || v.boss == Style.FOUNDRY || v.boss == Style.HIVE || v.boss == Style.MIRROR || budget <= 0)
                continue;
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
            float[] col = COLORS[v.signal.palette];
            int count = Math.min(budget, warning ? 2 : dust ? 4 >> mc.gameSettings.particleSetting : impact ? 6 : 1);
            for (int i = 0; i < count; i++) {
                double u = ((v.signal.sequence * 7L + age * 3L + i * 11L) & 255) / 256D;
                double[] pos = point(
                    g,
                    u,
                    g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN ? .5 : .55);
                double y = CombatGeometry.groundY(world, pos[0], g.y + 2, pos[1]);
                if (dust && (Math.abs(y - g.y) > 1 || mc.thePlayer.getDistanceSq(pos[0], y, pos[1]) < 4)) continue;
                double angle = u * Math.PI * 2;
                int tint = v.boss == null ? 0 : i % 3 == 0 ? v.boss.light : v.boss.edge;
                CubeRuneParticle.emit(
                    world,
                    pos[0],
                    y + (warning ? .25 : dust ? .16 : impact ? .8 : .5),
                    pos[1],
                    impact ? Math.cos(angle) * .035 : 0,
                    warning ? .008 : .045,
                    impact ? Math.sin(angle) * .035 : 0,
                    warning ? .055 : dust ? .10 : impact ? .16 : .07,
                    v.boss == null ? col[0] : (tint >> 16) / 255F,
                    v.boss == null ? col[1] : (tint >> 8 & 255) / 255F,
                    v.boss == null ? col[2] : (tint & 255) / 255F,
                    dust ? Math.min(v.left, 6) : warning ? 16 : impact ? 24 : 14);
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
    private static final net.minecraft.util.ResourceLocation[] SEALS = {
        new net.minecraft.util.ResourceLocation("gtsr:textures/fx/echo_foundry_sigil.png"), SIGIL,
        new net.minecraft.util.ResourceLocation("gtsr:textures/fx/echo_king_sigil.png"),
        new net.minecraft.util.ResourceLocation("gtsr:textures/fx/echo_hive_sigil.png"), SIGIL };

    @SubscribeEvent
    public void render(RenderWorldLastEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (active.isEmpty() || !audience.current()) return;
        double p = event.partialTicks, ox = RenderManager.renderPosX, oy = RenderManager.renderPosY,
            oz = RenderManager.renderPosZ;
        mesh.eye(ox + ActiveRenderInfo.objectX, oy + ActiveRenderInfo.objectY, oz + ActiveRenderInfo.objectZ);
        verticesLeft = MAX_VERTICES;
        try (com.miaokatze.gtsr.client.encounter.GlScope scope = new com.miaokatze.gtsr.client.encounter.GlScope()) {
            com.miaokatze.gtsr.client.encounter.FineRuneRenderer.unlit();
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glLineWidth(2F);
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
            GL11.glTranslated(-ox, -oy, -oz);
            for (Visual v : active.values()) {
                if (v.boss != null) continue;
                CombatGeometry g = v.signal.geometry;
                double distance = mc.thePlayer.getDistanceSq(g.x, g.y, g.z);
                if (distance > 128 * 128 || verticesLeft < 1800) continue;
                int segments = distance > 48 * 48 ? 16 : 48;
                double age = Math.max(0, v.duration - v.left + p);
                boolean warning = v.signal.stage == 0;
                double flash = warning ? 0 : v.signal.stage == 1 ? Math.max(0, 1 - age / 10) : Math.max(0, 1 - age / 8);
                double fade = warning ? 1 : Math.max(0, v.left / (double) Math.max(1, v.signal.duration));
                float[] color = COLORS[v.signal.palette];
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                tint(color, warning ? .14F : (float) (.13 * fade + .17 * flash));
                fill(g, segments);
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
                tint(color, warning ? .95F : (float) (.35 * fade + .65 * flash));
                outline(g, segments, 0);
                // The second line and moving hatching stay inside the authored hit footprint.
                tint(color, warning ? .55F : (float) (.5 * fade));
                outline(g, segments, Math.min(.24, g.radius * .09));
                markings(g, v.signal.palette, age, warning, fade, segments);
                if (warning) {
                    curtain(g, segments, .20, color, .025F);
                } else {
                    double rise = (v.signal.palette == 2 ? 14 : v.signal.palette == 3 ? 10 : 8)
                        * (.35 + .65 * Math.sin(Math.min(1, age / 8) * Math.PI))
                        * (flash > 0 ? 1 : .2 * fade);
                    // Stacked squad impacts must not bleach the boss telegraph behind the player.
                    GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                    curtain(g, segments, rise, color, (float) (.22 * flash + .06 * fade));
                    GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
                    accents(g, v.signal.palette, age, flash);
                    stamp(g, v.signal.palette, age, flash, fade);
                    // Diffusion sweeps only across the dangerous annulus or disk, never beyond its edge.
                    if (g.shape != CombatGeometry.LINE && g.shape != CombatGeometry.CHAIN
                        && g.shape != CombatGeometry.CONE) {
                        for (int layer = 0; layer < 2; layer++) {
                            double u = Math.min(1, (age + layer * 2) / 10), r = g.inner + (g.radius - g.inner) * u;
                            tint(color, (float) ((1 - u) * (.65 * flash + .25 * fade)));
                            circle(g, r, segments, .22 + layer * .12);
                        }
                    }
                }
            }
        }
    }

    private int bosses(Minecraft mc, double partial, boolean warning, boolean afterBlocks) {
        int reserved = 0;
        for (Visual v : active.values()) {
            CombatEffects.Signal s = v.signal;
            if (v.boss == null || (s.stage == 0) != warning) continue;
            boolean crush = v.boss == Style.ROYAL && v.skill == EntitySilentKing.SKILL_ECHO;
            boolean deferred = v.windup > 0 && (v.boss != Style.ROYAL || v.skill != EntitySilentKing.SKILL_THRONE);
            if (afterBlocks && !deferred) continue;
            Entity source = world.getEntityByID(s.entity);
            if (source == null || source.isDead || !s.source.equals(source.getUniqueID())) continue;
            CombatGeometry g = s.geometry;
            // A long cross-cut can start far behind a player standing in its middle.
            double d = Math.min(mc.thePlayer.getDistanceSqToEntity(source), mc.thePlayer.getDistanceSq(g.x, g.y, g.z));
            if (d > 128 * 128 || verticesLeft < BossFieldMesh.COMPACT_LIMIT) continue;
            double age = Math.max(0, v.duration - v.left + partial);
            if (v.boss == Style.COURT && !warning && (g.shape == CombatGeometry.LINE ? age >= 3 : age >= 6)) continue;
            boolean compact = d > 52 * 52 || verticesLeft < BossFieldMesh.LIMIT
                || active.size() > 8
                || v.boss == Style.COURT && warning && !BossFieldMesh.courtLead(v.skill, s.sequence & 31, age - 1)
                || v.boss == Style.ROYAL && v.skill == EntitySilentKing.SKILL_VERDICT && active.size() > 6;
            if (deferred && !afterBlocks) {
                int count = compact ? BossFieldMesh.COMPACT_LIMIT : BossFieldMesh.LIMIT;
                verticesLeft -= count;
                reserved += count;
                continue;
            }
            if (v.boss == Style.COURT) {
                mesh.build(v.boss, g, v.skill, s.stage, Math.max(0, age - 1), v.duration, compact, 0, 0, s.sequence, 1);
                mesh.flight(s.direction);
                if (mesh.size > 0 && mesh.size <= verticesLeft) {
                    verticesLeft -= mesh.size;
                    draw(0, mesh.size, GL11.GL_ONE_MINUS_SRC_ALPHA);
                }
                continue;
            }
            if (v.boss == Style.MIRROR) {
                double clock = Math.max(0, age - 1);
                boolean away = !warning ? v.averted
                    : v.skill == 6 && !MimeticClock.facing(
                        source.posX - mc.thePlayer.posX,
                        source.posZ - mc.thePlayer.posZ,
                        mc.thePlayer.rotationYaw);
                mesh.build(v.boss, g, v.skill, s.stage, clock, v.duration, compact, 0, 0, s.sequence, 1);
                mesh.focusMirror(s.direction, v.duration - clock, away);
                if (mesh.size > 0 && mesh.size <= verticesLeft) {
                    verticesLeft -= mesh.size;
                    draw(0, mesh.size, GL11.GL_ONE_MINUS_SRC_ALPHA);
                }
                continue;
            }
            if (v.boss == Style.HIVE) {
                double clock = Math.max(0, age - 1);
                if (v.spore) {
                    if (clock >= 6) continue;
                    mesh.spore(g, clock, compact);
                } else {
                    mesh.build(v.boss, g, v.skill, s.stage, clock, v.duration, compact, 0, 0, s.sequence, 1);
                    EntityOldEcho child = v.singer;
                    if (child != null && child.isEntityAlive()
                        && child.hiveVoice() == (s.sequence & 31)
                        && child.hiveSingerOf(s.entity)
                        && world.getEntityByID(child.getEntityId()) == child) {
                        mesh.singer(
                            child.lastTickPosX + (child.posX - child.lastTickPosX) * partial,
                            child.lastTickPosY + (child.posY - child.lastTickPosY) * partial + child.height,
                            child.lastTickPosZ + (child.posZ - child.lastTickPosZ) * partial,
                            child.hiveVoice());
                    }
                }
                if (mesh.size > 0 && mesh.size <= verticesLeft) {
                    verticesLeft -= mesh.size;
                    draw(0, mesh.size, GL11.GL_ONE_MINUS_SRC_ALPHA);
                }
                continue;
            }
            if (v.boss == Style.FOUNDRY) {
                if (v.skill == 2 && !warning) {
                    if (v.swept == null) continue;
                    g = v.swept;
                }
                mesh.build(v.boss, g, v.skill, s.stage, Math.max(0, age - 1), v.duration, compact, 0, 0, s.sequence, 1);
                if (mesh.size > 0 && mesh.size <= verticesLeft) {
                    verticesLeft -= mesh.size;
                    draw(0, mesh.size, GL11.GL_ONE_MINUS_SRC_ALPHA);
                }
                continue;
            }
            if (v.windup > 0 || v.silence) {
                // The receiver decrements left on END. Keep the floor, wrist and lofted chips on one frame.
                int first = 0;
                if (!crush && v.skill != EntitySilentKing.SKILL_THRONE) {
                    double clock = Math.max(0, age - 1);
                    mesh.build(
                        v.boss,
                        g,
                        v.skill,
                        s.stage,
                        clock,
                        v.duration,
                        compact,
                        (source.boundingBox.maxX - source.boundingBox.minX) * .5,
                        (source.boundingBox.maxZ - source.boundingBox.minZ) * .5,
                        s.sequence,
                        ((EntitySilentKing) source).getCombatPhase());
                    if (v.meteor && warning) mesh.meteorFlight(
                        EntitySilentKing.METEOR_IMPACT_TICKS - v.duration + clock,
                        mc.gameSettings.particleSetting);
                    if (v.skill == EntitySilentKing.SKILL_SWEEP)
                        mesh.traction(s.direction, mc.gameSettings.particleSetting);
                    if (s.stage == 1 && v.releaseAge != Integer.MAX_VALUE
                        && (v.skill == EntitySilentKing.SKILL_SEAL || v.skill == EntitySilentKing.SKILL_ORBIT
                            || v.skill == EntitySilentKing.SKILL_EDICT
                            || v.skill == EntitySilentKing.SKILL_VERDICT)) {
                        // Signed END ticks since either packet arrived. Same-tick pairs start at full contact.
                        int release = v.releaseAge - Integer.signum(v.releaseAge);
                        if (clock >= release) first = mesh.releaseFloor(clock - release);
                    }
                } else if (crush) mesh.crush(
                    g,
                    s.stage,
                    Math.max(0, age - 1),
                    v.duration,
                    compact,
                    mc.gameSettings.particleSetting,
                    Math.atan2(g.z - source.posZ, g.x - source.posX));
                else mesh.gravity(
                    g,
                    s.sequence,
                    s.stage,
                    Math.max(0, age - 1),
                    v.duration,
                    compact,
                    mc.gameSettings.particleSetting);
                if (mesh.size > first && mesh.size - first <= verticesLeft) {
                    verticesLeft -= mesh.size - first;
                    if (mesh.shellEnd > mesh.shellStart) {
                        draw(first, mesh.shellStart, GL11.GL_ONE_MINUS_SRC_ALPHA);
                        GL11.glDepthMask(true);
                        try {
                            draw(mesh.shellStart, mesh.shellEnd, GL11.GL_ONE_MINUS_SRC_ALPHA);
                        } finally {
                            GL11.glDepthMask(false);
                        }
                        first = mesh.shellEnd;
                    }
                    if (first < mesh.size) draw(first, mesh.size, GL11.GL_ONE_MINUS_SRC_ALPHA);
                }
                continue;
            }
            mesh.build(
                v.boss,
                g,
                v.skill,
                s.stage,
                age,
                v.duration,
                compact,
                (source.boundingBox.maxX - source.boundingBox.minX) * .5,
                (source.boundingBox.maxZ - source.boundingBox.minZ) * .5);
            if (mesh.size == 0 || mesh.size > verticesLeft) continue;
            verticesLeft -= mesh.size;
            int first = age < v.releaseAge ? 0 : mesh.releaseFloor(age - v.releaseAge);
            if (warning && mc.gameSettings.particleSetting != 2
                && mesh.fill > 0
                && floorShader
                    .bind(v.boss, g.x - RenderManager.renderPosX, g.z - RenderManager.renderPosZ, age, v.duration)) {
                try {
                    draw(0, mesh.fill, GL11.GL_ONE_MINUS_SRC_ALPHA);
                    first = mesh.fill;
                } finally {
                    floorShader.unbind();
                }
            }
            if (first < mesh.solid) draw(first, mesh.solid, GL11.GL_ONE_MINUS_SRC_ALPHA);
            draw(mesh.solid, mesh.size, GL11.GL_ONE);
        }
        return reserved;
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

    static boolean isMeteor(int sequence) {
        return sequence >= METEOR_SIGNAL;
    }

    private static void tint(float[] c, float alpha) {
        GL11.glColor4f(c[0], c[1], c[2], Math.max(0, Math.min(1, alpha)));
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

    private void vertex(double x, double y, double z, double height) {
        if (verticesLeft <= 0) return;
        verticesLeft--;
        GL11.glVertex3d(x, floor(x, y, z) + .13 + height, z);
    }

    private void circle(CombatGeometry g, double radius, int n, double height) {
        GL11.glBegin(GL11.GL_LINE_LOOP);
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n;
            vertex(g.x + Math.cos(a) * radius, g.y, g.z + Math.sin(a) * radius, height);
        }
        GL11.glEnd();
    }

    static double[] point(CombatGeometry g, double u, double v) {
        if (g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN) {
            double dx = g.tx - g.x, dz = g.tz - g.z, len = Math.max(.001, Math.sqrt(dx * dx + dz * dz));
            return new double[] { g.x + dx * u - dz / len * g.radius * v, g.z + dz * u + dx / len * g.radius * v };
        }
        if (g.shape == CombatGeometry.CONE) u = Math.max(0, Math.min(1, u));
        double angle = g.shape == CombatGeometry.CONE ? Math.atan2(g.tz - g.z, g.tx - g.x) + (u - .5) * Math.PI / 2
            : u * Math.PI * 2;
        double radius = g.inner + (g.radius - g.inner) * v;
        return new double[] { g.x + Math.cos(angle) * radius, g.z + Math.sin(angle) * radius };
    }

    private void fill(CombatGeometry g, int n) {
        if (g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN) {
            GL11.glBegin(GL11.GL_QUADS);
            for (double[] uv : new double[][] { { 0, -1 }, { 1, -1 }, { 1, 1 }, { 0, 1 } }) {
                double[] p = point(g, uv[0], uv[1]);
                vertex(p[0], g.y, p[1], 0);
            }
            GL11.glEnd();
            return;
        }
        GL11.glBegin(GL11.GL_TRIANGLES);
        for (int i = 0; i < n; i++) {
            double[] a = point(g, i / (double) n, 0), b = point(g, (i + 1) / (double) n, 0),
                c = point(g, (i + 1) / (double) n, 1), d = point(g, i / (double) n, 1);
            vertex(a[0], g.y, a[1], 0);
            vertex(c[0], g.y, c[1], 0);
            vertex(d[0], g.y, d[1], 0);
            if (g.inner > 0) {
                vertex(a[0], g.y, a[1], 0);
                vertex(b[0], g.y, b[1], 0);
                vertex(c[0], g.y, c[1], 0);
            }
        }
        GL11.glEnd();
    }

    private void outline(CombatGeometry g, int n, double inset) {
        if (g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN) {
            double v = Math.max(0, 1 - inset / Math.max(.001, g.radius));
            GL11.glBegin(GL11.GL_LINE_LOOP);
            for (double[] uv : new double[][] { { 0, -v }, { 1, -v }, { 1, v }, { 0, v } }) {
                double[] p = point(g, uv[0], uv[1]);
                vertex(p[0], g.y, p[1], .01);
            }
            GL11.glEnd();
            return;
        }
        if (g.shape == CombatGeometry.CONE) {
            GL11.glBegin(GL11.GL_LINE_LOOP);
            vertex(g.x, g.y, g.z, .01);
            for (int i = 0; i <= n; i++) {
                double[] p = point(g, i / (double) n, 1 - inset / Math.max(.001, g.radius));
                vertex(p[0], g.y, p[1], .01);
            }
            GL11.glEnd();
            return;
        }
        circle(g, Math.max(g.inner, g.radius - inset), n, .01);
        if (g.inner > 0) circle(g, Math.min(g.radius, g.inner + inset), n, .01);
    }

    private void curtain(CombatGeometry g, int n, double height, float[] color, float alpha) {
        if (height <= 0) return;
        int edges = g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN ? 4 : n;
        for (int rim = 0; rim < (g.inner > 0 ? 2 : 1); rim++) {
            GL11.glBegin(GL11.GL_QUADS);
            for (int i = 0; i < edges; i++) {
                double[] a, b;
                if (edges == 4) {
                    double[][] uv = { { 0, -1 }, { 1, -1 }, { 1, 1 }, { 0, 1 } };
                    a = point(g, uv[i][0], uv[i][1]);
                    b = point(g, uv[(i + 1) % 4][0], uv[(i + 1) % 4][1]);
                } else {
                    a = point(g, i / (double) n, rim == 0 ? 1 : 0);
                    b = point(g, (i + 1) / (double) n, rim == 0 ? 1 : 0);
                }
                tint(color, alpha);
                vertex(a[0], g.y, a[1], 0);
                vertex(b[0], g.y, b[1], 0);
                tint(color, 0);
                vertex(b[0], g.y, b[1], height);
                vertex(a[0], g.y, a[1], height);
            }
            GL11.glEnd();
        }
    }

    private void markings(CombatGeometry g, int palette, double age, boolean warning, double fade, int n) {
        float[] c = COLORS[palette];
        tint(c, (float) (warning ? .55 : .40 * fade));
        int marks = n == 16 ? 8 : palette == 2 ? 20 : 16;
        GL11.glBegin(GL11.GL_LINES);
        for (int i = 0; i < marks; i++) {
            double u = (i / (double) marks + age * (palette == 3 ? -.003 : .003)) % 1;
            double[] a = point(g, u, .82), b = point(g, u, .98);
            if (g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN) {
                a = point(g, u, -.82);
                b = point(g, u, .82);
            }
            vertex(a[0], g.y, a[1], .035);
            vertex(b[0], g.y, b[1], .035);
            if (palette == 2) {
                double[] d = point(g, u + .007, .9);
                vertex(b[0], g.y, b[1], .035);
                vertex(d[0], g.y, d[1], .035);
            }
        }
        GL11.glEnd();
    }

    private void accents(CombatGeometry g, int palette, double age, double flash) {
        double height = (palette == 2 ? 12 : palette == 3 ? 9 : 7) * flash;
        if (height < .05) return;
        int count = palette == 2 ? 12 : 16;
        float[] c = COLORS[palette];
        for (int i = 0; i < count; i++) {
            double u = .12 + .76 * ((i * .61803398875) % 1), v = .28 + ((i * .38196601125) % 1) * .5;
            if (g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN) v = v * 2 - 1;
            double[] p = point(g, u, v);
            double top = floor(p[0], g.y, p[1]) + .13 + height;
            double brightness = flash * mesh.airVisibility(p[0], top, p[1], 1.15);
            if (brightness <= 0) continue;
            if (palette == 0) {
                // Furnace vents and upward fractured copper shards.
                tint(c, (float) (.8 * brightness));
                GL11.glBegin(GL11.GL_LINES);
                vertex(p[0], g.y, p[1], .2);
                vertex(p[0], g.y, p[1], height * (.5 + .5 * v));
                GL11.glEnd();
                GL11.glBegin(GL11.GL_TRIANGLES);
                vertex(p[0] - .20, g.y, p[1], height);
                vertex(p[0] + .20, g.y, p[1], height + 1.15);
                vertex(p[0] + .1, g.y, p[1] + .22, height - .1);
                GL11.glEnd();
            } else if (palette == 3) {
                // Hive filaments end in suspended, faceted spore bulbs.
                tint(c, (float) (.65 * brightness));
                GL11.glBegin(GL11.GL_LINE_STRIP);
                vertex(p[0], g.y, p[1], 0);
                vertex(p[0] + Math.sin(age * .2 + i) * .25, g.y, p[1], height * .55);
                vertex(p[0], g.y, p[1], height);
                GL11.glEnd();
                double r = .35 + .35 * flash;
                tint(c, (float) (.6 * brightness));
                GL11.glBegin(GL11.GL_TRIANGLES);
                for (int k = 0; k < 4; k++) {
                    double a = k * Math.PI / 2, b = (k + 1) * Math.PI / 2;
                    vertex(p[0], g.y, p[1], height + r);
                    vertex(p[0] + Math.cos(a) * r, g.y, p[1] + Math.sin(a) * r, height);
                    vertex(p[0] + Math.cos(b) * r, g.y, p[1] + Math.sin(b) * r, height);
                }
                GL11.glEnd();
            } else {
                // Royal amber columns are capped by a three-point crown, patina by sparks.
                tint(c, (float) (.85 * brightness));
                GL11.glBegin(GL11.GL_LINES);
                vertex(p[0], g.y, p[1], .1);
                vertex(p[0], g.y, p[1], height);
                GL11.glEnd();
                GL11.glBegin(GL11.GL_LINE_STRIP);
                vertex(p[0] - .35, g.y, p[1], height);
                vertex(p[0] - .28, g.y, p[1], height + .9);
                vertex(p[0], g.y, p[1], height + .4);
                vertex(p[0] + .28, g.y, p[1], height + .9);
                vertex(p[0] + .35, g.y, p[1], height);
                GL11.glEnd();
            }
        }
    }

    private void stamp(CombatGeometry g, int palette, double age, double flash, double fade) {
        if (g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN) return;
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(SEALS[palette]);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        tint(COLORS[palette], (float) (.9 * flash + .22 * fade));
        int count = g.inner > 0 || g.shape == CombatGeometry.CONE ? 6 : 1;
        for (int i = 0; i < count; i++) {
            double[] p = count == 1 ? new double[] { g.x, g.z } : point(g, (i + .5) / count, .5);
            double r = count == 1 ? Math.min(g.radius * .65, 4.5) : Math.min(.8, (g.radius - g.inner) * .25);
            GL11.glBegin(GL11.GL_QUADS);
            GL11.glTexCoord2d(0, 0);
            vertex(p[0] - r, g.y, p[1] - r, .06);
            GL11.glTexCoord2d(1, 0);
            vertex(p[0] + r, g.y, p[1] - r, .06);
            GL11.glTexCoord2d(1, 1);
            vertex(p[0] + r, g.y, p[1] + r, .06);
            GL11.glTexCoord2d(0, 1);
            vertex(p[0] - r, g.y, p[1] + r, .06);
            GL11.glEnd();
        }
        GL11.glDisable(GL11.GL_TEXTURE_2D);
    }
}
