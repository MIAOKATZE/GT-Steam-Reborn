// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.machinevisual;

import java.util.BitSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.culling.Frustrum;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.ChunkEvent;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.critical.CriticalLoomProxyVisibility;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** Exact-cell masks commit only with the chunk output that actually reached the renderer. */
public final class MachineVisualVisibility {

    private static final Map<String, CellEntry> CELLS = new ConcurrentHashMap<>();
    private static final Map<Object, BuildReceipt> BUILDS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, BuildReceipt> OUTPUTS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, SectionState> SECTIONS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Dependency, RestorationRequest> RESTORATIONS = new java.util.LinkedHashMap<>();
    private static final java.util.Set<Long> INSTALLATIONS = new java.util.LinkedHashSet<>();
    private static long restorationPumpTick = Long.MIN_VALUE;
    private static int restorationActions;
    private static final java.util.concurrent.atomic.AtomicLong REVISION = new java.util.concurrent.atomic.AtomicLong();
    private static long pruneRevision = Long.MIN_VALUE, ownersRevision = Long.MIN_VALUE, costsRevision = Long.MIN_VALUE;
    private static Map<MachineVisualClient.Entry, Integer> cachedOwners = Collections.emptyMap();
    private static int[] cachedCosts = { 0, 0 };

    static long revision() {
        return REVISION.get();
    }

    private static final ThreadLocal<BuildReceipt> BUILD = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> PROXY = ThreadLocal.withInitial(() -> false);
    private static volatile int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
    private static volatile int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
    public static long committedOutputs, retiredProxyCubes;
    public static long motionDirtyRanges;
    /** Section cleanup actions, not decorative draw submissions or guessed timeout releases. */
    public static long restorationRequestsEnqueued, mandatoryRestorations, rendererRetirementAcks, absentRendererAcks;

    private MachineVisualVisibility() {}

    static void register() {
        MinecraftForge.EVENT_BUS.register(new MachineVisualVisibility());
    }

    // Publish a read-only, section-indexed view on transitions. Workers never sample live masks or bindings.
    private static volatile Map<Long, Map<String, Target>> targets = Collections.emptyMap();
    private static volatile Object session = new Object();
    private static final java.util.Queue<BuildReceipt> CANCELLED = new java.util.concurrent.ConcurrentLinkedQueue<>();

    private static void indexTargets() {
        Map<Long, Map<String, Target>> next = new HashMap<>();
        for (CellEntry cell : CELLS.values()) {
            Target target = new Target(cell);
            index(next, target, target.section);
            for (net.minecraftforge.common.util.ForgeDirection face : net.minecraftforge.common.util.ForgeDirection.VALID_DIRECTIONS) {
                long other = section(cell.x + face.offsetX, cell.y + face.offsetY, cell.z + face.offsetZ);
                if (other != target.section) index(next, target, other);
            }
        }
        targets = next;
        INSTALLATIONS.retainAll(next.keySet());
    }

    private static void index(Map<Long, Map<String, Target>> next, Target target, long section) {
        next.computeIfAbsent(section, ignored -> new HashMap<>())
            .put(target.cell.key, target);
    }

    public static void beginBuild(Object task, World world) {
        BuildReceipt receipt = BUILDS.get(task);
        if (receipt != null && receipt.world == world && receipt.session == session) {
            BUILD.set(receipt);
            if (receipt.critical != null) CriticalLoomProxyVisibility.beginBuild(receipt.critical);
        }
    }

    public static void endBuild() {
        BuildReceipt receipt = BUILD.get();
        if (receipt != null && receipt.critical != null) CriticalLoomProxyVisibility.endBuild();
        BUILD.remove();
    }

    public static void beginSection(Object task, World world, Object renderer, int x, int y, int z) {
        if (world == null || targets.isEmpty() && !CriticalLoomProxyVisibility.hasOwners()) return;
        long id = section(x, y, z);
        Object generation = session;
        Map<String, Target> snapshot = targets.get(id);
        CriticalLoomProxyVisibility.Build critical = CriticalLoomProxyVisibility.hasOwners()
            ? CriticalLoomProxyVisibility.capture(world, x, y, z)
            : null;
        if (snapshot == null && critical == null) return;
        BuildReceipt receipt = new BuildReceipt(world, renderer, id);
        if (generation != receipt.session) return;
        receipt.critical = critical;
        if (snapshot != null) for (Target target : snapshot.values()) {
            if (target.cell.owner.world == world)
                receipt.cells.put(target.cell.key, new CellDecision(target.cell, target.hide, target.epoch));
        }
        BUILDS.put(task, receipt);
    }

    /** Reject unrelated world geometry before constructing position keys or allocating a build scope. */
    public static boolean mayOwn(int x, int y, int z) {
        return CriticalLoomProxyVisibility.mayOwn(x, y, z)
            || x >= minX - 1 && x <= maxX + 1 && y >= minY - 1 && y <= maxY + 1 && z >= minZ - 1 && z <= maxZ + 1;
    }

    /** The output owns exactly the suppression decisions used while tessellating it. */
    public static void finishBuild(Object task, Object output) {
        BuildReceipt receipt = BUILDS.remove(task);
        if (receipt == null || receipt.session != session) return;
        if (output != null) OUTPUTS.put(output, receipt);
        else if (receipt.renderer != task) CANCELLED.add(receipt);
    }

    private static void requeue(Object renderer) {
        for (RestorationRequest request : RESTORATIONS.values()) {
            if (request.expectedSection == renderer && request.queued) {
                request.queued = false;
                request.state = "PENDING_NATIVE_QUEUE";
            }
        }
    }

