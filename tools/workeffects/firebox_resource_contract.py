"""Exercise the current renderer and sprite composition with GT and Modernity PNG bytes.

Minecraft world, atlas and tessellation APIs are stubbed. The harness runs the
production block, sprite and heat renderer through multiple resource reloads.
"""

import argparse
import json
from pathlib import Path
import re
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "src/main/java/com/miaokatze/gtsr"
PACKAGE = JAVA / "client/workeffects"
ICON_PATH = "assets/gregtech/textures/blocks/iconsets/"
NATIVE = ("BRONZE", "STEEL", "TITANIUM", "TUNGSTENSTEEL")
CASINGS = ("MACHINE_CASING_FROST_PROOF", "MACHINE_CASING_CLEAN_STAINLESSSTEEL",
           "MACHINE_CASING_ROBUST_TUNGSTENSTEEL")

STUBS = r'''
class ResourceLocation {
    final String domain,path;
    ResourceLocation(String domain,String path) { this.domain=domain;this.path=path; }
    ResourceLocation(String name) { this(name.contains(":") ? name.split(":",2)[0] : "minecraft",
        name.substring(name.indexOf(':')+1)); }
    String getResourcePath() { return path; }
    String getResourceDomain() { return domain; }
    public String toString() { return domain+":"+path; }
}
class JsonObject {}
class Logger { void warn(String message,Object... args) { throw new AssertionError(message); } }
class LogManager { static Logger getLogger(Class<?> type) { return new Logger(); } }
interface IMetadataSection {}
interface IResource {
    InputStream getInputStream() throws IOException;
    default boolean hasMetadata() { return false; }
    default IMetadataSection getMetadata(String key) { return null; }
}
interface IResourceManager { Resource getResource(ResourceLocation location) throws IOException; }
interface IReloadableResourceManager extends IResourceManager {
    void registerReloadListener(IResourceManagerReloadListener listener);
}
interface IResourceManagerReloadListener { void onResourceManagerReload(IResourceManager manager); }
record Resource(Path path) implements IResource {
    public InputStream getInputStream() throws IOException { return Files.newInputStream(path); }
}
class Resources implements IReloadableResourceManager {
    Path base,foreground;
    public Resource getResource(ResourceLocation location) {
        return new Resource(location.domain.equals("gtsr") && location.path.equals("workeffects/firebox_grate.png") ? foreground :
            base.resolve(location.path.substring(location.path.lastIndexOf('/')+1)));
    }
    public void registerReloadListener(IResourceManagerReloadListener listener) { listener.onResourceManagerReload(this); }
}
interface IIcon {}
interface IIconRegister { default IIcon registerIcon(String name) { throw new AssertionError(name); } }
class TextureAtlasSprite implements IIcon {
    int width,height;
    List<int[][]> frames;
    TextureAtlasSprite(String name) {}
    boolean hasCustomLoader(IResourceManager manager,ResourceLocation location) { return false; }
    boolean load(IResourceManager manager,ResourceLocation location) { return false; }
    void setFramesTextureData(List<int[][]> frames) { this.frames=frames; }
    int getFrameCount() { return frames==null ? 0 : frames.size(); }
    int[][] getFrameTextureData(int i) { return frames.get(i); }
    void generateMipmaps(int levels) {
        if (getFrameTextureData(0).length != levels + 1) throw new AssertionError("Missing mipmap slots");
    }
}
class TextureMap implements IIconRegister {
    final Map<String,TextureAtlasSprite> sprites=new LinkedHashMap<>();
    boolean setTextureEntry(String name,TextureAtlasSprite sprite) { return sprites.putIfAbsent(name,sprite)==null; }
    IIcon getTextureExtry(String name) { return sprites.get(name); }
}
enum BlockIcons implements IIcon {
    MACHINE_CASING_FROST_PROOF,MACHINE_CASING_CLEAN_STAINLESSSTEEL,MACHINE_CASING_ROBUST_TUNGSTENSTEEL;
    IIcon getIcon() { return this; }
}
class MaterialCasings { static final MaterialCasings INSTANCE=new MaterialCasings(); }
class Materials {
    // The tested GT .277 MaterialsInit#setARGB colors.
    static final Materials Aluminium=new Materials(128,200,240);
    static final Materials StainlessSteel=new Materials(200,200,220);
    static final Materials TungstenSteel=new Materials(100,100,160);
    final short[] rgba;
    Materials(int red,int green,int blue) { rgba=new short[] {(short)red,(short)green,(short)blue,0}; }
    short[] getRGBA() { return rgba; }
}
enum Dyes {
    MACHINE_METAL;
    int toInt() { return 0xffffff; }
}
class GregTechAPI {
    static final Block sBlockCasings2=new Block();
    static boolean isMachineBlock(Block block,int meta) { return false; }
    static void causeMachineUpdate(World world,int x,int y,int z) {}
}
class BlocksGTSR {
    static final BlockSteamComponent aluminiumFirebox=new BlockSteamComponent(BlockSteamComponent.Palette.ALUMINIUM,
        BlockSteamComponent.Shape.FIREBOX);
    static final BlockSteamComponent stainlessSteelFirebox=new BlockSteamComponent(BlockSteamComponent.Palette.STAINLESS_STEEL,
        BlockSteamComponent.Shape.FIREBOX);
}
class Minecraft {
    static final Minecraft SINGLE=new Minecraft();
    final TextureManager textures=new TextureManager();
    Entity renderViewEntity;
    Entity thePlayer=new Entity();
    World theWorld=new World();
    Resources resources=new Resources();
    static Minecraft getMinecraft() { return SINGLE; }
    IResourceManager getResourceManager() { return resources; }
    TextureManager getTextureManager() { return textures; }
}
class MachineVisualClient {
    enum Quality { STANDARD,OFF }
    static Quality activeQuality=Quality.STANDARD;
    static Quality quality() { return activeQuality; }
}
class MinecraftForge {
    static final EventBus EVENT_BUS=new EventBus();
    static class EventBus {
        WorkEffectRenderer listener;
        void register(WorkEffectRenderer listener) { this.listener=listener; }
    }
}
class Entity { double posX,posY,posZ,lastTickPosX,lastTickPosY,lastTickPosZ; }
class TextureManager { ResourceLocation last; void bindTexture(ResourceLocation location) { last=location; } }
class Frustrum {
    static boolean visible=true;
    void setPosition(double x,double y,double z) {}
    boolean isBoxInFrustum(double x,double y,double z,double right,double top,double back) { return visible; }
}
class RenderWorldLastEvent { float partialTicks; }
interface IBlockAccess { int getBlockMetadata(int x,int y,int z); }
class World implements IBlockAccess {
    int material,reads;
    boolean loaded=true,exposed=true;
    final Block firebox=new Block();
    int getHeight() { return 256; }
    boolean blockExists(int x,int y,int z) { reads++;return loaded; }
    Block getBlock(int x,int y,int z) { reads++;return firebox; }
    public int getBlockMetadata(int x,int y,int z) { reads++;return material; }
}
class Block {
    static final Object soundTypeMetal=new Object();
    IIcon blockIcon;
    Block() {}
    Block(MaterialCasings material) {}
    void setBlockName(String name) {}
    void setHardness(float hardness) {}
    void setResistance(float resistance) {}
    void setHarvestLevel(String tool,int level) {}
    void setStepSound(Object sound) {}
    public int getRenderType() { return 42; }
    public void onBlockAdded(World world,int x,int y,int z) {}
    public void breakBlock(World world,int x,int y,int z,Block block,int meta) {}
    public void registerBlockIcons(IIconRegister register) {}
    public IIcon getIcon(int side,int meta) { return null; }
    public IIcon getIcon(IBlockAccess world,int x,int y,int z,int side) { return getIcon(side,world.getBlockMetadata(x,y,z)); }
    public int getRenderColor(int meta) { return 0xffffff; }
    public int colorMultiplier(IBlockAccess world,int x,int y,int z) { return getRenderColor(world.getBlockMetadata(x,y,z)); }
    boolean shouldSideBeRendered(World world,int x,int y,int z,int side) { world.reads++;return world.exposed; }
}
class FireboxEffects {
    static final int MATERIAL_COUNT=6;
    static int material(Block block,int meta) { return meta; }
}
class FireboxFrame {
    static final int INSTALL=0,WORKING=1,IDLE=2,REMOVE=3;
    int x,y,z,chunkX,chunkZ,operation;
    long session=1,generation=1,sequence;
    boolean working;
    int[] cells;
}
class VirtualStructureFrame {
    static boolean newer(long session,long generation,long sequence,long[] previous) {
        return previous==null || previous[0]==session &&
            (previous[1]<generation || previous[1]==generation && previous[2]<sequence);
    }
}
class CoordinatePacker {
    static long pack(int x,int y,int z) { return ((long)x & 0xffffffL)<<32 | ((long)z & 0xffffffL)<<8 | y; }
}
class LongOpenHashSet extends HashSet<Long> {}
class Tessellator {
    static final Tessellator instance=new Tessellator();
    final List<double[]> vertices=new ArrayList<>();
    void startDrawingQuads() {}
    void setBrightness(int brightness) { if(brightness!=0x00f000f0) throw new AssertionError("Dim grate"); }
    void setColorOpaque_F(float a,float b,float c) {}
    void setNormal(float a,float b,float c) {}
    void draw() {}
    void addVertexWithUV(double x,double y,double z,double u,double v) { vertices.add(new double[]{x,y,z,u,v}); }
}
class GL11 {
    static final int GL_ENABLE_BIT=1,GL_DEPTH_BUFFER_BIT=2,GL_COLOR_BUFFER_BIT=4,GL_LIGHTING_BIT=8,
        GL_TEXTURE_BIT=16,GL_CURRENT_BIT=32,GL_POLYGON_BIT=64;
    static final int GL_ALL_ATTRIB_BITS=1,GL_LIGHTING=2,GL_DEPTH_TEST=3,GL_BLEND=4,GL_SRC_ALPHA=5,
        GL_ONE_MINUS_SRC_ALPHA=6,GL_ALPHA_TEST=7,GL_GREATER=8,GL_POLYGON_OFFSET_FILL=9,GL_TEXTURE_2D=10;
    static void glPushMatrix() {}
    static void glPopMatrix() {}
    static void glPushAttrib(int i) {}
    static void glPopAttrib() {}
    static void glDisable(int i) {}
    static void glEnable(int i) {}
    static void glDepthMask(boolean b) {}
    static void glBlendFunc(int a,int b) {}
    static void glAlphaFunc(int a,float b) {}
    static void glPolygonOffset(float a,float b) {}
}
class FireboxResourceContract {
    static final Minecraft MC=Minecraft.getMinecraft();
    record Component(BlockSteamComponent block,String name,String detail,BlockIcons casing,int rgb) {}
    static final BlockSteamComponent.Palette ALUMINIUM=BlockSteamComponent.Palette.ALUMINIUM;
    static final BlockSteamComponent.Palette STAINLESS=BlockSteamComponent.Palette.STAINLESS_STEEL;
    static final BlockSteamComponent.Shape PIPE=BlockSteamComponent.Shape.PIPE;
    static final BlockSteamComponent.Shape GEARBOX=BlockSteamComponent.Shape.GEARBOX;
    static final BlockIcons ALUMINIUM_CASING=BlockIcons.MACHINE_CASING_FROST_PROOF;
    static final BlockIcons STAINLESS_CASING=BlockIcons.MACHINE_CASING_CLEAN_STAINLESSSTEEL;
    static final List<Component> COMPONENTS=List.of(
        new Component(new BlockSteamComponent(ALUMINIUM,PIPE),"AluminiumPipeCasing","PIPE",ALUMINIUM_CASING,0x80c8f0),
        new Component(new BlockSteamComponent(ALUMINIUM,GEARBOX),"AluminiumGearbox","GEARBOX",ALUMINIUM_CASING,0x80c8f0),
        new Component(BlocksGTSR.aluminiumFirebox,"AluminiumFirebox","FIREBOX",ALUMINIUM_CASING,0),
        new Component(new BlockSteamComponent(STAINLESS,PIPE),"StainlessSteelPipeCasing","PIPE",STAINLESS_CASING,0xc8c8dc),
        new Component(new BlockSteamComponent(STAINLESS,GEARBOX),"StainlessSteelGearbox","GEARBOX",STAINLESS_CASING,0xc8c8dc),
        new Component(BlocksGTSR.stainlessSteelFirebox,"StainlessSteelFirebox","FIREBOX",STAINLESS_CASING,0),
        new Component(new BlockTungstenSteelGearbox(),"TungstenSteelGearbox","GEARBOX",
            BlockIcons.MACHINE_CASING_ROBUST_TUNGSTENSTEEL,0x6464a0)
    );
    static void check(boolean result,String message) { if (!result) throw new AssertionError(message); }
    static boolean detail(Component component,boolean modernity,int x,int y) {
        if (modernity) return y>=4 && y<=11 && (component.block.isFirebox() ? x>=3 && x<=12 : x>=4 && x<=11);
        return switch(component.detail) {
            case "GEARBOX" -> x>=3 && x<=12 && y>=3 && y<=12;
            case "FIREBOX" -> x>=2 && x<=13 && y>=2 && y<=13;
            default -> throw new AssertionError(component.detail);
        };
    }
    static int expectedMetal(int pixel,int metal) {
        return expectedTint(pixel,metal,255);
    }
    static int expectedPipe(int pixel,int metal) {
        int shade=luma(pixel), output=pixel&0xff000000;
        for (int shift=0;shift<=16;shift+=8) {
            int target=(metal>>shift)&255;
            double value=shade<=128 ? target*shade/128.0 : target+(255-target)*(shade-128)/127.0;
            output|=(int)Math.round(value)<<shift;
        }
        return output;
    }
    static int luma(int pixel) {
        int red=(pixel>>16)&255,green=(pixel>>8)&255,blue=pixel&255;
        return (77*red+150*green+29*blue+128)/256;
    }
    static int expectedTint(int pixel,int color,int lightness) {
        int shade=luma(pixel);
        int output=pixel&0xff000000;
        for (int shift=0;shift<=16;shift+=8) {
            int channel=lightness==0 ? shade : Math.min(255,(shade*((color>>shift)&255)+lightness/2)/lightness);
            output|=channel<<shift;
        }
        return output;
    }
    static boolean modernityFireboxRim(int x,int y) {
        return x>=2 && x<=13 && (y>=3 && y<=12 || (y==2 || y==13) && (x==2 || x==3 || x==12 || x==13));
    }
    static void verifyAtlas(TextureMap atlas,Path pack,boolean modernity,Path output) throws IOException {
        Resources resources=MC.resources;
        resources.base=pack;
        if (output!=null) Files.createDirectories(output);
        BufferedImage solidSteel=ImageIO.read(pack.resolve("MACHINE_CASING_SOLID_STEEL.png").toFile());
        BufferedImage bronzePipe=ImageIO.read(pack.resolve("MACHINE_CASING_PIPE_BRONZE.png").toFile());
        BufferedImage titaniumPipe=ImageIO.read(pack.resolve("MACHINE_CASING_PIPE_TITANIUM.png").toFile());
        for (Component component : COMPONENTS) {
            BlockSteamComponent block=component.block;
            check(block.registryName().equals(component.name),"Registered identity "+component.name);
            check(block.getRenderType()==GregTechAPI.sBlockCasings2.getRenderType(),"GT casing renderer "+component.name);
            TextureAtlasSprite sprite=(TextureAtlasSprite)block.getIcon(2,0);
            check(atlas.sprites.containsValue(sprite),"GT casing uses registered atlas tile "+component.name);
            ResourceLocation location=new ResourceLocation("gtsr",component.name);
            check(sprite.hasCustomLoader(resources,location) && !sprite.load(resources,location),
                "Reloaded custom sprite must continue to normal atlas stitching");
            sprite.generateMipmaps(4);
            BufferedImage casing=ImageIO.read(pack.resolve(component.casing.name()+".png").toFile());
            BufferedImage source=ImageIO.read(pack.resolve("MACHINE_CASING_"+component.detail+"_STEEL.png").toFile());
            check(sprite.width==16 && sprite.height==16,"Actual GT tile dimensions "+component.name);
            int[] pixels=sprite.getFrameTextureData(0)[0];
            for (int y=0;y<16;y++) for (int x=0;x<16;x++) {
                int expected=casing.getRGB(x,y);
                if (component.detail.equals("PIPE")) {
                    int steel=source.getRGB(x,y);
                    if (modernity && x>=3 && x<=12 && y>=3 && y<=12) {
                        // The bore pixels have identical RGBA in all three upstream pipe materials.
                        boolean bare=steel==bronzePipe.getRGB(x,y) && steel==titaniumPipe.getRGB(x,y);
                        expected=bare ? steel : expectedPipe(steel,component.rgb);
                    } else if (!modernity && steel!=solidSteel.getRGB(x,y)) {
                        // The upstream steel casing isolates the three pipes, including both ends.
                        double reflectance=Math.min(240,112+Math.round(luma(steel)*7/8.0))/255.0;
                        int shade=(int)Math.round(luma(expected)*reflectance);
                        expected=expectedTint(steel&0xff000000|shade*0x010101,component.rgb,luma(component.rgb));
                        check(luma(pixels[y*16+x])<luma(casing.getRGB(x,y)),
                            "Horizontal pipe must stay darker than the local casing at "+x+", "+y);
                    }
                } else if (detail(component,modernity,x,y)) {
                    int steel=source.getRGB(x,y);
                    expected=block.isFirebox() ? steel : expectedMetal(steel,component.rgb);
                } else if (modernity && block.isFirebox() && modernityFireboxRim(x,y)) {
                    expected=expectedTint(source.getRGB(x,y),expected,luma(expected));
                }
                check(pixels[y*16+x]==expected,component.name+" wrong pixel ("+x+", "+y+") in "+pack);
            }
            for (int side=0;side<6;side++) {
                IIcon expected=block.isFirebox() && side<2 ? component.casing.getIcon() : sprite;
                check(block.getIcon(side,0)==expected,"Inventory face "+side+" of "+component.name);
                check(block.getIcon(MC.theWorld,0,0,0,side)==expected,"Placed face "+side+" of "+component.name);
            }
            if (output!=null) {
                BufferedImage image=new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB);
                image.setRGB(0,0,16,16,pixels,0,16);
                ImageIO.write(image,"PNG",output.resolve(component.name+".png").toFile());
            }
        }
        System.out.println("PASS seven component atlas tiles, all texels and item/placed face selection: "+pack);
    }
    static FireboxFrame frame(int owner,int material,int operation,long sequence,boolean working) {
        FireboxFrame frame=new FireboxFrame();
        frame.x=owner;
        frame.cells=operation==FireboxFrame.INSTALL ? new int[]{material<<16} : new int[0];
        frame.operation=operation;frame.sequence=sequence;frame.working=working;
        return frame;
    }
    static List<double[]> render() {
        Tessellator.instance.vertices.clear();
        MinecraftForge.EVENT_BUS.listener.render(new RenderWorldLastEvent());
        return Tessellator.instance.vertices;
    }
    static void verifyFaces(BufferedImage foreground,List<double[]> vertices,int expectedPixels) {
        check(!vertices.isEmpty(),"Working record must submit exposed firebox sides");
        boolean[][][] covered=new boolean[4][16][16];
        for (int i=0;i<vertices.size();i+=4) {
            double[] a=vertices.get(i),c=vertices.get(i+2);
            check((a[0]==c[0])!=(a[2]==c[2]),"Each foreground quad must use exactly one vertical block side");
            int face=a[2]==c[2] ? (a[2]==0 ? 0 : 1) : (a[0]==0 ? 2 : 3);
            for (int y=0;y<16;y++) for (int x=0;x<16;x++) {
                double u=(x+.5)/16,v=(y+.5)/16;
                if (u>=Math.min(a[3],c[3]) && u<Math.max(a[3],c[3]) &&
                    v>=Math.min(a[4],c[4]) && v<Math.max(a[4],c[4])) {
                    check(!covered[face][y][x],"Aperture texel submitted twice");
                    covered[face][y][x]=true;
                }
            }
            for (int j=0;j<4;j++) {
                double[] v=vertices.get(i+j);
                check(Math.abs(v[1]-(1-v[4]))<1e-12,"Geometry must be cropped with foreground UV");
            }
        }
        for (int face=0;face<4;face++) for (int y=0;y<16;y++) for (int x=0;x<16;x++) {
            boolean opening=(foreground.getRGB(x,y)>>>24)!=0 && (expectedPixels==48 || y>=5 && y<=10);
            check(covered[face][y][x]==opening,"Incorrect heat texel on face "+face+" at ("+x+", "+y+")");
        }
        check(MC.textures.last.domain.equals("gtsr"),"Heat foreground remains separate from the block texture");
    }
    static void pack(Path pack,BufferedImage foreground,int expectedPixels) {
        Resources resources=MC.resources;
        resources.base=pack;
        MinecraftForge.EVENT_BUS.listener.onResourceManagerReload(resources);
        World world=MC.theWorld;
        for (int material=0;material<6;material++) {
            WorkEffectRenderer.clear();
            world.material=material;
            WorkEffectRenderer.accept(frame(0,material,FireboxFrame.INSTALL,1,false),world);
            check(render().isEmpty(),"Idle must not render");
            WorkEffectRenderer.accept(frame(0,material,FireboxFrame.WORKING,2,true),world);
            verifyFaces(foreground,render(),expectedPixels);
            MachineVisualClient.activeQuality=MachineVisualClient.Quality.OFF;
            check(render().isEmpty(),"OFF quality must stop all submissions from an installed working owner");
            MachineVisualClient.activeQuality=MachineVisualClient.Quality.STANDARD;
            verifyFaces(foreground,render(),expectedPixels);
            WorkEffectRenderer.accept(frame(1,material,FireboxFrame.INSTALL,1,true),world);
            verifyFaces(foreground,render(),expectedPixels);
            world.exposed=false;
            check(render().isEmpty(),"Occluded sides must not render");
            world.exposed=true;
            verifyFaces(foreground,render(),expectedPixels);
            world.loaded=false;
            check(render().isEmpty(),"Unloaded sections must not render");
            world.loaded=true;
            Frustrum.visible=false;
            int reads=world.reads;
            check(render().isEmpty(),"Camera-culled sections must not render");
            check(world.reads==reads,"Camera culling must skip all world block lookups");
            Frustrum.visible=true;
            verifyFaces(foreground,render(),expectedPixels);
            world.material=(material+1)%6;
            check(render().isEmpty(),"Replaced block identity must not render stale heat");
            world.material=material;
            WorkEffectRenderer.accept(frame(0,material,FireboxFrame.IDLE,3,false),world);
            verifyFaces(foreground,render(),expectedPixels);
            WorkEffectRenderer.accept(frame(1,material,FireboxFrame.REMOVE,2,false),world);
            WorkEffectRenderer.accept(frame(0,material,FireboxFrame.WORKING,2,true),world);
            check(render().isEmpty(),"Removed or stale working frames must not draw");
        }
        System.out.println("PASS six material slots, "+expectedPixels+" pixels per side: "+pack);
    }
    public static void main(String[] args) throws Exception {
        Resources resources=MC.resources;
        resources.foreground=Paths.get(args[0]);
        resources.base=Paths.get(args[1]);
        BufferedImage foreground=ImageIO.read(resources.foreground.toFile());
        WorkEffectRenderer.listen();
        TextureMap atlas=new TextureMap();
        for (Component component : COMPONENTS) component.block.registerBlockIcons(atlas);
        check(atlas.sprites.size()==COMPONENTS.size(),"One stitched tile per component");
        Path atlasOutput=Paths.get(args[3]);
        verifyAtlas(atlas,Paths.get(args[1]),false,atlasOutput.resolve("native"));
        pack(Paths.get(args[1]),foreground,48);
        verifyAtlas(atlas,Paths.get(args[2]),true,atlasOutput.resolve("modernity"));
        pack(Paths.get(args[2]),foreground,36);
        verifyAtlas(atlas,Paths.get(args[1]),false,null);
        pack(Paths.get(args[1]),foreground,48);
        WorkEffectRenderer.clear();
        check(render().isEmpty(),"World unload must clear all owners");
        System.out.println("PASS live source renderer/sprite contract; Minecraft/GPU=NOT_RUN");
    }
}
'''


