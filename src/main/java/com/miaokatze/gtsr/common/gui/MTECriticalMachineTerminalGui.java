// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.ChatComponentTranslation;

import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularContainer;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.BooleanSyncValue;
import com.cleanroommc.modularui.value.sync.GenericSyncValue;
import com.cleanroommc.modularui.value.sync.InteractionSyncHandler;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.SyncHandler;
import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends;
import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends.Recipe;
import com.miaokatze.gtsr.common.critical.CriticalConfiguration;
import com.miaokatze.gtsr.common.critical.CriticalDamageHighlights;
import com.miaokatze.gtsr.common.critical.CriticalMachineKind;
import com.miaokatze.gtsr.common.critical.CriticalMachineState;
import com.miaokatze.gtsr.common.gui.mui2.Mui2ServerActions;
import com.miaokatze.gtsr.common.machine.MTECriticalMachine;
import com.miaokatze.gtsr.common.network.ServerPacketAuthority;
import com.miaokatze.gtsr.common.terminal.RemoteTerminalGuiData;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Both local and remote factories use this session. Widget construction is strictly client-side. */
public final class MTECriticalMachineTerminalGui implements CriticalTerminalAccess {

    static final String PANEL = "gtsr_critical_terminal";
    private final MTECriticalMachine multiblock;
    private final CriticalMachineState state;
    private Guard guard;
    private final Map<String, InteractionSyncHandler> commands = new HashMap<>();
    private EntityPlayer viewer;
    private boolean loom;
    private BooleanSyncValue permitted;
    private GenericSyncValue<CriticalBusinessSnapshot, ?> business;
    private Settings settings;

    public MTECriticalMachineTerminalGui(MTECriticalMachine multiblock) {
        this.multiblock = multiblock;
        this.state = multiblock == null ? null : multiblock.getCriticalState();
    }

    public ModularPanel build(PosGuiData data, PanelSyncManager manager, UISettings uiSettings) {
        if (!manager.isClient() && multiblock == null) throw new IllegalStateException("Missing critical controller");
        viewer = data.getPlayer();
        loom = multiblock != null ? multiblock.isKindSelector()
            : data instanceof RemoteTerminalGuiData remote && remote.loomController;
        permitted = new BooleanSyncValue(() -> !manager.isClient() && state.canUse(viewer));
        manager.syncValue("critical.permitted", permitted);
        business = CriticalBusinessSnapshot.register(manager, state, multiblock);
        interaction(manager, "power", this::togglePower);
        interaction(manager, "kind", this::cycleKind);
        interaction(manager, "build", p -> multiblock.isKindSelector() && state.startConstruction(p));
        interaction(manager, "repair", p -> multiblock.isKindSelector() && state.repairStructure(p));
        interaction(manager, "dismantle", p -> multiblock.isKindSelector() && state.startDismantle(p));
        interaction(
            manager,
            "highlight_damage",
            p -> multiblock.isKindSelector() && CriticalDamageHighlights.request(p, multiblock));
        interaction(
            manager,
            "ui.sun.production_pause",
            p -> !multiblock.isKindSelector() && state.selectStellarProductionPaused(p));
        interaction(manager, "ui.sun.extinguish", p -> !multiblock.isKindSelector() && state.shutdownStellar(p));
        settings = new Settings();
        manager.syncValue("critical.settings", settings);
        return manager.isClient() ? buildClientPanel() : ModularPanel.defaultPanel(PANEL);
    }

    @SideOnly(Side.CLIENT)
    private ModularPanel buildClientPanel() {
        return new CriticalTerminalPanel(this);
    }

    private boolean togglePower(EntityPlayer player) {
        if (multiblock.isKindSelector()) return state.setEnabled(player, !state.isConstructionEnabled());
        return state.setProductionEnabled(player, !state.isProductionEnabled());
    }

    private boolean cycleKind(EntityPlayer player) {
        if (!multiblock.isKindSelector() || state.getState() != 0) return false;
        CriticalConfiguration cfg = state.getConfiguration();
        return state.configure(player, cfg.tier, cfg.kind.nextReleased(), cfg.parallel, cfg.speed, cfg.economy);
    }

