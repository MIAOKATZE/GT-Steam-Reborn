// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.terminal;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.common.util.FakePlayer;

import com.cleanroommc.modularui.api.UIFactory;
import com.cleanroommc.modularui.factory.GuiData;
import com.cleanroommc.modularui.factory.GuiManager;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.SyncHandler;
import com.miaokatze.gtsr.common.gui.mui2.BoundedTerminalScreen;
import com.miaokatze.gtsr.common.gui.mui2.Mui2ServerActions;
import com.miaokatze.gtsr.common.gui.mui2.ResponsiveTerminalPanel;
import com.miaokatze.gtsr.common.network.ServerPacketAuthority;
import com.miaokatze.miaoui.skin.BuiltinSkins;
import com.miaokatze.miaoui.skin.UiSkin;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Item right-click list. Index requests refer only to this server-created list, never client NBT or coordinates. */
public final class MachineHistoryFactory implements UIFactory<MachineHistoryFactory.Data> {

    private static final MachineHistoryFactory INSTANCE = new MachineHistoryFactory();
    private static boolean registered;

    private MachineHistoryFactory() {}

    public static void register() {
        if (registered) return;
        registered = true;
        GuiManager.registerFactory(INSTANCE);
        RemoteTerminalFactory.register();
        Mui2ServerActions.register();
    }

    public static void open(EntityPlayer player) {
        open(player, data -> GuiManager.open(INSTANCE, data, (EntityPlayerMP) player));
    }

    static void open(EntityPlayer player, Consumer<Data> opener) {
        if (player instanceof EntityPlayerMP server && !(player instanceof FakePlayer)
            && MachineTerminalHistory.held(player)) {
            MachineTerminalHistory.terminalId(server);
            ItemStack requestedTerminal = server.getHeldItem()
                .copy();
            int requestedSlot = server.inventory.currentItem;
            Object previousContainer = server.openContainer;
            NetHandlerPlayServer connection = server.playerNetServerHandler;
            // C08 copies the held stack after onItemRightClick and still queries the old inventory slots.
            // Bind the session only after that packet has finished; later stack replacements still revoke it.
            Mui2ServerActions.enqueue(() -> {
                if (!ServerPacketAuthority.isCurrentPlayer(server, connection)
                    || server.openContainer != previousContainer
                    || server.inventory.currentItem != requestedSlot
                    || !MachineTerminalHistory.held(server)
                    || !ItemStack.areItemStacksEqual(requestedTerminal, server.getHeldItem())) return;
                opener.accept(new Data(server, MachineTerminalHistory.read(server), true));
            });
        }
    }

    @Override
    public String getFactoryName() {
        return "gtsr:machine_terminal_history";
    }

    @Override
    public boolean canInteractWith(EntityPlayer player, Data data) {
        return data.valid(player);
    }

    @Override
    public ModularPanel createPanel(Data data, PanelSyncManager manager, UISettings settings) {
        if (!data.valid(data.getPlayer())) {
            settings.canInteractWith(player -> false);
            return ModularPanel.defaultPanel("machine_history_denied");
        }
        settings.canInteractWith(player -> data.valid(player));
        Session session = new Session(data);
        manager.syncValue("machine_history", session);
        return manager.isClient() ? createClientPanel(session) : ModularPanel.defaultPanel("machine_terminal_history");
    }

    @SideOnly(Side.CLIENT)
    private static ModularPanel createClientPanel(Session session) {
        return new HistoryPanel(session);
    }

    @SideOnly(Side.CLIENT)
    private static final class HistoryPanel extends ResponsiveTerminalPanel implements HistoryLayout.Session {

        private final Session session;
        private HistoryLayout history;
        private String[] displayedStatuses;

        HistoryPanel(Session session) {
            super("machine_terminal_history", 400, 240, BuiltinSkins.INDUSTRIAL);
            this.session = session;
            onUpdateListener(panel -> { if (displayedStatuses != session.statuses) history.refresh(); });
        }