def java_body(path, public_class=None):
    source = re.sub(r"(?m)^package .*;\s*|^import .*;\s*|^[ \t]*@SideOnly.*\s*|^\s*@SubscribeEvent\s*",
                    "", path.read_text(encoding="utf-8"))
    if public_class is not None:
        source = source.replace("public final class " + public_class, "final class " + public_class)
    return source


def read_textures(pack, names):
    if pack.is_dir():
        return {name: (pack / ICON_PATH / name).read_bytes()
                for name in names if (pack / ICON_PATH / name).is_file()}
    with zipfile.ZipFile(pack) as archive:
        paths = set(archive.namelist())
        return {name: archive.read(ICON_PATH + name) for name in names if ICON_PATH + name in paths}


def write_textures(gt_jar, packs, native_out, modernity_out):
    names = [f"MACHINE_CASING_FIREBOX_{material}" for material in NATIVE] + list(CASINGS)
    names.extend(("MACHINE_CASING_PIPE_STEEL", "MACHINE_CASING_GEARBOX_STEEL", "MACHINE_CASING_SOLID_STEEL",
                  "MACHINE_CASING_PIPE_BRONZE", "MACHINE_CASING_PIPE_TITANIUM"))
    pngs = [name + ".png" for name in names]
    native = read_textures(gt_jar, pngs)
    effective = native.copy()
    for pack in packs:
        effective.update(read_textures(pack, pngs))
    for png in pngs:
        (native_out / png).write_bytes(native[png])
        (modernity_out / png).write_bytes(effective[png])