    /** Only a completed full rebuild replaces coverage. A sort never arrives here. */
    public static void uploadedSection(Object output, Object renderer, int x, int y, int z, boolean empty) {
        BuildReceipt receipt = OUTPUTS.remove(output);
        SectionState known = SECTIONS.get(renderer);
        long id = section(x, y, z);
        if (known != null && (known.retired || known.x != (x >> 4) || known.y != (y >> 4) || known.z != (z >> 4)))
            return;
        boolean nativeOnly = receipt == null;
        if (receipt != null && (receipt.session != session || receipt.renderer != renderer
            || receipt.section != id
            || known != null && known.world != receipt.world)) return;
        if (receipt == null) {
            // Angelica emits native empty sections without executing a meshing task. A pre-admission
            // full build can also have no decisions. Both install unsuppressed terrain.
            if (known == null || !targets.containsKey(id) && !CriticalLoomProxyVisibility.hasOwners()) return;
            receipt = new BuildReceipt(known.world, renderer, id);
        } else if (known == null) {
            SECTIONS.put(renderer, new SectionState(receipt.world, null, x >> 4, y >> 4, z >> 4));
        }
        if (receipt.critical != null) CriticalLoomProxyVisibility.installed(receipt.critical, renderer);
        else if (CriticalLoomProxyVisibility.hasOwners())
            CriticalLoomProxyVisibility.installedStatic(receipt.world, renderer, x, y, z);
        if (receipt.cells.isEmpty() && !targets.containsKey(id) && receipt.critical != null) return;
        committedOutputs++;
        REVISION.incrementAndGet();
        boolean recovered = false;
        // A genuinely installed old hidden result can even outlive its restoration and prune.
        for (CellDecision decision : receipt.cells.values()) {
            CellEntry cell = decision.cell;
            if (!decision.hidden || CELLS.containsKey(cell.key)) continue;
            MachineVisualClient.Entry owner = cell.owner;
            int i = Integer.numberOfTrailingZeros(cell.groupBit);
            for (CellEntry latest : owner.boundCells[i]) {
                if (!latest.key.equals(cell.key)) continue;
                owner.restoringMask |= cell.groupBit;
                CELLS.put(latest.key, latest);
                recovered = true;
                break;
            }
        }
        if (recovered) indexTargets();
        boolean stale = false;
        for (Target target : targets.getOrDefault(id, Collections.emptyMap())
            .values()) {
            CellEntry current = target.cell;
            MachineVisualClient.Entry owner = current.owner;
            if (owner.world != receipt.world) continue;
            int bit = current.groupBit;
            CellDecision built = receipt.cells.get(current.key);
            boolean exact = built != null && built.cell == current && built.epoch == target.epoch;
            if (target.section == id) {
                if (built == null) built = new CellDecision(current, false, Long.MIN_VALUE);
                built.install(current, renderer);
                if (nativeOnly && !target.hide) current.uploadedEpoch = target.epoch;
                else if (!exact) stale = true;
                if (!target.hide && current.uploadedHidden) {
                    owner.restoringMask |= bit;
                    enqueueRestoration(owner, Integer.numberOfTrailingZeros(bit));
                }
            }
            if (target.hide && owner.neighbourSections.getOrDefault(bit, Collections.emptySet())
                .contains(id)) {
                Long epoch = receipt.neighbours.get(new Dependency(owner, bit, id));
                Map<Long, Long> uploads = owner.neighbourUploads.computeIfAbsent(bit, ignored -> new HashMap<>());
                if (exact && epoch != null && epoch == target.epoch) uploads.put(id, epoch);
                else uploads.remove(id);
                if (!exact) stale = true;
            }
        }
        releaseRestoredGroups();
        if (stale && !(nativeOnly && empty)) {
            requeue(renderer);
            queueInstallation(receipt.world, id);
            receipt.world.markBlockRangeForRenderUpdate(x + 8, y + 8, z + 8, x + 8, y + 8, z + 8);
        }
    }

    /** Include newly created renderer sections after a view-distance change or terrain reload. */
    public static void sectionAdded(World world, int x, int y, int z) {
        if (!targets.isEmpty()) queueInstallation(world, section(x << 4, y << 4, z << 4));
    }

    private static void queueInstallation(World world, long id) {
        if (needsInstallation(world, id)) INSTALLATIONS.add(id);
    }

    private static boolean needsInstallation(World world, long id) {
        for (Target target : targets.getOrDefault(id, Collections.emptyMap())
            .values()) {
            CellEntry cell = target.cell;
            MachineVisualClient.Entry owner = cell.owner;
            if (!target.hide || owner.world != world || !owner.definition.extendsBeyondObserverRange) continue;
            if (target.section == id && !cell.ready(target.epoch)) return true;
            if (owner.neighbourSections.getOrDefault(cell.groupBit, Collections.emptySet())
                .contains(id)
                && !Long.valueOf(target.epoch)
                    .equals(
                        owner.neighbourUploads.getOrDefault(cell.groupBit, Collections.emptyMap())
                            .get(id)))
                return true;
        }
        return false;
    }

    /** Only missing offscreen receipts can use the remainder of the two-section restoration budget. */
    public static Long pollInstallation(World world) {
        if (restorationActions >= 2 || INSTALLATIONS.isEmpty()) return null;
        java.util.Iterator<Long> iterator = INSTALLATIONS.iterator();
        while (iterator.hasNext()) {
            Long id = iterator.next();
            iterator.remove();
            if (!needsInstallation(world, id)) continue;
            restorationActions++;
            return id;
        }
        return null;
    }

    /** Called by the concrete renderer after metadata installation; binds its actual manager and world. */
    public static void sectionPresent(World world, Object manager, Object section, int x, int y, int z) {
        SectionState state = SECTIONS.get(section);
        if (state == null) {
            if (!targets.containsKey(section(x, y, z)) && !CriticalLoomProxyVisibility.mayOwn(x, y, z)) return;
            SECTIONS.put(section, new SectionState(world, manager, x >> 4, y >> 4, z >> 4));
        } else if (state.world == world && !state.retired) state.bindManager(manager);
    }

