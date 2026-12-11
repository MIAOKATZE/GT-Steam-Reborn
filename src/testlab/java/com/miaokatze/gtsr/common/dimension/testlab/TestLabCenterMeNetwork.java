// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import appeng.api.AEApi;
import appeng.api.config.Actionable;
import appeng.api.definitions.ITileDefinition;
import appeng.api.exceptions.ExistingConnectionException;
import appeng.api.networking.IGridConnection;
import appeng.api.networking.energy.IAEPowerStorage;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.MachineSource;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.StorageChannel;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.me.GridAccessException;
import appeng.me.helpers.AENetworkProxy;
import appeng.me.helpers.IGridProxyable;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;

/** Real native AE grids and finite, NBT-backed cells. The probe only supplies and collects through native monitors. */
final class TestLabCenterMeNetwork {

    private final Grid input, output;
    private final List<IGridConnection> connections = new ArrayList<>();
    private final boolean finiteInputPower;
    private boolean connected;
    private boolean disposed;
    private long connectedAt;

    TestLabCenterMeNetwork(WorldServer world, int x, int y, int z, int outputItems, int outputFluids) {
        this(world, x, y, z, outputItems, outputFluids, false);
    }

    TestLabCenterMeNetwork(WorldServer world, int x, int y, int z, int outputItems, int outputFluids,
        boolean finiteInputPower) {
        this(world, x, y, z, outputItems, outputFluids, finiteInputPower, finiteInputPower);
    }

    static TestLabCenterMeNetwork restartInput(WorldServer world, int x, int y, int z) {
        return new TestLabCenterMeNetwork(world, x, y, z, 0, 0, false, true);
    }

    private TestLabCenterMeNetwork(WorldServer world, int x, int y, int z, int outputItems, int outputFluids,
        boolean finiteInputPower, boolean oneKilobyteInput) {
        this.finiteInputPower = finiteInputPower;
        input = new Grid(
            world,
            x,
            y,
            z,
            oneKilobyteInput ? 1 : 5,
            oneKilobyteInput ? 0 : 3,
            false,
            finiteInputPower,
            oneKilobyteInput);
        output = new Grid(
            world,
            x + 16,
            y,
            z,
            Math.max(1, (outputItems + 64 + 62) / 63),
            Math.max(1, (outputFluids + 62) / 63),
            true,
            false,
            false);
    }

    void input(IGridProxyable host) {
        input.proxies.add(host.getProxy());
    }

    void output(IGridProxyable host) {
        output.proxies.add(host.getProxy());
    }

    boolean ready() {
        require(!disposed, "Disposed owned ME fixture must not be reconnected");
        if (!connected) {
            connect(input);
            connect(output);
            connectedAt = input.controller.getWorldObj()
                .getTotalWorldTime();
            connected = true;
        }
        if (finiteInputPower) {
            long age = input.controller.getWorldObj()
                .getTotalWorldTime() - connectedAt;
            if (age <= 1) return false;
            IAEPowerStorage buffer = (IAEPowerStorage) input.controller;
            if (age == 2) buffer.injectAEPower(6000, Actionable.MODULATE);
            if (age > 120 && (!input.ready() || !output.ready())) {
                throw new IllegalStateException(
                    "Finite ME fixture unavailable: buffer=" + buffer.getAECurrentPower()
                        + ", networkPowered="
                        + input.proxy.isPowered()
                        + ", input="
                        + input.ready()
                        + ", output="
                        + output.ready());
            }
        }
        if (!input.ready() || !output.ready()) return false;
        require(
            input.proxy.getNode()
                .getGrid()
                != output.proxy.getNode()
                    .getGrid(),
            "Input and output ME grids must remain separate for independent native receipts");
        return true;
    }

    private void connect(Grid grid) {
        try {
            grid.proxy.onReady();
            for (AENetworkProxy proxy : grid.proxies) {
                proxy.onReady();
                try {
                    connections.add(
                        AEApi.instance()
                            .createGridConnection(grid.proxy.getNode(), proxy.getNode()));
                } catch (ExistingConnectionException alreadyAdjacent) {
                    // Native world adjacency may already have connected the controller and its drive.
                }
            }
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot connect native center ME fixture grid", failure);
        }
    }

