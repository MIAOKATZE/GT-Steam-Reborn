// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machinevisual;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

import net.minecraft.entity.player.EntityPlayerMP;

import com.miaokatze.gtsr.common.workeffects.FireboxEffects;
import com.miaokatze.gtsr.main.GTSteamReborn;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** One transient observer per installation. No extra persisted state and no production entry points. */
public final class MachineVisualState {

    private static final AtomicLong GENERATIONS = new AtomicLong();
    private final long generation = GENERATIONS.incrementAndGet();
    private long workSequence, lastAdvanceTick = Long.MIN_VALUE, sequence, lastSentTick = Long.MIN_VALUE;
    private int previousProgress, previousFlags = -1, previousOrientation = -1, previousDuration = -1;
    private int lastFireboxState = -1, lastFireboxOrientation = -1;
    private int dimension, x, y, z, registryId;
    private long session, revision, sampledTick, sampledWorkSequence, sampledLastAdvanceTick;
    private MachineVisualSnapshot diagnostic;
    private Map<EntityPlayerMP, Long> subscriptions;
    private final BiPredicate<EntityPlayerMP, MachineVisualHost> canObserve;
    private final BiConsumer<EntityPlayerMP, MachineVisualSnapshot> send;

    public MachineVisualState() {
        this(MachineVisualNetwork::canObserve, MachineVisualNetwork::send);
    }

    MachineVisualState(BiPredicate<EntityPlayerMP, MachineVisualHost> canObserve,
        BiConsumer<EntityPlayerMP, MachineVisualSnapshot> send) {
        this.canObserve = canObserve;
        this.send = send;
    }

    /** Invoked only after the original protected increment method returns normally. */
    public synchronized void advanced(long tick) {
        workSequence++;
        lastAdvanceTick = tick;
    }

    public void observe(MachineVisualHost host, long tick, boolean formed, int progress, int duration,
        boolean motionShape) {
        IGregTechTileEntity tile = host.getBaseMetaTileEntity();
        if (tile.isClientSide()) {
            GTSteamReborn.proxy.observeMachineVisual(host, tick);
            return;
        }
        if (host instanceof com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter center)
            VirtualStructureNetwork.observe(center);
        // A successful advance can finish and restart a one-tick recipe before postTick observes it.
        boolean advancing = formed && lastAdvanceTick == tick;
        boolean allowed = tile.isAllowedToWork();
        int orientation = host.visualFacing()
            .getIndex();
        if (host instanceof FireboxEffects.Host) {
            boolean working = advancing && allowed;
            int fireboxState = (formed ? 2 : 0) | (working ? 1 : 0);
            if (fireboxState != lastFireboxState || orientation != lastFireboxOrientation) {
                lastFireboxState = fireboxState;
                lastFireboxOrientation = orientation;
                FireboxEffects.setWorking(tile, working);
            }
        }
        int flags = (formed ? 1 : 0) | (motionShape ? 2 : 0) | (advancing ? 4 : 0) | (!allowed ? 8 : 0);
        // Lock-free fast path on steady-state ticks when unsubscribed and within the 20-tick heartbeat window.
        if (subscriptions == null && previousFlags == flags
            && previousOrientation == orientation
            && previousDuration == duration
            && progress >= previousProgress
            && lastSentTick != Long.MIN_VALUE
            && tick - lastSentTick < 20) {
            return;
        }
        net.minecraft.world.World world = tile.getWorld();
        if (world == null || world.provider == null) return;
        sample(
            host,
            tick,
            world.provider.dimensionId,
            tile.getXCoord(),
            tile.getYCoord(),
            tile.getZCoord(),
            tile.getMetaTileID(),
            orientation,
            flags,
            progress,
            duration,
            MachineVisualNetwork.session(),
            host.renderDefinition().revision);
    }

    /** Sample every server observation, including the heartbeat clock, without retaining the host or its world. */
    void sample(MachineVisualHost host, long tick, int dimension, int x, int y, int z, int registryId, int orientation,
        int flags, int progress, int duration, long session, long revision) {
        synchronized (this) {
            boolean changed = flags != previousFlags || orientation != previousOrientation
                || duration != previousDuration
                || progress < previousProgress;
            previousProgress = progress;
            previousFlags = flags;
            previousOrientation = orientation;
            previousDuration = duration;
            this.dimension = dimension;
            this.x = x;
            this.y = y;
            this.z = z;
            this.registryId = registryId;
            this.session = session;
            this.revision = revision;
            sampledTick = tick;
            sampledWorkSequence = workSequence;
            sampledLastAdvanceTick = lastAdvanceTick;
            sequence++;
            diagnostic = null;
            if (!changed && lastSentTick != Long.MIN_VALUE && tick - lastSentTick < 20) return;
            lastSentTick = tick;
        }
        if (subscriptions == null) return;
        Iterator<Map.Entry<EntityPlayerMP, Long>> iterator = subscriptions.entrySet()
            .iterator();
        while (iterator.hasNext()) {
            Map.Entry<EntityPlayerMP, Long> subscription = iterator.next();
            if (!canObserve.test(subscription.getKey(), host)) {
                iterator.remove();
                continue;
            }
            send.accept(subscription.getKey(), frame(subscription.getValue()));
        }
        if (subscriptions.isEmpty()) subscriptions = null;
    }

    void subscribe(MachineVisualHost host, EntityPlayerMP player, long nonce) {
        if (previousFlags < 0 || !canObserve.test(player, host)) return;
        if (subscriptions == null) subscriptions = new IdentityHashMap<>();
        subscriptions.put(player, nonce);
        send.accept(player, frame(nonce));
    }

    private MachineVisualSnapshot frame(long nonce) {
        return new MachineVisualSnapshot(
            dimension,
            x,
            y,
            z,
            registryId,
            previousOrientation,
            previousFlags,
            Math.max(0, Math.min(previousProgress, previousDuration)),
            Math.max(0, previousDuration),
            session,
            nonce,
            generation,
            revision,
            sequence,
            sampledTick,
            sampledWorkSequence,
            sampledLastAdvanceTick);
    }

    /** Diagnostic readers see one immutable sample even when advanced() has already begun the next tick. */
    public synchronized MachineVisualSnapshot snapshot() {
        if (diagnostic == null && previousFlags >= 0) diagnostic = frame(0);
        return diagnostic;
    }
}
