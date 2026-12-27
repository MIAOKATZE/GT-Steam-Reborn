// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.lang.reflect.Method;
import java.util.Map;

import net.minecraft.entity.Entity;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings;

import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;

import gregtech.common.GTDummyWorld;
import ic2.api.reactor.IReactor;

/** Detached checks use the destruction bitset and merged callbacks only. The TCP fixture owns the live blast. */
final class TestLabRuinsReactor {

    private TestLabRuinsReactor() {}

    static void verify(NBTTagCompound saved, Map<String, Object> report) throws Exception {
        World control = new GTDummyWorld();
        World ruins = new GTDummyWorld(
            control.getSaveHandler(),
            "GTSR detached ruins",
            new WorldProviderProsperityRuins(),
            new WorldSettings(control.getWorldInfo()),
            new Profiler());
        candidate(control, false, 25F);
        Object blast = candidate(ruins, true, 25F);
        report.put("ic2.protectedBitset", true);

        TileEntity tile = (TileEntity) TestLabReflect
            .type("ic2.core.block.reactor.tileentity.TileEntityNuclearReactorElectric")
            .getConstructor()
            .newInstance();
        IReactor reactor = (IReactor) tile;
        Method housing = hook(tile, "preserveHousing");
        Method reset = hook(tile, "endMeltdown");
        for (World fixture : new World[] { control, ruins }) {
            tile.setWorldObj(fixture);
            reactor.setHeat(100);
            Operation<Boolean> remove = args -> {
                require(fixture == control, "Housing removal in ruins");
                return true;
            };
            require(
                Boolean.valueOf(fixture == control)
                    .equals(housing.invoke(tile, fixture, 8, 65, 8, remove)),
                "Wrong IC2 housing policy");
            reset.invoke(tile, new CallbackInfo("explode", false));
            require(reactor.getHeat() == (fixture == control ? 100 : 0), "Wrong IC2 heat reset");
        }
        report.put("ic2.retainedHousingHeat", reactor.getHeat());

        EntityOldEcho target = new EntityOldEcho(ruins);
        NBTTagCompound tag = (NBTTagCompound) saved.copy();
        tag.setInteger("echoSpawnTicks", EntityOldEcho.DEMONSTRATION_BIRTH_TICKS);
        target.readFromNBT(tag);
        DamageSource nuke = (DamageSource) TestLabReflect.field(blast, "damageSource");
        Operation<Boolean> unexpected = args -> { throw new IllegalStateException("Missed IC2 reactor damage hook"); };
        float before = target.getHealth();
        hook(blast, "reactorDamage").invoke(blast, target, nuke, 3F, unexpected);
        float loss = before - target.getHealth();
        require(target.hasReactorScar() && loss == target.getMaxHealth() * .10F, "IC2 power 25 damage " + loss);
        report.put("ic2.power25Damage", loss);

        // Keep the same target so the second strike must stop on the first boundary, not skip to phase three.
        Object large = candidate(ruins, true, 60F);
        DamageSource largeSource = (DamageSource) TestLabReflect.field(large, "damageSource");
        Method hit = hook(large, "reactorDamage");
        require(
            Boolean.TRUE.equals(hit.invoke(large, target, largeSource, 1F, unexpected))
                && target.getHealth() == before * .75F
                && target.getCombatPhase() == 2
                && target.getPhaseLockTicks() > 0,
            "IC2 large strike missed phase boundary " + target.getHealth());
        require(
            Boolean.FALSE.equals(hit.invoke(large, target, largeSource, 1F, unexpected))
                && target.getHealth() == before * .75F,
            "IC2 bypassed transition immunity");
        report.put("ic2.power60Phase", target.getCombatPhase());
    }

    static Object blast(World world, double x, double y, double z, float power) throws Exception {
        Class<?> type = TestLabReflect.type("ic2.core.ExplosionIC2$Type");
        return TestLabReflect.type("ic2.core.ExplosionIC2")
            .getConstructor(
                World.class,
                Entity.class,
                double.class,
                double.class,
                double.class,
                float.class,
                float.class,
                type)
            .newInstance(world, null, x, y, z, power, 0F, TestLabReflect.field(type, "Nuclear"));
    }

    private static Object candidate(World world, boolean protectedWorld, float power) throws Exception {
        Object blast = blast(world, 8D, 65D, 8D, power);
        TestLabReflect.call(blast, "destroy", 8, 65, 8, true);
        long[][] rows = (long[][]) TestLabReflect.field(blast, "destroyedBlockPositions");
        require((rows[65] == null) == protectedWorld, "Unexpected IC2 candidate in " + world.provider.getClass());
        return blast;
    }

    // Mixin generates a session-specific prefix for each merged handler.
    private static Method hook(Object instance, String name) throws NoSuchMethodException {
        for (Method method : instance.getClass()
            .getDeclaredMethods()) {
            if (!method.getName()
                .contains("gtsr$" + name)) continue;
            method.setAccessible(true);
            return method;
        }
        throw new NoSuchMethodException(instance.getClass() + " " + name);
    }
}