    /** Vanilla reuses each display-list owner for different section coordinates. */
    public static void vanillaDisposed(World world, Object renderer) {
        sectionDisposed(world, null, renderer);
        SECTIONS.remove(renderer);
    }

    /** Actual native region removal/deletion is an absence acknowledgement, never a synthetic static upload. */
    public static void sectionDisposed(World world, Object manager, Object section) {
        SectionState state = SECTIONS.get(section);
        if (state == null || state.world != world || state.manager() != null && state.manager() != manager) return;
        if (!state.retired) rendererRetirementAcks++;
        state.bindManager(manager);
        state.retired = true;
        CriticalLoomProxyVisibility.disposed(world, section);
        long id = section(state.x << 4, state.y << 4, state.z << 4);
        for (Target target : targets.getOrDefault(id, Collections.emptyMap())
            .values()) {
            CellEntry cell = target.cell;
            if (cell.owner.world == world && cell.renderSection == section) acknowledgeAbsence(cell);
            Map<Long, Long> uploads = cell.owner.neighbourUploads.get(cell.groupBit);
            if (cell.owner.world == world && uploads != null && uploads.remove(id) != null) REVISION.incrementAndGet();
        }
        for (RestorationRequest request : RESTORATIONS.values())
            if (request.world == world && request.expectedSection == section) {
                request.queued = true;
                request.state = "RENDERER_RETIRED_ACK";
            }

        releaseRestoredGroups();
        pruneRestorations();
    }

    /** The manager's native destroy returned after region buffers and the chunk renderer were deleted. */
    public static void managerDisposed(World world, Object manager) {
        java.util.List<Object> sections = new java.util.ArrayList<>();
        synchronized (SECTIONS) {
            for (Map.Entry<Object, SectionState> item : SECTIONS.entrySet())
                if (item.getValue().world == world && item.getValue()
                    .manager() == manager) sections.add(item.getKey());
        }
        for (Object section : sections) sectionDisposed(world, manager, section);
    }

    private static void acknowledgeAbsence(CellEntry cell) {
        REVISION.incrementAndGet();
        cell.uploadedHidden = false;
        cell.uploaded = true;
        cell.uploadedEpoch = cell.owner.maskEpochs[Integer.numberOfTrailingZeros(cell.groupBit)];
        cell.rendererAbsent = true;
        cell.renderSection = null;
    }

    /** At most two exact restoration sections may be promoted in one advancing client tick. */
    public static java.util.List<RestorationRequest> pollRestorations(World world, Object manager) {
        for (BuildReceipt cancelled; (cancelled = CANCELLED.poll()) != null;) {
            if (cancelled.session != session || cancelled.world != world) continue;
            requeue(cancelled.renderer);
            SectionState known = SECTIONS.get(cancelled.renderer);
            if (known != null && known.retired) continue;
            if (cancelled.critical != null) CriticalLoomProxyVisibility.cancelled(cancelled.critical);
            queueInstallation(world, cancelled.section);
            for (CellDecision decision : cancelled.cells.values()) {
                CellEntry cell = decision.cell;
                if (!decision.requested || CELLS.get(cell.key) != cell) continue;
                world.markBlockRangeForRenderUpdate(
                    cell.x - 1,
                    cell.y - 1,
                    cell.z - 1,
                    cell.x + 1,
                    cell.y + 1,
                    cell.z + 1);
                break;
            }
        }
        pruneRestorations();
        long tick = MachineVisualClient.clientTick();
        if (restorationPumpTick != tick) {
            restorationPumpTick = tick;
            restorationActions = 0;
        }
        java.util.List<RestorationRequest> selected = new java.util.ArrayList<>();
        if (restorationActions >= 2) return selected;
        for (RestorationRequest request : RESTORATIONS.values()) {
            if (request.world != world || request.queued) continue;
            if (request.expectedManager != null && request.expectedManager != manager) {
                request.state = "WAITING_OWNING_MANAGER";
                continue;
            }
            selected.add(request);
            if (++restorationActions >= 2) break;
        }
        // A stale native identity cannot monopolize the bounded cleanup allowance.
        for (RestorationRequest request : selected) {
            RESTORATIONS.remove(request.key);
            RESTORATIONS.put(request.key, request);
        }
        return selected;
    }

    public static boolean bindRestoration(RestorationRequest request, World world, Object manager, Object section) {
        if (!currentRestoration(request) || request.world != world
            || request.expectedManager != null && request.expectedManager != manager
            || request.expectedSection != null && request.expectedSection != section) {
            request.state = "WAITING_EXACT_SECTION_RETIREMENT";
            return false;
        }
        SectionState state = SECTIONS.get(section);
        if (state == null) SECTIONS
            .put(section, new SectionState(world, manager, request.sectionX, request.sectionY, request.sectionZ));
        else if (state.world != world || state.retired) return false;
        request.expectedManager = manager;
        request.expectedSection = section;
        return true;
    }

    public static void restorationPromoted(RestorationRequest request) {
        request.queued = true;
        request.state = "NATIVE_IMPORTANT_QUEUED";
        mandatoryRestorations++;
    }

    /** A missing current registry entry proves absence only for cells never bound to a live GPU section. */
    public static void restorationSectionAbsent(RestorationRequest request, World world, Object manager) {
        if (!currentRestoration(request) || request.world != world || request.expectedSection != null) return;
        boolean acknowledged = false;
        for (CellEntry cell : CELLS.values()) {
            if (cell.owner != request.owner || cell.groupBit != request.bit
                || (cell.x >> 4) != request.sectionX
                || (cell.y >> 4) != request.sectionY
                || (cell.z >> 4) != request.sectionZ) continue;
            if (cell.renderSection != null) {
                request.state = "WAITING_EXACT_SECTION_RETIREMENT";
                return;
            }
        }
        for (CellEntry cell : CELLS.values()) if (cell.owner == request.owner && cell.groupBit == request.bit
            && (cell.x >> 4) == request.sectionX
            && (cell.y >> 4) == request.sectionY
            && (cell.z >> 4) == request.sectionZ) {
                acknowledgeAbsence(cell);
                acknowledged = true;
            }
        if (acknowledged) absentRendererAcks++;
        releaseRestoredGroups();
        pruneRestorations();
    }

