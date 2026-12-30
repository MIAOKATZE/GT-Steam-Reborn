// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.client.audio.ISound;
import net.minecraft.entity.Entity;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtsr.ContractSupport;
import com.miaokatze.gtsr.client.echo.TechniqueScore.At;
import com.miaokatze.gtsr.client.echo.TechniqueScore.Cue;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects.Signal;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.TechniqueSlots;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.CourtSignal.Subject;

class TechniqueAudioTest {

    /** Exercise the actual cast queue without a world or an OpenAL device. */
    private static final class Track extends TechniqueAudio.Cast {

        final List<String> sounds = new ArrayList<>();

        Track(TechniqueScore score) {
            super(new TechniqueAudio(), null, score, 1);
        }

        void send(int stage, int zone, int remaining, int direction) {
            sendAt(0, stage, zone, remaining, direction);
        }

        void sendAt(int now, int stage, int zone, int remaining, int direction) {
            Signal signal = new Signal();
            signal.sequence = 32 + zone;
            signal.stage = stage;
            signal.duration = remaining;
            signal.direction = direction;
            edge(signal, now);
        }

        @Override
        int clock() {
            return -1;
        }

        void send(Cue cue) {
            int zone = cue.zone();
            int wire = zone, direction = 0;
            if (score.boss == SceneBossSignal.HIVE && score != TechniqueScore.H2) {
                wire = HiveClock.slot(score.skill, zone);
                direction = zone;
            } else if (score.boss == SceneBossSignal.COURT) {
                wire = CourtClock.firstZone(score.skill, zone);
                direction = score == TechniqueScore.C5 ? 3 : zone;
            } else if (score == TechniqueScore.M3 && zone == 1) direction = 2;
            send(cue.stage(), wire, score.elapsed(cue.stage(), zone, 0), direction);
        }

        @Override
        void play(TechniqueAudio.Note note) {
            sounds.add(
                note.cue()
                    .key());
        }
    }

    @Test
    void everyPageUsesThePublishedClocksAndRegisteredHostileEffects() throws IOException {
        JsonObject book = read("/encounter/techniques.json");
        JsonObject registry = read("/assets/gtsr/sounds.json");
        assertEquals(
            book.entrySet()
                .size(),
            TechniqueScore.values().length);
        for (TechniqueScore score : TechniqueScore.values()) {
            assertSame(score, TechniqueScore.select(score.boss, score.skill));
            assertEquals(
                Integer.parseInt(
                    score.name()
                        .substring(1)),
                TechniqueSlots.book(score.boss, score.skill));
            JsonObject form = book.getAsJsonObject(score.name());
            for (Cue cue : score.cues) {
                assertFalse("king.warning".equals(cue.key()), "A rear warning must not double as a cast");
                assertEquals(
                    "hostile",
                    registry.getAsJsonObject(cue.key())
                        .get("category")
                        .getAsString(),
                    cue.key());
                int beat = cue.zone();
                if (score.boss == SceneBossSignal.KING) beat /= 4;
                if (score == TechniqueScore.M3) beat = 0;
                if (score == TechniqueScore.H2 && beat > 0) beat = 1;
                JsonObject event = form.getAsJsonArray("events")
                    .get(beat)
                    .getAsJsonObject();
                int origin = event.get(cue.stage() == 0 ? "a" : "t")
                    .getAsInt();
                int end = cue.stage() == 0 ? event.get("t")
                    .getAsInt()
                    : form.get("castLen")
                        .getAsInt();
                int tick = score.at(cue);
                assertEquals(origin + cue.delay(), tick, score.name());
                assertTrue(tick >= origin && tick < end, score.name());
            }
            form.getAsJsonArray("events")
                .forEach(element -> {
                    JsonObject event = element.getAsJsonObject();
                    if (score == TechniqueScore.C10 && event.has("interval")) {
                        for (int t = event.get("t")
                            .getAsInt(); t <= event.get("b")
                                .getAsInt(); t += event.get("interval")
                                    .getAsInt()) {
                            int pulse = t;
                            assertTrue(
                                Arrays.stream(score.cues)
                                    .anyMatch(c -> c.stage() == 1 && score.at(c) == pulse),
                                "rift at " + pulse);
                        }
                    }
                    int at = element.getAsJsonObject()
                        .get("t")
                        .getAsInt();
                    assertTrue(
                        Arrays.stream(score.cues)
                            .anyMatch(c -> c.stage() == 1 && score.at(c) == at),
                        score + " at " + at);
                });
        }
    }

