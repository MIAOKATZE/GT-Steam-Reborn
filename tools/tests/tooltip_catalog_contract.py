"""Run the production tooltip catalog/handler against bounded registry seams, without Minecraft or GL.

Run gradlew exportContractClasspath once after changing dependencies or production classes.
The seams test ownership, adjacent metadata, fluid decoding, NBT preservation and brand rules.
They do not establish that the real game registered every optional generated form or rendered the UI.
"""
from pathlib import Path
import argparse
import os
import json
import re
import subprocess
import unicodedata

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'build/rc2-tooltip-contract'
SOURCE = ROOT / 'src/main/java/com/miaokatze/gtsr/client/tooltip'
JAVA = OUT / 'src'
CLASSES = OUT / 'classes'
JAVA.mkdir(parents=True, exist_ok=True)
CLASSES.mkdir(exist_ok=True)

def source(relative):
    return (ROOT / 'src/main/java/com/miaokatze/gtsr' / relative).read_text(encoding='utf-8')

def strings(text):
    return re.findall(r'"([^"\n]+)"', text)

def string_array(text, name):
    return strings(re.search(r'\b' + name + r'\s*=\s*\{([^}]+)\}', text).group(1))

item_names = re.findall(r'\.setAndRegister\([\s\S]*?,\s*"([^"]+)"\s*,\s*true\)', source('loader/ItemLoader.java'))
lore = source('common/dimension/prosperity/lore/LoreRegistry.java')
legacy_relics = strings(re.search(r'for \(String id : new String\[\] \{([^}]+)\}', lore).group(1))
new_relics = string_array(source('common/dimension/prosperity/lore/HistoryProgress.java'), 'NEW_RELICS')
standalone_lore = re.findall(r'GameRegistry\.registerItem\(\w+,\s*"([^"]+)"\s*\);', lore)
assert set(standalone_lore) == {'ProsperityHistory', 'DimensionalHeterogeneousCore', 'CausalFragment'}
assert len(legacy_relics) == 8 and len(new_relics) == 27
item_names += standalone_lore + ['ProsperityRelic_' + name for name in legacy_relics + new_relics]
echo_source = source('common/dimension/prosperity/lore/EchoTrophy.java')
echo_trophies = {name.lower(): group for name, group in
                 re.findall(r'^\s+([A-Z_]+)\("([a-z]+)"\)[,;]', echo_source, re.MULTILINE)}
assert len(echo_trophies) == 8 and 'EchoTrophy.register();' in lore
assert set(echo_trophies).isdisjoint(legacy_relics + new_relics)
item_names += ['EchoTrophy_' + name for name in echo_trophies]
for name in echo_trophies:
    icon = ROOT / 'src/main/resources/assets/gtsr/textures/items/lore' / (name + '.png')
    assert icon.read_bytes()[16:24] == (16).to_bytes(4, 'big') * 2, icon
center = source('common/items/CenterModuleItems.java')
assert 'GameRegistry.registerItem(instance, "ore_integration_module");' in center
item_names.append('ore_integration_module')
weapons = source('common/weapons/PortableWeapons.java')
guns, packs = string_array(weapons, 'w'), string_array(weapons, 'a')
cells = re.findall(r'GameRegistry\.registerItem\(ammo\[k\.id\],\s*"([^"]+)"\s*\);', weapons)
assert cells == ['ContainmentAmmo'] and 'PortableContainment' in guns
armory = guns + packs + ['Mimic' + name for name in packs] + cells
assert len(armory) == 12
for language in ('zh_CN', 'en_US'):
    catalog = json.loads((ROOT / f'src/main/resources/assets/gtsr/tooltip/{language}.json').read_text(encoding='utf-8'))
    pages = [page for page in catalog['items'] if page['id'].startswith(('weapon.', 'ammo.'))]
    assert sorted(page['owner']['item'] for page in pages) == sorted('gtsr:' + name for name in armory), language
    for page in pages:
        name = page['owner']['item'].removeprefix('gtsr:')
        # Packs use damage as remaining rounds. The stackable cell has no such state.
        pack = name not in guns + cells
        assert page['owner'].get('meta') == (None if pack else 0), name
        for tier, blocks in page['tiers'].items():
            reads = [b['type'] for b in blocks if b['type'] in ('ammo', 'damage')]
            if name in guns:
                text = json.dumps(blocks, ensure_ascii=False)
                assert not re.search(
                    r'崩垣|巢识|缄王|因果观测者|逆模因|天外神庭|Rampart Breaker|Hive Mind|Silent King|Causal Observer|Antimemetic|Celestial Court'
                    r'|遗迹生物|Prosperity Ruins', text, re.I), (language, name, tier)
                assert not re.search(r'当前键位|队友|友伤|装填时间|附魔|左键开火|右键瞄准|enchantments|reload time|friendly fire|teammate|harm allies',text,re.I)
                keys = [b['text'] for b in blocks if b.get('binding') == 'weaponKeys']
                assert len(keys) == 1 and '[key:%1$s]' in keys[0] and '[key:%3$s]' not in keys[0]
                assert ('[key:%2$s]' in keys[0]) == (name != 'PortableContainment')
                live = [b['binding'] for b in blocks if b['type'] == 'dynamic']
                tables = ['weapon.stats'] if tier != 'quick' else []
                assert live == tables, (language, name, tier, live)
                assert not re.search(r'引爆|过热|散热|热锁|遥爆|分裂|Fuse|Heat lock|Cooling|trigger after|splits within', text, re.I)
                if name in ('PortableLM12', 'PortableT20', 'PortableQLZ04') and tier != 'quick':
                    cols = next(b['columns'] for b in blocks if b.get('binding') == 'weapon.stats')
                    assert cols[:4] == (['模式', '伤害/发', '射速 (发/秒)', '穿甲 (点)'] if language == 'zh_CN'
                                        else ['Mode', 'Dmg/shot', 'Shots/s', 'Armor pen.'])
                    assert '%5$s' not in text and 'RPM' not in text and '发/分' not in text
            if name in ('PortableContainment', 'ContainmentAmmo'):
                text = json.dumps(blocks, ensure_ascii=False)
                assert not re.search(r'\[key:[RV]\]|能量|energy|弹药节约|Ammunition Conservation', text, re.I), text
            if pack or name == 'PortableContainment':
                assert reads == ['ammo'], (language, name, tier)
            elif name in ('PortableLM12', 'PortableT20', 'PortableQLZ04'):
                assert reads == ['damage'], (language, name, tier)
            else:
                assert not reads, (language, name, tier)
