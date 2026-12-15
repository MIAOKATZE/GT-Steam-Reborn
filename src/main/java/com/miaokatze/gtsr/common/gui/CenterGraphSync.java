// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.gui;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.screen.ModularContainer;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.SyncHandler;
import com.miaokatze.gtsr.common.gui.mui2.Mui2ServerActions;
import com.miaokatze.gtsr.common.machine.orecenter.CenterAdmissionFault.FaultResolutionResult;
import com.miaokatze.gtsr.common.machine.orecenter.CenterGraph;
import com.miaokatze.gtsr.common.machine.orecenter.CenterGraph.Node;
import com.miaokatze.gtsr.common.machine.orecenter.CenterGraphPreview;
import com.miaokatze.gtsr.common.machine.orecenter.CenterPresets;
import com.miaokatze.gtsr.common.machine.orecenter.CenterProcess;
import com.miaokatze.gtsr.common.machine.orecenter.CenterTickTiming;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;
import com.miaokatze.gtsr.common.network.ServerPacketAuthority;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** Streamlined linear-chain sync handler with Kahn DAG cycle rejection and preset bundle import. */
final class CenterGraphSync extends SyncHandler<CenterGraphSync> {

    private static final int HEADER = 0, GRAPH = 1, RESULT = 2, EDIT = 3, TERMINAL = 4, TERMINAL_RESULT = 5;
    private static final int MAX_GRAPH_BYTES = 65536, MAX_TEXT = 8192, MAX_HISTORY = 24;
    private static final int RES_OK = 0, RES_STALE = 1, RES_INVALID = 2, RES_READ_ONLY = 3, RES_CYCLE = 4,
        RES_CAPACITY = 5;
    private static final CenterProcess[] PROCESSES = CenterProcess.values();

    enum Action {
        ADD,
        DELETE,
        TOGGLE,
        RENAME,
        PRIORITY,
        RULES,
        ENTRY_RULES,
        REORDER,
        PRESET_BUNDLE,
        STEP_ADD,
        STEP_MOVE,
        STEP_REMOVE,
        HANDOFF,
        CIRCUIT,
        AUXILIARY,
        UNDO,
        REDO,
        ASSEMBLY,
        RESET_LEDGER,
        QUEUE,
        CLEAR_FAULT,
        WRITEOFF_FAULT
    }

    private static final Action[] ACTIONS = Action.values();

    static final class Snapshot {

        static final Snapshot EMPTY = new Snapshot(-1, 0, false, Collections.emptyList());

        private final long revision;
        private final int capacity;
        private final boolean writable;
        private final List<CenterGraph> graphs;

        private Snapshot(long revision, int capacity, boolean writable, List<CenterGraph> graphs) {
            this.revision = revision;
            this.capacity = capacity;
            this.writable = writable;
            this.graphs = Collections.unmodifiableList(new ArrayList<>(graphs));
        }

        long revision() {
            return revision;
        }

        int capacity() {
            return capacity;
        }

        boolean writable() {
            return writable;
        }

        List<CenterGraph> graphs() {
            return graphs;
        }
    }

    private static final class Change {

        final CenterGraph before, after;

        Change(CenterGraph before, CenterGraph after) {
            this.before = before;
            this.after = after;
        }
    }

    private final Deque<Change> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private final MTEMineralIntegrationCenter machine;
    private final PanelSyncManager manager;
    private EntityPlayer player;
    private NetHandlerPlayServer connection;
    private final boolean faultOnly;
    private final AtomicLong generation = new AtomicLong();
    private final AtomicBoolean queued = new AtomicBoolean();

    private volatile Snapshot snapshot = Snapshot.EMPTY;
    private volatile String status = "status.loading";
    private volatile String cycleError = "";
    private volatile boolean waiting;
    private volatile long importedGraph = -1;
    private long sentRevision = -1, incomingRevision;
    private int sentCapacity = -1, incomingCapacity, incomingCount;
    private boolean sentWritable, incomingWritable;
    private int nextCapacityPoll;
    private final List<CenterGraph> incoming = new ArrayList<>();
    private NBTTagCompound sentTerminal;
    private long sentLedgerRevision;
    private volatile NBTTagCompound terminal = new NBTTagCompound();
    private volatile long previewRevision;
    private volatile NBTTagList ledger = new NBTTagList();
    private int nextStatePoll;
    private String lastCycleError = "";

