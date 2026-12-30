// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.MovingSound;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;

import com.github.bsideup.jabel.Desugar;
import com.miaokatze.gtsr.client.echo.TechniqueScore.At;
import com.miaokatze.gtsr.client.echo.TechniqueScore.Cue;
import com.miaokatze.gtsr.client.encounter.CourtStasisView;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects.Signal;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.TechniqueSlots;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.CourtSignal.Subject;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One client-side score per casting body. Uses the same authenticated edges as the field drawings. */
@SideOnly(Side.CLIENT)
public final class TechniqueAudio implements BattlefieldLayer {

    private final Map<Entity, Cast> casts = new IdentityHashMap<>();
    private Entity camera;

    public static void register() {
        TechniqueAudio layer = new TechniqueAudio();
        CombatEffectsClient.layer(layer);
        FMLCommonHandler.instance()
            .bus()
            .register(layer);
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.getResourceManager() instanceof IReloadableResourceManager resources)
            resources.registerReloadListener(manager -> {
                if (mc.func_152345_ab()) layer.releaseVoices();
                else mc.func_152344_a(layer::releaseVoices);
            });
    }

    /** SoundManager discards its old voices on reload. Keep the cast and its deduplication state. */
    void releaseVoices() {
        for (Cast cast : casts.values()) cast.releaseVoices();
    }

    @Override
    public void render(Entity source, Signal signal, double ox, double oy, double oz, float partial) {
        // Rendering can be culled, paused or repeated. It never advances sound.
    }

    @Override
    public void reset() {
        for (Cast cast : casts.values()) cast.stop();
        casts.clear();
        camera = null;
    }

    /** Some spectator rigs restore the player before the next sound tick. Only sample their view here. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void observe(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getMinecraft();
        camera = mc.renderViewEntity == mc.thePlayer ? null : mc.renderViewEntity;
    }

    private Entity listener(Minecraft mc) {
        Entity eye = mc.renderViewEntity == mc.thePlayer ? camera : mc.renderViewEntity;
        return eye != null && !eye.isDead && eye.worldObj == mc.theWorld ? eye : mc.thePlayer;
    }

    @Override
    public void receive(Entity source, Signal signal) {
        // Both the hive and the observer use palette 3. The body identifies the instrument.
        int boss = source instanceof EntitySilentKing ? SceneBossSignal.KING
            : source instanceof EntityOldEcho echo ? TechniqueSlots.kind(echo.getKind()) : 0;
        TechniqueScore score = TechniqueScore.select(boss, signal.skill);
        if (score == null) return;
        // Late tracking can restore the sinking bricks after the F11 impact has finished.
        if (score == TechniqueScore.F11 && signal.stage == 1 && signal.duration == 0) return;
        int serial = signal.sequence >>> 5;
        Cast cast = casts.get(source);
        if (score == TechniqueScore.M3 && signal.direction == 2
            && signal.stage == 1
            && cast != null
            && cast.score != score) {
            // The returning shot belongs to the film, not the attack currently telegraphed by the eye.
            cast.reflection(source, signal, serial);
            return;
        }
        if (cast == null || cast.serial != serial || cast.score != score) {
            if (signal.stage == 2) {
                if (cast != null && cast.chorus != null && cast.chorus.score == score) cast.withdrawChorus(serial);
                return;
            }
            Cast next = new Cast(this, source, score, serial);
            if (cast != null) next.replace(cast);
            casts.put(source, next);
            cast = next;
        }
        cast.edge(signal, source.ticksExisted);
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || casts.isEmpty()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.isGamePaused()) return;
        Iterator<Cast> it = casts.values()
            .iterator();
        while (it.hasNext()) {
            Cast cast = it.next();
            Entity body = cast.body;
            if (mc.theWorld != body.worldObj || mc.thePlayer == null
                || !body.isEntityAlive()
                || mc.theWorld.getEntityByID(body.getEntityId()) != body
                || body.ticksExisted > cast.until && (cast.pending.isEmpty() || cast.clock() < 0)) {
                cast.stop();
                it.remove();
            } else cast.advanceClock(body.ticksExisted);
        }
    }

    @Desugar
    record Note(Cue cue, CombatGeometry mark, int due) {}

    static class Cast {

        final TechniqueAudio audio;
        final Entity body;
        final TechniqueScore score;
        final int serial;
        final List<Note> pending = new ArrayList<>();
        final List<Voice> voices = new ArrayList<>();
        final int[] live;
        private Cast chorus;
        private int impactAt, reflected = -1;
        private Subject frozen;
        int warned, landed, cancelled, until;

        Cast(TechniqueAudio audio, Entity body, TechniqueScore score, int serial) {
            this.audio = audio;
            this.body = body;
            this.score = score;
            this.serial = serial;
            live = score.boss == SceneBossSignal.HIVE && score != TechniqueScore.H2 ? new int[7] : null;
        }

        void reflection(Entity source, Signal signal, int sequence) {
            if (reflected == sequence) return;
            reflected = sequence;
            Cast reply = new Cast(audio, source, TechniqueScore.M3, sequence);
            reply.edge(signal, source.ticksExisted);
            voices.addAll(reply.voices);
        }

        private boolean supportLanded() {
            if ((landed & ~cancelled & 1) == 0) return false;
            return switch (score) {
                case F2, H5, H10, K9, M2, M3, M9 -> true;
                default -> false;
            };
        }

        // Acknowledged gifts can release the body immediately. Keep one clock across idle and the next attack.
        void advanceClock(int now) {
            if (!pending.isEmpty()) advance(supportLanded() ? score.edge(1, 0) + now - impactAt : clock());
            if (chorus != null && !chorus.pending.isEmpty()) chorus.advanceClock(now);
        }

        void replace(Cast previous) {
            // Only one completed support cue may follow its actor into the next cast.
            if (score.boss == previous.score.boss && score != previous.score && previous.supportLanded()) {
                if (previous.chorus != null) previous.withdrawChorus(previous.chorus.serial);
                chorus = previous;
                previous.pending.removeIf(n -> n.cue.stage() == 0);
                for (Voice voice : previous.voices) voice.soften();
            } else previous.stop();
        }

        void withdrawChorus(int serial) {
            if (chorus != null && chorus.serial == serial) {
                chorus.stop();
                chorus = null;
            }
        }

        void edge(Signal s, int now) {
            int wire = s.sequence & 31, rawBit = 1 << wire;
            int zone = score.zone(wire, s.direction);
            if (zone < 0 || live != null && zone >= live.length || (cancelled & rawBit) != 0) return;
            if (score == TechniqueScore.M3 && wire == 1 && s.stage == 1 && s.direction != 2) return;
            int bit = 1 << zone;
            if (s.stage == 2) {
                cancelled |= rawBit;
                if (live != null && (live[zone] &= ~rawBit) != 0) return;
                if (score.boss == SceneBossSignal.COURT || score.boss == SceneBossSignal.CAUSAL_OBSERVER && wire == 0) {
                    stop();
                    return;
                }
                // Strike an early brake only if the charge was actually moving, never on a cancelled warning.
                boolean brake = score == TechniqueScore.F3 && (landed & bit) != 0
                    && body instanceof EntityOldEcho echo
                    && echo.getSkillId() == 2
                    && echo.getPhaseLockTicks() == 0;
                for (Voice voice : voices) if (voice.cue.zone() == zone) voice.stop();
                for (Note n : pending) if (brake && n.cue.key()
                    .equals("colossus.brake")) play(n);
                pending.removeIf(n -> n.cue.zone() == zone);
                return;
            }
            // A stepped-on sac cannot mute its surviving neighbour. Use the first real arrival as the source,
            // however many spawn locations or needles were announced on this beat.
            if (live != null) live[zone] |= rawBit;
            if ((landed & bit) != 0 || s.stage == 0 && (warned & bit) != 0) return;
            int elapsed = score.elapsed(s.stage, zone, s.duration);
            if (s.stage == 0) warned |= bit;
            else {
                landed |= bit;
                if (zone == 0) impactAt = now - elapsed;
                pending.removeIf(n -> n.cue.zone() == zone && n.cue.stage() == 0);
            }
            until = now + Math.max(s.duration, 100);
            for (Cue cue : score.cues) {
                if (cue.stage() != s.stage || cue.zone() != zone) continue;
                // A convulsion leaves the eye's later draw intact, but there is no wound to hear.
                if (score.boss == SceneBossSignal.CAUSAL_OBSERVER && ObserverClock.causal(score.skill)
                    && s.direction == 1
                    && s.stage == 1
                    && cue.at() == At.MARK) continue;
                if (score == TechniqueScore.C5 && cue.at() == At.EAR && s.direction != 3) continue;
                int delay = cue.delay() - elapsed;
                if (delay < 0) continue;
                Note note = new Note(cue, s.geometry, score.at(cue));
                if (delay == 0) {
                    // A real impact can arrive before this tick's watcher update.
                    pending.removeIf(n -> n.due < note.due);
                    play(note);
                } else pending.add(note);
            }
        }

        int clock() {
            if (body instanceof EntitySilentKing king)
                return king.getSkillId() == score.skill ? king.getSkillTicks() : -1;
            EntityOldEcho echo = (EntityOldEcho) body;
            return echo.getSkillId() == score.skill ? echo.getSkillTicks() : -1;
        }

        void advance(int tick) {
            // A checkpoint can skip several ticks. Keep all voices at the newest crossed instant only.
            int latest = -1;
            for (int i = 0; i < pending.size(); i++) {
                int due = pending.get(i).due;
                if (due <= tick) latest = Math.max(latest, due);
            }
            if (latest < 0) return;
            Iterator<Note> it = pending.iterator();
            while (it.hasNext()) {
                Note note = it.next();
                if (note.due > tick) continue;
                if (note.due == latest) play(note);
                it.remove();
            }
        }

        void play(Note note) {
            Minecraft mc = Minecraft.getMinecraft();
            Entity listener = audio.listener(mc);
            if (mc.thePlayer == null || listener == null || listener.worldObj != body.worldObj) return;
            Cue cue = note.cue;
            CombatGeometry g = note.mark;
            double x = g.x, y = g.y + .7, z = g.z;
            boolean strip = g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN;
            // The C11 warning point is the distant caster. The actual array belongs to a held player.
            // Pick one snapshot per listener, even if ten players share the spell. Keep it through release.
            if (score == TechniqueScore.C11 && frozen == null && note.due >= CourtClock.STOP)
                frozen = CourtStasisView.nearest(body.getEntityId(), listener);
            Blade blade = null;
            if (frozen != null && cue.at() == At.MARK) {
                x = frozen.x();
                y = frozen.feet();
                z = frozen.z();
            } else if (frozen != null && (cue.at() == At.LEFT || cue.at() == At.RIGHT || cue.at() == At.MID)) {
                blade = new Blade((EntityOldEcho) body, frozen, cue.at());
                x = blade.x;
                y = blade.y;
                z = blade.z;
            } else switch (cue.at()) {
                case BODY -> {
                    x = body.posX;
                    y = body.posY + body.height * .48;
                    z = body.posZ;
                }
                case MID, END -> {
                    if (strip) {
                        double t = cue.at() == At.END ? .88 : .5;
                        x += t * (g.tx - x);
                        z += t * (g.tz - z);
                    }
                }
                case LEFT, RIGHT -> {
                    double dx = strip ? g.tx - x : x - body.posX;
                    double dz = strip ? g.tz - z : z - body.posZ;
                    double length = Math.hypot(dx, dz);
                    if (length < .01) {
                        dx = -Math.sin(Math.toRadians(body.rotationYaw));
                        dz = Math.cos(Math.toRadians(body.rotationYaw));
                        length = 1;
                    }
                    double width = score.boss == SceneBossSignal.COURT ? 10 : 4.5;
                    double offset = (cue.at() == At.LEFT ? -width : width) / length;
                    x += (strip ? dx * .5 : 0) + dz * offset;
                    z += (strip ? dz * .5 : 0) - dx * offset;
                }
                case HIGH -> y += score == TechniqueScore.K11 ? 11
                    : score == TechniqueScore.C7 || score == TechniqueScore.K8 ? 15 : 5;
                case EAR -> {
                    if (listener.getDistanceSqToEntity(body) <= 55 * 55) {
                        x = listener.posX;
                        y = listener.posY;
                        z = listener.posZ;
                    }
                }
                default -> {}
            }
            double range = score.boss == SceneBossSignal.COURT ? 110 : 80;
            if (listener.getDistanceSq(x, y, z) >= range * range) return;
            Voice voice = audio.new Voice(cue, x, y, z, range);
            if (blade != null && cue.stage() == 0 && cue.delay() < 66) voice.approach = blade;
            voice.locate(mc.thePlayer, listener);
            voices.add(voice);
            mc.getSoundHandler()
                .playSound(voice);
        }

        void stop() {
            if (chorus != null) withdrawChorus(chorus.serial);
            releaseVoices();
            frozen = null;
            cancelled = -1;
            pending.clear();
        }

        void releaseVoices() {
            if (chorus != null) chorus.releaseVoices();
            for (Voice voice : voices) voice.stop();
            voices.clear();
        }
    }

    /** One acoustic centre per wing, in the locked yaw and pitch of the target, independent of the listener. */
    static final class Blade {

        final EntityOldEcho owner;
        final double x, y, z, dx, dy, dz;

        Blade(EntityOldEcho owner, Subject subject, At at) {
            this.owner = owner;
            boolean left = at == At.LEFT, front = at == At.MID;
            double yaw = Math.toRadians(subject.yaw()), pitch = Math.toRadians(subject.pitch());
            double angle = Math.toRadians(front ? -5.2 : left ? -51 : 53);
            double elevation = Math.toRadians(front ? 37 : left ? 8 : 10);
            double side = -Math.sin(angle) * Math.cos(elevation);
            double forward = Math.cos(angle) * Math.cos(elevation);
            double flat = Math.cos(pitch) * forward + Math.sin(pitch) * Math.sin(elevation);
            double up = Math.sin(elevation) * Math.cos(pitch) - forward * Math.sin(pitch);
            double tx = Math.cos(yaw) * side - Math.sin(yaw) * flat;
            double tz = Math.sin(yaw) * side + Math.cos(yaw) * flat;
            double held = front ? .854 : left ? 1.35 : 1.34;
            double fall = front || left ? -.31 : -.46;
            double shift = Math.sin(pitch) * fall;
            x = subject.x() + held * tx - Math.sin(yaw) * shift;
            y = subject.feet() + subject.eye() + held * up + Math.cos(pitch) * fall;
            z = subject.z() + held * tz + Math.cos(yaw) * shift;
            double travel = (front ? 26 : left ? 22 : 19) - held;
            dx = tx * travel;
            dy = up * travel;
            dz = tz * travel;
        }

        static double remaining(int age) {
            return age <= 0 ? 1 : age >= 8 ? 0 : 1 - Math.pow(age / 8., 1.48);
        }
    }

    /** NONE is routed as direct UI audio by Hodgepodge. Positional cues need LINEAR for mono spatialization. */
    final class Voice extends MovingSound {

        final Cue cue;
        private final double x, y, z, rangeSq;
        private float level;
        private Blade approach;

        Voice(Cue cue, double x, double y, double z, double range) {
            super(new ResourceLocation("gtsr", cue.key()));
            this.cue = cue;
            this.x = x;
            this.y = y;
            this.z = z;
            rangeSq = range * range;
            xPosF = (float) x;
            yPosF = (float) y;
            zPosF = (float) z;
            field_147663_c = cue.pitch();
            field_147666_i = cue.at() == At.EAR ? ISound.AttenuationType.NONE : ISound.AttenuationType.LINEAR;
            level = volume = cue.gain();
        }

        void locate(Entity player, Entity eye) {
            double dx = x - eye.posX, dy = y - eye.posY, dz = z - eye.posZ;
            if (approach != null) {
                double left = Blade.remaining(approach.owner.getSkillTicks() - cue.delay());
                dx += left * approach.dx;
                dy += left * approach.dy;
                dz += left * approach.dz;
                if (left == 0) approach = null;
            }
            double distanceSq = dx * dx + dy * dy + dz * dz;
            double d = Math.min(1, distanceSq / rangeSq);
            volume = level * (float) ((1 - d) / (1 + 4 * d));
            if (cue.at() == At.EAR) return;
            if (eye != player) {
                // 1.7.10's SoundManager uses the player as its listener, even with a detached render camera.
                double yaw = Math.toRadians(eye.rotationYaw);
                double sin = Math.sin(yaw), cos = Math.cos(yaw);
                double left = dx * cos + dz * sin, front = dz * cos - dx * sin;
                double pitch = Math.toRadians(player.rotationPitch - eye.rotationPitch);
                double horizontal = front * Math.cos(pitch) + dy * Math.sin(pitch);
                dy = dy * Math.cos(pitch) - front * Math.sin(pitch);
                yaw = Math.toRadians(player.rotationYaw);
                sin = Math.sin(yaw);
                cos = Math.cos(yaw);
                dx = left * cos - horizontal * sin;
                dz = left * sin + horizontal * cos;
            }
            // Project the bearing inside vanilla's 16-block linear range. The additional trim is at most 0.42 dB.
            double scale = distanceSq > .5625 ? .75 / Math.sqrt(distanceSq) : 1;
            xPosF = (float) (player.posX + dx * scale);
            yPosF = (float) (player.posY + dy * scale);
            zPosF = (float) (player.posZ + dz * scale);
        }

        void stop() {
            donePlaying = true;
        }

        void soften() {
            level *= .5F;
            volume *= .5F;
        }

        @Override
        public void update() {
            if (donePlaying || cue.at() == At.EAR) return;
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.thePlayer == null || mc.theWorld == null) stop();
            else locate(mc.thePlayer, listener(mc));
        }
    }
}
