// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.echo;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.MovingSound;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;

import com.github.bsideup.jabel.Desugar;
import com.miaokatze.gtsr.client.echo.TechniqueScore.At;
import com.miaokatze.gtsr.client.echo.TechniqueScore.Cue;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects.Signal;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One client-side score per casting body. Uses the same authenticated edges as the field drawings. */
@SideOnly(Side.CLIENT)
public final class TechniqueAudio implements BattlefieldLayer {

    private final Map<Entity, Cast> casts = new IdentityHashMap<>();

    public static void register() {
        TechniqueAudio layer = new TechniqueAudio();
        CombatEffectsClient.layer(layer);
        FMLCommonHandler.instance()
            .bus()
            .register(layer);
    }

    @Override
    public void render(Entity source, Signal signal, double ox, double oy, double oz, float partial) {
        // Rendering can be culled, paused or repeated. It never advances sound.
    }

    @Override
    public void reset() {
        for (Cast cast : casts.values()) cast.stop();
        casts.clear();
    }

    @Override
    public void receive(Entity source, Signal signal) {
        // Both the hive and the observer use palette 3. The body identifies the instrument.
        int boss = source instanceof EntitySilentKing ? 2
            : source instanceof EntityOldEcho echo ? switch (echo.getKind()) {
            case DC02 -> 0;
            case DC08 -> 1;
            case DO02 -> 3;
            case DO01 -> 4;
            default -> -1;
            } : -1;
        TechniqueScore score = TechniqueScore.select(boss, signal.skill);
        if (score == null) return;
        // Late tracking can restore the sinking bricks after the F11 impact has finished.
        if (score == TechniqueScore.F11 && signal.stage == 1 && signal.duration == 0) return;
        int serial = signal.sequence >>> 5;
        Cast cast = casts.get(source);
        if (cast == null || cast.serial != serial || cast.score != score) {
            if (signal.stage == 2) return;
            if (cast != null) cast.stop();
            cast = new Cast(source, score, serial);
            casts.put(source, cast);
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
            } else if (!cast.pending.isEmpty()) cast.advance(cast.clock());
        }
    }

    @Desugar
    record Note(Cue cue, CombatGeometry mark, int due) {}

    static class Cast {

        final Entity body;
        final TechniqueScore score;
        final int serial;
        final List<Note> pending = new ArrayList<>();
        final List<Voice> voices = new ArrayList<>();
        int warned, landed, cancelled, until;

        Cast(Entity body, TechniqueScore score, int serial) {
            this.body = body;
            this.score = score;
            this.serial = serial;
        }

        void edge(Signal s, int now) {
            int zone = s.sequence & 31, bit = 1 << zone;
            if ((cancelled & bit) != 0) return;
            if (s.stage == 2) {
                cancelled |= bit;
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
            if ((landed & bit) != 0 || s.stage == 0 && (warned & bit) != 0) return;
            if (s.stage == 0) warned |= bit;
            else {
                landed |= bit;
                pending.removeIf(n -> n.cue.zone() == zone && n.cue.stage() == 0);
            }
            until = now + Math.max(s.duration, 100);
            int elapsed = score.elapsed(s.stage, zone, s.duration);
            for (Cue cue : score.cues) {
                if (cue.stage() != s.stage || cue.zone() != zone) continue;
                // A convulsion leaves the eye's later draw intact, but there is no wound to hear.
                if (score == TechniqueScore.M4 && s.direction == 1 && cue.at() == At.MARK) continue;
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
            for (Note n : pending) if (n.due <= tick) latest = Math.max(latest, n.due);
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
            Entity listener = mc.renderViewEntity == null ? mc.thePlayer : mc.renderViewEntity;
            if (listener == null || listener.worldObj != body.worldObj) return;
            Cue cue = note.cue;
            CombatGeometry g = note.mark;
            double x = g.x, y = g.y + .7, z = g.z;
            boolean strip = g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN;
            switch (cue.at()) {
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
                case HIGH -> y += score == TechniqueScore.K11 ? 11 : 5;
                case EAR -> {
                    if (listener.getDistanceSqToEntity(body) <= 55 * 55) {
                        x = listener.posX;
                        y = listener.posY;
                        z = listener.posZ;
                    }
                }
                default -> {}
            }
            double distance = listener.getDistanceSq(x, y, z);
            double range = score == TechniqueScore.C4 || score == TechniqueScore.C11 ? 110 : 80;
            if (distance >= range * range) return;
            float gain = cue.gain() * (float) ((1 - distance / (range * range)) / (1 + 4 * distance / (range * range)));
            Voice voice = new Voice(cue, x, y, z, gain);
            voices.add(voice);
            mc.getSoundHandler()
                .playSound(voice);
        }

        void stop() {
            for (Voice voice : voices) voice.stop();
        }
    }

    /** One-shot positional mono. Apply arena distance once, separately from mix levels and vanilla category gain. */
    private static final class Voice extends MovingSound {

        final Cue cue;

        Voice(Cue cue, double x, double y, double z, float level) {
            super(new ResourceLocation("gtsr", cue.key()));
            this.cue = cue;
            xPosF = (float) x;
            yPosF = (float) y;
            zPosF = (float) z;
            field_147663_c = cue.pitch();
            field_147666_i = ISound.AttenuationType.NONE;
            volume = level;
        }

        void stop() {
            donePlaying = true;
        }

        @Override
        public void update() {}
    }
}
