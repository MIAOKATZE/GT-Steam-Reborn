// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.machine.orecenter.CenterFixtureGeometry.SaturationLoad;
import com.miaokatze.gtsr.common.machine.orecenter.CenterGraph;
import com.miaokatze.gtsr.main.GTSteamReborn;
import com.miaokatze.miaokatzecore.api.testlab.ArtifactIdentity;
import com.miaokatze.miaokatzecore.api.testlab.LabEvents;

import cpw.mods.fml.common.Loader;

/** A sizing receipt from an explicitly separate, unscored JVM; it never replaces production planning. */
final class TestLabCenterSaturationPreparation {

    private static final String JVM = UUID.randomUUID()
        .toString();

    private TestLabCenterSaturationPreparation() {}

    static File file(WorldServer world) {
        return new File(
            world.getSaveHandler()
                .getWorldDirectory(),
            "gtsr-testlab/center-saturation-prepared.nbt");
    }

    static String gtVersion() {
        return Loader.instance()
            .getIndexedModList()
            .get("gregtech")
            .getVersion();
    }

    private static String sha(Class<?> anchor) {
        return ArtifactIdentity.capture(anchor)
            .asMap()
            .get("jarSha256");
    }

    private static NBTTagCompound bundle(List<CenterGraph> graphs) {
        NBTTagCompound snapshot = new NBTTagCompound();
        NBTTagList chains = new NBTTagList();
        for (CenterGraph graph : graphs) chains.appendTag(graph.save());
        snapshot.setTag("Chains", chains);
        return snapshot;
    }

    static void write(WorldServer world, List<CenterGraph> graphs, List<ItemStack> ores, SaturationLoad load,
        boolean multiAmp) throws IOException {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("Schema", 1);
        tag.setString("PreparationJvm", JVM);
        tag.setString("GtsrSha256", sha(GTSteamReborn.class));
        tag.setString("CoreSha256", sha(LabEvents.class));
        tag.setString("GtVersion", gtVersion());
        tag.setLong("PreparedAt", System.currentTimeMillis());
        String runId = String.valueOf(
            TestLabRuntime.INSTANCE.snapshot()
                .get("runId"));
        if (!runId.matches("[0-9]+-[0-9a-f]+")) throw new IOException("Missing native preparation run ID");
        tag.setString("PreparationRunId", runId);
        tag.setString(
            "ReceiptRelativePath",
            "gtsr-testlab/center-saturation/" + sha(GTSteamReborn.class) + "/" + runId + "/preparation.nbt");
        tag.setTag("Graph", bundle(graphs));
        tag.setBoolean("MultiAmp", multiAmp);
        tag.setInteger("OfferedPerOre", load.oresPerMaterial);
        tag.setInteger("Roots", load.batch.roots);
        tag.setInteger("Parallel", load.batch.parallel);
        tag.setInteger("Capacity", load.batch.capacity);
        tag.setInteger("Ticks", load.batch.ticks);
        tag.setDouble("WeightedTicks", load.batch.weightedTicks);
        tag.setInteger("Executions", load.executions);
        NBTTagList stock = new NBTTagList(), fluids = new NBTTagList(), items = new NBTTagList(),
            outputFluids = new NBTTagList();
        for (ItemStack ore : ores) stock.appendTag(ore.writeToNBT(new NBTTagCompound()));
        for (FluidStack fluid : load.batch.consumedFluids) fluids.appendTag(fluid.writeToNBT(new NBTTagCompound()));
        for (ItemStack item : load.batch.outputs) {
            NBTTagCompound saved = item.writeToNBT(new NBTTagCompound());
            saved.setInteger("Quantity", item.stackSize);
            items.appendTag(saved);
        }
        for (FluidStack fluid : load.batch.outputFluids) outputFluids.appendTag(fluid.writeToNBT(new NBTTagCompound()));
        tag.setTag("Ores", stock);
        tag.setTag("Fluids", fluids);
        tag.setTag("Outputs", items);
        tag.setTag("OutputFluids", outputFluids);
        File archived = new File(
            world.getSaveHandler()
                .getWorldDirectory(),
            tag.getString("ReceiptRelativePath"));
        TestLabProfileSupport.writeAtomicNbt(archived, tag);
        TestLabProfileSupport.writeAtomicNbt(file(world), tag);
    }

    static NBTTagCompound read(WorldServer world, List<CenterGraph> graphs) throws IOException {
        File file = file(world);
        if (!file.isFile() || file.length() > 4_000_000)
            throw new IOException("Run the explicit saturation.prepare task in a separate JVM first: " + file);
        NBTTagCompound tag;
        try (FileInputStream in = new FileInputStream(file)) {
            tag = CompressedStreamTools.readCompressed(in);
        }
        if (tag.getInteger("Schema") != 1 || JVM.equals(tag.getString("PreparationJvm"))
            || !sha(GTSteamReborn.class).equals(tag.getString("GtsrSha256"))
            || !sha(LabEvents.class).equals(tag.getString("CoreSha256"))
            || !gtVersion().equals(tag.getString("GtVersion"))
            || !bundle(graphs).equals(tag.getCompoundTag("Graph")))
            throw new IOException(
                "Preparation receipt must match this GTSR/Core/GT/graph and come from a different JVM");
        if (!gtVersion().endsWith(".277")) throw new IOException("Saturation acceptance requires GT .277");
        return tag;
    }
}