    private static JsonObject read(String path) throws IOException {
        try (InputStream stream = TechniqueAudioTest.class.getResourceAsStream(path)) {
            assertNotNull(stream);
            return new JsonParser().parse(new InputStreamReader(stream, StandardCharsets.UTF_8))
                .getAsJsonObject();
        }
    }

    @Test
    void oneSacCanBeSuppressedWithoutMutingItsNeighbour() {
        Track tide = new Track(TechniqueScore.H8);
        tide.send(0, 0, 40, 0);
        tide.send(0, 1, 40, 0);
        tide.send(2, 0, 0, 0);
        tide.send(1, 0, 10, 0);
        tide.advance(28);
        assertEquals(Arrays.asList("hive.tide", "hive.tension"), tide.sounds);
        tide.send(1, 1, 10, 0);
        tide.send(1, 1, 10, 0);
        tide.advance(41);
        assertEquals(Arrays.asList("hive.tide", "hive.tension", "entity.dr-14.splash", "hive.hatch"), tide.sounds);
    }

    @Test
    void groupsOfWorkersAndNeedlesSoundOncePerWaveEvenWhenReplayed() {
        for (TechniqueScore score : Arrays.asList(TechniqueScore.H1, TechniqueScore.H7, TechniqueScore.H12)) {
            Track track = new Track(score);
            int count = score == TechniqueScore.H1 ? 4 : score == TechniqueScore.H7 ? 5 : 1;
            int beats = score == TechniqueScore.H12 ? 4 : 3;
            for (int beat = 0; beat < beats; beat++) {
                int first = HiveClock.slot(score.skill, beat);
                int points = score == TechniqueScore.H1 && beat > 0 ? 2 : count;
                int start = track.sounds.size();
                for (int repeat = 0; repeat < 2; repeat++) for (int i = points - 1; i >= 0; i--)
                    track.send(1, first + i, HiveClock.span(score.skill, beat, 1), beat);
                track.advance(HiveClock.contact(score.skill, beat) + 4);
                int expected = 0;
                for (Cue c : score.cues) if (c.stage() == 1 && c.zone() == beat) expected++;
                assertEquals(expected, track.sounds.size() - start, score + " beat " + beat);
            }
        }
    }

    @Test
    void giftsKeepTheirOwnClockThroughIdleReloadAndAnyHandoffTick() {
        for (TechniqueScore score : Arrays.asList(TechniqueScore.H5, TechniqueScore.K9)) {
            int[] answers = score == TechniqueScore.H5 ? new int[] { 14, 23 } : new int[] { 12, 22, 34 };
            for (int handoff = 0; handoff <= 36; handoff++) {
                Track call = new Track(score), active = call;
                int full = score.elapsed(1, 0, 0);
                call.sendAt(500, 1, 0, full, 0);
                int expected = 2;
                for (int age = 0; age <= 35; age++) {
                    if (age == handoff) {
                        active = new Track(score == TechniqueScore.H5 ? TechniqueScore.H13 : TechniqueScore.K1);
                        active.replace(call);
                    }
                    if (age == 7) call.sendAt(507, 1, 0, full, 0);
                    if (age == 17) active.releaseVoices();
                    for (int answer : answers) if (age == answer) expected++;
                    active.advanceClock(500 + age);
                    active.advanceClock(500 + age);
                    assertEquals(expected, call.sounds.size(), score + " handoff " + handoff + " at " + age);
                }
                assertTrue(call.pending.isEmpty());
            }
        }
    }