item_names += armory
assert len(item_names) == len(set(item_names)) == 83

block_names = re.findall(r'GameRegistry\s*\.registerBlock\([\s\S]*?"([^"]+)"\s*\)', source('loader/BlockLoader.java'))
assert len(block_names) == 38
steam_components = re.findall(r'BlocksGTSR[.](\w+) = registerSteamComponent', source('loader/BlockLoader.java'))
assert len(steam_components) == 7
block_names += [name[0].upper() + name[1:] for name in steam_components]
ruins = source('common/dimension/prosperity/architecture/RuinsArchitecture.java')
ruins_names = re.findall(r'register\("([^"]+)"', ruins) + string_array(ruins, 'metal') + string_array(ruins, 'stone')
stairs = re.search(r'for \(String id : new String\[\] \{([^}]+)\}\) \{\s*register\(id \+ "_stairs"', ruins)
ruins_names += [name + '_stairs' for name in strings(stairs.group(1))]
assert len(ruins_names) == len(set(ruins_names)) == 37
block_names += ['Ruins_' + name for name in ruins_names]
royal_names = re.findall(r'register\("([^"]+)"', source('common/dimension/prosperity/architecture/RoyalArchitecture.java'))
assert len(royal_names) == 19
block_names += ['Royal_' + name for name in royal_names]
remaster = source('common/dimension/prosperity/remaster/RemasterBlocks.java')
remaster_names = ['fiction_starter', 'fiction_witness_pedestal']
for number in re.findall(r'register\(block(\d+)\(\)\)', remaster):
    name = re.search(r'private static RemasterBlock block' + number + r'\(\) \{\s*return new RemasterBlock\(\s*"gtsr:([^"]+)"', remaster).group(1)
    remaster_names.append(name)
assert len(remaster_names) == len(set(remaster_names)) == 24
block_names += remaster_names
material_document = json.loads((ROOT / 'src/main/resources/assets/gtsr/critical/materials.json').read_text(encoding='utf-8'))
assert len(material_document['definitions']) == 65
block_names += ['critical_' + name for name in material_document['definitions']]
block_names += ['SealedChest', 'UnsealedChest', 'RuinMechanism', 'SpacetimeAltarCore', 'critical_render_anchor']
assert len(block_names) == len(set(block_names)) == 195
inventory = {'independent_items': item_names, 'block_declarations': block_names}
(OUT / 'declaration-inventory.json').write_text(json.dumps(inventory, ensure_ascii=False, indent=2), encoding='utf-8')
inventory_rows = ['item\t' + name for name in item_names]
inventory_rows += ['block\t' + name + ('\tremaster' if name in remaster_names else '') for name in block_names]
inventory_file = OUT / 'declaration-inventory.tsv'
inventory_file.write_text('\n'.join(inventory_rows), encoding='utf-8')