    @Override
    public CriticalBusinessSnapshot sample() {
        return business.getValue();
    }

    @Override
    public boolean loom() {
        return loom;
    }

    @Override
    public boolean permitted() {
        return permitted.getValue();
    }

    @Override
    public void press(String name) {
        commands.get(name)
            .onMousePressed(0);
    }

    @Override
    public Presets presets() {
        return settings.presets;
    }

    @Override
    public void save(int slot, long revision, Recipe recipe) {
        settings.sendBlend(slot, revision, recipe);
    }

    @Override
    public void configure(CriticalMachineKind kind, int value) {
        settings.sendValue(kind, value);
    }

    private InteractionSyncHandler interaction(PanelSyncManager manager, String name, Predicate<EntityPlayer> command) {
        if (guard == null) guard = new Guard(manager);
        InteractionSyncHandler handler = new InteractionSyncHandler()
            .setOnMousePressed(data -> { if (data.mouseButton == 0) guard.submit(name, command); });
        manager.syncValue("critical.action." + name, handler);
        commands.put(name, handler);
        return handler;
    }

    /** A retained MUI2 manager may be reopened. A queued edit belongs to one opening and connection only. */
    private final class Guard {

        private final PanelSyncManager manager;
        private final EntityPlayer player = viewer;
        private final NetHandlerPlayServer connection = ServerPacketAuthority.connection(player);
        private final AtomicLong generation = new AtomicLong();
        private Predicate<EntityPlayer> pending;

        Guard(PanelSyncManager manager) {
            this.manager = manager;
            manager.addOpenListener(ignored -> generation.incrementAndGet());
        }

        synchronized void submit(String name, Predicate<EntityPlayer> action) {
            if (manager.isClient()) return;
            ModularContainer container = manager.getContainer();
            long open = generation.get();
            if (!manager.getModularSyncManager()
                .isOpen() || container == null || player == null || player.openContainer != container) return;
            if (pending != null) {
                if (action instanceof SolarSteps next && pending instanceof SolarSteps queued && queued.open == open)
                    queued.steps = (queued.steps + next.steps) % 8;
                return;
            }
            pending = action;
            Mui2ServerActions.enqueue(() -> {
                // Freeze any combined notches before reading them on the server thread.
                synchronized (this) {
                    pending = null;
                }
                if (!ServerPacketAuthority.isCurrentPlayer(player, connection) || open != generation.get()
                    || !manager.getModularSyncManager()
                        .isOpen()
                    || manager.getPlayer() != player
                    || manager.getContainer() != container
                    || player.openContainer != container
                    || !container.canInteractWith(player)
                    || multiblock != null && multiblock.getCriticalState() != state) return;
                if (!state.canUse(player)) {
                    player.addChatMessage(new ChatComponentTranslation("gtsr.critical.action.permission"));
                } else if (!action.test(player)) {
                    player.addChatMessage(
                        new ChatComponentTranslation(
                            "gtsr.critical.action.rejected",
                            new ChatComponentTranslation("gtsr.critical." + name),
                            new ChatComponentTranslation("gtsr.critical." + state.getDisplayStatusKey())));
                }
            });
        }
    }

    /** Fold wheel notches admitted in a single tick. Apply relative to the server's latest route. */
    private final class SolarSteps implements Predicate<EntityPlayer> {

        private final long open;
        private int steps;

        SolarSteps(long open, int step) {
            this.open = open;
            steps = step;
        }

        @Override
        public boolean test(EntityPlayer player) {
            return state.setSolarProduct(player, Math.floorMod(state.getSolarProduct() + steps, 8));
        }
    }

    /**
     * Only bounded fluid names, amounts and a revision cross C2S. Scores, prices and the catalog stay authoritative.
     */
    private final class Settings extends SyncHandler<Settings> {

        private static final int SOLAR = 1, SUN = 2, MIX = 3;
        private long sent = Long.MIN_VALUE;
        private volatile Presets presets;

        Settings() {
            allowC2S();
        }