    @Test
    void lateGiftSkipsOldAnswersAndCancellationRetiresTheRest() {
        Track call = new Track(TechniqueScore.H5);
        call.sendAt(500, 1, 0, HiveClock.span(5, 0, 1) - 18, 0);
        call.advanceClock(504);
        assertTrue(call.sounds.isEmpty());
        call.advanceClock(505);
        assertEquals(Arrays.asList("hive.answer"), call.sounds);
        Track decree = new Track(TechniqueScore.K9);
        decree.sendAt(200, 1, 0, 12, 0);
        decree.sendAt(209, 2, 0, 0, 0);
        decree.advanceClock(234);
        assertTrue(decree.pending.isEmpty());
        assertEquals(Arrays.asList("king.chant", "king.knuckle"), decree.sounds);
    }

    @Test
    void supportTailUsesTheImpactClockAndCannotOutliveTwoCasts() {
        Track call = new Track(TechniqueScore.H5), next = new Track(TechniqueScore.H13);
        call.send(1, 0, call.score.elapsed(1, 0, 0), 0);
        next.replace(call);
        next.advanceClock(14);
        assertEquals(Arrays.asList("hive.shell", "entity.dr-11.healed", "hive.answer"), call.sounds);
        new Track(TechniqueScore.H2).replace(next);
        next.advanceClock(23);
        assertEquals(3, call.sounds.size());
        assertTrue(call.pending.isEmpty());
    }

    @Test
    void chorusAnswersAfterReleaseAndOnlyTheMatchingDismissalCanCutItsTail() {
        for (int exit = 0; exit < 3; exit++) {
            Track call = new Track(TechniqueScore.H10);
            call.send(1, 0, HiveClock.span(10, 0, 1), 0);
            assertEquals(Arrays.asList("hive.chorus", "hive.shell"), call.sounds);
            Cue cue = call.score.cues[2];
            TechniqueAudio.Voice voice = call.audio.new Voice(cue, 0, 0, 0, 80);
            call.voices.add(voice);
            Track next = new Track(TechniqueScore.H13);
            next.replace(call);
            next.withdrawChorus(call.serial + 1);
            assertFalse(voice.isDonePlaying());
            assertEquals(.5F * cue.gain(), voice.getVolume());
            Entity ear = ContractSupport.allocate(EntitySilentKing.class);
            voice.locate(ear, ear);
            assertEquals(.5F * cue.gain(), voice.getVolume());
            if (exit == 0) next.withdrawChorus(call.serial);
            else if (exit == 1) next.releaseVoices();
            else new Track(TechniqueScore.H2).replace(next);
            assertTrue(voice.isDonePlaying());
            assertTrue(call.voices.isEmpty());
        }
        Track interrupted = new Track(TechniqueScore.H10);
        interrupted.send(0, 0, 40, 0);
        new Track(TechniqueScore.H13).replace(interrupted);
        interrupted.advance(26);
        assertEquals(Arrays.asList("hive.wings"), interrupted.sounds);
    }

    @Test
    void nearAndFarBearingsStaySpatialWithoutVanillaCutoffOrAddedGain() {
        TechniqueAudio layer = new TechniqueAudio();
        Entity ear = ContractSupport.allocate(EntitySilentKing.class);
        ear.posX = 4600.5;
        ear.posY = 64;
        ear.posZ = -1342.5;
        for (double range : new double[] { 80, 110 }) {
            Cue cue = range == 80 ? TechniqueScore.F4.cues[1] : TechniqueScore.C6.cues[1];
            for (int side : new int[] { -1, 1 }) {
                float previous = cue.gain();
                for (int i = 0; i <= 2 * range + 2; i++) {
                    double distance = i * .5;
                    TechniqueAudio.Voice voice = layer.new Voice(cue, ear.posX + side * distance, ear.posY, ear.posZ,
                        range);
                    voice.locate(ear, ear);
                    assertEquals(ISound.AttenuationType.LINEAR, voice.getAttenuationType());
                    assertEquals(side * Math.min(.75, distance), voice.getXPosF() - ear.posX, .0005);
                    assertEquals(cue.pitch(), voice.getPitch());
                    double d = distance * distance / (range * range);
                    double level = cue.gain() * Math.max(0, 1 - d) / (1 + 4 * d);
                    assertEquals(level, voice.getVolume(), 1e-6);
                    assertTrue(previous >= voice.getVolume());
                    assertEquals(distance < range, voice.getVolume() > 0);
                    previous = voice.getVolume();
                }
            }
        }
        for (Cue cue : TechniqueScore.C5.cues) if (cue.at() == TechniqueScore.At.EAR) {
            TechniqueAudio.Voice voice = layer.new Voice(cue, ear.posX, ear.posY, ear.posZ, 110);
            voice.locate(ear, ear);
            assertEquals(ISound.AttenuationType.NONE, voice.getAttenuationType());
            assertEquals(cue.gain(), voice.getVolume());
        }
    }