    long supplyItem(ItemStack item, long target) {
        IMEMonitor<IAEItemStack> inventory = input.items();
        IAEItemStack request = AEItemStack.create(item);
        IAEItemStack existing = inventory.getStorageList()
            .findPrecise(request);
        long have = existing == null ? 0 : existing.getStackSize();
        require(have <= target, "ME input exceeds the owned batch supply");
        long supplied = target - have;
        if (supplied > 0) require(
            inventory.injectItems(
                request.setStackSize(supplied),
                Actionable.MODULATE,
                new MachineSource((IActionHost) input.controller)) == null,
            "Finite item cells rejected native probe supply");
        return supplied;
    }

    long supplyFluid(Fluid fluid, long target) {
        IMEMonitor<IAEFluidStack> inventory = input.fluids();
        IAEFluidStack request = AEFluidStack.create(new FluidStack(fluid, 1));
        IAEFluidStack existing = inventory.getStorageList()
            .findPrecise(request);
        long have = existing == null ? 0 : existing.getStackSize();
        require(have <= target, "ME ingredient inventory exceeds its owned fixture target");
        long supplied = target - have;
        if (supplied > 0) require(
            inventory.injectItems(
                request.setStackSize(supplied),
                Actionable.MODULATE,
                new MachineSource((IActionHost) input.controller)) == null,
            "Finite fluid cells rejected native probe supply");
        return supplied;
    }

    Map<String, Long> inputItems() {
        return items(input.items());
    }

    Map<String, Long> inputFluids() {
        return fluids(input.fluids());
    }

    NBTTagCompound inputCellWitness() {
        TileEntity drive = input.drives.get(0);
        ItemStack cell = ((IInventory) drive).getStackInSlot(0);
        NBTTagCompound witness = new NBTTagCompound();
        witness.setInteger("x", drive.xCoord);
        witness.setInteger("y", drive.yCoord);
        witness.setInteger("z", drive.zCoord);
        witness.setTag("cell", cell.writeToNBT(new NBTTagCompound()));
        return witness;
    }

    Map<String, Long> outputItems() {
        return items(output.items());
    }

    Map<String, Long> outputFluids() {
        return fluids(output.fluids());
    }

    /** Fill actual finite output disks, retaining rejected amounts as the native capacity witness. */
    Map<String, Long> blockOutput(ItemStack item, Fluid fluid) {
        // Universe cells are finite but each holds nearly Long.MAX_VALUE / 2 items. The two native
        // output disks therefore need the complete long offer, with the rejected remainder as proof.
        long offered = Long.MAX_VALUE;
        IAEItemStack rejectedItem = output.items()
            .injectItems(
                AEItemStack.create(item)
                    .setStackSize(offered),
                Actionable.MODULATE,
                new MachineSource((IActionHost) output.controller));
        IAEFluidStack rejectedFluid = output.fluids()
            .injectItems(
                AEFluidStack.create(new FluidStack(fluid, 1))
                    .setStackSize(offered),
                Actionable.MODULATE,
                new MachineSource((IActionHost) output.controller));
        require(
            rejectedItem != null && rejectedItem.getStackSize() > 0
                && rejectedFluid != null
                && rejectedFluid.getStackSize() > 0,
            "Output cells must reject a finite excess");
        long acceptedItems = offered - rejectedItem.getStackSize();
        long acceptedFluids = offered - rejectedFluid.getStackSize();
        require(acceptedItems > 0 && acceptedFluids > 0, "Finite native output disks accepted no fixture blockers");
        require(
            outputItems().getOrDefault(TestLabCenterSaturation.key(item), 0L) == acceptedItems
                && outputFluids().getOrDefault(fluid.getName(), 0L) == acceptedFluids,
            "Native monitor quantities differ from accepted blocker supply");
        Map<String, Long> accepted = new LinkedHashMap<>();
        accepted.put("offeredItems", offered);
        accepted.put("offeredFluids", offered);
        accepted.put("rejectedItems", rejectedItem.getStackSize());
        accepted.put("rejectedFluids", rejectedFluid.getStackSize());
        accepted.put("items", acceptedItems);
        accepted.put("fluids", acceptedFluids);
        verifyOutputCells();
        return accepted;
    }