    CenterGraphSync(MTEMineralIntegrationCenter machine, PanelSyncManager manager, EntityPlayer player) {
        this(machine, manager, player, false);
    }

    CenterGraphSync(MTEMineralIntegrationCenter machine, PanelSyncManager manager, EntityPlayer player,
        boolean faultOnly) {
        this.machine = machine;
        this.manager = manager;
        this.player = player;
        this.faultOnly = faultOnly;
        this.connection = player != null ? ServerPacketAuthority.connection(player) : null;
        manager.addOpenListener(openedPlayer -> {
            if (openedPlayer != null) {
                this.player = openedPlayer;
                this.connection = ServerPacketAuthority.connection(openedPlayer);
            }
            generation.incrementAndGet();
            undo.clear();
            redo.clear();
        });
    }

    private EntityPlayer resolvedPlayer() {
        if (player != null) return player;
        if (manager.getContainer() != null) {
            EntityPlayer bound = manager.getPlayer();
            if (bound != null) {
                player = bound;
                connection = ServerPacketAuthority.connection(bound);
            }
        }
        return player;
    }

    Snapshot snapshot() {
        return snapshot;
    }

    String status() {
        return status;
    }

    boolean isWaiting() {
        return waiting;
    }

    String cycleError() {
        return cycleError;
    }

    void clearCycleError() {
        cycleError = "";
    }

    NBTTagCompound terminal() {
        return terminal;
    }

    long previewRevision() {
        return previewRevision;
    }

    NBTTagList ledger() {
        return ledger;
    }

    void setStatus(String status) {
        this.status = status;
    }

    long takeImportedGraph() {
        long id = importedGraph;
        importedGraph = -1;
        return id;
    }

    void edit(Action action, Snapshot base, long graph, int a, int b, String text) {
        if (waiting) return;
        if (!base.writable()) {
            setStatus("status.read_only");
            return;
        }
        String safeText = text == null ? "" : text;
        boolean adding = action == Action.ADD || action == Action.PRESET_BUNDLE;
        if (safeText.length() > MAX_TEXT || adding && base.graphs()
            .size() >= base.capacity()) {
            setStatus(adding ? "status.capacity" : "status.invalid");
            return;
        }
        waiting = true;
        cycleError = "";
        setStatus("status.saving");
        sync(EDIT, buffer -> {
            buffer.writeByte(action.ordinal());
            buffer.writeLong(base.revision());
            buffer.writeLong(graph);
            buffer.writeInt(a);
            buffer.writeInt(b);
            buffer.writeStringToBuffer(safeText);
        });
    }

    void resolveFault(boolean writeOff, String faultId) {
        if (waiting) return;
        String safeId = faultId == null ? "" : faultId.trim();
        if (safeId.isEmpty() || safeId.length() > MAX_TEXT) {
            setStatus("status.fault_invalid_id");
            return;
        }
        waiting = true;
        cycleError = "";
        setStatus("status.saving");
        Action action = writeOff ? Action.WRITEOFF_FAULT : Action.CLEAR_FAULT;
        sync(EDIT, buffer -> {
            buffer.writeByte(action.ordinal());
            buffer.writeLong(snapshot.revision());
            buffer.writeLong(-1L);
            buffer.writeInt(0);
            buffer.writeInt(0);
            buffer.writeStringToBuffer(safeId);
        });
    }

    private void recordPacketSend(int count) {
        if (count <= 0) return;
        IGregTechTileEntity te = machine.getBaseMetaTileEntity();
        if (te != null && !te.isClientSide()) {
            CenterTickTiming.recordOps(te, 0, 0, 0, 0, count, 0, 0);
        }
    }

    @Override
    public void detectAndSendChanges(boolean init) {
        EntityPlayer p = resolvedPlayer();
        if (init || --nextStatePoll <= 0) {
            nextStatePoll = 10;
            sendTerminal(init);
        }
        if (faultOnly || p == null) return;
        long revision = machine.graphRevision();
        boolean writable = machine.canEditGraphs(p);
        if (!init && sentRevision == revision && sentWritable == writable && --nextCapacityPoll > 0) return;
        int capacity = machine.graphCapacity();
        nextCapacityPoll = 10;
        if (!init && sentRevision == revision && sentCapacity == capacity && sentWritable == writable) return;
        sendSnapshot(revision, capacity, writable);
    }

