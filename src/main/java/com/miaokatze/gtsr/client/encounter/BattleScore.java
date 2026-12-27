// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.MovingSound;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.util.ResourceLocation;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;

/** Only the server's site membership starts a score. Never alter the user's sound category levels. */
final class BattleScore {

    private static final String[] TRACKS = { "", "silent_king.battle", "hive.battle", "colossus.battle",
        "antimeme.battle", "court.battle" };
    private WorldClient world;
    private Loop current, outgoing;
    private ISound background;
    private int requested, retry;

    // MusicTicker owns one record, which can survive a dimension change. Stop that exact sound,
    // never a category. The ticker keeps its own schedule when the encounter releases the mix.
    boolean allowMusic(ISound sound) {
        ResourceLocation key = sound.getPositionedSoundLocation();
        if (!"minecraft".equals(key.getResourceDomain()) || !key.getResourcePath()
            .startsWith("music.")) return true;
        if (requested != 0 || outgoing != null) return false;
        background = sound;
        return true;
    }

    void tick(Minecraft mc, SceneBossSignal scene) {
        if (world != mc.theWorld) {
            reset(mc);
            world = mc.theWorld;
        }
        if (requested == 0 && outgoing == null && scene == null || mc.isGamePaused()) return;
        int id = mc.thePlayer == null || !mc.thePlayer.isEntityAlive() || scene == null ? 0 : scene.score();
        if (id != requested) {
            requested = id;
            retry = 0;
            if (id != 0 && background != null) {
                mc.getSoundHandler()
                    .stopSound(background);
                background = null;
            }
            if (outgoing != null && outgoing.id == id) {
                // Retracing a boundary during a crossfade preserves the playback positions of both tracks.
                Loop returning = outgoing;
                outgoing = current;
                current = returning;
            } else if (current != null) {
                stop(mc, outgoing);
                outgoing = current;
                current = null;
            }
        }
        // Battle streams are registered as MASTER. OpenAL applies master gain once, globally.
        if (mc.gameSettings.getSoundLevel(SoundCategory.MASTER) <= 0) {
            stop(mc, current);
            stop(mc, outgoing);
            current = outgoing = null;
            retry = 0;
            return;
        }
        if (outgoing != null && !outgoing.fade(false)) {
            stop(mc, outgoing);
            outgoing = null;
        }
        if (id == 0) return;
        // SoundManager can retire a live stream between EOF and the decoder queuing its next loop.
        // Recover on that tick at the existing gain. Only a source that never opened needs backoff.
        int resumeGain = 0;
        if (current != null && current.warmup == 0) {
            if (mc.getSoundHandler()
                .isSoundPlaying(current)) {
                current.confirmed = true;
            } else {
                if (current.confirmed) resumeGain = current.gain;
                else retry = 80;
                stop(mc, current);
                current = null;
            }
        }
        if (current == null) {
            if (retry > 0) {
                retry--;
                return;
            }
            current = new Loop(id, resumeGain);
            mc.getSoundHandler()
                .playSound(current);
        }
        if (current.warmup > 0) current.warmup--;
        current.fade(true);
    }

    private static void stop(Minecraft mc, Loop sound) {
        if (sound != null) {
            sound.stop();
            mc.getSoundHandler()
                .stopSound(sound);
        }
    }

    void reset(Minecraft mc) {
        stop(mc, current);
        stop(mc, outgoing);
        current = outgoing = null;
        world = null;
        requested = retry = 0;
    }

    private static final class Loop extends MovingSound {

        final int id;
        int warmup = 21, gain;
        boolean confirmed;

        Loop(int id, int resumeGain) {
            super(new ResourceLocation("gtsr", TRACKS[id]));
            this.id = id;
            repeat = true;
            field_147665_h = 0;
            field_147666_i = ISound.AttenuationType.NONE;
            gain = resumeGain;
            volume = gain == 0 ? .01F : level();
        }

        boolean fade(boolean in) {
            gain = BattleEnvelope.tick(gain, in);
            volume = level();
            return gain > 0;
        }

        private float level() {
            // Pull back only the king's own accompaniment during his listening window.
            return BattleEnvelope.volume(gain) * (id == SceneBossSignal.KING ? 1 - .84F * RoyalCue.silence(1) : 1);
        }

        @Override
        public void update() {
            // Gain is driven by the client tick, including the final ticks after leaving a structure.
        }

        void stop() {
            repeat = false;
            donePlaying = true;
        }
    }
}