    /** Remove fixture blockers through real monitors; pending provider caches flush on subsequent natural ticks. */
    void collectOutputStock() {
        collect(outputItems(), outputFluids());
    }

    NBTTagCompound locationWitness() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("input", input.locationWitness());
        tag.setTag("output", output.locationWitness());
        return tag;
    }

    static TestLabCenterMeNetwork restore(WorldServer world, NBTTagCompound tag) {
        return new TestLabCenterMeNetwork(
            new Grid(world, tag.getCompoundTag("input")),
            new Grid(world, tag.getCompoundTag("output")));
    }

    private TestLabCenterMeNetwork(Grid input, Grid output) {
        this.input = input;
        this.output = output;
        finiteInputPower = false;
    }

    Map<String, Long> removeUnusedInput() {
        Map<String, Long> stock = inputItems();
        extractItems(input, stock);
        return stock;
    }

    void collect(Map<String, Long> items, Map<String, Long> fluids) {
        extractItems(output, items);
        List<IAEFluidStack> sources = new ArrayList<>();
        for (IAEFluidStack stored : output.fluids()
            .getStorageList()) sources.add(stored.copy());
        for (IAEFluidStack stored : sources) {
            Long amount = fluids.get(
                stored.getFluid()
                    .getName());
            if (amount == null || amount == 0) continue;
            IAEFluidStack taken = output.fluids()
                .extractItems(
                    stored.copy()
                        .setStackSize(amount),
                    Actionable.MODULATE,
                    new MachineSource((IActionHost) output.controller));
            require(taken != null && taken.getStackSize() == amount, "Native ME output fluid collection was partial");
        }
    }

    private static void extractItems(Grid grid, Map<String, Long> wanted) {
        // Copy monitor entries before native extraction may invalidate the monitor's cached iterator.
        List<IAEItemStack> sources = new ArrayList<>();
        for (IAEItemStack stored : grid.items()
            .getStorageList()) sources.add(stored.copy());
        for (IAEItemStack stored : sources) {
            Long amount = wanted.get(TestLabCenterSaturation.key(stored.getItemStack()));
            if (amount == null || amount == 0) continue;
            IAEItemStack taken = grid.items()
                .extractItems(
                    stored.setStackSize(amount),
                    Actionable.MODULATE,
                    new MachineSource((IActionHost) grid.controller));
            require(taken != null && taken.getStackSize() == amount, "Native ME item collection was partial");
        }
    }

    void verifyInputCells() {
        input.verifyCells();
    }

    void verifyOutputCells() {
        output.verifyCells();
    }

    Map<String, Object> receipt() {
        input.verifyCells();
        output.verifyCells();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("input", input.receipt());
        result.put("output", output.receipt());
        result.put("connectionMode", "native AEApi.createGridConnection; owned probe edges destroyed during stop");
        result.put("power", "native self-powered ME controllers; GTSR EU and steam remain separately paid");
        result.put(
            "resources",
            "finite native item Universe and AE2FC Singularity/Artificial Universe cells; no creative/void/infinity resource cell");
        return result;
    }

    void stop() {
        for (IGridConnection connection : connections) connection.destroy();
        connections.clear();
    }

    /**
     * Permanent retirement before removing fixture blocks. GT's reset can detach an MTE's base tile before AE's
     * world-unload callback reaches its GridNode; native proxy invalidation must run while every host is still valid.
     * Ordinary stop deliberately keeps its established edge-only behavior for saturation and prepared saves.
     */
    void dispose() {
        if (disposed) return;
        stop();
        java.util.Set<AENetworkProxy> retired = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        // Include registered GT port proxies and owned native drive proxies before retiring the two controllers.
        for (AENetworkProxy proxy : input.proxies) if (retired.add(proxy)) proxy.invalidate();
        for (AENetworkProxy proxy : output.proxies) if (retired.add(proxy)) proxy.invalidate();
        if (retired.add(input.proxy)) input.proxy.invalidate();
        if (retired.add(output.proxy)) output.proxy.invalidate();
        disposed = true;
    }

    private static Map<String, Long> items(IMEMonitor<IAEItemStack> inventory) {
        Map<String, Long> result = new LinkedHashMap<>();
        for (IAEItemStack stored : inventory.getStorageList()) if (stored.getStackSize() > 0)
            result.merge(TestLabCenterSaturation.key(stored.getItemStack()), stored.getStackSize(), Long::sum);
        return result;
    }

    private static Map<String, Long> fluids(IMEMonitor<IAEFluidStack> inventory) {
        Map<String, Long> result = new LinkedHashMap<>();
        for (IAEFluidStack stored : inventory.getStorageList()) if (stored.getStackSize() > 0) result.merge(
            stored.getFluid()
                .getName(),
            stored.getStackSize(),
            Long::sum);
        return result;
    }

    static ItemStack fluidCell(boolean multiType) {
        try {
            Object item = Class.forName("com.glodblock.github.loader.ItemAndBlockHolder")
                .getField(multiType ? "ARTIFICIAL_UNIVERSE_CELL" : "SINGULARITY_CELL")
                .get(null);
            return (ItemStack) item.getClass()
                .getMethod("stack")
                .invoke(item);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(
                "AE2FC finite fluid storage cells are required for center saturation",
                failure);
        }
    }

    private static final class Grid {

        final TileEntity controller;
        final AENetworkProxy proxy;
        final List<TileEntity> drives = new ArrayList<>();
        final List<AENetworkProxy> proxies = new ArrayList<>();

        Grid(WorldServer world, NBTTagCompound tag) {
            controller = world.getTileEntity(tag.getInteger("x"), tag.getInteger("y"), tag.getInteger("z"));
            require(controller instanceof IGridProxyable, "Saved native AE controller is missing");
            proxy = ((IGridProxyable) controller).getProxy();
            net.minecraft.nbt.NBTTagList locations = tag.getTagList("drives", 10);
            for (int i = 0; i < locations.tagCount(); i++) {
                NBTTagCompound p = locations.getCompoundTagAt(i);
                TileEntity drive = world.getTileEntity(p.getInteger("x"), p.getInteger("y"), p.getInteger("z"));
                require(
                    drive instanceof IGridProxyable && drive instanceof IInventory,
                    "Saved native AE drive missing");
                drives.add(drive);
                proxies.add(((IGridProxyable) drive).getProxy());
            }
        }

        NBTTagCompound locationWitness() {
            NBTTagCompound tag = TestLabProfileSupport.position(controller);
            net.minecraft.nbt.NBTTagList list = new net.minecraft.nbt.NBTTagList();
            for (TileEntity drive : drives) list.appendTag(TestLabProfileSupport.position(drive));
            tag.setTag("drives", list);
            return tag;
        }

        Grid(WorldServer world, int x, int y, int z, int itemCells, int fluidCells, boolean multiFluid,
            boolean finitePower, boolean oneKilobyte) {
            var blocks = AEApi.instance()
                .definitions()
                .blocks();
            controller = place(world, x, y, z, finitePower ? blocks.controller() : blocks.creativeEnergyController());
            proxy = ((IGridProxyable) controller).getProxy();
            List<ItemStack> cells = new ArrayList<>();
            var items = AEApi.instance()
                .definitions()
                .items();
            // The Universe disk draws more idle power than a standard controller can store.
            var itemCell = oneKilobyte ? items.cell1k() : items.cellUniverse();
            for (int i = 0; i < itemCells; i++) cells.add(
                itemCell.maybeStack(1)
                    .get());
            for (int i = 0; i < fluidCells; i++) cells.add(fluidCell(multiFluid));
            for (int i = 0; i < cells.size(); i++) {
                if (i % 10 == 0) {
                    TileEntity drive = place(
                        world,
                        x + 2 + i / 10 * 2,
                        y,
                        z,
                        AEApi.instance()
                            .definitions()
                            .blocks()
                            .drive());
                    drives.add(drive);
                    proxies.add(((IGridProxyable) drive).getProxy());
                }
                ((IInventory) drives.get(drives.size() - 1)).setInventorySlotContents(i % 10, cells.get(i));
            }
        }

        boolean ready() {
            if (!proxy.isActive()) return false;
            for (AENetworkProxy candidate : proxies) if (!candidate.isActive() || !candidate.getNode()
                .meetsChannelRequirements()
                || candidate.getNode()
                    .getGrid()
                    != proxy.getNode()
                        .getGrid())
                return false;
            return true;
        }

        IMEMonitor<IAEItemStack> items() {
            try {
                return proxy.getStorage()
                    .getItemInventory();
            } catch (GridAccessException failure) {
                throw new IllegalStateException("Native ME item grid is unavailable", failure);
            }
        }

        IMEMonitor<IAEFluidStack> fluids() {
            try {
                return proxy.getStorage()
                    .getFluidInventory();
            } catch (GridAccessException failure) {
                throw new IllegalStateException("Native ME fluid grid is unavailable", failure);
            }
        }

        @SuppressWarnings("unchecked")
        void verifyCells() {
            Map<String, Long> cellItems = new LinkedHashMap<>(), cellFluids = new LinkedHashMap<>();
            for (TileEntity drive : drives) for (int slot = 0; slot < 10; slot++) {
                ItemStack cell = ((IInventory) drive).getStackInSlot(slot);
                if (cell == null) continue;
                IMEInventoryHandler<IAEItemStack> itemInventory = AEApi.instance()
                    .registries()
                    .cell()
                    .getCellInventory(cell, null, StorageChannel.ITEMS);
                if (itemInventory != null) for (IAEItemStack item : itemInventory.getAvailableItems(
                    AEApi.instance()
                        .storage()
                        .createItemList()))
                    if (item.getStackSize() > 0) cellItems
                        .merge(TestLabCenterSaturation.key(item.getItemStack()), item.getStackSize(), Long::sum);
                IMEInventoryHandler<IAEFluidStack> fluidInventory = AEApi.instance()
                    .registries()
                    .cell()
                    .getCellInventory(cell, null, StorageChannel.FLUIDS);
                if (fluidInventory != null) for (IAEFluidStack fluid : fluidInventory.getAvailableItems(
                    AEApi.instance()
                        .storage()
                        .createFluidList()))
                    if (fluid.getStackSize() > 0) cellFluids.merge(
                        fluid.getFluid()
                            .getName(),
                        fluid.getStackSize(),
                        Long::sum);
            }
            require(
                cellItems.equals(TestLabCenterMeNetwork.items(items())),
                "Native cell NBT item quantities differ from the ME monitor");
            require(
                cellFluids.equals(TestLabCenterMeNetwork.fluids(fluids())),
                "Native cell NBT fluid quantities differ from the ME monitor");
        }

        Map<String, Object> receipt() {
            Map<String, Object> result = new LinkedHashMap<>();
            List<Map<String, Object>> cells = new ArrayList<>();
            for (TileEntity drive : drives) for (int slot = 0; slot < 10; slot++) {
                ItemStack cell = ((IInventory) drive).getStackInSlot(slot);
                if (cell == null) continue;
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("item", Item.itemRegistry.getNameForObject(cell.getItem()));
                row.put("metadata", cell.getItemDamage());
                row.put(
                    "nativeImplementation",
                    cell.getItem()
                        .getClass()
                        .getName());
                cells.add(row);
            }
            result.put("active", ready());
            result.put("drives", drives.size());
            result.put("finiteCells", cells);
            result.put("channelConsumers", proxies.size());
            result.put("itemStock", TestLabCenterMeNetwork.items(items()));
            result.put("fluidStock", TestLabCenterMeNetwork.fluids(fluids()));
            result.put("cellNbtMatchesMonitor", true);
            return result;
        }

        private static TileEntity place(WorldServer world, int x, int y, int z, ITileDefinition definition) {
            TestLabFixtures.track(world, x, y, z);
            TestLabFixtures.requireChunk(world, x >> 4, z >> 4);
            world.setBlock(
                x,
                y,
                z,
                definition.maybeBlock()
                    .get(),
                definition.maybeStack(1)
                    .get()
                    .getItemDamage(),
                2);
            TileEntity tile = world.getTileEntity(x, y, z);
            require(tile != null, "AE fixture block did not create its native tile");
            return tile;
        }
    }
}