    private static boolean currentRestoration(RestorationRequest request) {
        int index = Integer.numberOfTrailingZeros(request.bit);
        return (request.owner.restoringMask & request.bit) != 0 && request.owner.maskEpochs[index] == request.epoch;
    }

    private static void pruneRestorations() {
        RESTORATIONS.values()
            .removeIf(request -> !currentRestoration(request));
    }

    /** Detached diagnostic values only. No native queue promotion, world writes or lease changes. */
    static Map<String, Object> diagnostics(Iterable<MachineVisualClient.Entry> registered) {
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("maxMandatorySectionsPerClientTick", 2);
        result.put("requestsEnqueued", restorationRequestsEnqueued);
        result.put("mandatoryRequestsPromoted", mandatoryRestorations);
        result.put("rendererRetirementAcks", rendererRetirementAcks);
        result.put("unboundAbsentRendererAcks", absentRendererAcks);
        result.put("pendingRequests", RESTORATIONS.size());
        java.util.List<Map<String, Object>> requests = new java.util.ArrayList<>();
        for (RestorationRequest request : RESTORATIONS.values()) {
            Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("nonce", request.owner.nonce);
            row.put("groupBit", request.bit);
            row.put("epoch", request.epoch);
            row.put("section", java.util.Arrays.asList(request.sectionX, request.sectionY, request.sectionZ));
            row.put("expectedSectionIdentity", System.identityHashCode(request.expectedSection));
            row.put("expectedManagerIdentity", System.identityHashCode(request.expectedManager));
            row.put("queued", request.queued);
            row.put("state", request.state);
            requests.add(Collections.unmodifiableMap(row));
        }
        result.put("requests", Collections.unmodifiableList(requests));
        Map<MachineVisualClient.Entry, Boolean> owners = new IdentityHashMap<>();
        for (MachineVisualClient.Entry entry : registered) owners.put(entry, true);
        for (CellEntry cell : CELLS.values()) owners.put(cell.owner, true);
        java.util.List<Map<String, Object>> entries = new java.util.ArrayList<>();
        for (MachineVisualClient.Entry entry : owners.keySet()) {
            Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("definition", entry.definition.id);
            row.put("nonce", entry.nonce);
            row.put("origin", java.util.Arrays.asList(entry.originX, entry.originY, entry.originZ));
            row.put("worldIdentity", System.identityHashCode(entry.world));
            row.put("currentWorld", entry.world == Minecraft.getMinecraft().theWorld);
            row.put("mask", entry.mask);
            row.put("restoringMask", entry.restoringMask);
            row.put("retired", entry.retired);
            java.util.List<Map<String, Object>> cells = new java.util.ArrayList<>();
            for (int group = 0; group < entry.definition.groups.size(); group++) {
                for (MachineVisualDefinition.Cell member : entry.definition.groups.get(group).members) {
                    int[] position = entry.at(member.x, member.y, member.z);
                    CellEntry cell = CELLS.get(key(position[0], position[1], position[2]));
                    Map<String, Object> item = new java.util.LinkedHashMap<>();
                    item.put("position", java.util.Arrays.asList(position[0], position[1], position[2]));
                    item.put("groupBit", 1 << group);
                    item.put("expectedEpoch", entry.maskEpochs[group]);
                    item.put("registered", cell != null && cell.owner == entry);
                    if (cell != null && cell.owner == entry) {
                        item.put("uploadedEpoch", cell.uploadedEpoch);
                        item.put("uploaded", cell.uploaded);
                        item.put("uploadedHidden", cell.uploadedHidden);
                        item.put("rendererAbsentAck", cell.rendererAbsent);
                        item.put("sectionIdentity", System.identityHashCode(cell.renderSection));
                        SectionState state = SECTIONS.get(cell.renderSection);
                        item.put("sectionKnown", state != null);
                        if (state != null) {
                            item.put("managerIdentity", state.managerIdentity);
                            item.put("sectionRetiredAck", state.retired);
                        }
                    }
                    cells.add(Collections.unmodifiableMap(item));
                }
            }
            row.put("cells", Collections.unmodifiableList(cells));
            entries.add(Collections.unmodifiableMap(row));
        }
        result.put("entries", Collections.unmodifiableList(entries));
        return Collections.unmodifiableMap(result);
    }

    public static boolean hidden(IBlockAccess access, Block block, int x, int y, int z) {
        if (!mayOwn(x, y, z) || PROXY.get()) return false;
        BuildReceipt receipt = BUILD.get();
        if (receipt == null || access == null || section(x, y, z) != receipt.section) return false;
        CellDecision decision = receipt.cells.get(key(x, y, z));
        return decision != null && decision.suppress(block, access.getBlockMetadata(x, y, z));
    }

    /** Fixed neighbour faces are dependencies, never acknowledgements for source-cell suppression. */
    public static boolean neighbourHidden(IBlockAccess access, int x, int y, int z, int side) {
        if (!mayOwn(x, y, z) || PROXY.get()) return false;
        BuildReceipt receipt = BUILD.get();
        if (receipt == null || access == null) return false;
        CellDecision decision = receipt.cells.get(key(x, y, z));
        if (decision == null) return false;
        net.minecraftforge.common.util.ForgeDirection normal = net.minecraftforge.common.util.ForgeDirection
            .getOrientation(side);
        if (section(x - normal.offsetX, y - normal.offsetY, z - normal.offsetZ) != receipt.section) return false;
        boolean hide = decision.matches(access.getBlock(x, y, z), access.getBlockMetadata(x, y, z));
        Dependency dependency = new Dependency(decision.cell.owner, decision.cell.groupBit, receipt.section);
        long observation = hide ? decision.epoch : Long.MIN_VALUE;
        receipt.neighbours.merge(dependency, observation, Math::min);
        return hide;
    }