    private void sendTerminal(boolean init) {
        EntityPlayer p = resolvedPlayer();
        NBTTagCompound state = faultOnly ? machine.operationStatus() : machine.terminalState();
        state.setBoolean("CanResolveFault", p != null && machine.canResolveFault(p));
        long ledgerRevision = faultOnly ? sentLedgerRevision : machine.terminalLedgerRevision();
        boolean stateChanged = init || !state.equals(sentTerminal);
        boolean ledgerChanged = !faultOnly && (init || ledgerRevision != sentLedgerRevision);
        if (!stateChanged && !ledgerChanged) return;
        NBTTagCompound message = new NBTTagCompound();
        if (stateChanged) message.setTag("State", state);
        if (ledgerChanged) message.setTag("Ledger", machine.terminalLedger());
        try {
            byte[] payload = CompressedStreamTools.compress(message);
            if (payload.length > 1_048_576) throw new IOException("Mineral terminal payload exceeds its bound");
            syncToClient(TERMINAL, buffer -> buffer.writeBytes(payload));
            recordPacketSend(1);
            sentTerminal = state;
            sentLedgerRevision = ledgerRevision;
        } catch (IOException error) {
            throw new IllegalStateException("Cannot serialize mineral terminal", error);
        }
    }

    private void sendSnapshot(long revision, int capacity, boolean writable) {
        List<CenterGraph> graphs = machine.graphSnapshot();
        List<byte[]> payloads = new ArrayList<>(graphs.size());
        try {
            for (CenterGraph graph : graphs) {
                byte[] encoded = CompressedStreamTools.compress(graph.save());
                if (encoded.length > MAX_GRAPH_BYTES)
                    throw new IOException("Graph snapshot exceeds its transport bound");
                payloads.add(encoded);
            }
        } catch (IOException malformed) {
            throw new IllegalStateException("Cannot serialize mineral configuration on the server", malformed);
        }
        sentRevision = revision;
        sentCapacity = capacity;
        sentWritable = writable;
        syncToClient(HEADER, buffer -> {
            buffer.writeLong(revision);
            buffer.writeByte(capacity);
            buffer.writeBoolean(writable);
            buffer.writeByte(payloads.size());
        });
        recordPacketSend(1);
        for (byte[] payload : payloads) {
            syncToClient(GRAPH, buffer -> {
                buffer.writeInt(payload.length);
                buffer.writeBytes(payload);
            });
            recordPacketSend(1);
        }
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void readOnClient(int id, PacketBuffer buffer) throws IOException {
        if (id == TERMINAL) {
            int length = buffer.readableBytes();
            if (length < 1 || length > 1_048_576) throw new IOException("Invalid mineral terminal snapshot");
            byte[] bytes = new byte[length];
            buffer.readBytes(bytes);
            NBTTagCompound tag = CompressedStreamTools.func_152457_a(bytes, new NBTSizeTracker(2_097_152L));
            if (tag.hasKey("State")) {
                NBTTagCompound updated = tag.getCompoundTag("State");
                if (!CenterGraphPreview.sameEnvironment(terminal, updated)) previewRevision++;
                terminal = updated;
            }
            if (tag.hasKey("Ledger")) ledger = tag.getTagList("Ledger", 10);
            return;
        }
        if (id == TERMINAL_RESULT) {
            setStatus(buffer.readStringFromBuffer(32));
            waiting = false;
            return;
        }
        if (id == RESULT) {
            int result = buffer.readUnsignedByte();
            if (result == RES_OK) {
                cycleError = "";
                if (buffer.readableBytes() == Long.BYTES) importedGraph = buffer.readLong();
            } else if (result == RES_CYCLE && buffer.isReadable()) {
                cycleError = buffer.readStringFromBuffer(256);
            }
            setStatus(switch (result) {
                case RES_OK -> "status.saved";
                case RES_STALE -> "status.stale";
                case RES_CYCLE -> "status.invalid";
                case RES_CAPACITY -> "status.capacity";
                case RES_INVALID -> "status.invalid";
                default -> "status.read_only";
            });
            waiting = false;
            return;
        }
        if (id == HEADER) {
            incomingRevision = buffer.readLong();
            incomingCapacity = buffer.readUnsignedByte();
            incomingWritable = buffer.readBoolean();
            incomingCount = buffer.readUnsignedByte();
            incoming.clear();
            if (incomingCapacity > CenterGraph.MAX_GRAPHS || incomingCount > CenterGraph.MAX_GRAPHS) {
                throw new IOException("Invalid mineral graph header");
            }
        } else if (id == GRAPH) {
            int length = buffer.readInt();
            if (incoming.size() >= incomingCount || length < 1
                || length > MAX_GRAPH_BYTES
                || length != buffer.readableBytes()) throw new IOException("Invalid mineral graph snapshot");
            byte[] data = new byte[length];
            buffer.readBytes(data);
            incoming.add(CenterGraph.load(CompressedStreamTools.func_152457_a(data, new NBTSizeTracker(2_097_152L))));
        } else {
            throw new IOException("Invalid mineral editor message");
        }
        if (incoming.size() == incomingCount) {
            snapshot = new Snapshot(incomingRevision, incomingCapacity, incomingWritable, incoming);
            if ("status.loading".equals(status)) setStatus(incomingWritable ? "status.ready" : "status.read_only");
        }
    }

    private static boolean isTerminalAction(Action action) {
        return action == Action.ASSEMBLY || action == Action.RESET_LEDGER
            || action == Action.QUEUE
            || action == Action.CLEAR_FAULT
            || action == Action.WRITEOFF_FAULT;
    }

    private void sendRejectReceipt(Action action, int resultCode, String terminalStatus) {
        if (player == null || !manager.getModularSyncManager()
            .isOpen()) return;
        try {
            if (action != null && isTerminalAction(action)) {
                syncToClient(TERMINAL_RESULT, outgoing -> outgoing.writeStringToBuffer(terminalStatus));
                recordPacketSend(1);
            } else {
                syncToClient(RESULT, outgoing -> outgoing.writeByte(resultCode));
                recordPacketSend(1);
            }
        } catch (RuntimeException ignored) {
            // Container or network channel already closed; client GUI is no longer active.
        }
    }

    @Override
    public void readOnServer(int id, PacketBuffer buffer) throws IOException {
        if (id != EDIT) return;
        if (buffer.readableBytes() < 26 || buffer.readableBytes() > 26 + MAX_TEXT * 4 + 4) {
            sendRejectReceipt(null, RES_INVALID, "status.invalid");
            return;
        }
        int opcode = buffer.readUnsignedByte();
        if (opcode >= ACTIONS.length) {
            sendRejectReceipt(null, RES_INVALID, "status.invalid");
            return;
        }
        Action action = ACTIONS[opcode];
        long revision = buffer.readLong(), graph = buffer.readLong();
        int a = buffer.readInt(), b = buffer.readInt();
        String text = buffer.readStringFromBuffer(MAX_TEXT);
        if (text.length() > MAX_TEXT || buffer.isReadable()) {
            sendRejectReceipt(action, RES_INVALID, "status.invalid");
            return;
        }
        ModularContainer container = manager.getContainer();
        long openedAt = generation.get();
        EntityPlayer current = resolvedPlayer();
        if (current == null || container == null
            || current.openContainer != container
            || !manager.getModularSyncManager()
                .isOpen()) {
            sendRejectReceipt(action, RES_READ_ONLY, "status.read_only");
            return;
        }
        if (!queued.compareAndSet(false, true)) {
            sendRejectReceipt(action, RES_STALE, "status.stale");
            return;
        }
        Mui2ServerActions.enqueue(() -> {
            boolean receiptSent = false;
            try {
                EntityPlayer p = resolvedPlayer();
                if (p == null || !ServerPacketAuthority.isCurrentPlayer(p, connection)
                    || openedAt != generation.get()
                    || !manager.getModularSyncManager()
                        .isOpen()
                    || manager.getPlayer() != p
                    || manager.getContainer() != container
                    || p.openContainer != container
                    || !container.canInteractWith(p)) {
                    sendRejectReceipt(action, RES_READ_ONLY, "status.read_only");
                    receiptSent = true;
                    return;
                }
                if (isTerminalAction(action)) {
                    String result = "status.read_only";
                    if (action == Action.CLEAR_FAULT || action == Action.WRITEOFF_FAULT) {
                        if (!machine.canResolveFault(p)) {
                            result = "status.fault_unauthorized";
                        } else {
                            UUID faultId = null;
                            try {
                                faultId = UUID.fromString(text.trim());
                            } catch (IllegalArgumentException ignored) {}
                            if (faultId == null) {
                                result = "status.fault_invalid_id";
                            } else {
                                FaultResolutionResult resolution = action == Action.CLEAR_FAULT
                                    ? machine.clearAdmissionFault(p, faultId)
                                    : machine.writeOffAdmissionFault(p, faultId);
                                result = switch (resolution) {
                                    case CLEARED -> "status.fault_cleared";
                                    case WRITTEN_OFF -> "status.fault_written_off";
                                    case DENIED_UNAUTHORIZED -> "status.fault_unauthorized";
                                    case DENIED_WRONG_INSTANCE -> "status.fault_wrong_instance";
                                    case DENIED_STALE_OR_MISMATCH_ID -> "status.fault_mismatch_id";
                                    case DENIED_NO_ACTIVE_FAULT -> "status.fault_none";
                                    case DENIED_DEBT_REQUIRES_WRITEOFF -> "status.fault_debt_writeoff";
                                };
                            }
                        }
                    } else if (machine.canEditGraphs(player)) {
                        if (action == Action.ASSEMBLY && text.isEmpty())
                            result = machine.applyModuleEdit(player, a, b >> 2, b & 3);
                        else if (action == Action.RESET_LEDGER && machine.resetTerminalLedger(player))
                            result = "status.saved";
                        else if (action == Action.QUEUE && text.isEmpty() && (a == 0 || a == 1) && b == 0)
                            result = machine.configureQueue(player, a == 1);
                    }
                    sendTerminal(false);
                    detectAndSendChanges(false);
                    String receipt = result;
                    syncToClient(TERMINAL_RESULT, outgoing -> outgoing.writeStringToBuffer(receipt));
                    recordPacketSend(1);
                    receiptSent = true;
                    return;
                }
                lastCycleError = "";
                int result = apply(action, revision, graph, a, b, text);
                if (result == RES_OK || result == RES_STALE) detectAndSendChanges(false);
                long imported = result == RES_OK && (action == Action.PRESET_BUNDLE || action == Action.ADD)
                    ? machine.lastGraphId()
                    : -1;
                String cycleMsg = result == RES_CYCLE ? lastCycleError : "";
                syncToClient(RESULT, outgoing -> {
                    outgoing.writeByte(result);
                    if (result == RES_OK && imported > 0) outgoing.writeLong(imported);
                    else if (result == RES_CYCLE && !cycleMsg.isEmpty())
                        outgoing.writeStringToBuffer(cycleMsg.length() > 256 ? cycleMsg.substring(0, 256) : cycleMsg);
                });
                recordPacketSend(1);
                receiptSent = true;
            } finally {
                if (!receiptSent) sendRejectReceipt(action, RES_INVALID, "status.invalid");
                queued.set(false);
            }
        });
    }

    private int apply(Action action, long revision, long id, int a, int b, String text) {
        if (!machine.canEditGraphs(player)) return RES_READ_ONLY;
        if (machine.graphRevision() != revision) return RES_STALE;
        List<CenterGraph> graphs = new ArrayList<>(machine.graphSnapshot());
        try {
            if (action == Action.PRESET_BUNDLE) {
                String[] fields = text.split("\n", 4);
                var preset = CenterPresets.get(fields[0]);
                if (fields.length != 1 && fields.length != preset.chainCount() + 1) return RES_INVALID;
                if (graphs.size() + preset.chainCount() > machine.graphCapacity()) return RES_CAPACITY;
                long baseId = 1L;
                for (CenterGraph existing : graphs) if (existing.id >= baseId) baseId = existing.id + 1L;
                List<CenterGraph> bundle = preset.buildBundle(baseId);
                for (int c = 0; c < bundle.size(); c++) {
                    CenterGraph item = bundle.get(c);
                    String baseName = fields.length == 1 ? item.name : fields[c + 1].trim();
                    if (baseName.isEmpty() || baseName.length() > 32
                        || baseName.chars()
                            .anyMatch(Character::isISOControl))
                        return RES_INVALID;
                    String uniqueName = baseName;
                    for (int suffix = 2; nameTaken(graphs, uniqueName); suffix++) {
                        uniqueName = trimName(baseName, " " + suffix);
                    }
                    graphs.add(
                        uniqueName.equals(item.name) ? item
                            : item.reconfigure(
                                uniqueName,
                                item.priority,
                                item.enabled,
                                item.rules(),
                                item.nodes,
                                item.entryRoutes()));
                }
            } else if (action == Action.ADD) {
                if (graphs.size() >= machine.graphCapacity()) return RES_CAPACITY;
                boolean hasFallback = graphs.stream()
                    .anyMatch(g -> g.enabled && g.fallback());
                graphs.add(new CenterGraph(0, "", 0, !hasFallback, Collections.emptyList(), Collections.emptyList()));
            } else {
                int index = -1;
                for (int i = 0; i < graphs.size(); i++) {
                    if (graphs.get(i).id == id) {
                        index = i;
                        break;
                    }
                }
                if (index < 0) return RES_INVALID;
                CenterGraph graph = graphs.get(index);
                switch (action) {
                    case DELETE -> {
                        graphs.remove(index);
                        clearDanglingHandoffs(graphs, id);
                    }
                    case REORDER -> {
                        if (a < 0 || a >= graphs.size()) return RES_INVALID;
                        graphs.add(a, graphs.remove(index));
                    }
                    case UNDO, REDO -> {
                        return applyHistory(action == Action.UNDO, revision, graphs, index, graph);
                    }
                    default -> {
                        CenterGraph updated = replace(graph, action, a, b, text);
                        graphs.set(index, updated);
                        CenterGraph.DagValidationResult dag = CenterGraph.validateAcyclic(graphs);
                        if (!dag.valid) {
                            lastCycleError = dag.errorMessage;
                            return RES_CYCLE;
                        }
                        if (!machine.applyGraphEdit(player, revision, graphs)) return RES_INVALID;
                        if (!graph.equals(updated)) {
                            remember(undo, new Change(graph, updated));
                            redo.removeIf(change -> change.before.id == id);
                        }
                        return RES_OK;
                    }
                }
            }
            CenterGraph.DagValidationResult dag = CenterGraph.validateAcyclic(graphs);
            if (!dag.valid) {
                lastCycleError = dag.errorMessage;
                return RES_CYCLE;
            }
            return machine.applyGraphEdit(player, revision, graphs) ? RES_OK : RES_INVALID;
        } catch (IllegalArgumentException | IndexOutOfBoundsException invalid) {
            return RES_INVALID;
        }
    }

    private int applyHistory(boolean reverting, long revision, List<CenterGraph> graphs, int index, CenterGraph graph) {
        Deque<Change> from = reverting ? undo : redo;
        Iterator<Change> changes = from.descendingIterator();
        while (changes.hasNext()) {
            Change change = changes.next();
            if (change.before.id != graph.id) continue;
            CenterGraph current = reverting ? change.after : change.before;
            if (!current.equals(graph)) {
                undo.removeIf(entry -> entry.before.id == graph.id);
                redo.removeIf(entry -> entry.before.id == graph.id);
                return RES_STALE;
            }
            graphs.set(index, reverting ? change.before : change.after);
            CenterGraph.DagValidationResult dag = CenterGraph.validateAcyclic(graphs);
            if (!dag.valid) {
                lastCycleError = dag.errorMessage;
                return RES_CYCLE;
            }
            if (!machine.applyGraphEdit(player, revision, graphs)) return RES_INVALID;
            changes.remove();
            remember(reverting ? redo : undo, change);
            return RES_OK;
        }
        return RES_INVALID;
    }

    private static void clearDanglingHandoffs(List<CenterGraph> graphs, long deletedId) {
        if (deletedId <= 0) return;
        for (int i = 0; i < graphs.size(); i++) {
            CenterGraph g = graphs.get(i);
            boolean changed = false;
            List<Node> updatedNodes = null;
            for (int n = 0; n < g.nodes.size(); n++) {
                Node node = g.nodes.get(n);
                if (node.handoffGraphId == deletedId) {
                    if (updatedNodes == null) updatedNodes = new ArrayList<>(g.nodes);
                    updatedNodes.set(n, node.withNext(node.next, 0));
                    changed = true;
                }
            }
            if (changed) {
                graphs.set(i, g.reconfigure(g.name, g.priority, g.enabled, g.rules(), updatedNodes, g.entryRoutes()));
            }
        }
    }

    private static void remember(Deque<Change> history, Change change) {
        if (history.size() >= MAX_HISTORY) history.removeFirst();
        history.addLast(change);
    }

    private static boolean nameTaken(List<CenterGraph> graphs, String name) {
        for (CenterGraph graph : graphs) if (graph.name.equals(name)) return true;
        return false;
    }

    private static String trimName(String base, String suffix) {
        int maxBase = Math.max(1, 32 - suffix.length());
        return (base.length() > maxBase ? base.substring(0, maxBase) : base) + suffix;
    }

    static CenterGraph replace(CenterGraph graph, Action action, int a, int b, String text) {
        String name = graph.name;
        int priority = graph.priority;
        boolean enabled = graph.enabled;
        List<String> rules = graph.rules();
        List<Node> nodes = new ArrayList<>(graph.nodes);
        List<CenterGraph.EntryRoute> entries = new ArrayList<>(graph.entryRoutes());
        switch (action) {
            case TOGGLE -> enabled = !enabled;
            case RENAME -> name = text.trim();
            case PRIORITY -> priority = a;
            case RULES -> rules = parseList(text, CenterGraph.MAX_RULES);
            case ENTRY_RULES -> {
                if (a < 0 || a >= nodes.size()) throw new IllegalArgumentException("Invalid entry step: " + a);
                entries.removeIf(route -> route.node == a);
                for (String rule : parseList(text, CenterGraph.MAX_RULES)) {
                    entries.add(new CenterGraph.EntryRoute(a, rule));
                }
            }
            case STEP_ADD -> {
                if (nodes.size() >= CenterGraph.MAX_NODES || b < 0 || b >= PROCESSES.length) {
                    throw new IllegalArgumentException("Invalid step add");
                }
                int insertAt = a < 0 || a > nodes.size() ? nodes.size() : a;
                int tailNext = nodes.isEmpty() ? CenterGraph.BUS : nodes.get(nodes.size() - 1).next;
                int tailHandoff = nodes.isEmpty() ? 0 : nodes.get(nodes.size() - 1).handoffGraphId;
                nodes.add(insertAt, new Node(PROCESSES[b], CenterGraph.BUS));
                normalizeLinearLinks(
                    nodes,
                    tailNext == CenterGraph.HANDOFF ? CenterGraph.HANDOFF : CenterGraph.BUS,
                    tailHandoff);
                entries = remapEntriesOnInsert(entries, insertAt);
            }
            case STEP_MOVE -> {
                if (a < 0 || a >= nodes.size() || b < 0 || b >= nodes.size() || a == b) {
                    throw new IllegalArgumentException("Invalid step move");
                }
                Node tailBefore = nodes.get(nodes.size() - 1);
                int tailNext = tailBefore.next == CenterGraph.HANDOFF ? CenterGraph.HANDOFF : CenterGraph.BUS;
                int tailHandoff = tailBefore.handoffGraphId;
                Node moved = nodes.remove(a);
                nodes.add(b, moved);
                normalizeLinearLinks(nodes, tailNext, tailHandoff);
                entries = remapEntriesOnMove(entries, a, b);
            }
            case STEP_REMOVE -> {
                if (a < 0 || a >= nodes.size()) throw new IllegalArgumentException("Invalid step remove");
                Node tailBefore = nodes.get(nodes.size() - 1);
                int tailNext = tailBefore.next == CenterGraph.HANDOFF ? CenterGraph.HANDOFF : CenterGraph.BUS;
                int tailHandoff = tailBefore.handoffGraphId;
                nodes.remove(a);
                normalizeLinearLinks(nodes, tailNext, tailHandoff);
                entries = remapEntriesOnRemove(entries, a);
            }
            case HANDOFF -> {
                if (nodes.isEmpty()) throw new IllegalArgumentException("Empty chain cannot configure handoff");
                int targetStep = a < 0 ? nodes.size() - 1 : a;
                if (targetStep != nodes.size() - 1) {
                    throw new IllegalArgumentException("Only the tail step can set output/handoff target");
                }
                Node tail = nodes.get(targetStep);
                if (b < 0) nodes.set(targetStep, tail.withNext(CenterGraph.BUS, 0));
                else nodes.set(targetStep, tail.withNext(CenterGraph.HANDOFF, b));
            }
            case CIRCUIT -> {
                if (a < 0 || a >= nodes.size() || b < 0 || b > CenterGraph.MAX_CIRCUIT) {
                    throw new IllegalArgumentException("Invalid circuit edit");
                }
                nodes.set(
                    a,
                    nodes.get(a)
                        .withCircuit(b));
            }
            case AUXILIARY -> {
                if (a < 0 || a >= nodes.size() || (b != 0 && b != 1)) {
                    throw new IllegalArgumentException("Invalid auxiliary edit");
                }
                Node current = nodes.get(a);
                List<String> parsed = parseList(text, CenterGraph.MAX_AUXILIARY);
                nodes.set(
                    a,
                    b == 0 ? current.withAuxWhitelists(parsed, current.fluidAuxWhitelist())
                        : current.withAuxWhitelists(current.itemAuxWhitelist(), parsed));
            }
            default -> throw new IllegalArgumentException("Unsupported action: " + action);
        }
        return graph.reconfigure(name, priority, enabled, rules, nodes, entries);
    }

    private static void normalizeLinearLinks(List<Node> nodes, int tailNext, int tailHandoff) {
        int n = nodes.size();
        for (int i = 0; i < n; i++) {
            Node current = nodes.get(i);
            if (i < n - 1) {
                nodes.set(i, current.withNext(i + 1, 0));
            } else {
                nodes.set(i, current.withNext(tailNext, tailNext == CenterGraph.HANDOFF ? tailHandoff : 0));
            }
        }
    }

    private static List<CenterGraph.EntryRoute> remapEntriesOnInsert(List<CenterGraph.EntryRoute> entries,
        int insertAt) {
        if (entries.isEmpty()) return entries;
        List<CenterGraph.EntryRoute> out = new ArrayList<>(entries.size());
        for (CenterGraph.EntryRoute route : entries) {
            out.add(new CenterGraph.EntryRoute(route.node >= insertAt ? route.node + 1 : route.node, route.rule));
        }
        return out;
    }

    private static List<CenterGraph.EntryRoute> remapEntriesOnMove(List<CenterGraph.EntryRoute> entries, int from,
        int to) {
        if (entries.isEmpty()) return entries;
        List<CenterGraph.EntryRoute> out = new ArrayList<>(entries.size());
        for (CenterGraph.EntryRoute route : entries) {
            int idx = route.node;
            if (idx == from) idx = to;
            else if (from < to && idx > from && idx <= to) idx--;
            else if (to < from && idx >= to && idx < from) idx++;
            out.add(new CenterGraph.EntryRoute(idx, route.rule));
        }
        return out;
    }

    private static List<CenterGraph.EntryRoute> remapEntriesOnRemove(List<CenterGraph.EntryRoute> entries,
        int removed) {
        if (entries.isEmpty()) return entries;
        List<CenterGraph.EntryRoute> out = new ArrayList<>(entries.size());
        for (CenterGraph.EntryRoute route : entries) {
            if (route.node == removed) continue;
            out.add(new CenterGraph.EntryRoute(route.node > removed ? route.node - 1 : route.node, route.rule));
        }
        return out;
    }

    private static List<String> parseList(String text, int maxEntries) {
        if (text == null || text.trim()
            .isEmpty()) return Collections.emptyList();
        List<String> result = new ArrayList<>();
        for (String line : text.split("[;\\r\\n]")) {
            String item = line.trim();
            if (!item.isEmpty() && !result.contains(item)) result.add(item);
            if (result.size() > maxEntries) throw new IllegalArgumentException("List exceeds budget: " + maxEntries);
        }
        return result;
    }
}
