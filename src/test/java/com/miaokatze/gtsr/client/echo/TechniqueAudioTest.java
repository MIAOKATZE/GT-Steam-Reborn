// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.echo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.client.echo.TechniqueScore.Cue;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects.Signal;

class TechniqueAudioTest {

    /** Exercise the actual cast queue without a world or an OpenAL device. */
    private static final class Track extends TechniqueAudio.Cast {

        final List<String> sounds = new ArrayList<>();

        Track(TechniqueScore score) {
            super(null, score, 1);
        }

        void send(int stage, int zone, int remaining, int direction) {
            Signal signal = new Signal();
            signal.sequence = 32 + zone;
            signal.stage = stage;
            signal.duration = remaining;
            signal.direction = direction;
            edge(signal, 0);
        }

        @Override
        void play(TechniqueAudio.Note note) {
            sounds.add(
                note.cue()
                    .key());
        }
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
                    if (score.at(cue) - cue.delay() == tick)
                        track.send(cue.stage(), cue.zone(), score.elapsed(cue.stage(), cue.zone(), 0), 0);
                }
                track.advance(tick);
                assertEquals(expected, track.sounds, score + " at " + tick);
            }
            count += track.sounds.size();
        }
        assertEquals(75, count);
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
