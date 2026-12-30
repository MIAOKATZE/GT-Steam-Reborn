// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.sync.GenericSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.github.bsideup.jabel.Desugar;
import com.miaokatze.gtsr.common.machine.MTEDecayWarehouse;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One read-only S2C sample per warehouse step. Searching and paging stay on the client. */
final class DecayWarehouseTerminal {

    private DecayWarehouseTerminal() {}

    static ModularPanel build(MTEDecayWarehouse machine, PanelSyncManager manager) {
        GenericSyncValue<Snapshot, ?> reading = GenericSyncValue.builder(Snapshot.class)
            .getter(manager.isClient() ? () -> Snapshot.EMPTY : new Sampler(machine))
            .serializer((buffer, sample) -> sample.write(buffer))
            .deserializer(Snapshot::read)
            .equals(Snapshot::equals)
            .copyImmutable()
            .build();
        manager.syncValue("decay.reading", reading);
        ModularPanel panel = ModularPanel.defaultPanel("decay_terminal", 312, 214);
        if (manager.isClient()) mount(panel, reading);
        return panel;
    }

    @SideOnly(Side.CLIENT)
    private static void mount(ModularPanel panel, GenericSyncValue<Snapshot, ?> reading) {
        DecayWarehousePanel.mount(panel, reading);
    }

    // IDs are FML's synchronized session IDs, never persisted. No NBT or language-specific text on the wire.
    @Desugar
    record Material(boolean fluid, int id, int meta) {

        static Material of(ItemStack item, FluidStack fluid) {
            return fluid != null ? new Material(true, fluid.getFluidID(), 0)
                : new Material(false, Item.getIdFromItem(item.getItem()), item.getItemDamage());
        }

        void write(PacketBuffer buffer) {
            buffer.writeBoolean(fluid);
            buffer.writeInt(id);
            if (!fluid) buffer.writeInt(meta);
        }

        static Material read(PacketBuffer buffer) {
            boolean fluid = buffer.readBoolean();
            return new Material(fluid, buffer.readInt(), fluid ? 0 : buffer.readInt());
        }
    }

    @Desugar
    record Stock(Material parent, Material product, long amount, long output, double halfLife, int speed, int progress,
        boolean blocked) {

        long ready() {
            return parent.fluid() ? amount / 1000 : amount;
        }

        long units() {
            return ready() + (parent.fluid() && amount % 1000 != 0 ? 1 : 0);
        }
    }

    @Desugar
    record Snapshot(String status, long ordinary, long critical, boolean criticalActive, int ticksLeft,
        List<Stock> rows) {

        static final Snapshot EMPTY = new Snapshot("empty", 0, 0, false, 0, Collections.emptyList());
        // 512 x 48 bytes worst case, above the full decay catalogue but within a single payload.
        static final int MAX_ROWS = 512;

        void write(PacketBuffer buffer) throws IOException {
            if (rows.size() > MAX_ROWS) throw new IOException("Too many decay rows");
            buffer.writeStringToBuffer(status);
            buffer.writeLong(ordinary);
            buffer.writeLong(critical);
            buffer.writeBoolean(criticalActive);
            buffer.writeInt(ticksLeft);
            buffer.writeVarIntToBuffer(rows.size());
            for (Stock row : rows) {
                row.parent()
                    .write(buffer);
                row.product()
                    .write(buffer);
                buffer.writeLong(row.amount());
                buffer.writeLong(row.output());
                buffer.writeDouble(row.halfLife());
                buffer.writeInt(row.speed());
                buffer.writeByte(row.progress());
                buffer.writeBoolean(row.blocked());
            }
        }

        static Snapshot read(PacketBuffer buffer) throws IOException {
            String status = buffer.readStringFromBuffer(32);
            long ordinary = buffer.readLong(), critical = buffer.readLong();
            boolean active = buffer.readBoolean();
            int ticks = buffer.readInt();
            int count = buffer.readVarIntFromBuffer();
            if (count < 0 || count > MAX_ROWS) throw new IOException("Invalid decay row count");
            List<Stock> rows = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                rows.add(
                    new Stock(
                        Material.read(buffer),
                        Material.read(buffer),
                        buffer.readLong(),
                        buffer.readLong(),
                        buffer.readDouble(),
                        buffer.readInt(),
                        buffer.readUnsignedByte(),
                        buffer.readBoolean()));
            }
            return new Snapshot(status, ordinary, critical, active, ticks, Collections.unmodifiableList(rows));
        }
    }

    private static final class Sampler implements Supplier<Snapshot> {

        private final MTEDecayWarehouse machine;
        private long previous;
        private Snapshot last;

        Sampler(MTEDecayWarehouse machine) {
            this.machine = machine;
        }

        @Override
        public Snapshot get() {
            long now = machine.getBaseMetaTileEntity()
                .getWorld()
                .getTotalWorldTime();
            if (last != null && now >= previous && now - previous < 20) return last;
            previous = now;
            List<Stock> rows = new ArrayList<>();
            for (var row : machine.rows()) {
                if (row.stock() == 0 && row.output() == 0) continue;
                rows.add(
                    new Stock(
                        Material.of(row.item(), row.fluid()),
                        Material.of(row.productItem(), row.productFluid()),
                        row.stock(),
                        row.output(),
                        row.halfLife(),
                        row.speed(),
                        (int) (row.progress() * 100),
                        row.blocked()));
            }
            last = new Snapshot(
                machine.status(),
                machine.fuel(false),
                machine.fuel(true),
                machine.critical(),
                machine.remainingTicks(),
                Collections.unmodifiableList(rows));
            return last;
        }
    }
}