    @SubscribeEvent
    public void chunkLoaded(ChunkEvent.Load event) {
        if (event.world.isRemote)
            MachineVisualClient.chunkLoaded(event.world, event.getChunk().xPosition, event.getChunk().zPosition);
    }

    /** A wrong material requires re-entry. Only the missing chunk's arrival can unblock an incomplete view. */
    static final class Entrance {

        private int rejected, waiting;
        private long[] chunks;

        void waitForChunk(int index, int x, int z) {
            if (chunks == null) chunks = new long[8];
            chunks[index] = (long) x << 32 | z & 0xffffffffL;
            waiting |= 1 << index;
        }

        void chunkLoaded(int x, int z) {
            for (int bits = waiting; bits != 0; bits &= bits - 1) {
                int index = Integer.numberOfTrailingZeros(bits);
                if (chunks[index] != ((long) x << 32 | z & 0xffffffffL)) continue;
                rejected &= ~(1 << index);
                waiting &= ~(1 << index);
            }
        }

        int filter(int requested, int active, java.util.function.IntPredicate bind) {
            rejected &= requested;
            waiting &= requested;
            int allowed = requested & ~rejected;
            for (int remaining = allowed & ~active; remaining != 0; remaining &= remaining - 1) {
                int index = Integer.numberOfTrailingZeros(remaining), bit = 1 << index;
                if (bind.test(index)) continue;
                rejected |= bit;
                allowed &= ~bit;
            }
            return allowed;
        }
    }

    static void publish(MachineVisualClient.Entry entry, int mask) {
        int old = entry.mask;
        mask = entry.entrance.filter(mask, old, index -> {
            CellEntry[] binding = bindGroup(entry, index);
            if (binding == null) return false;
            MachineVisualRenderer.bind(entry, index, binding);
            return true;
        });
        int waiting = entry.pendingMask;
        entry.pendingMask = mask & ~old;
        if (entry.meshCache != null) {
            for (int dropped = waiting & ~mask; dropped != 0; dropped &= dropped - 1)
                entry.meshCache.invalidate(Integer.numberOfTrailingZeros(dropped));
        }
        // A deferred batch may try again without withdrawing the material request.
        for (int pending = mask & ~old; pending != 0; pending &= pending - 1) {
            int i = Integer.numberOfTrailingZeros(pending);
            if (!MachineVisualRenderer.prepared(entry, i)) mask &= ~(1 << i);
        }
        MachineVisualDefinition definition = entry.definition;
        entry.pendingMask &= ~mask;
        if (old == mask) return;
        REVISION.incrementAndGet();
        entry.mask = mask;
        entry.restoringMask |= old & ~mask;
        Map<Long, BitSet> invalidated = new HashMap<>();
        for (int i = 0; i < definition.groups.size(); i++) {
            int bit = 1 << i;
            if (((mask ^ old) & bit) == 0) continue;
            // Proxy meshes cull only same-group faces. Chunk neighbour dependencies are tracked separately.
            if ((old & bit) != 0 && entry.meshCache != null) entry.meshCache.invalidate(i);
            entry.maskEpochs[i]++;
            entry.neighbourUploads.remove(bit);
            if ((mask & bit) != 0) {
                planNeighbourSections(entry, i);
                if (definition.extendsBeyondObserverRange) INSTALLATIONS.addAll(entry.neighbourSections.get(bit));
                for (CellEntry next : entry.boundCells[i]) {
                    if (definition.extendsBeyondObserverRange) INSTALLATIONS.add(section(next.x, next.y, next.z));
                    CellEntry prior = CELLS.get(next.key);
                    if (prior != null && prior.owner.world == entry.world
                        && prior.block == next.block
                        && prior.metadata == next.metadata) {
                        next.uploaded = prior.uploaded;
                        next.uploadedHidden = prior.uploadedHidden;
                        next.renderSection = prior.renderSection;
                    }
                    minX = Math.min(minX, next.x);
                    minY = Math.min(minY, next.y);
                    minZ = Math.min(minZ, next.z);
                    maxX = Math.max(maxX, next.x);
                    maxY = Math.max(maxY, next.y);
                    maxZ = Math.max(maxZ, next.z);
                    CELLS.put(next.key, next);
                }
            }
            for (CellEntry cell : entry.boundCells[i]) {
                BitSet ranges = invalidated.computeIfAbsent(section(cell.x, cell.y, cell.z), key -> new BitSet(125));
                int band = rebuildBand(cell.x) + 5 * rebuildBand(cell.y) + 25 * rebuildBand(cell.z);
                if (ranges.get(band)) continue;
                ranges.set(band);
                entry.world.markBlockRangeForRenderUpdate(
                    cell.x - 1,
                    cell.y - 1,
                    cell.z - 1,
                    cell.x + 1,
                    cell.y + 1,
                    cell.z + 1);
                motionDirtyRanges++;
            }
            if ((old & bit) != 0 && (mask & bit) == 0) enqueueRestoration(entry, i);
        }
        indexTargets();
        releaseRestoredGroups();
    }

    /** Keep both boundary rows distinct: RenderGlobal adds another block of neighbour padding. */
    private static int rebuildBand(int coordinate) {
        int local = coordinate & 15;
        if (local < 2) return local;
        return local >= 14 ? local - 11 : 2;
    }