stubs = {
    'net.minecraft.item.Item': 'public class Item { public net.minecraft.block.Block block; }',
    'net.minecraft.item.ItemStack': '''public class ItemStack {
 public final Item item; public final int damage; public Object nbt;
 public net.minecraftforge.fluids.Fluid fluid; public gregtech.api.objects.ItemData data;
 public ItemStack(Item i,int d){item=i;damage=d;} public Item getItem(){return item;}
 public int getItemDamage(){return damage;}
 public ItemStack copy(){ItemStack copy=new ItemStack(item,damage);copy.nbt=nbt;copy.fluid=fluid;copy.data=data;return copy;}
}''',
    'net.minecraft.block.Block': '''public class Block {
 public int light; public static Block getBlockFromItem(net.minecraft.item.Item i){return i.block;}
 public int getLightValue(){return light;}
}''',
    'net.minecraft.block.BlockFalling': 'public class BlockFalling extends Block {}',
    'net.minecraft.init.Blocks': 'public class Blocks { public static final net.minecraft.block.Block air=new net.minecraft.block.Block(); }',
    'net.minecraftforge.fluids.Fluid': '''public class Fluid {
 private final int id; public Fluid(int value){id=value;} public int getID(){return id;}
}''',
    'net.minecraftforge.fluids.FluidStack': '''public class FluidStack {
 public int amount=1000; private final Fluid fluid; public FluidStack(Fluid value){fluid=value;} public Fluid getFluid(){return fluid;}
}''',
    'gregtech.api.enums.Materials': '''public class Materials {
 public net.minecraftforge.fluids.Fluid fluid;
 public net.minecraftforge.fluids.FluidStack getFluid(int amount){return fluid==null?null:new net.minecraftforge.fluids.FluidStack(fluid);}
 public net.minecraftforge.fluids.FluidStack getGas(int amount){return getFluid(amount);}
}''',
    'gregtech.api.enums.OrePrefixes': 'public enum OrePrefixes {dust,cell}',
    'gregtech.api.enums.ItemList': '''public enum ItemList { Display_Fluid,Cell_Universal_Fluid;
 public final net.minecraft.item.Item item=new net.minecraft.item.Item();
 public boolean hasBeenSet(){return true;} public net.minecraft.item.Item getItem(){return item;}
}''',
    'gregtech.api.objects.ItemData': '''public class ItemData {
 public gregtech.api.enums.OrePrefixes mPrefix; public MaterialStack mMaterial;
 public ItemData(gregtech.api.enums.Materials material,gregtech.api.enums.OrePrefixes prefix){mMaterial=new MaterialStack(material);mPrefix=prefix;}
 public static class MaterialStack {public gregtech.api.enums.Materials mMaterial;
 public MaterialStack(gregtech.api.enums.Materials value){mMaterial=value;}}
}''',
    'gregtech.api.util.GTOreDictUnificator': '''public class GTOreDictUnificator {
 public static gregtech.api.objects.ItemData getItemData(net.minecraft.item.ItemStack stack){return stack.data;}
}''',
    'gregtech.api.util.GTUtility': '''public class GTUtility {public static String getColoredTierNameFromTier(byte tier){return "";}
 public static net.minecraftforge.fluids.FluidStack getFluidFromContainerOrFluidDisplay(net.minecraft.item.ItemStack stack){
 if(stack.item instanceof net.minecraftforge.fluids.IFluidContainerItem) stack.nbt="probe";
 return getFluidFromDisplayStack(stack);}
 public static net.minecraftforge.fluids.FluidStack getFluidFromDisplayStack(net.minecraft.item.ItemStack stack){
 return stack.fluid==null?null:new net.minecraftforge.fluids.FluidStack(stack.fluid);}
 public static net.minecraftforge.fluids.FluidStack getFluidForFilledItem(net.minecraft.item.ItemStack stack,boolean check){
 return stack.item!=gregtech.api.enums.ItemList.Cell_Universal_Fluid.getItem()||stack.fluid==null?null:new net.minecraftforge.fluids.FluidStack(stack.fluid);}
}''',
    'net.minecraftforge.fluids.IFluidContainerItem': 'public interface IFluidContainerItem {}',
    'codechicken.nei.item.ItemFluidDisplay': '''public class ItemFluidDisplay extends net.minecraft.item.Item {
 public static final ItemFluidDisplay INSTANCE=new ItemFluidDisplay();
 public net.minecraftforge.fluids.FluidStack getFluid(net.minecraft.item.ItemStack stack){
 return gregtech.api.util.GTUtility.getFluidFromDisplayStack(stack);}
}''',
    'com.miaokatze.gtsr.common.dimension.prosperity.fluid.MaterialCell': '''public class MaterialCell extends net.minecraft.item.Item {
 public boolean hasContainerItem(net.minecraft.item.ItemStack stack){return stack.fluid!=null;}
}''',
    'com.miaokatze.gtsr.common.isotope.IsotopeMaterials': '''public class IsotopeMaterials {
 public static final net.minecraftforge.fluids.Fluid heavy=new net.minecraftforge.fluids.Fluid(321);
 public static void forEachActiveFluid(java.util.function.Consumer<net.minecraftforge.fluids.Fluid> accept){
 accept.accept(heavy);}
 public static net.minecraftforge.fluids.Fluid radioactiveFluid;
 public static boolean radioactive(net.minecraftforge.fluids.FluidStack s){return s!=null&&s.getFluid()==radioactiveFluid;}
}''',
    'com.miaokatze.gtsr.register.GTSRItemOrderCatalog': '''public class GTSRItemOrderCatalog {
 public static final java.util.List<net.minecraft.item.ItemStack> ITEMS=new java.util.ArrayList<>();
 public static java.util.List<net.minecraft.item.ItemStack> generatedDimensionItems(){return ITEMS;}
 public static boolean isOwnedIndustrialDust(net.minecraft.item.ItemStack stack){
 return ITEMS.contains(stack)&&stack.data!=null&&stack.data.mPrefix!=gregtech.api.enums.OrePrefixes.cell;}
}''',
    'com.miaokatze.gtsr.common.api.enums.GTSRItemList': '''public enum GTSRItemList {Machine;
 public net.minecraft.item.Item item; public int meta;
 public boolean hasBeenSet(){return item!=null;} public net.minecraft.item.Item getItem(){return item;}
 public int getMeta(){return meta;}
}''',
    'com.miaokatze.gtsr.common.critical.CriticalMaterialCatalog': '''public class CriticalMaterialCatalog {
 public enum Usage { MANUAL_LOOM_ONLY, SHARED_LOOM_AND_AUTOMATIC, AUTOMATIC_BODY_ONLY, LEGACY_V1, FROZEN_ONLY, ORPHAN, GT_CONTROLLER_MARKER }
 public static CriticalMaterialCatalog current(){return new CriticalMaterialCatalog();}
 public Usage usage(String id){return Usage.valueOf(id);}
}''',
    'com.miaokatze.gtsr.common.critical.CriticalMaterials': '''public class CriticalMaterials {
 public static class MaterialBlock extends net.minecraft.block.Block {public String materialId;}
}''',
    'com.miaokatze.gtsr.common.dimension.prosperity.air.GTSRProsperityAirMaterials': '''public class GTSRProsperityAirMaterials {
 public static gregtech.api.enums.Materials WastesSigh,ThickGrease,MetalGrit,UmbralMire,SanzuResidualSteam,WitheredBreath,AbyssalObsession;
}''',
    'com.miaokatze.gtsr.common.dimension.prosperity.lore.ItemProsperityRelic': 'public class ItemProsperityRelic extends net.minecraft.item.Item {}',
    'com.miaokatze.gtsr.common.dimension.prosperity.lore.ItemProsperityJournal': 'public class ItemProsperityJournal extends ItemProsperityRelic {}',
    'com.miaokatze.gtsr.common.dimension.prosperity.lore.ItemOathFragment': 'public class ItemOathFragment extends ItemProsperityRelic {}',
    'com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry': '''public class LoreRegistry {
 public static final java.util.Map<String,net.minecraft.item.Item> RELICS=new java.util.HashMap<>();
}''',
    'com.miaokatze.gtsr.common.dimension.prosperity.lore.NavigatorNetwork': 'public class NavigatorNetwork {public static final String RELIC_ID="navigator";}',
    'com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterBlock': '''public class RemasterBlock extends net.minecraft.block.Block {
 public boolean interactive; public boolean isInteractive(){return interactive;}
}''',
    'com.miaokatze.gtsr.common.dimension.prosperity.remaster.FictionPedestalBlock': 'public class FictionPedestalBlock extends RemasterBlock {}',
    'net.minecraft.util.EnumChatFormatting': '''public enum EnumChatFormatting {BOLD,GRAY,YELLOW,AQUA,GREEN,WHITE,GOLD,LIGHT_PURPLE,RED;
 public static String getTextWithoutFormattingCodes(String value){return value.replaceAll("§[0-9a-fk-or]", "");}
 public String toString(){return "";}
}''',
    'net.minecraft.util.StatCollector': 'public class StatCollector {public static String translateToLocalFormatted(String key,Object... args){return key;}public static String translateToLocal(String key){return key;}}',
    'com.miaokatze.gtsr.common.util.GTSRUtils': '''public class GTSRUtils {
 public static String getAddedByLine(){return "§fAdded by: §bGT§a-§6Steam§c-§9Reborn";}
}''',
    'net.minecraftforge.common.MinecraftForge': '''public class MinecraftForge {
 public static final Bus EVENT_BUS=new Bus(); public static class Bus {public int count; public void register(Object o){count++;}}
}''',
    'net.minecraftforge.event.entity.player.ItemTooltipEvent': '''public class ItemTooltipEvent {public net.minecraft.entity.player.EntityPlayer entityPlayer;
 public net.minecraft.item.ItemStack itemStack; public java.util.List<String> toolTip=new java.util.ArrayList<>();
 public ItemTooltipEvent(net.minecraft.item.ItemStack stack){itemStack=stack;}
}''',
    'cpw.mods.fml.common.eventhandler.EventPriority': 'public enum EventPriority {LOWEST}',
    'cpw.mods.fml.common.eventhandler.SubscribeEvent': 'public @interface SubscribeEvent {EventPriority priority();}',
    'com.miaokatze.gtsr.common.critical.CriticalMachineState': '''public class CriticalMachineState {
 public static boolean supportsV2Kind(CriticalMachineKind kind){return kind==CriticalMachineKind.SOLAR||kind==CriticalMachineKind.SUN;}
}''',
    'gregtech.api.util.MultiblockTooltipBuilder': '''public class MultiblockTooltipBuilder {
 public final java.util.List<String> infos=new java.util.ArrayList<>();
 public MultiblockTooltipBuilder addInfo(String value){infos.add(net.minecraft.util.EnumChatFormatting.getTextWithoutFormattingCodes(value));return this;}
 public MultiblockTooltipBuilder addMachineType(String value){return this;}
 public MultiblockTooltipBuilder toolTipFinisher(String... value){return this;}
 public MultiblockTooltipBuilder addSeparator(){return this;}
 public MultiblockTooltipBuilder beginStructureBlock(Object... value){return this;}
 public MultiblockTooltipBuilder addController(String value){return this;}
 public MultiblockTooltipBuilder addStructureInfo(String value){return this;}
 public MultiblockTooltipBuilder addInputBus(String value){return this;}
 public MultiblockTooltipBuilder addInputHatch(String value){return this;}
 public MultiblockTooltipBuilder addOutputBus(String value){return this;}
 public MultiblockTooltipBuilder addOutputHatch(String value){return this;}
 public MultiblockTooltipBuilder addEnergyHatch(String value){return this;}
}''',
}
stubs.update({
 'gregtech.api.enums.GTValues': """public class GTValues {
 public static final long[] V = new long[16];
 static { V[VoltageIndex.MAX]=Integer.MAX_VALUE; }
 }""",
 'com.miaokatze.gtsr.common.api.enums.ControllerRevision': """public class ControllerRevision {public static String originalName(String name){return name;}
 public static ControllerRevision byMeta(int meta){return null;}
 public GTSRItemList activeItem(){return null;} public int oldId(){return -1;}
 }""",
 'gregtech.common.blocks.ItemMachines': """public class ItemMachines {
 public static gregtech.api.interfaces.metatileentity.IMetaTileEntity getMetaTileEntity(net.minecraft.item.ItemStack s){return null;}
 }""",
 'com.miaokatze.gtsr.client.tooltip.GTSRReviewedPages': """public class GTSRReviewedPages {
 static boolean appendItem(Object stack,Object lines){return false;}
 }""",
})
# Forge exposes public fields on this identifier, rather than record accessors.
stubs['cpw.mods.fml.common.registry.GameRegistry'] = '''public class GameRegistry {
 private static final java.util.Map<net.minecraft.item.Item,UniqueIdentifier> IDS=new java.util.IdentityHashMap<>();
 public static UniqueIdentifier findUniqueIdentifierFor(net.minecraft.item.Item i){return IDS.get(i);}
 public static void bind(net.minecraft.item.Item i,String mod,String name){IDS.put(i,new UniqueIdentifier(mod,name));}
 public static class UniqueIdentifier {public final String modId,name; public UniqueIdentifier(String m,String n){modId=m;name=n;}}
}'''

