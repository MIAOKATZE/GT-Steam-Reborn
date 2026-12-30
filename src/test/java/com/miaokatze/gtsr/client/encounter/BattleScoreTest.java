// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
import net.minecraft.client.audio.MusicTicker;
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
    void stasisCutsOnlyTheCourtTrackAndKeepsItsPositionThroughTheStrike() {
        var court = new BattleScore.Loop(SceneBossSignal.COURT, BattleEnvelope.FULL, 0);
        var other = new BattleScore.Loop(SceneBossSignal.KING, BattleEnvelope.FULL, 0);
        float full = court.getVolume();
        for (int i = 0; i < 60; i++) {
            court.fade(true, true);
            other.fade(true, true);
            assertTrue(court.canRepeat());
            assertEquals(full * .07F, court.getVolume(), 1e-6F);
            assertEquals(full, other.getVolume());
        }
        for (int i = 1; i <= 16; i++) {
            float last = court.getVolume();
            court.fade(true, false);
            if (i <= 2) assertEquals(last, court.getVolume());
            else assertTrue(court.getVolume() > last);
            if (i == 7) {
                float atRestart = court.getVolume();
                court = new BattleScore.Loop(court.id, court.gain, court.recovery);
                assertEquals(atRestart, court.getVolume());
            }
        }
        assertEquals(full, court.getVolume());
        court.fade(true, true);
        for (int i = 0; i < 60; i++) {
            float last = court.getVolume();
            court.fade(false, false);
            assertTrue(court.getVolume() < last);
        }
        assertEquals(0F, court.getVolume());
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
    void onlyMasterMuteStopsBothStreamsAndRestoringItRestartsJustTheCurrentFight() {
        for (SoundCategory category : SoundCategory.values()) levels.put(category, 0F);
        scene.kind = SceneBossSignal.KING;
        score.tick(mc, scene);
        assertTrue(mixer.started.isEmpty());
        assertFalse(score.allowMusic(record("minecraft:music.game")));
        levels.put(SoundCategory.MASTER, .25F);
        for (int i = 0; i < 40; i++) score.tick(mc, scene);
        assertEquals(
            .58F,
            mixer.started.get(0)
                .getVolume(),
            1e-6F);
        scene.kind = SceneBossSignal.HIVE;
        score.tick(mc, scene);
        assertEquals(2, mixer.started.size());
        levels.put(SoundCategory.MASTER, 0F);
        for (int i = 0; i < 100; i++) score.tick(mc, scene);
        assertEquals(2, mixer.stopped);
        assertEquals(2, mixer.started.size());
        levels.put(SoundCategory.MASTER, 1F);
        score.tick(mc, scene);
        assertEquals(3, mixer.started.size());
        assertEquals(
            new ResourceLocation("gtsr:hive.battle"),
            mixer.started.get(2)
                .getPositionedSoundLocation());
        for (SoundCategory category : SoundCategory.values()) assertEquals(
            category == SoundCategory.MASTER ? 1F : 0F,
            levels.get(category)
                .floatValue());
    }

    @Test
    void aConfirmedStreamLostAtTheLoopBoundaryResumesInPlaceButFailedOpensBackOff() {
        scene.kind = SceneBossSignal.KING;
        levels.put(SoundCategory.MUSIC, 0F);
        for (int i = 0; i < 3203; i++) score.tick(mc, scene);
        ISound first = mixer.started.get(0);
        mixer.lost = true;
        score.tick(mc, scene);
        assertEquals(2, mixer.started.size());
        assertFalse(first.canRepeat());
        assertEquals(.58F, mixer.startVolume, 1e-6F);
        assertEquals(
            first.getVolume(),
            mixer.started.get(1)
                .getVolume());
        assertFalse(score.allowMusic(record("minecraft:music.game")));
        for (int i = 0; i < 90; i++) score.tick(mc, scene);
        assertEquals(2, mixer.started.size());
        assertEquals(2, mixer.stopped);
        score.tick(mc, null);
        for (int i = 0; i < 100; i++) score.tick(mc, null);
        assertEquals(2, mixer.started.size());
        assertTrue(score.allowMusic(record("minecraft:music.game")));
    }

    @Test
    void lostStreamsKeepVanillaOutDuringRetryAndNeverDelayAnotherSite() {
        scene.kind = SceneBossSignal.CAUSAL_OBSERVER;
        levels.put(SoundCategory.MUSIC, 0F);
        mixer.lost = true;
        for (int i = 0; i < 50; i++) score.tick(mc, scene);
        assertEquals(1, mixer.started.size());
        assertEquals(1, mixer.stopped);
        assertFalse(score.allowMusic(record("minecraft:music.game")));
        scene.kind = SceneBossSignal.COURT;
        score.tick(mc, scene);
        assertEquals(2, mixer.started.size());
    }

    @Test
    void pausesOnlyVanillaMusicUntilTheCrossfadeEnds() {
        ISound ambient = record("minecraft:music.game");
        assertTrue(score.allowMusic(ambient));
        assertTrue(score.allowMusic(record("other:music.game")));
        scene.kind = SceneBossSignal.KING;
        for (int i = 0; i < 40; i++) score.tick(mc, scene);
        assertEquals(1, mixer.stopped);
        assertEquals(ambient, mixer.lastStopped);
        for (MusicTicker.MusicType type : MusicTicker.MusicType.values())
            assertFalse(score.allowMusic(PositionedSoundRecord.func_147673_a(type.getMusicTickerLocation())));
        assertTrue(score.allowMusic(record("minecraft:records.cat")));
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
        float startVolume;

        private Mixer() {
            super(null, null);
        }

        @Override
        public void playSound(ISound sound) {
            startVolume = sound.getVolume();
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
