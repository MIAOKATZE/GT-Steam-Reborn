// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.MovingSound;
import net.minecraft.client.audio.MusicTicker;
import net.minecraft.client.audio.PositionedSoundRecord;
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

    // Vanilla can keep a music.game record across dimensions. Keep its identity so MusicTicker can
    // schedule its next track normally. Never stop a whole category or replace the ticker's ISound.
    boolean allowMusic(ISound sound) {
        if (sound.getClass() != PositionedSoundRecord.class) return true;
        ResourceLocation key = sound.getPositionedSoundLocation();
        if (!key.equals(MusicTicker.MusicType.GAME.getMusicTickerLocation())
            && !key.equals(MusicTicker.MusicType.CREATIVE.getMusicTickerLocation())) return true;
        if (current != null || outgoing != null) return false;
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
        if (outgoing != null && !outgoing.fade(false)) {
            stop(mc, outgoing);
            outgoing = null;
        }
        if (id == 0) return;
        if (mc.gameSettings.getSoundLevel(SoundCategory.MUSIC) <= 0
            || mc.gameSettings.getSoundLevel(SoundCategory.MASTER) <= 0) {
            stop(mc, current);
            current = null;
            retry = 0;
            return;
        }
        // Restart a stopped stream after a device reset. Back off on a silent OpenAL backend.
        if (current != null && ++current.age > 20
            && current.age % 20 == 0
            && !mc.getSoundHandler()
                .isSoundPlaying(current)) {
            stop(mc, current);
            current = null;
            retry = 80;
        }
        if (current == null) {
            if (retry > 0) {
                retry--;
                return;
            }
            if (background != null) {
                mc.getSoundHandler()
                    .stopSound(background);
                background = null;
            }
            current = new Loop(id);
            mc.getSoundHandler()
                .playSound(current);
        }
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
        int age, gain;

        Loop(int id) {
            super(new ResourceLocation("gtsr", TRACKS[id]));
            this.id = id;
            repeat = true;
            field_147665_h = 0;
            field_147666_i = ISound.AttenuationType.NONE;
            volume = 0.01F;
        }

        boolean fade(boolean in) {
            gain = BattleEnvelope.tick(gain, in);
            volume = BattleEnvelope.volume(gain);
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