for name, body in stubs.items():
    package, simple = name.rsplit('.', 1)
    path = JAVA / Path(*package.split('.')) / (simple + '.java')
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text('package ' + package + ';\n' + body, encoding='utf-8')

contract = JAVA / 'com/miaokatze/gtsr/client/tooltip/TooltipContract.java'
contract.parent.mkdir(parents=True, exist_ok=True)
contract.write_text('''package com.miaokatze.gtsr.client.tooltip;
import java.util.*;
import net.minecraft.item.*;
import net.minecraftforge.fluids.*;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.*;
import gregtech.api.objects.ItemData;
import com.miaokatze.gtsr.register.GTSRItemOrderCatalog;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.util.GTSRUtils;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
public final class TooltipContract {
 static int assertions;
 static void check(boolean condition,String message){assertions++;if(!condition)throw new AssertionError(message);}
 static ItemStack own(String name){Item item=new Item();GameRegistry.bind(item,"gtsr",name);return new ItemStack(item,0);}
 public static void main(String[] args) throws Exception {
  Item shared=new Item();Item machine=new Item();
  GameRegistry.bind(shared,"gregtech","meta");GameRegistry.bind(machine,"gregtech","machines");
  GTSRItemList.Machine.item=machine;GTSRItemList.Machine.meta=42;
  List<ItemStack> generated=GTSRItemOrderCatalog.ITEMS;
  // 40 full dusts; 64 fluid/gas definitions x cell and display.
  int meta=100;
  String[] airFields={"WastesSigh","ThickGrease","MetalGrit","UmbralMire","SanzuResidualSteam","WitheredBreath","AbyssalObsession"};
  for(int index=0;index<104;index++){
   Materials material=new Materials();material.fluid=new Fluid(index+1);
   if(index>=97) com.miaokatze.gtsr.common.dimension.prosperity.air.GTSRProsperityAirMaterials.class.getField(airFields[index-97]).set(null,material);
   if(index<40){
    ItemStack stack=new ItemStack(shared,meta++);stack.data=new ItemData(material,OrePrefixes.dust);generated.add(stack);}
   else {
    ItemStack cell=new ItemStack(ItemList.Cell_Universal_Fluid.getItem(),0);cell.fluid=material.fluid;generated.add(cell);
    ItemStack display=new ItemStack(ItemList.Display_Fluid.getItem(),material.fluid.getID());display.fluid=material.fluid;generated.add(display);
   }
  }
  GTSRTooltipCatalog.initialize();
  Fluid heavy=com.miaokatze.gtsr.common.isotope.IsotopeMaterials.heavy;
  Item standard=new com.miaokatze.gtsr.common.dimension.prosperity.fluid.MaterialCell();
  for(Item item:new Item[]{standard,ItemList.Cell_Universal_Fluid.getItem(),ItemList.Display_Fluid.getItem(),codechicken.nei.item.ItemFluidDisplay.INSTANCE}){
   ItemStack view=new ItemStack(item,heavy.getID());view.fluid=heavy;
   check(GTSRTooltipCatalog.descriptionKeys(view).isEmpty(),"no generic fluid instructions");
  }
  ItemStack molten=new ItemStack(standard,2);molten.fluid=heavy;
  check(GTSRTooltipCatalog.descriptionKeys(molten).isEmpty(),"no molten cell boilerplate");
  check(GTSRTooltipCatalog.descriptionKeys(new ItemStack(standard,3))==null,"unbound slot is not a fluid");

  for(ItemStack stack:generated) check(GTSRTooltipCatalog.descriptionKeys(stack)!=null,"generated form coverage");
  String[] routes={"wastes","grease","grit","mire","sanzu","withered"};
  for(int i=0;i<routes.length;i++) for(int kind=0;kind<2;kind++){
   java.util.List<String> lines=GTSRTooltipCatalog.descriptionKeys(generated.get(154+2*i+kind));
   if(kind==0){check(lines.isEmpty(),"no cell instructions");continue;}
   check(lines.contains("gtsr.tooltip.catalog.air."+routes[i]+".source") && lines.contains("gtsr.tooltip.catalog.air."+routes[i]+".use"),"display identifies route "+routes[i]);
  }
  check(GTSRTooltipCatalog.descriptionKeys(generated.get(166)).isEmpty(),"no abyssal cell instructions");
  check(GTSRTooltipCatalog.descriptionKeys(generated.get(167)).contains("gtsr.tooltip.catalog.abyssal_material"),"abyssal purpose");
  check(generated.size()==168,"104 material fixture count");
  check(GTSRTooltipCatalog.descriptionKeys(new ItemStack(shared,99))==null,"adjacent GT meta rejected");
  check(GTSRTooltipCatalog.descriptionKeys(new ItemStack(machine,41))==null,"adjacent machine meta rejected");
  check(GTSRTooltipCatalog.descriptionKeys(new ItemStack(machine,42))!=null,"exact machine included");
  ItemStack emptyCell=new ItemStack(ItemList.Cell_Universal_Fluid.getItem(),0);
  check(GTSRTooltipCatalog.descriptionKeys(emptyCell)==null,"empty native cell stays foreign");
  emptyCell.fluid=new Fluid(12345);
  check(GTSRTooltipCatalog.descriptionKeys(emptyCell)==null,"foreign fluid native cell stays untouched");
  ItemStack display=generated.stream().filter(s->s.item==ItemList.Display_Fluid.getItem()).findFirst().orElseThrow();
  ItemStack spoof=new ItemStack(display.item,display.damage);spoof.fluid=new Fluid(display.damage);
  check(GTSRTooltipCatalog.descriptionKeys(spoof)==null,"same fluid ID with foreign object rejected");
  spoof.fluid=null;check(GTSRTooltipCatalog.descriptionKeys(spoof)==null,"invalid fluid display rejected");
  spoof.fluid=display.fluid;
  check(GTSRTooltipCatalog.descriptionKeys(spoof)!=null,"exact real fluid accepted");
  Item foreign=new Item();GameRegistry.bind(foreign,"other","IrradiatedMoonDust");
  ItemStack foreignStack=new ItemStack(foreign,0);
  check(GTSRTooltipCatalog.descriptionKeys(foreignStack)==null,"foreign same-name item rejected");
  class Container extends Item implements IFluidContainerItem {}
  ItemStack radioactive=new ItemStack(new Container(),0);
  radioactive.fluid=com.miaokatze.gtsr.common.isotope.IsotopeMaterials.radioactiveFluid=new Fluid(12346);
  ItemTooltipEvent tooltip=new ItemTooltipEvent(radioactive);
  new GTSRTooltipHandler().onTooltip(tooltip);
  new GTSRTooltipHandler().onTooltip(tooltip);
  check(tooltip.toolTip.equals(List.of("GTPP.core.GT_Tooltip_Radioactive")),"single radiation warning");
  check(radioactive.nbt==null,"fluid lookup must only mutate a copy");
  int items=0,blocks=0;
  for(String row:java.nio.file.Files.readAllLines(java.nio.file.Path.of(args[0]))){
   String[] fields=row.split("\\t");ItemStack stack=own(fields[1]);
   if(fields[0].equals("block")){
    blocks++;stack.item.block=fields.length>2?new com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterBlock():new net.minecraft.block.Block();
    if(fields[1].startsWith("critical_")&&!fields[1].equals("critical_render_anchor")){
     var material=new com.miaokatze.gtsr.common.critical.CriticalMaterials.MaterialBlock();material.materialId="LEGACY_V1";stack.item.block=material;
    }
   }else{items++;}
   check(GTSRTooltipCatalog.descriptionKeys(stack)!=null,"actual declaration guard: "+fields[1]);
   ItemTooltipEvent declaration=new ItemTooltipEvent(stack);declaration.toolTip.add("original "+fields[1]);
   new GTSRTooltipHandler().onTooltip(declaration);
   check(declaration.toolTip.contains(GTSRUtils.getAddedByLine()),"actual declaration brand: "+fields[1]);
   for(String key:GTSRTooltipCatalog.descriptionKeys(stack)) check(java.nio.file.Files.readString(java.nio.file.Path.of(args[1])).contains(key+"="),"translated declaration use");
  }
  check(items==83&&blocks==195,"real static declaration inventory");
  for(int variant=0;variant<4;variant++){
   ItemStack base=own("RunawaySingularity");base.item.block=new net.minecraft.block.Block();
   ItemTooltipEvent node=new ItemTooltipEvent(new ItemStack(base.item,variant));
   node.toolTip.add("original variant "+variant);new GTSRTooltipHandler().onTooltip(node);
   check(node.toolTip.equals(List.of("original variant "+variant,GTSRUtils.getAddedByLine())),"singularity meta remains independent");
  }
  for(String usage: new String[]{"MANUAL_LOOM_ONLY","SHARED_LOOM_AND_AUTOMATIC","AUTOMATIC_BODY_ONLY","LEGACY_V1","FROZEN_ONLY","ORPHAN","GT_CONTROLLER_MARKER"}){
   ItemStack stack=own("critical_"+usage);
   var block=new com.miaokatze.gtsr.common.critical.CriticalMaterials.MaterialBlock();block.materialId=usage;stack.item.block=block;
   check(GTSRTooltipCatalog.descriptionKeys(stack).contains("gtsr.tooltip.catalog.critical."+usage.toLowerCase(Locale.ROOT)),"critical usage");
  }
  String brand=GTSRUtils.getAddedByLine(),plain="Added by: GT-Steam-Reborn";
  List<String> lines=new ArrayList<>(List.of("dynamic: 123 NBT",plain,"lore "+plain,brand,"author GT-Steam-Reborn"));
  GTSRTooltipHandler.normalizeBrand(lines,brand);
  check(lines.size()==4&&lines.get(1).equals(brand),"duplicate complete brand normalized");
  check(lines.contains("lore "+plain)&&lines.contains("author GT-Steam-Reborn"),"partial lines retained");
  GTSRTooltipHandler.normalizeBrand(lines,brand);check(lines.size()==4,"brand normalization idempotent");
  GTSRTooltipHandler.register();GTSRTooltipHandler.register();
  check(net.minecraftforge.common.MinecraftForge.EVENT_BUS.count==1,"one registration");
  ItemStack dust=own("IrradiatedMoonDust");Object nbt=new Object();dust.nbt=nbt;
  ItemTooltipEvent event=new ItemTooltipEvent(dust);event.toolTip.add("dynamic: 123 NBT");
  GTSRTooltipHandler handler=new GTSRTooltipHandler();handler.onTooltip(event);int count=event.toolTip.size();handler.onTooltip(event);
  check(event.toolTip.size()==count,"event additive lines idempotent");
  check(event.toolTip.get(0).equals("dynamic: 123 NBT")&&dust.nbt==nbt&&dust.damage==0,"original lines/NBT/meta retained");
  check(event.toolTip.contains("gtsr.tooltip.catalog.irradiated_unused"),"irradiated use limit");
  ItemTooltipEvent external=new ItemTooltipEvent(foreignStack);external.toolTip.add(plain);handler.onTooltip(external);
  check(external.toolTip.equals(List.of(plain)),"foreign tooltip fully untouched");
  System.out.println("PASS "+assertions+" assertions; production catalog/handler with registry seams (no game/UI)");
 }
}
''', encoding='utf-8')