    /** Bind one complete rigid group once. A partial/wrong material group never suppresses native blocks. */
    private static CellEntry[] bindGroup(MachineVisualClient.Entry entry, int index) {
        MachineVisualDefinition.Group group = entry.definition.groups.get(index);
        int[] members = entry.geometry.groups[index].members;
        CellEntry[] binding = new CellEntry[group.members.size()];
        for (int i = 0; i < binding.length; i++) {
            int x = entry.originX + members[i * 3], y = entry.originY + members[i * 3 + 1],
                z = entry.originZ + members[i * 3 + 2];
            if (!entry.world.blockExists(x, y, z)) {
                entry.entrance.waitForChunk(index, x >> 4, z >> 4);
                return null;
            }
            Block block = entry.world.getBlock(x, y, z);
            int metadata = entry.world.getBlockMetadata(x, y, z);
            if (!group.members.get(i)
                .matches(block, metadata)
                && !group.members.get(i)
                    .matches(block, block.getDamageValue(entry.world, x, y, z)))
                return null;
            CellEntry prior = CELLS.get(key(x, y, z));
            if (prior != null && prior.owner != entry
                && ((prior.owner.mask | prior.owner.restoringMask) & prior.groupBit) != 0) return null;
            binding[i] = new CellEntry(entry, 1 << index, x, y, z, block, metadata);
        }
        return binding;
    }

    private static void enqueueRestoration(MachineVisualClient.Entry entry, int group) {
        int bit = 1 << group;
        for (CellEntry cell : entry.boundCells[group]) {
            SectionState known = cell.renderSection == null ? null : SECTIONS.get(cell.renderSection);
            if (cell.rendererAbsent || known != null && known.world == entry.world && known.retired) {
                acknowledgeAbsence(cell);
                continue;
            }
            Dependency key = new Dependency(entry, bit, section(cell.x, cell.y, cell.z));
            RestorationRequest prior = RESTORATIONS.get(key);
            if (prior != null && prior.epoch == entry.maskEpochs[group]) continue;
            RESTORATIONS.put(
                key,
                new RestorationRequest(
                    key,
                    entry.maskEpochs[group],
                    cell.x >> 4,
                    cell.y >> 4,
                    cell.z >> 4,
                    cell.renderSection,
                    known == null ? null : known.manager()));
            restorationRequestsEnqueued++;
        }
    }

    /** Counts both active and restoring reservations, including controllers no longer in the client host map. */
    static int[] heldCosts() {
        long revision = revision();
        if (costsRevision == revision) return cachedCosts;
        Map<MachineVisualClient.Entry, Integer> owners = heldOwners();
        int members = 0, groups = 0;
        for (Map.Entry<MachineVisualClient.Entry, Integer> item : owners.entrySet()) {
            members += MachineVisualClient.memberCost(item.getKey(), item.getValue());
            groups += Integer.bitCount(item.getValue());
        }
        costsRevision = revision;
        return cachedCosts = new int[] { members, groups };
    }

    private static Map<MachineVisualClient.Entry, Integer> heldOwners() {
        long revision = revision();
        if (ownersRevision == revision) return cachedOwners;
        Map<MachineVisualClient.Entry, Integer> owners = new IdentityHashMap<>();
        for (CellEntry cell : CELLS.values()) {
            int mask = cell.owner.mask | cell.owner.restoringMask;
            if (mask != 0) owners.put(cell.owner, mask);
        }
        ownersRevision = revision;
        return cachedOwners = owners;
    }

    private static void releaseRestoredGroups() {
        for (MachineVisualClient.Entry entry : heldOwners().keySet()) {
            int restored = entry.restoringMask;
            if (restored == 0) continue;
            for (int i = 0; i < entry.definition.groups.size(); i++) {
                int bit = 1 << i;
                if ((restored & bit) == 0) continue;
                for (CellEntry cell : entry.boundCells[i]) {
                    if (!cell.uploaded || !MachineVisualClient
                        .restorationAcknowledged(entry.maskEpochs[i], cell.uploadedEpoch, cell.uploadedHidden)) {
                        restored &= ~bit;
                        break;
                    }
                }
            }
            if (restored != 0) REVISION.incrementAndGet();
            entry.restoringMask &= ~restored;
        }
        pruneRestorations();
    }

    static int ready(MachineVisualClient.Entry entry) {
        if (entry.readyRevision == revision()) return entry.readyMask;
        int ready = entry.mask;
        for (int i = 0; i < entry.definition.groups.size(); i++) {
            int bit = 1 << i;
            if ((ready & bit) == 0) continue;
            for (CellEntry cell : entry.boundCells[i]) {
                if (!cell.ready(entry.maskEpochs[i])) {
                    ready &= ~bit;
                    break;
                }
            }
            Map<Long, Long> uploaded = entry.neighbourUploads.get(bit);
            for (long neighbour : entry.neighbourSections.getOrDefault(bit, Collections.emptySet())) {
                if (uploaded == null || !Long.valueOf(entry.maskEpochs[i])
                    .equals(uploaded.get(neighbour))) {
                    ready &= ~bit;
                    break;
                }
            }
        }
        entry.readyRevision = revision();
        entry.readyMask = ready;
        return ready;
    }

    static boolean uploadedHidden(MachineVisualClient.Entry entry, int x, int y, int z) {
        CellEntry cell = CELLS.get(key(x, y, z));
        return cell != null && cell.owner == entry && cell.uploaded && cell.uploadedHidden;
    }

    static void remove(MachineVisualClient.Entry entry) {
        entry.retired = true;
        MachineVisualRenderer.clearMesh(entry);
        publish(entry, 0);
        // Keep ownership and rest proxies until the replacement static chunk output is committed.
        prune();
    }