        @Override
        protected void layout(UiSkin.Context skin, int width, int height) {
            int page = history == null ? 1 : history.page();
            removeAll();
            var colors = skin.skin()
                .palette();
            history = new HistoryLayout(
                this,
                skin,
                this,
                width,
                colors.textBody(),
                colors.textMuted(),
                colors.textTitle());
            history.restorePage(page);
        }

        @Override
        public List<HistoryLayout.Entry> visibleEntries() {
            String[] statuses = session.statuses;
            java.util.ArrayList<HistoryLayout.Entry> entries = new java.util.ArrayList<>(statuses.length);
            for (int index = 0; index < statuses.length; index++) {
                if ("deleted".equals(statuses[index])) continue;
                MachineTerminalHistory.Entry entry = session.data.entries.get(index);
                String position = entry.dimension + " | " + entry.x + ", " + entry.y + ", " + entry.z;
                entries.add(new HistoryLayout.Entry(index, entry.name, position, statuses[index]));
            }
            displayedStatuses = statuses;
            return entries;
        }

        @Override
        public String receipt() {
            return session.receipt;
        }

        @Override
        public void open(int index) {
            session.request(0, index);
        }

        @Override
        public void removeEntry(int index) {
            session.request(1, index);
        }
    }

    @SideOnly(Side.CLIENT)
    @Override
    public ModularScreen createScreen(Data data, ModularPanel panel) {
        return new BoundedTerminalScreen("gtsr", panel, 400, 240);
    }

    @Override
    public void writeGuiData(Data data, PacketBuffer buffer) {
        buffer.writeByte(data.entries.size());
        for (MachineTerminalHistory.Entry entry : data.entries) {
            buffer.writeInt(entry.dimension);
            buffer.writeInt(entry.x);
            buffer.writeInt(entry.y);
            buffer.writeInt(entry.z);
            ByteBufUtils.writeUTF8String(buffer, entry.name);
        }
    }

