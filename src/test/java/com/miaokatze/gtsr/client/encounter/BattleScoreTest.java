// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.set;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.ResourceLocation;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;

/** Exercise the real score and its moving sounds without constructing a client or starting an audio device. */
class BattleScoreTest {

    private final BattleScore score = new BattleScore();
    private final SceneBossSignal scene = new SceneBossSignal();
    private final Minecraft mc = allocate(Minecraft.class);
    private final Mixer mixer = allocate(Mixer.class);
    private final EnumMap<SoundCategory, Float> levels = new EnumMap<>(SoundCategory.class);

    BattleScoreTest() throws Exception {
        mixer.started = new ArrayList<>();
        mc.thePlayer = allocate(Player.class);
        mc.gameSettings = allocate(GameSettings.class);
        set(mc.gameSettings, "mapSoundLevels", levels);
        set(mc, "mcSoundHandler", mixer);
        scene.state = 2;
    }

    @Test
    void allSitesStartDistinctLoopsOnAwakeningAndReleaseThemOnClear() {
        String[] tracks = { "", "silent_king", "hive", "colossus", "antimeme", "court" };
        for (int kind = 1; kind < tracks.length; kind++) {
            scene.kind = kind;
            scene.state = 0;
            score.tick(mc, scene);
            assertEquals(kind - 1, mixer.started.size());
            scene.state = 1;
            score.tick(mc, scene);
            ISound loop = mixer.started.get(kind - 1);
            assertEquals(
                "gtsr:" + tracks[kind] + ".battle",
                loop.getPositionedSoundLocation()
                    .toString());
            assertTrue(loop.canRepeat());
            assertEquals(ISound.AttenuationType.NONE, loop.getAttenuationType());
            scene.state = 2;
            for (int tick = 2; tick <= 40; tick++) {
                float before = loop.getVolume();
                score.tick(mc, scene);
                assertTrue(loop.getVolume() > before);
            }
            assertEquals(.58F, loop.getVolume(), 1e-6F);
            scene.state = 3;
            for (int tick = 1; tick <= 60; tick++) {
                float before = loop.getVolume();
                score.tick(mc, scene);
                assertTrue(loop.getVolume() < before);
                assertEquals(tick < 60, loop.canRepeat());
            }
            assertEquals(0F, loop.getVolume());
            assertEquals(kind, mixer.started.size());
            assertEquals(kind, mixer.stopped);
        }
        assertTrue(levels.isEmpty());
    }

    @Test
    void retracingTheBoundaryReversesBothStreamsInPlace() {
        scene.kind = SceneBossSignal.KING;
        for (int i = 0; i < 20; i++) score.tick(mc, scene);
        ISound king = mixer.started.get(0);
        assertEquals(.29F, king.getVolume(), 1e-6F);
        scene.kind = SceneBossSignal.HIVE;
        for (int i = 0; i < 10; i++) score.tick(mc, scene);
        ISound hive = mixer.started.get(1);
        assertEquals(BattleEnvelope.volume(40), king.getVolume());
        assertEquals(BattleEnvelope.volume(30), hive.getVolume());
        scene.kind = SceneBossSignal.KING;
        score.tick(mc, scene);
        assertEquals(BattleEnvelope.volume(43), king.getVolume());
        assertEquals(BattleEnvelope.volume(28), hive.getVolume());
        assertEquals(2, mixer.started.size());
        assertEquals(0, mixer.stopped);
        score.tick(mc, null);
        assertFalse(hive.canRepeat());
        assertEquals(BattleEnvelope.volume(41), king.getVolume());
        score.tick(mc, scene);
        assertEquals(BattleEnvelope.volume(44), king.getVolume());
        assertEquals(2, mixer.started.size());
        score.reset(mc);
        assertEquals(2, mixer.stopped);
    }

    @Test
    void mutedCategoriesAndLostStreamsNeverDelayAnotherSite() {
        scene.kind = SceneBossSignal.ANTIMEME;
        for (SoundCategory category : new SoundCategory[] { SoundCategory.MASTER, SoundCategory.MUSIC }) {
            levels.put(category, 0F);
            score.tick(mc, scene);
            assertTrue(mixer.started.isEmpty());
            assertEquals(
                0F,
                levels.remove(category)
                    .floatValue());
        }
        mixer.lost = true;
        for (int i = 0; i < 50; i++) score.tick(mc, scene);
        assertEquals(1, mixer.started.size());
        assertEquals(1, mixer.stopped);
        scene.kind = SceneBossSignal.COURT;
        score.tick(mc, scene);
        assertEquals(2, mixer.started.size());
    }

    @Test
    void pausesOnlyVanillaGameplaySelectionUntilTheCrossfadeEnds() {
        ISound ambient = record("minecraft:music.game");
        assertTrue(score.allowMusic(ambient));
        assertTrue(score.allowMusic(record("other:music.game")));
        scene.kind = SceneBossSignal.KING;
        for (int i = 0; i < 40; i++) score.tick(mc, scene);
        assertEquals(1, mixer.stopped);
        assertEquals(ambient, mixer.lastStopped);
        assertFalse(score.allowMusic(record("minecraft:music.game.creative")));
        assertTrue(score.allowMusic(record("minecraft:music.game.end.dragon")));
        assertTrue(score.allowMusic(record("other:music.game")));
        assertTrue(score.allowMusic(mixer.started.get(0)));
        score.tick(mc, null);
        assertFalse(score.allowMusic(record("minecraft:music.game")));
        for (int i = 0; i < 100; i++) score.tick(mc, null);
        assertEquals(2, mixer.stopped);
        assertTrue(score.allowMusic(record("minecraft:music.game.creative")));
    }

    private ISound record(String key) {
        return PositionedSoundRecord.func_147673_a(new ResourceLocation(key));
    }

    private static final class Player extends EntityClientPlayerMP {

        private Player() {
            super(null, null, null, null, null);
        }

        @Override
        public boolean isEntityAlive() {
            return !isDead;
        }
    }

    private static final class Mixer extends SoundHandler {

        List<ISound> started;
        int stopped;
        ISound lastStopped;
        boolean lost;

        private Mixer() {
            super(null, null);
        }

        @Override
        public void playSound(ISound sound) {
            started.add(sound);
        }

        @Override
        public boolean isSoundPlaying(ISound sound) {
            return !lost && sound.canRepeat();
        }

        @Override
        public void stopSound(ISound sound) {
            assertFalse(sound.canRepeat());
            lastStopped = sound;
            stopped++;
        }
    }
}