    static void clear() {
        REVISION.incrementAndGet();
        cachedOwners = Collections.emptyMap();
        cachedCosts = new int[] { 0, 0 };
        ownersRevision = costsRevision = Long.MIN_VALUE;
        targets = Collections.emptyMap();
        session = new Object();
        CANCELLED.clear();
        CELLS.clear();
        BUILDS.clear();
        OUTPUTS.clear();
        SECTIONS.clear();
        RESTORATIONS.clear();
        INSTALLATIONS.clear();
        restorationPumpTick = Long.MIN_VALUE;
        restorationActions = 0;
        BUILD.remove();
        minX = minY = minZ = Integer.MAX_VALUE;
        maxX = maxY = maxZ = Integer.MIN_VALUE;
    }

    static void beginProxy() {
        PROXY.set(true);
    }

    static void endProxy() {
        PROXY.remove();
    }

    static void prune() {
        if (pruneRevision == revision()) return;
        releaseRestoredGroups();
        World world = Minecraft.getMinecraft().theWorld;
        boolean removed = CELLS.entrySet()
            .removeIf(item -> {
                CellEntry cell = item.getValue();
                return cell.owner.world != world
                    || ((cell.owner.mask | cell.owner.restoringMask) & cell.groupBit) == 0 && cell.uploaded
                        && !cell.uploadedHidden;
            });
        if (removed) {
            indexTargets();
            REVISION.incrementAndGet();
        }
        pruneRevision = revision();
    }

    /** A fallback draws the original whole cubes, never the animated pose or just the controller. */
    static AxisAlignedBB fallbackBounds(CellEntry[] cells) {
        CellEntry first = cells[0];
        int x0 = first.x, y0 = first.y, z0 = first.z;
        int x1 = x0, y1 = y0, z1 = z0;
        for (CellEntry cell : cells) {
            x0 = Math.min(x0, cell.x);
            y0 = Math.min(y0, cell.y);
            z0 = Math.min(z0, cell.z);
            x1 = Math.max(x1, cell.x);
            y1 = Math.max(y1, cell.y);
            z1 = Math.max(z1, cell.z);
        }
        return AxisAlignedBB.getBoundingBox(x0, y0, z0, x1 + 1, y1 + 1, z1 + 1);
    }