ledger = json.loads((ROOT / 'src/main/resources/assets/gtsr/industrial/r6-recipes.json').read_text(encoding='utf-8'))
assert len(ledger['materials']) == 97
assert sum(m['phase'] == 'dust' for m in ledger['materials']) == 40
assert sum(m['phase'] == 'fluid' for m in ledger['materials']) == 47
assert sum(m['phase'] == 'gas' for m in ledger['materials']) == 10

languages = []
trophy_lines = {f'item.prosperity.{item}.{part}'
                for item, parts in (('causal_fragment', ('source', 'use', 'effect')),
                                    ('heterogeneous_core', ('source',)))
                for part in parts}
trophy_lines.update(f'item.prosperity.{item}.{part}' for item in echo_trophies for part in ('name', 'detail'))
trophy_lines.update(f'item.prosperity.trophy.{group}.source' for group in echo_trophies.values())
observer_lines = {'echo.name.do-02', 'lore.chapter.causal_observer.title',
                  'gtsr.causal_observer.started', 'achievement.gtsr.defeat.do-02.desc',
                  'item.prosperity.causal_fragment.source'}
fragment_lines = {'item.prosperity.causal_fragment.name', 'lore.entry.items.causal_fragment.title',
                  'gtsr.court.invitation'}
watched_lines = trophy_lines | observer_lines | fragment_lines
for locale in ('zh_CN', 'en_US'):
    entries = {}
    for line in (ROOT / f'src/main/resources/assets/gtsr/lang/{locale}.lang').read_text(encoding='utf-8').splitlines():
        if line.startswith('gtsr.tooltip.catalog.') or line.partition('=')[0] in watched_lines:
            key, value = line.split('=', 1)
            assert key not in entries, f'duplicate {locale}: {key}'
            assert value.strip(), f'empty {locale}: {key}'
            if key in trophy_lines:
                # Vanilla item tooltips do not wrap the lines supplied by addInformation.
                assert sum(2 if unicodedata.east_asian_width(c) in 'WF' else 1 for c in value) <= 48, (locale, key)
            entries[key] = value
    assert watched_lines <= entries.keys(), (locale, watched_lines - entries.keys())
    for key in observer_lines:
        assert entries['echo.name.do-02'] in entries[key], (locale, key)
    fragment = entries['item.prosperity.causal_fragment.name']
    assert entries['lore.entry.items.causal_fragment.title'] == fragment, locale
    assert fragment in entries['gtsr.court.invitation'], locale
    languages.append(entries)