    @Override
    public Data readGuiData(EntityPlayer player, PacketBuffer buffer) {
        if (buffer.readableBytes() > 16384) throw new IllegalArgumentException("Oversized terminal descriptor");
        int count = buffer.readUnsignedByte();
        if (count > MachineTerminalHistory.LIMIT) throw new IllegalArgumentException("Too many terminal entries");
        java.util.ArrayList<MachineTerminalHistory.Entry> entries = new java.util.ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int dimension = buffer.readInt(), x = buffer.readInt(), y = buffer.readInt(), z = buffer.readInt();
            String name = ByteBufUtils.readUTF8String(buffer);
            if (name.length() > 96) throw new IllegalArgumentException("Terminal name too long");
            entries.add(new MachineTerminalHistory.Entry(dimension, x, y, z, 0, null, "", "", name));
        }
        if (buffer.isReadable()) throw new IllegalArgumentException("Trailing terminal descriptor");
        return new Data(player, entries, false);
    }

    public static final class Data extends GuiData {

        final List<MachineTerminalHistory.Entry> entries;
        private final ItemStack terminal;
        private final String terminalId;
        private final int slot;
        private final boolean issued;
        private final NetHandlerPlayServer connection;

        Data(EntityPlayer player, List<MachineTerminalHistory.Entry> entries, boolean issued) {
            super(player);
            this.entries = Collections.unmodifiableList(new java.util.ArrayList<>(entries));
            terminal = player.getHeldItem();
            slot = player.inventory.currentItem;
            this.issued = issued;
            this.connection = ServerPacketAuthority.connection(player);
            terminalId = issued ? MachineTerminalHistory.terminalId(player) : "";
        }

        boolean valid(EntityPlayer player) {
            return player == getPlayer() && !player.isDead
                && !(player instanceof FakePlayer)
                && (player.worldObj.isRemote || issued && ServerPacketAuthority.isCurrentPlayer(player, connection)
                    && MachineTerminalHistory.held(player)
                    && player.inventory.currentItem == slot
                    && player.getHeldItem() == terminal
                    && terminalId.equals(MachineTerminalHistory.terminalId(player)));
        }
    }

    private static final class Session extends SyncHandler<Session> {

        final Data data;
        final AtomicBoolean pending = new AtomicBoolean();
        volatile String[] statuses;
        volatile String receipt = "ready";
        final boolean[] deleted;
        long lastPoll = Long.MIN_VALUE, lastAction = Long.MIN_VALUE;

        Session(Data data) {
            this.data = data;
            statuses = new String[data.entries.size()];
            Arrays.fill(statuses, "offline");
            deleted = new boolean[data.entries.size()];
            allowC2S();
        }

        boolean active() {
            return isValid() && !getSyncManager().isClient()
                && data.valid(data.getPlayer())
                && data.getPlayer().openContainer == getSyncManager().getContainer();
        }

        void request(int action, int index) {
            if (index < 0 || index >= data.entries.size()) return;
            syncToServer(1, buffer -> {
                buffer.writeByte(action);
                buffer.writeByte(index);
            });
        }

        @Override
        public void detectAndSendChanges(boolean init) {
            long now = TerminalServerSessions.currentServerTick();
            if (!active() || !init && lastPoll != Long.MIN_VALUE && now - lastPoll < 20) return;
            lastPoll = now;
            String[] next = new String[data.entries.size()];
            for (int i = 0; i < next.length; i++)
                next[i] = deleted[i] ? "deleted" : MachineTerminalHistory.status(data.getPlayer(), data.entries.get(i));
            if (!init && Arrays.equals(statuses, next)) return;
            statuses = next;
            syncToClient(0, buffer -> {
                buffer.writeByte(next.length);
                for (String value : next) ByteBufUtils.writeUTF8String(buffer, value);
            });
        }

        @Override
        public void readOnServer(int id, PacketBuffer buffer) throws IOException {
            if (id != 1 || buffer.readableBytes() != 2) return;
            int action = buffer.readUnsignedByte(), index = buffer.readUnsignedByte();
            if (action > 1 || index >= data.entries.size() || !pending.compareAndSet(false, true)) return;
            Mui2ServerActions.enqueue(() -> {
                try {
                    long now = TerminalServerSessions.currentServerTick();
                    if (!active() || deleted[index] || lastAction != Long.MIN_VALUE && now - lastAction < 5) return;
                    lastAction = now;
                    MachineTerminalHistory.Entry entry = data.entries.get(index);
                    if (action == 1) {
                        MachineTerminalHistory.delete(data.getPlayer(), entry);
                        deleted[index] = true;
                        lastPoll = Long.MIN_VALUE;
                    } else if (!RemoteTerminalFactory.open((EntityPlayerMP) data.getPlayer(), entry)) {
                        syncToClient(2, out -> ByteBufUtils.writeUTF8String(out, "unavailable"));
                        lastPoll = Long.MIN_VALUE;
                    }
                } finally {
                    pending.set(false);
                }
            });
        }

        @Override
        public void readOnClient(int id, PacketBuffer buffer) throws IOException {
            if (buffer.readableBytes() > 1024) return;
            if (id == 0) {
                int size = buffer.readUnsignedByte();
                if (size != data.entries.size()) return;
                String[] next = new String[size];
                for (int i = 0; i < size; i++) {
                    next[i] = ByteBufUtils.readUTF8String(buffer);
                    if (!Arrays.asList("ready", "offline", "replaced", "unsupported", "denied", "unbound", "deleted")
                        .contains(next[i])) return;
                }
                if (!buffer.isReadable()) statuses = next;
            } else if (id == 2) {
                String next = ByteBufUtils.readUTF8String(buffer);
                if (!buffer.isReadable() && "unavailable".equals(next)) receipt = next;
            }
        }
    }
}