        void sendBlend(int slot, long revision, Recipe recipe) {
            sync(MIX, packet -> {
                packet.writeByte(slot);
                packet.writeLong(revision);
                writeRecipe(packet, recipe);
            });
        }

        void sendValue(CriticalMachineKind kind, int value) {
            if (kind == CriticalMachineKind.SOLAR || kind == CriticalMachineKind.SUN)
                sync(kind == CriticalMachineKind.SOLAR ? SOLAR : SUN, packet -> packet.writeInt(value));
        }

        @Override
        public void detectAndSendChanges(boolean init) {
            if (state == null || loom || state.getMachineKind() != CriticalMachineKind.BATTERY) return;
            long revision = CriticalChemicalBlends.revision(state);
            if (!init && sent == revision) return;
            sent = revision;
            syncToClient(MIX, packet -> {
                packet.writeLong(revision);
                packet.writeByte(CriticalChemicalBlends.active(state));
                for (int i = 0; i < CriticalChemicalBlends.SLOTS; i++) {
                    Recipe recipe = CriticalChemicalBlends.preset(state, i);
                    packet.writeBoolean(recipe != null);
                    if (recipe != null) writeRecipe(packet, recipe);
                }
            });
        }

        @Override
        public void readOnClient(int id, PacketBuffer packet) throws IOException {
            if (id != MIX) return;
            long revision = packet.readLong();
            int active = packet.readUnsignedByte();
            Recipe[] recipes = new Recipe[CriticalChemicalBlends.SLOTS];
            if (active >= recipes.length) return;
            for (int i = 0; i < recipes.length; i++) if (packet.readBoolean()) recipes[i] = readRecipe(packet);
            if (!packet.isReadable()) presets = new Presets(revision, active, recipes);
        }

        @Override
        public void readOnServer(int id, PacketBuffer packet) {
            if (loom) return;
            if (id == MIX && packet.readableBytes() >= 10 && packet.readableBytes() <= 10000) {
                int slot = packet.readUnsignedByte();
                if (slot >= CriticalChemicalBlends.SLOTS) return;
                long revision = packet.readLong();
                Recipe recipe;
                try {
                    recipe = readRecipe(packet);
                } catch (IOException | RuntimeException malformed) {
                    return;
                }
                if (packet.isReadable()) return;
                guard.submit("deck.apply", p -> state.saveChemicalPreset(p, slot, revision, recipe));
            } else if ((id == SOLAR || id == SUN) && packet.readableBytes() == 4) {
                int value = packet.readInt();
                if (id == SUN) guard.submit("deck.apply", p -> state.setStellarParallelLimit(p, value));
                else if (value == 1 || value == -1)
                    guard.submit("deck.apply", new SolarSteps(guard.generation.get(), value));
            }
        }
    }

    static void writeRecipe(PacketBuffer packet, Recipe recipe) throws IOException {
        packet.writeByte(recipe.fuels.length);
        for (int i = 0; i < recipe.fuels.length; i++) {
            packet.writeStringToBuffer(recipe.fuels[i]);
            packet.writeByte(recipe.parts[i]);
        }
        packet.writeStringToBuffer(recipe.oxidizer);
        packet.writeByte(recipe.oxy);
        packet.writeByte(recipe.pro);
        packet.writeStringToBuffer(recipe.special);
        packet.writeByte(recipe.dose);
    }

    static Recipe readRecipe(PacketBuffer packet) throws IOException {
        int count = packet.readUnsignedByte();
        if (count < 2 || count > 7) throw new IOException("Invalid fuel count");
        String[] fuels = new String[count];
        int[] parts = new int[count];
        for (int i = 0; i < count; i++) {
            fuels[i] = packet.readStringFromBuffer(256);
            parts[i] = packet.readUnsignedByte();
        }
        Recipe recipe = new Recipe(
            fuels,
            parts,
            packet.readStringFromBuffer(256),
            packet.readUnsignedByte(),
            packet.readUnsignedByte(),
            packet.readStringFromBuffer(256),
            packet.readUnsignedByte());
        if (!recipe.valid()) throw new IOException("Invalid chemical blend");
        return recipe;
    }
}
