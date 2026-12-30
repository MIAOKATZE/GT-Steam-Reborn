// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;

import java.util.Collections;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraftforge.common.util.ForgeDirection;

import com.miaokatze.gtsr.BaseSparseWorld;
import com.miaokatze.gtsr.ContractSupport;
import com.miaokatze.gtsr.common.dimension.framework.structure.BlockSink;

import gregtech.api.enums.ItemList;
import gregtech.api.util.GTOreDictUnificator;

/** Native registry fixture in a disposable classloader. No world RNG or progress data is available. */
public final class FieldCacheContracts extends BaseSparseWorld implements BlockSink {

    private Block block;
    private TileEntityUnsealedChest chest;
    private int scans, opens, closes;
    private boolean solid, missingTile;

    public static void main(String[] args) throws Exception {
        if (!ContractSupport.enterNativeBootstrap(FieldCacheContracts.class, args)) return;
        ForgottenLakeEncounterRegistry.unsealedChest = new BlockUnsealedChest();
        TileEntity.addMapping(TileEntityUnsealedChest.class, "gtsr.unsealedChest");
        FieldCacheContracts empty = allocate(FieldCacheContracts.class);
        check(!empty.place(1, 2) && empty.block == null, "Missing candidates must not leave an empty cache");
        supplies(1, "Aluminium", "Circuit_Processor", "Circuit_Integrated_Good", "MV");
        supplies(2, "StainlessSteel", "Circuit_Nanoprocessor", "Circuit_Integrated_Advanced", "HV");
        check(!empty.place(2, 1) && !empty.place(2, 6), "Invalid facing");
        empty.isRemote = true;
        check(!empty.place(1, 2), "No client placement");
        empty.isRemote = false;
        empty.solid = true;
        check(!empty.place(1, 2), "Blocked lid");
        empty.solid = false;
        empty.missingTile = true;
        check(!empty.place(1, 2) && empty.block == Blocks.air, "Missing tile rollback");
        check(!SealedChestLoot.place(empty, (x, y, z, b, m, f) -> false, 5, 64, 9, false, 1, 2), "Rejected sink");
        int sizes = 0;
        for (int seed = 0; seed < 512; seed++) {
            FieldCacheContracts world = allocate(FieldCacheContracts.class);
            NBTTagCompound saved = world.verify(seed);
            check(saved.equals(allocate(FieldCacheContracts.class).verify(seed)), "Same seed must replay exactly");
            sizes |= 1 << saved.getTagList("Items", 10)
                .tagCount();
            world.drain(saved);
        }
        check(sizes == ((1 << 3) | (1 << 4) | (1 << 5)), "Expected 3, 4 and 5 stacks");
        FieldCacheContracts active = allocate(FieldCacheContracts.class);
        active.verify(1);
        active.viewers();
        System.out.println("FieldCacheContracts " + ContractSupport.checks() + " checks");
    }

    // Distinct metadata on one registered item mirrors the GT metaitem layout.
    private static void supplies(int tier, String metal, String first, String second, String suffix) {
        int id = 16 * tier;
        GTOreDictUnificator.getName2StackMap()
            .put("ingot" + metal, new ItemStack(Items.apple, 1, id));
        ItemList.valueOf(first)
            .set(new ItemStack(Items.apple, 1, ++id));
        ItemList.valueOf(second)
            .set(new ItemStack(Items.apple, 1, ++id));
        for (String part : new String[] { "Field_Generator", "Sensor", "Emitter", "Electric_Motor", "Electric_Pump",
            "Conveyor_Module", "Electric_Piston", "Robot_Arm" })
            ItemList.valueOf(part + "_" + suffix)
                .set(new ItemStack(Items.apple, 1, ++id));
    }

    private boolean place(int seed, int facing) {
        return SealedChestLoot.place(this, this, 5, 64, 9, (seed & 1) != 0, seed, facing);
    }

    private NBTTagCompound verify(int seed) {
        int tier = 1 + (seed & 1), facing = 2 + ((seed >> 1) & 3);
        check(place(seed, facing) && chest.blockMetadata == facing, "Facing");
        check(chest.getRewardTier() == tier && !chest.canBeginReward() && chest.getStackInSlot(12) == null, "Tier");
        int circuit = 0, metal = 0, count = 0, seen = 0;
        for (int i = 0; i < chest.getSizeInventory(); i++) {
            ItemStack s = chest.getStackInSlot(i);
            if (s == null) continue;
            int id = s.getItemDamage() - 16 * tier;
            check(s.getItem() == Items.apple && s.stackSize > 0 && s.stackSize <= 3, "Only tier supplies");
            check(id >= 0 && id <= 10 && (seen & 1 << id) == 0, "Distinct supply within tier");
            if (id == 0) metal++;
            else if (id <= 2) circuit++;
            seen |= 1 << id;
            count++;
        }
        check(metal == 1 && circuit == 1 && count >= 3 && count <= 5, "Guaranteed rewards");
        NBTTagCompound saved = new NBTTagCompound();
        chest.writeToNBT(saved);
        check(
            saved.getBoolean("rewardGenerated") && saved.getString("storyOrigin")
                .isEmpty() && saved.getInteger("storyEvent") == -1,
            "Non-story");
        return saved;
    }

