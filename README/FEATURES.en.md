# GTSR player guide

[Back to the README](../README.md) · [简体中文](FEATURES.md) · [Wiki](https://miaokatze.com/en/guide/gtsr)

Check NEI for recipes and each controller’s structure page for dimensions, materials and hatch positions.

## Before upgrading

> [!IMPORTANT]
> If you upgrade directly from v2.3.3 or earlier, Prosperity resets the first time it loads. Buildings, chest contents and progress in that dimension will be lost. The game creates no backup. Worlds that completed the reset in v2.3.4 or later skip it if the dimension ID and reset marker are unchanged.

1. In the old version, move valuables to the Overworld and have everyone leave Prosperity. Save and quit or stop the server, then back up the entire world.
2. In v2.2.14 through v2.3.2, remove each `[OLD]` controller and craft it by itself to convert it. For an earlier world with legacy machines, upgrade to [v2.2.72](https://github.com/MIAOKATZE/GT-Steam-Reborn/releases/tag/v2.2.72) first and convert them there. Version 2.3.3 removed all 24 legacy controllers and their conversion recipes.
3. Check the Prosperity dimension ID before starting the game or server. If another dimension used that ID in the past, check the corresponding `DIM<number>` folder in your save first to avoid losing its chunks.

### Rebuilding after conversion

1. Hold **Left Shift** over the replacement controller to see its structure. Project the blueprint before rebuilding.
2. The upper hatch positions on the Heavy Steam Turbine accept multi-amp dynamos. Sneak and right-click the controller of either new turbine with a screwdriver to toggle the visible rotor behind the glass. On the Mega Steam Turbine Array, right-click with a screwdriver while standing to switch power levels.

## Critical machines and ME ports

Use the **Machine Terminal** on the **Mimetic Loom** to build, repair or dismantle any of the four critical machines. Use it on the main controller to manage production.

1. Open the NEI construction recipe from an ME Pattern Terminal. Click `+` beside **Per step** or **Total** to import the materials for one step or the whole stage. **This replaces the current pattern inputs and clears the outputs.** The foundation pour total assumes 64 chunks. Adjust it to your actual footprint.
2. Supply construction materials through the loom’s ports. After pouring the foundation, keep the power on and supply 1,000,000 L of superheated steam per second for 10 minutes of heat curing. Keep the power on for 24 hours of rest curing. Critical Steam Entangled Singularities shorten the rest cure.
3. After curing, each construction step takes 5 seconds. Connect production inputs and outputs to the Critical Structure Supply Hatches and Material Buses behind the main machine.

- **Dimensional Irradiance Coupling Boiler** — Select steam, hot solar salt or plasma for each batch. You can irradiate items and fluids together. Both heating and irradiation need coolant and activator. Switching on the main power brings permanent night while active. Only one boiler can run per dimension.
- **Supercritical Steam Pulse Power Core** — Mix any of the six steam types in a batch. Power depends on the types, amounts and efficiency at the start of the batch. The controller credits the owner’s team wireless network. Efficiency rises as the core warms up and falls while idle.
- **Artificial Stellar Confinement Core** — After ignition, simultaneous fusion recipes share 65,536 parallels. Dye input hatches to group supplies. Higher total parallelism reduces fusion power use by up to 50%. Pausing fusion still consumes EU and helium-3. Choose **Extinguish** to stop upkeep.
- **Multiphase Thermochemical Reaction Core** — Save up to three blends of two to seven fuels each. Supply the selected ratio. A mismatch consumes no fuel. Use the terminal’s curves to tune the oxidizer and promoter for a power multiplier of up to 1,000×.
- **Critical ME ports** — Make the four UHV input and output ports in the Space Elevator’s Assembler Module Mk I. They also work on ordinary machines. Each input slot has its own 64-bit limit. Outputs can buffer 64-bit quantities while the network is offline.

See NEI and the [GTSR Wiki](https://miaokatze.com/en/wiki?mod=gtsr) for recipes, research and operating limits.

## Steam production

Start with a steady water supply, boilers, basic processing and storage. Upgrade to superheated steam, cross-dimensional nodes and the Integrated Process Center as demand grows. Dense steam saves tank and pipe capacity. Entangled singularities unlock remote management, advanced machinery and exploration.

Steam processors that support superheated acceleration run four times as fast and use four times as much steam. Cooling hatches recover 1 L of water per 160 L of ordinary steam. Use pressure-rated cooling hatches for superheated steam. The Singularity Drilling Hub requires superheated steam and runs at its normal speed.

Use distilled water to prevent scale in boilers. On machines that support descaling, sneak and right-click with an empty hand to remove deposits. Overpressure boilers need a steady water supply. If one runs dry, restore the supply and restart it manually.

## Hubs and nodes

The Steam Hub Array stores and distributes steam. The Water Hub Array accepts any fluid, one type at a time. Fit a Hub Singularity Upgrade Chip to increase capacity and enable node binding. A Tungstensteel hub can use the reinforced chip for more storage and overpressure nodes. The reinforced multiplier replaces the standard one. Transfer excess fluid before removing the chip or you may lose it.

### Binding and direction

Right-click a bound Steam Cache Node with the Machine Terminal to see its contents in L and transfer limit in L/s. Rename the node, set its capacity or set the rate to zero to pause transfers. A lower limit leaves existing steam in the tank and blocks new input until storage falls below the limit. Right-click with an empty hand to open the tank itself.

Hold a node and right-click the hub controller to bind it. **Alt + right-click** binds the whole stack. Right-click a cache node against the controller again to cycle through output from the hub, input to the hub and unbound. Check the terminal for the current direction.

| Device | Steam Entangled Singularities per binding |
|---|---:|
| Standard / Reinforced / Overpressure Steam Cache Node | 0 / 1 / 8 |
| Universal Fluid Cache Node | 0 |
| Singularity Miner Node or Singularity Drilling Node | 1 |
| Singularity Steam Compartment, either direction | 1 |
| Singularity Fluid Compartment, either direction | 0 |

Receiving compartments draw from the hub. Sending compartments return fluid to it. Their direction is fixed, so a second right-click unbinds them. Pipes cannot fill these compartments.

Broken nodes keep their binding as items. Rebuild a hub in the same place and allow about 30 seconds for nodes to reconnect. If you move the hub, check the binding target again.

### Transfer limits and remote control

Right-click a hub with the Machine Terminal to see each node’s fluid, stored amount, coordinates, dimension and status. You can also rename nodes, adjust limits and start or stop remote workers. A red-orange border means the cache receives from the hub. Purple-blue means it sends to the hub. Grey means unbound.

| Action | Result |
|---|---|
| Right-click a node or singularity compartment with the terminal | Cycle transfer rate through 100, 80, 60, 40, 20, 10, 5, 2, 1 and 0% |
| Sneak and right-click a cache or receiving compartment with the terminal | Cycle capacity through the same percentages down to 1% |
| Use the direction button on the hub status page | Reverse a cache node’s transfer direction |
| Use the teleport button on the hub status page | Travel to a safe spot near the node for one Steam Entangled Singularity once a safe landing is found |
| Right-click the hub with a screwdriver | Toggle overflow output |

Sending compartments have no capacity setting. At 100%, singularity compartments transfer up to 8,000,000 L/s of steam or 256,000 L/s of general fluid.

### Remote mining and drilling

Supply the **Singularity Drilling Hub** with 8,000 L/s of superheated steam plus the demand of active nodes. Mining products leave through output buses. Drilled fluids leave through output hatches. Stock mining pipes and check each node’s status and upgrade requirements in the terminal.

Miner nodes have five upgrade tiers and drilling nodes have four. Upgrades improve range, speed or extraction at a higher steam cost. Use a screwdriver on a miner node to toggle crushed ore output. When the node is stopped or idle, recover its pipes through the terminal. Bound worker nodes support remote chunk loading.

## Integrated Process Center

Start with one sector. The tower has six material tiers and supports up to six sectors. Each sector adds its base parallel capacity before logistics modules and parallel boosters apply.

### Your first processing chain

1. Connect steam, item buses and the fluid hatches your recipes need. LV steam-only steps need no electricity. For electric steps, match the energy hatch to the recipe voltage.
2. Place the module packs in the input bus. Right-click the controller with the Machine Terminal. In **Assembly & Status**, choose a processing pad and confirm installation.
3. Open **Process Graphs**. Connect each step in order from the shared input. Products go to the shared output by default. You can pass them to another graph as long as the route forms no loop.
4. Set input filters and priorities. Higher priorities go first. Drag tabs to break ties. Put an unfiltered graph last to handle leftover inputs.
5. Preview processing and upkeep costs separately in **Calculations**. Check actual consumption and size your power supply for peak demand after speed boosts. Open **Mineral Statistics** to compare inputs and outputs.

A logistics module unlocks more graph slots. Queue mode waits until eligible materials together fill the current parallel capacity before taking any inputs. Different ores can fill one queue.

### Supply and upgrades

| Tower | Max module tier | Steam | Base parallels per sector | Base speed | One-sector upkeep in L/s |
|---|---:|---|---:|---:|---:|
| Bronze | I | Ordinary | 240 | ×1 | 4,000 |
| Steel | I | Superheated | 960 | ×2.5 | 24,000 |
| Aluminium | I | Superheated | 1,120 | ×3 | 42,000 |
| Stainless steel | I | Superheated | 1,440 | ×3.75 | 72,000 |
| Titanium | II | Superheated or supercritical | 2,160 | ×5.5 | 112,000 |
| Tungstensteel | III | Supercritical | 5,440 | ×11 | 384,000 |

Add module and recipe costs to the upkeep above. Each batch uses one steam type. Superheated steam adds 20% speed and supercritical steam adds 50%. From Stainless Steel on, the dense variant of each supported steam type cuts steam equivalent use by 20%.

### Boosters

Boost parallelism, speed, primary yield or byproduct yield. Each parallel load needs one dose of booster fluid, including the last partial load. At 480 parallels, processing 481 items costs two doses. A normal batch takes at least 10 ticks. Batch mode caps a run at 200 ticks and 100 million items.

## ThermoChemical Dense Steam Generator

The **TCDS** burns gas and liquid fuel together. Right-click the controller with the Machine Terminal to adjust the flow. The default is 100 L/t and the minimum is 1 L/t. Each fuel family draws up to the set flow independently. When one supply runs low, the generator reduces that family’s flow.

Output depends on actual flow, heating value, efficiency and heat. Supply 20 L of air for every litre of fuel burned across both families. Production stops if air runs short. Distilled water demand equals the ordinary-density steam equivalent divided by 160. **Running out of water above 100% heat can cause an explosion.** Check water, air and output capacity before raising the flow.

Sneak and right-click with a screwdriver to cycle output through 100, 80, 60, 40, 20, 10, 5, 2 and 1%. A dense steam chip compresses output at 1,000:1. Superheated output requires sufficient fuel heating value. Efficiency drops above 500 L/t. Watch the terminal as you raise the flow.

## Singularity production

The Steam Singularity Entangler takes ordinary, superheated and supercritical steam, including all three dense variants. The Critical Entangled Singularity Stabilizer takes supercritical steam at either density. In either machine, standard-density steam produces Steam Entangled Singularities and dense steam produces Critical Steam Entangled Singularities. Changing density clears accumulated heat.

The entangler’s overlimit ceiling is 500%. Instability builds above 200%. The stabilizer also tracks dimensional tearing. Watch these gauges in the controller before raising output. Crossing a failure threshold can release a runaway singularity and destroy the machine.

Use a screwdriver on the Dense State Steam Manipulator to switch between compression at 1,000:1 and decompression at 1:1,000. Each singularity lasts 200 seconds. A standard singularity loses 20% of output. A critical one is lossless.

## Reactor cooling loops

Use separate supply and return pipes for the fluid fuel reactor. You can feed the following two return fluids back into production.

- Feed 10,000 L of liquid hydrogen into an autoclave set to circuit 1. Chill the pre-pressurized liquid hydrogen in a vacuum freezer to make **High Pressure Liquid Hydrogen (2 K)**. Pipe the reactor’s liquid hydrogen back to the autoclave.
- Freeze 40 Cryotheum Dust per batch. A fluid extractor yields 250 L of **Subcooled Cryotheum (4 K)** per unit of subcooled dust. Send the returning cryotheum to a fluid solidifier set to circuit 1 to recover one unit of dust per 250 L. If you use an Endothermic Fridge, supply its accelerator fluid separately.

## Exploring Prosperity and getting home

On your first trip, follow a Spacetime Anchor Beacon to a Spacetime Singularity Altar in the Overworld. Activate the core with a wand holding 50 vis of each primal aspect.

For a permanent route, build **Spacetime Singularity Calibration Engineering** at your base. Connect a maintenance hatch and a standard energy hatch rated LuV or higher. Warm-up takes 30 seconds at 30,720 EU/t. Upkeep then drops to 15,360 EU/t. Approach the glowing core from the front to travel. Sneak to escape its pull.

At a safe spot, **Alt + right-click** with the beacon to save your dimension and position. To return, sneak and hold right-click for three seconds. Each successful return costs 320,000 EU and starts a 30-second cooldown. Charge at HV before leaving. A full charge covers five trips.

Use the **Prosperity Survey Compass** to locate major ruins. The 32 small ruin types along the way are unmarked. Some hold MV or HV loot.

All players share the 15 witness pedestals at each **Fiction Expansion Project**. Starting the challenge recalls everyone in Prosperity to the Observation Ring. You cannot use the beacon to leave until the curse lifts. A repeat challenge keeps the deposited witnesses and leaves opened chests empty.

## Six fluid processing lines

Collect each raw fluid in its biome or use the Machine Terminal to switch Spacetime Singularity Calibration Engineering to **Biome fluids**. Each selected fluid starts at 50,000 L/s. The first costs 32,768 EU/t and each additional fluid costs 16,384 EU/t. Each overclock quadruples both output and power use. One blocked output stops the whole batch.

| Goal | Start here |
|---|---|
| Acids and acid-gas minerals | Condense and distil Waste Sigh, then process its mineral liquor |
| Fuels and organic chemicals | Heat, desulfurize, reform and fractionate Thick Grease |
| Bulk and rare metals | Wet-capture Metal Grit and keep the filter cakes and rare-resource feed |
| Gases and trace metals | Purify and fractionate Withered Breath and keep the mineral residues |
| Fluorine, minerals and fungal chemistry | Separate Sanzu Residual Steam into condensate, mineral-bearing liquor and organic fractions |
| Fertilizer, fibre and biomass | Homogenize Umbral Mire and process its plant filtrate and organic filter cake |

Distil Sanzu Steam Condensate for fluorine and hydrofluoric acid. Its mineral branch also yields impure GT++ fluorite dust. Plant filtrate belongs to the Umbral Mire line.

Combine the Sanzu organic fraction with fermented biomass and air to grow a fungal suspension. Further conversion, centrifuging and distillation yield phthalic acid, butanol, acetic acid, ethanol and fulvic acid. The Metal Grit branches recover tantalite, platinum group metals, rare earths, gallium, molybdenum, indium and boric acid.

Label and keep intermediate tanks. Later recipes often need those fluids. Check the batch sizes in NEI and allow enough separate input and output hatches for simultaneous fluids. In GT fluid displays, 1 L equals 1 mB and 1,000 L fills a bucket.

## Portable weapons

Left-click to fire and right-click to focus. By default, **R** reloads and the **comma key** changes firing mode. Use **Alt + R** to switch ammunition if you have no separate binding. Check the lower-right HUD for your current bindings.

| Weapon | Firing modes and timing | Reload |
|---|---|---|
| LM12 Portable Rotary Machine Gun (LV) | Standard spins up for 0.5 s and reaches full speed in 3 s. Suppression starts in 0.3 s, reaches full speed in 1.5 s and sustains a lower firing rate. | 3.1 s from empty or 2.5 s to change belts |
| T20 Portable Autocannon (MV) | Fires every 0.4 s. Standard and Airburst both deal explosive damage, with blast radii of 1 and 3 blocks respectively. | 3.5 s from empty or 2.8 s to change belts |
| QLZ04 Portable Grenade Launcher (HV) | The Quick Magazine holds 6 rounds and fires every 0.2 s. Drum and Canister each hold 8 and fire every 0.6 s. | 1.8 s for the Quick Magazine or 2.2 s to replace either drum |
| Project 1017 · Singularity Controller (EV) | Standard pulls targets in before detonating. In Unstable, charge for 3 s and release to fire. Detonation on impact or remote trigger skips the pull. Releasing early cancels the shot. | One singularity from your inventory |
| Project 1225 · Nuclear Containment Device (LuV) | Containment Field starts with a 16-block radius and lasts 12 s. Each cell powers Continuous Beam for 6 s. The timer keeps running after you release the trigger. | Uses Nuclear Containment Cells directly from your inventory |

### Ammunition and switching

Standard 7.62 mm, 20 mm and 35 mm packs hold 500, 160 and 60 rounds respectively. Empty standard packs disappear. LuV Mimic packs have the same capacities and stay in your inventory. After five seconds without firing, they recover 10, 3 and 1 rounds respectively every two seconds.

When you change QLZ04 modes, it returns any remaining rounds taken from a pack before loading the new magazine or drum. Rounds saved by Ammunition Conservation give no extra refund. On first equipping an older 12-round model, excess rounds return to their original pack. If the original Mimic pack is missing, fire the remaining rounds or bring it back and equip the launcher again.

Project 1017 can switch between standard and critical singularities. Left-click again during flight to detonate after about 0.5 seconds. In Standard mode, the two types pull within 5 and 10 blocks respectively for 16 seconds, dealing 4 and 10 base damage per second. Bosses take damage but resist the pull.

### Enchantments

Use an enchanting table or put the weapon in the left anvil slot and the enchanted book in the right. All five accept vanilla Looting. Choose one projectile enchantment. Ammunition Conservation works with any of the three.

| Weapon | Available enchantments |
|---|---|
| LM12, T20, QLZ04 | Looting III, Ammunition Conservation V and one of Armor Piercing III, Incendiary III or Hollow Point III |
| Project 1017 | Looting III, Destruction V, Diffusion V, Duration V, Tearing V, Quenching V |
| Project 1225 | Looting III, Diffusion V, Duration V, Tearing V |

Older Project 1017 weapons retain any existing Ammunition Conservation enchantment but still spend a singularity per shot. Diffusion increases range. Duration extends the singularity or containment field. Tearing increases damage over time and beam damage. Quenching strengthens the singularity’s final explosion. Destruction lets a singularity absorb blocks, but terrain in Prosperity stays intact.

## Hatches and automatic transfer

Right-click a standard input hatch or bus with a screwdriver to cycle filtering and automatic input. Sneak to use the usual tool action. Every five seconds a hatch can pull up to 1,000 L and a bus up to one stack from the container in front. Steam input buses can pull from the front and steam output buses can push to the front.

Craft a Redstone Hatch in an LV assembler set to circuit 15. Use it to monitor machine efficiency, output, consumption or operating state. Set thresholds, inversion and update frequency in its interface. Connect the signal to an external redstone circuit to start or stop your line.

## Tooltips and the Machine Terminal

Hover over a machine, hatch, tool or material. When prompted, press **Alt + V** to cycle the available tooltip pages. Hold **Left Shift** on a multiblock to see its structure. Charts on the irradiation boiler and mega turbine show their own switching keys. Fixed formulas, tables and matrices display directly. Node coordinates and direction reflect the item in hand. Ammo packs show their remaining rounds.

Look at the top of a compatible machine’s tooltip for terminal controls. Right-click the controller to manage the machine, a bound node to edit its settings or empty air to open recent machines.
