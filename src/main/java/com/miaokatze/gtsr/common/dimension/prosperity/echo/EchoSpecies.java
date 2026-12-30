// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import net.minecraft.world.World;

import com.github.bsideup.jabel.Desugar;
import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.common.event.FMLInterModComms;
import cpw.mods.fml.common.registry.EntityRegistry;

/** A powered spawner stores only EntityList's name, never the captured entity's variant NBT. */
public final class EchoSpecies {

    private static final String PREFIX = GTSteamReborn.MODID + ".";
    private static final Map<EchoKind, Type> TYPES = new EnumMap<>(EchoKind.class);
    private static final List<EchoKind> KINDS;

    @Desugar
    private record Type(Class<? extends EntityOldEcho> body, Function<World, EntityOldEcho> factory) {}

    static {
        TYPES.put(EchoKind.DR01, new Type(DR01.class, DR01::new));
        TYPES.put(EchoKind.DR03, new Type(DR03.class, DR03::new));
        TYPES.put(EchoKind.DR04, new Type(DR04.class, DR04::new));
        TYPES.put(EchoKind.DR09, new Type(DR09.class, DR09::new));
        TYPES.put(EchoKind.DR11, new Type(DR11.class, DR11::new));
        TYPES.put(EchoKind.DR12, new Type(DR12.class, DR12::new));
        TYPES.put(EchoKind.DR14, new Type(DR14.class, DR14::new));
        TYPES.put(EchoKind.DR15, new Type(DR15.class, DR15::new));
        TYPES.put(EchoKind.DR17, new Type(DR17.class, DR17::new));
        TYPES.put(EchoKind.DR18, new Type(DR18.class, DR18::new));
        TYPES.put(EchoKind.DR20, new Type(DR20.class, DR20::new));
        TYPES.put(EchoKind.DI01, new Type(DI01.class, DI01::new));
        TYPES.put(EchoKind.DI02, new Type(DI02.class, DI02::new));
        TYPES.put(EchoKind.DI04, new Type(DI04.class, DI04::new));
        TYPES.put(EchoKind.DI05, new Type(DI05.class, DI05::new));
        TYPES.put(EchoKind.DI07, new Type(DI07.class, DI07::new));
        TYPES.put(EchoKind.DI08, new Type(DI08.class, DI08::new));
        TYPES.put(EchoKind.DI10, new Type(DI10.class, DI10::new));
        TYPES.put(EchoKind.DI11, new Type(DI11.class, DI11::new));
        TYPES.put(EchoKind.DI12, new Type(DI12.class, DI12::new));
        TYPES.put(EchoKind.DI13, new Type(DI13.class, DI13::new));
        TYPES.put(EchoKind.DC02, new Type(DC02.class, DC02::new));
        TYPES.put(EchoKind.DC08, new Type(DC08.class, DC08::new));
        KINDS = Collections.unmodifiableList(new ArrayList<>(TYPES.keySet()));
    }

    private EchoSpecies() {}

    public static List<EchoKind> kinds() {
        return KINDS;
    }

    public static String entityName(EchoKind kind) {
        EchoKind canonical = kind.canonical();
        return PREFIX + (TYPES.containsKey(canonical) ? "Echo" + canonical.name() : "OldEcho");
    }

    public static EntityOldEcho create(World world, EchoKind kind) {
        Type type = TYPES.get(kind.canonical());
        return type == null ? new EntityOldEcho(world) : type.factory.apply(world);
    }

    public static void register(Object mod) {
        // IDs 40-46 already belong to the encounter actors and projectiles. EchoKind wire slots are append-only.
        for (EchoKind kind : KINDS) {
            EntityRegistry
                .registerModEntity(TYPES.get(kind).body, "Echo" + kind.name(), 64 + kind.ordinal(), mod, 192, 2, true);
            if (kind.hasBossBar()) exclude(entityName(kind));
        }
        // The shared legacy identity still carries summoned minions, apparitions and both final encounters.
        exclude(PREFIX + "OldEcho");
        exclude(PREFIX + "SilentKing");
        exclude(PREFIX + "ResidualOathguard");
    }

    private static void exclude(String name) {
        FMLInterModComms.sendMessage("EnderIO", "soulVial:blacklist:add", name);
        FMLInterModComms.sendMessage("EnderIO", "poweredSpawner:blacklist:add", name);
    }

    // EntityList and MobsInfo both construct these concrete classes through a public World constructor.
    public static final class DR01 extends EntityOldEcho {

        public DR01(World world) {
            super(world, EchoKind.DR01);
        }
    }

    public static final class DR03 extends EntityOldEcho {

        public DR03(World world) {
            super(world, EchoKind.DR03);
        }
    }

    public static final class DR04 extends EntityOldEcho {

        public DR04(World world) {
            super(world, EchoKind.DR04);
        }
    }

    public static final class DR09 extends EntityOldEcho {

        public DR09(World world) {
            super(world, EchoKind.DR09);
        }
    }

    public static final class DR11 extends EntityOldEcho {

        public DR11(World world) {
            super(world, EchoKind.DR11);
        }
    }

    public static final class DR12 extends EntityOldEcho {

        public DR12(World world) {
            super(world, EchoKind.DR12);
        }
    }

    public static final class DR14 extends EntityOldEcho {

        public DR14(World world) {
            super(world, EchoKind.DR14);
        }
    }

    public static final class DR15 extends EntityOldEcho {

        public DR15(World world) {
            super(world, EchoKind.DR15);
        }
    }

    public static final class DR17 extends EntityOldEcho {

        public DR17(World world) {
            super(world, EchoKind.DR17);
        }
    }

    public static final class DR18 extends EntityOldEcho {

        public DR18(World world) {
            super(world, EchoKind.DR18);
        }
    }

    public static final class DR20 extends EntityOldEcho {

        public DR20(World world) {
            super(world, EchoKind.DR20);
        }
    }

    public static final class DI01 extends EntityOldEcho {

        public DI01(World world) {
            super(world, EchoKind.DI01);
        }
    }

    public static final class DI02 extends EntityOldEcho {

        public DI02(World world) {
            super(world, EchoKind.DI02);
        }
    }

    public static final class DI04 extends EntityOldEcho {

        public DI04(World world) {
            super(world, EchoKind.DI04);
        }
    }

    public static final class DI05 extends EntityOldEcho {

        public DI05(World world) {
            super(world, EchoKind.DI05);
        }
    }

    public static final class DI07 extends EntityOldEcho {

        public DI07(World world) {
            super(world, EchoKind.DI07);
        }
    }

    public static final class DI08 extends EntityOldEcho {

        public DI08(World world) {
            super(world, EchoKind.DI08);
        }
    }

    public static final class DI10 extends EntityOldEcho {

        public DI10(World world) {
            super(world, EchoKind.DI10);
        }
    }

    public static final class DI11 extends EntityOldEcho {

        public DI11(World world) {
            super(world, EchoKind.DI11);
        }
    }

    public static final class DI12 extends EntityOldEcho {

        public DI12(World world) {
            super(world, EchoKind.DI12);
        }
    }

    public static final class DI13 extends EntityOldEcho {

        public DI13(World world) {
            super(world, EchoKind.DI13);
        }
    }

    public static final class DC02 extends EntityOldEcho {

        public DC02(World world) {
            super(world, EchoKind.DC02);
        }
    }

    public static final class DC08 extends EntityOldEcho {

        public DC08(World world) {
            super(world, EchoKind.DC08);
        }
    }
}