    /** Cover hidden terrain when a controller was culled or retired before a static replacement arrived. */
    @SubscribeEvent
    public void restoreRetired(RenderWorldLastEvent event) {
        if (!com.miaokatze.gtsr.client.render.ClientRenderFrame.primary()) return;
        MachineVisualClient.finishLayers(event.partialTicks);
        if (CELLS.isEmpty()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.renderViewEntity == null) return;
        prune();
        boolean needsProxy = false;
        long frame = MachineVisualClient.renderFrame();
        for (MachineVisualClient.Entry owner : heldOwners().keySet()) {
            if (owner.world == mc.theWorld && (owner.retired || owner.lastRenderFrame != frame)) {
                needsProxy = true;
                break;
            }
        }
        if (!needsProxy) return;
        double cameraX = mc.renderViewEntity.lastTickPosX
            + (mc.renderViewEntity.posX - mc.renderViewEntity.lastTickPosX) * event.partialTicks;
        double cameraY = mc.renderViewEntity.lastTickPosY
            + (mc.renderViewEntity.posY - mc.renderViewEntity.lastTickPosY) * event.partialTicks;
        double cameraZ = mc.renderViewEntity.lastTickPosZ
            + (mc.renderViewEntity.posZ - mc.renderViewEntity.lastTickPosZ) * event.partialTicks;
        Frustrum camera = new Frustrum();
        camera.setPosition(cameraX, cameraY, cameraZ);
        java.util.List<CellEntry> targets = null;
        for (Map.Entry<MachineVisualClient.Entry, Integer> item : heldOwners().entrySet()) {
            MachineVisualClient.Entry owner = item.getKey();
            if (owner.world != mc.theWorld || !owner.retired && owner.lastRenderFrame == frame) continue;
            for (int groups = item.getValue(); groups != 0; groups &= groups - 1) {
                int i = Integer.numberOfTrailingZeros(groups);
                CellEntry[] cells = owner.boundCells[i];
                if (owner.fallbackBounds[i] == null) owner.fallbackBounds[i] = fallbackBounds(cells);
                if (!camera.isBoundingBoxInFrustum(owner.fallbackBounds[i])) continue;
                for (CellEntry cell : cells) {
                    if (!cell.uploadedHidden || CELLS.get(cell.key) != cell) continue;
                    if (mc.theWorld.getBlock(cell.x, cell.y, cell.z) != cell.block
                        || mc.theWorld.getBlockMetadata(cell.x, cell.y, cell.z) != cell.metadata) continue;
                    if (targets == null) targets = new java.util.ArrayList<>();
                    targets.add(cell);
                }
            }
        }
        if (targets == null) return;
        mc.getTextureManager()
            .bindTexture(TextureMap.locationBlocksTexture);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LIGHTING_BIT);
        beginProxy();
        try {
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glColor4f(1, 1, 1, 1);
            RenderBlocks renderer = new RenderBlocks(mc.theWorld);
            renderer.renderAllFaces = true;
            Tessellator tess = Tessellator.instance;
            tess.startDrawingQuads();
            tess.setTranslation(-cameraX, -cameraY, -cameraZ);
            try {
                for (CellEntry cell : targets) {
                    renderer.renderBlockByRenderType(cell.block, cell.x, cell.y, cell.z);
                    retiredProxyCubes++;
                }
                MachineVisualClient.recordSubmission(tess.draw(), true);
            } finally {
                tess.setTranslation(0, 0, 0);
            }
        } finally {
            endProxy();
            GL11.glPopAttrib();
        }
    }

    private static String key(int x, int y, int z) {
        return x + ":" + y + ":" + z;
    }

    private static long section(int x, int y, int z) {
        return ((long) (x >> 4) & 0x3ffffffL) << 38 | ((long) (z >> 4) & 0x3ffffffL) << 12 | (y >> 4) & 0xfffL;
    }

    private static void planNeighbourSections(MachineVisualClient.Entry entry, int groupIndex) {
        java.util.Set<String> moving = new java.util.HashSet<>();
        for (MachineVisualDefinition.Group group : entry.definition.groups)
            for (MachineVisualDefinition.Cell member : group.members) {
                int[] p = entry.at(member.x, member.y, member.z);
                moving.add(key(p[0], p[1], p[2]));
            }
        java.util.Set<Long> required = new java.util.HashSet<>();
        for (MachineVisualDefinition.Cell member : entry.definition.groups.get(groupIndex).members) {
            int[] p = entry.at(member.x, member.y, member.z);
            for (net.minecraftforge.common.util.ForgeDirection direction : net.minecraftforge.common.util.ForgeDirection.VALID_DIRECTIONS) {
                int x = p[0] + direction.offsetX, y = p[1] + direction.offsetY, z = p[2] + direction.offsetZ;
                if (moving.contains(key(x, y, z)) || !entry.world.blockExists(x, y, z)
                    || entry.world.isAirBlock(x, y, z)) continue;
                Block neighbour = entry.world.getBlock(x, y, z);
                if (!neighbour.shouldSideBeRendered(
                    entry.world,
                    p[0],
                    p[1],
                    p[2],
                    direction.getOpposite()
                        .ordinal()))
                    required.add(section(x, y, z));
            }
        }
        entry.neighbourSections.put(1 << groupIndex, required);
    }

    private static final class Target {

        final CellEntry cell;
        final long section, epoch;
        final boolean hide;

        Target(CellEntry cell) {
            this.cell = cell;
            section = section(cell.x, cell.y, cell.z);
            epoch = cell.owner.maskEpochs[Integer.numberOfTrailingZeros(cell.groupBit)];
            hide = (cell.owner.mask & cell.groupBit) != 0;
        }
    }

    private static final class BuildReceipt {

        final World world;
        CriticalLoomProxyVisibility.Build critical;
        final Object session = MachineVisualVisibility.session;
        final Object renderer;
        final long section;
        final Map<String, CellDecision> cells = new HashMap<>();
        final Map<Dependency, Long> neighbours = new HashMap<>();

        BuildReceipt(World world, Object renderer, long section) {
            this.world = world;
            this.renderer = renderer;
            this.section = section;
        }
    }

    static final class CellDecision {

        final CellEntry cell;
        final boolean requested;
        final long epoch;
        boolean hidden;

        CellDecision(CellEntry cell, boolean requested, long epoch) {
            this.cell = cell;
            this.requested = requested;
            this.epoch = epoch;
        }

        boolean matches(Block block, int metadata) {
            return requested && cell.block == block && cell.metadata == metadata;
        }

        boolean suppress(Block block, int metadata) {
            hidden = matches(block, metadata);
            return hidden;
        }

        void install(CellEntry current, Object renderer) {
            current.renderSection = renderer;
            current.uploaded = true;
            current.uploadedHidden = hidden && current.block == cell.block && current.metadata == cell.metadata;
            current.uploadedEpoch = current == cell ? epoch : Long.MIN_VALUE;
            current.rendererAbsent = false;
        }
    }

    private static final class Dependency {

        final MachineVisualClient.Entry owner;
        final int bit;
        final long section;

        Dependency(MachineVisualClient.Entry owner, int bit, long section) {
            this.owner = owner;
            this.bit = bit;
            this.section = section;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(owner) * 31 + bit * 17 + Long.hashCode(section);
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Dependency d && owner == d.owner && bit == d.bit && section == d.section;
        }
    }

    static final class CellEntry {

        final MachineVisualClient.Entry owner;
        final String key;
        final int groupBit, x, y, z, metadata;
        final Block block;
        boolean uploaded, uploadedHidden;
        boolean rendererAbsent;
        Object renderSection;
        long uploadedEpoch = Long.MIN_VALUE;

        boolean ready(long expectedEpoch) {
            return uploaded && uploadedHidden && uploadedEpoch == expectedEpoch;
        }

        CellEntry(MachineVisualClient.Entry owner, int groupBit, int x, int y, int z, Block block, int metadata) {
            this.owner = owner;
            this.groupBit = groupBit;
            this.x = x;
            this.y = y;
            this.z = z;
            this.key = key(x, y, z);
            this.block = block;
            this.metadata = metadata;
        }
    }

    private static final class SectionState {

        final World world;
        final int x, y, z;
        java.lang.ref.WeakReference<Object> manager;
        int managerIdentity;
        boolean retired;

        SectionState(World world, Object manager, int x, int y, int z) {
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            bindManager(manager);
        }

        void bindManager(Object value) {
            manager = new java.lang.ref.WeakReference<>(value);
            managerIdentity = System.identityHashCode(value);
        }

        Object manager() {
            return manager.get();
        }
    }

    public static final class RestorationRequest {

        private final Dependency key;
        private final MachineVisualClient.Entry owner;
        private final World world;
        private final int bit;
        private final long epoch;
        public final int sectionX, sectionY, sectionZ;
        private Object expectedSection, expectedManager;
        private boolean queued;
        private String state = "PENDING_NATIVE_QUEUE";

        RestorationRequest(Dependency key, long epoch, int x, int y, int z, Object section, Object manager) {
            this.key = key;
            owner = key.owner;
            world = owner.world;
            bit = key.bit;
            this.epoch = epoch;
            sectionX = x;
            sectionY = y;
            sectionZ = z;
            expectedSection = section;
            expectedManager = manager;
        }

        public Object expectedSection() {
            return expectedSection;
        }

        public Object expectedManager() {
            return expectedManager;
        }
    }
}