    @Test
    void spectatorBearingUsesCameraYawAndPitchInThePlayersListeningFrame() {
        TechniqueAudio layer = new TechniqueAudio();
        Entity ear = ContractSupport.allocate(EntitySilentKing.class);
        ear.posX = 420;
        ear.posY = 219;
        ear.posZ = -370;
        Entity camera = ContractSupport.allocate(EntitySilentKing.class);
        camera.posX = -18;
        camera.posY = 14;
        camera.posZ = 30;
        camera.rotationYaw = 90;
        Cue cue = TechniqueScore.K6.cues[3];
        TechniqueAudio.Voice voice = layer.new Voice(cue, camera.posX - 12, camera.posY, camera.posZ, 80);
        voice.locate(ear, camera);
        assertEquals(ear.posZ + .75, voice.getZPosF(), .0001);
        assertTrue(voice.getVolume() > cue.gain() * .85);
        float initial = voice.getVolume();
        camera.rotationYaw = 0;
        voice.locate(ear, camera);
        assertEquals(ear.posX - .75, voice.getXPosF(), .0001);
        camera.rotationYaw = 90;
        camera.rotationPitch = 30;
        ear.rotationYaw = -90;
        ear.rotationPitch = -30;
        voice.locate(ear, camera);
        assertEquals(ear.posX + .375, voice.getXPosF(), .0001);
        assertEquals(ear.posY + .75 * Math.sqrt(.75), voice.getYPosF(), .0001);
        assertEquals(initial, voice.getVolume());
        camera.posX -= 24;
        voice.locate(ear, camera);
        assertEquals(ear.posX - .375, voice.getXPosF(), .0001);
        assertEquals(initial, voice.getVolume());
    }