assert languages[0].keys() == languages[1].keys()
assert all(f'gtsr.tooltip.catalog.air.{route}.{field}' in languages[0]
           for route in ('wastes', 'grease', 'grit', 'mire', 'sanzu', 'withered') for field in ('source', 'use'))

for path in SOURCE.glob('*.java'):
    implementation = path.read_text(encoding='utf-8')
    assert not re.search(r'\.(?:setTag|setTagCompound|setItemDamage|setInteger|setString)\s*\(', implementation), path
    assert '.stackTagCompound' not in implementation, path

sources = sorted(JAVA.rglob('*.java')) + [SOURCE / (name + '.java')
                                         for name in ('GTSRTooltipCatalog', 'GTSRTooltipHandler')]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--classpath-file', type=Path, default=ROOT / 'build/task03-compile-classpath.txt')
exported = parser.parse_args().classpath_file.read_text(encoding='utf-8-sig').strip()
dependencies = [path for path in exported.split(os.pathsep) if 'jabel-javac-plugin' not in path]
cp = os.pathsep.join([str(ROOT / 'build/classes/java/main'), *dependencies])
args = OUT / 'catalog.args'
args.write_text(
    chr(10).join('"' + str(value).replace(chr(92), '/') + '"'
                 for value in ['-proc:none', '-cp', cp, '-d', CLASSES, *sources]), encoding='utf-8')
subprocess.run(['javac', '-encoding', 'UTF-8', '@' + str(args)], cwd=ROOT, check=True)
result = subprocess.run(['java', '-cp', str(CLASSES) + os.pathsep + cp, 'com.miaokatze.gtsr.client.tooltip.TooltipContract',
                         str(inventory_file), str(ROOT / 'src/main/resources/assets/gtsr/lang/en_US.lang')],
                        cwd=ROOT, check=True, text=True, stdout=subprocess.PIPE)
summary = result.stdout + f'PASS {len(item_names)} independent item / 195 block declarations; 97 industrial + 7 native material declarations; {len(languages[0])} bilingual keys\n'
(OUT / 'result.txt').write_text(summary, encoding='utf-8')
print(summary, end='')