    private void drain(NBTTagCompound saved) {
        chest.readFromNBT(saved);
        Visitor player = allocate(Visitor.class);
        player.worldObj = this;
        player.posX = 5;
        player.posY = 64;
        player.posZ = 10;
        block.onBlockActivated(this, 5, 64, 9, player, 3, .5F, .5F, 1);
        check(player.view == chest, "Direct open");
        for (int i = 0; i < chest.getSizeInventory(); i++) chest.decrStackSize(i, 64);
        chest.writeToNBT(saved);
        chest.readFromNBT(saved);
        check(
            !place(7, 2) && !chest.beginReward(2)
                && saved.getTagList("Items", 10)
                    .tagCount() == 0,
            "No refill");
    }

    private void viewers() {
        tick(401);
        check(scans == 0 && opens == 0 && closes == 0, "Idle");
        chest.receiveClientEvent(1, 1);
        tick(12);
        chest.receiveClientEvent(1, 0);
        tick(15);
        check(closed() && opens == 1 && closes == 1, "Ordinary close");
        chest.receiveClientEvent(1, 2);
        tick(220);
        check(closed() && scans == 1 && opens == 2 && closes == 2, "Disconnect");
        chest.receiveClientEvent(1, -1);
        tick(220);
        check(closed() && scans == 2 && opens == 2 && closes == 2, "Negative count");
        tick(1000);
        check(scans == 2, "Return to idle");
    }

    private void tick(int ticks) {
        for (int i = 0; i < ticks; i++) chest.updateEntity();
    }

    private boolean closed() {
        return chest.lidAngle == 0 && chest.prevLidAngle == 0 && chest.getViewerCount() == 0;
    }

    private static final class Visitor extends EntityPlayerMP {

        private IInventory view;

        private Visitor() {
            super(null, null, null, null);
        }

        @Override
        public boolean isEntityAlive() {
            return true;
        }

        @Override
        public void displayGUIChest(IInventory inventory) {
            view = inventory;
        }
    }

    @Override
    public boolean setBlock(int x, int y, int z, Object value, int meta, int flags) {
        check(x == 5 && y == 64 && z == 9 && flags == FLAG_POPULATE, "Clamped write");
        block = (Block) value;
        if (block == Blocks.air) return true;
        check(block == ForgottenLakeEncounterRegistry.unsealedChest, "Unlocked chest");
        if (missingTile) return true;
        chest = (TileEntityUnsealedChest) block.createTileEntity(this, meta);
        chest.setWorldObj(this);
        chest.xCoord = x;
        chest.yCoord = y;
        chest.zCoord = z;
        chest.blockMetadata = meta;
        return true;
    }

    @Override
    public boolean isAirBlock(int x, int y, int z) {
        return y == 65 ? !solid : block == null || block == Blocks.air;
    }

    @Override
    public boolean isSideSolid(int x, int y, int z, ForgeDirection side) {
        return solid;
    }

    @Override
    public MovingObjectPosition func_147447_a(Vec3 a, Vec3 b, boolean c, boolean d, boolean e) {
        return null;
    }

    @Override
    public TileEntity getTileEntity(int x, int y, int z) {
        return chest;
    }

    @Override
    public Block getBlock(int x, int y, int z) {
        return block;
    }

    @Override
    public int getBlockMetadata(int x, int y, int z) {
        return chest.blockMetadata;
    }

    @Override
    public void markTileEntityChunkModified(int x, int y, int z, TileEntity tile) {}

    @Override
    public void func_147453_f(int x, int y, int z, Block block) {}

    @Override
    public void addBlockEvent(int x, int y, int z, Block block, int id, int data) {}

    @Override
    public <T> List<T> getEntitiesWithinAABB(Class<T> type, AxisAlignedBB box) {
        scans++;
        return Collections.emptyList();
    }

    @Override
    public void playSoundEffect(double x, double y, double z, String sound, float volume, float pitch) {
        if ("random.chestopen".equals(sound)) opens++;
        else if ("random.chestclosed".equals(sound)) closes++;
        else throw new AssertionError(sound);
    }
}