    @Test
    void privateAndConditionalCuesRequireTheirAcknowledgement() {
        for (TechniqueScore score : Arrays
            .asList(TechniqueScore.M4, TechniqueScore.M5, TechniqueScore.M7, TechniqueScore.M11)) {
            Track track = new Track(score);
            track.send(1, 0, score.elapsed(1, 0, 0), 1);
            assertTrue(track.sounds.isEmpty());
            track.advance(score.edge(1, 0) + 12);
            assertFalse(track.sounds.isEmpty());
        }
        Track mirror = new Track(TechniqueScore.M3);
        mirror.send(1, 0, mirror.score.elapsed(1, 0, 0), 0);
        mirror.send(1, 1, 12, 0);
        mirror.advance(100);
        assertEquals(Arrays.asList("entity.do-02.shutter"), mirror.sounds);
        mirror.send(1, 1, 12, 2);
        mirror.send(1, 1, 12, 2);
        assertEquals(Arrays.asList("entity.do-02.shutter", "entity.di-10.parry", "entity.di-10.return"), mirror.sounds);
        for (int direction : new int[] { 0, 3 }) {
            Track blood = new Track(TechniqueScore.C5);
            blood.send(1, 0, blood.score.elapsed(1, 0, 0), direction);
            blood.advance(68);
            assertEquals(direction == 3 ? 3 : 1, blood.sounds.size());
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void resourceReloadKeepsPendingCuesButRecastAndWorldResetRetireThem() throws Exception {
        TechniqueAudio layer = new TechniqueAudio();
        EntitySilentKing king = ContractSupport.allocate(EntitySilentKing.class);
        Signal warning = new Signal();
        warning.skill = TechniqueScore.K11.skill;
        warning.sequence = 63 * 32 + 4;
        warning.duration = 52;
        warning.stage = 0;
        layer.receive(king, warning);
        Map<Entity, TechniqueAudio.Cast> casts = (Map<Entity, TechniqueAudio.Cast>) ContractSupport.get(layer, "casts");
        TechniqueAudio.Cast first = casts.get(king);
        assertEquals(1, first.pending.size());
        layer.releaseVoices();
        layer.receive(king, warning);
        assertSame(first, casts.get(king));
        assertEquals(1, first.pending.size());
        warning.sequence = 4;
        layer.receive(king, warning);
        TechniqueAudio.Cast next = casts.get(king);
        assertEquals(0, next.serial);
        assertTrue(first.pending.isEmpty());
        assertEquals(1, next.pending.size());
        layer.reset();
        assertTrue(casts.isEmpty());
        assertTrue(next.pending.isEmpty());
    }

    @Test
    void ordinaryTicksPreserveEveryVoiceExactlyOnce() {
        int count = 0;
        for (TechniqueScore score : TechniqueScore.values()) {
            Track track = new Track(score);
            List<String> expected = new ArrayList<>();
            int end = 0;
            for (Cue cue : score.cues) end = Math.max(end, score.at(cue));
            for (int tick = 0; tick <= end; tick++) {
                for (Cue cue : score.cues) {
                    if (score.at(cue) == tick) expected.add(cue.key());
                    if (score.at(cue) - cue.delay() == tick) track.send(cue);
                }
                track.advance(tick);
                assertEquals(expected, track.sounds, score + " at " + tick);
            }
            count += track.sounds.size();
        }
        assertEquals(62, TechniqueScore.values().length);
        assertEquals(615, count);
    }

    @Test
    void firstRushHasAWeightAndTheHeldSteelIsSilentUntilTheFinalBreath() {
        Track rush = new Track(TechniqueScore.C11);
        rush.send(0, 0, CourtClock.end(CourtClock.STASIS), 0);
        for (int t = 0; t <= 101; t++) {
            int before = rush.sounds.size();
            rush.advance(t);
            if (t == 58) assertEquals(
                Arrays.asList("entity.do-01.impact", "king.orbit.pass"),
                rush.sounds.subList(before, rush.sounds.size()));
            if (t == 74)
                assertEquals(Arrays.asList("entity.do-02.key"), rush.sounds.subList(before, rush.sounds.size()));
            if (t > 74) assertEquals(before, rush.sounds.size());
        }
    }

    @Test
    void suspendedBladesRemainOnTheirOwnSideAndStopAtTheFaceForAnyLockedView() {
        for (int yaw = 0; yaw < 360; yaw += 15) for (int pitch = -90; pitch <= 90; pitch += 15) {
            Subject pose = new Subject(2, new UUID(1, 2), 1526, 48, -923, 1.62F, yaw, pitch);
            double cos = Math.cos(Math.toRadians(yaw)), sin = Math.sin(Math.toRadians(yaw));
            for (At lane : new At[] { At.LEFT, At.RIGHT, At.MID }) {
                var blade = new TechniqueAudio.Blade(null, pose, lane);
                double error = Math.hypot(blade.x - pose.x(), blade.z - pose.z());
                double held = Math.hypot(error, blade.y - pose.feet() - pose.eye());
                assertTrue(held > .6 && held < 1.5);
                double before = Double.MAX_VALUE;
                for (int age = 0; age <= 8; age++) {
                    double u = TechniqueAudio.Blade.remaining(age);
                    double x = blade.x - pose.x() + u * blade.dx;
                    double z = blade.z - pose.z() + u * blade.dz;
                    double y = blade.y - pose.feet() - pose.eye() + u * blade.dy;
                    double distance = Math.sqrt(x * x + y * y + z * z);
                    assertTrue(distance < before);
                    if (lane == At.LEFT) assertTrue(x * cos + z * sin > 0);
                    if (lane == At.RIGHT) assertTrue(x * cos + z * sin < 0);
                    before = distance;
                }
                assertEquals(held, before, 1e-8);
            }
        }
        assertEquals(0, TechniqueAudio.Blade.remaining(38));
        assertEquals(1, TechniqueAudio.Blade.remaining(-3));
    }

    @Test
    void lateStasisDoesNotReplayFlightOrPredictTheSingleRelease() {
        int end = CourtClock.end(CourtClock.STASIS);
        for (int at = 0; at < end; at++) {
            Track track = new Track(TechniqueScore.C11);
            if (at < CourtClock.RESUME) {
                track.send(0, 0, end - at, 0);
                track.send(0, 0, end - at, 0);
                for (int t = at; t <= CourtClock.RESUME + 3; t++) track.advance(t);
                assertFalse(track.sounds.contains("entity.do-01.sentence"));
            }
            int now = Math.max(at, CourtClock.RESUME);
            track.send(1, 0, end - now, 0);
            track.send(1, 0, end - now, 0);
            track.advance(end);
            List<String> expected = new ArrayList<>();
            for (Cue c : TechniqueScore.C11.cues) if (TechniqueScore.C11.at(c) >= at) expected.add(c.key());
            assertEquals(expected, track.sounds, "tracking at " + at);
            assertTrue(track.pending.isEmpty());
        }
        Track cut = new Track(TechniqueScore.C11);
        cut.send(0, 0, end, 0);
        cut.advance(66);
        int count = cut.sounds.size();
        cut.send(2, 0, 0, 0);
        cut.advance(102);
        cut.send(1, 0, end - CourtClock.RESUME, 0);
        assertEquals(count, cut.sounds.size());
    }

    @Test
    void throneCheckpointsRecoverTheLatestCrossedLayerWithoutPredictingTheLanding() {
        Track track = new Track(TechniqueScore.K3);
        track.send(0, 0, 40, 0);
        track.advance(20);
        track.advance(34);
        track.send(1, 0, 53, 0);
        track.advance(40);
        track.advance(46);
        track.advance(90);
        track.advance(79);
        track.advance(90);
        assertEquals(
            Arrays.asList("king.throne", "king.crush.load", "king.throne.lift_2", "king.weight", "king.plunge"),
            track.sounds);
        track.send(1, 4, 12, 0);
        track.send(1, 4, 12, 0);
        assertEquals(Arrays.asList("king.throne.hit_4", "colossus.bedrock"), track.sounds.subList(5, 7));
        assertEquals(7, track.sounds.size());
    }

    @Test
    void landingSupersedesUnheardAirborneCuesFromAnotherZone() {
        Track track = new Track(TechniqueScore.K11);
        track.send(1, 12, 12, 0);
        track.send(1, 16, 12, 0);
        track.advance(217);
        assertEquals(Arrays.asList("king.weight", "king.verdict.final", "colossus.bedrock"), track.sounds);
    }

    @Test
    void trackingCancellationAndAnEmptyCutCannotResurrectSkippedSounds() {
        Track late = new Track(TechniqueScore.K3);
        late.send(0, 0, 6, 0);
        late.advance(34);
        assertEquals(0, late.sounds.size());
        Track cut = new Track(TechniqueScore.M4);
        cut.send(1, 0, 57, 1);
        cut.advance(66);
        assertEquals(Arrays.asList("entity.do-02.blade"), cut.sounds);
        Track cancel = new Track(TechniqueScore.F11);
        cancel.send(0, 0, 108, 0);
        cancel.send(2, 0, 0, 0);
        cancel.advance(115);
        cancel.send(1, 0, 10, 0);
        assertEquals(Arrays.asList("colossus.upheaval"), cancel.sounds);
    }
}