def selected_packs(options):
    setting = next(line.partition(":")[2] for line in options.read_text(encoding="utf-8-sig").splitlines()
                   if line.startswith("resourcePacks:"))
    return [options.parent / "resourcepacks" / name for name in json.loads(setting)]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--gt", type=Path, required=True)
    resource_pack = parser.add_mutually_exclusive_group(required=True)
    resource_pack.add_argument("--modernity", type=Path, help="Single Modernity resource pack")
    resource_pack.add_argument("--reference-options", type=Path,
                               help="Minecraft options.txt selecting the Modernity stack in effective order")
    parser.add_argument("--source", type=Path, default=PACKAGE / "WorkEffectRenderer.java")
    parser.add_argument("--jar", type=Path, help="Optional candidate jar whose foreground resource is checked")
    parser.add_argument("--out", type=Path, default=ROOT / "build/firebox-resource-contract")
    args = parser.parse_args()
    foreground_name = "assets/gtsr/workeffects/firebox_grate.png"
    foreground = ROOT / "src/main/resources" / foreground_name
    if args.jar:
        with zipfile.ZipFile(args.jar) as archive:
            assert archive.read(foreground_name) == foreground.read_bytes(), "Candidate foreground differs from source"
    native = args.out / "native"
    modernity = args.out / "modernity"
    native.mkdir(parents=True, exist_ok=True)
    modernity.mkdir(parents=True, exist_ok=True)
    packs = selected_packs(args.reference_options) if args.reference_options else [args.modernity]
    write_textures(args.gt, packs, native, modernity)
    renderer = java_body(args.source, "WorkEffectRenderer")
    mask = java_body(PACKAGE / "FireboxGrateMask.java")
    sprite = java_body(JAVA / "client/machinevisual/SteamComponentSprite.java", "SteamComponentSprite")
    sprite = re.sub(r"\bShape\b", "BlockSteamComponent.Shape", sprite)
    block = java_body(JAVA / "common/blocks/BlockSteamComponent.java")
    gearbox = java_body(JAVA / "common/blocks/BlockTungstenSteelGearbox.java", "BlockTungstenSteelGearbox")
    block = block.replace("public class BlockSteamComponent", "class BlockSteamComponent")
    header = ("import java.awt.image.*;import java.io.*;import java.lang.reflect.*;"
              "import java.nio.file.*;import java.util.*;import javax.imageio.*;\n")
    java = args.out / "FireboxResourceContract.java"
    java.write_text(header + renderer + mask + sprite + block + gearbox + STUBS, encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(args.out), str(java)], check=True)
    subprocess.run(["java", "-cp", str(args.out), "FireboxResourceContract", str(foreground), str(native), str(modernity),
                    str(args.out / "atlas")], check=True)


if __name__ == "__main__":
    main()
