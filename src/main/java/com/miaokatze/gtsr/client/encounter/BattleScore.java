// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
        if (outgoing != null && !outgoing.fade(false, false)) {
            stop(mc, outgoing);
            outgoing = null;
        }
        if (id == 0) return;
        // Only an accepted STOP snapshot can cut the court's own stream. A predicted skill tick can
        // get ahead of the release packet. Keep playing through the hold to preserve the decoder position.
        boolean held = id == SceneBossSignal.COURT && scene.entity >= 0
            && CourtStasisView.nearest(scene.entity, mc.thePlayer) != null;
        // SoundManager can retire a live stream between EOF and the decoder queuing its next loop.
        // Recover on that tick at the existing gain. Only a source that never opened needs backoff.
        int resumeGain = 0, recovery = 0;
        if (current != null && current.warmup == 0) {
            if (mc.getSoundHandler()
                .isSoundPlaying(current)) {
                current.confirmed = true;
            } else {
                if (current.confirmed) {
                    resumeGain = current.gain;
                    recovery = current.recovery;
                } else retry = 80;
                stop(mc, current);
                current = null;
            }
        }
        if (current == null) {
            if (retry > 0) {
                retry--;
                return;
            }
            current = new Loop(id, resumeGain, held ? Loop.RETURN : recovery);
            mc.getSoundHandler()
                .playSound(current);
        }
        if (current.warmup > 0) current.warmup--;
        current.fade(true, held);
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

    static final class Loop extends MovingSound {

        static final int RETURN = 16;
        final int id;
        int warmup = 21, gain, recovery;
        boolean confirmed;

        Loop(int id, int resumeGain, int recovery) {
            super(new ResourceLocation("gtsr", TRACKS[id]));
            this.id = id;
            repeat = true;
            field_147665_h = 0;
            field_147666_i = ISound.AttenuationType.NONE;
            gain = resumeGain;
            this.recovery = recovery;
            volume = (gain == 0 ? .01F : BattleEnvelope.volume(gain)) * mix();
        }

        private float mix() {
            if (recovery == 0) return 1;
            // Leave the first two ticks of the release free for the attack, then ease back over 700 ms.
            float t = Math.max(0, 1 - recovery / 14F);
            return .07F + .93F * t * t * (3 - 2 * t);
        }

        boolean fade(boolean in, boolean held) {
            gain = BattleEnvelope.tick(gain, in);
            if (in && id == SceneBossSignal.COURT) recovery = held ? RETURN : Math.max(0, recovery - 1);
            volume = BattleEnvelope.volume(gain) * mix();
            return gain > 0;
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
