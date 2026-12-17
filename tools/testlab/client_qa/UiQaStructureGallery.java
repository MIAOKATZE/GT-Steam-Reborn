package audit;

import static audit.Mui2ClientQa.call;
import static audit.Mui2ClientQa.field;
import static audit.Mui2ClientQa.set;
import static audit.Mui2ClientQa.type;

import com.google.gson.JsonObject;
import java.io.BufferedWriter;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The gallery's two fixed GTNH 2.9.3 texture witnesses. Both machines build through the
 * installed controller's construct() and are checked by GregTech. No renderer or texture override.
 * The file uses the QA runner's SRG bridge, not the development Minecraft classpath.
 */
final class UiQaStructureGallery {
    private static final String LAB="com.miaokatze.gtsr.common.dimension.testlab.";
    private static final String CHANNEL="com.gtnewhorizon.structurelib.alignment.constructable.ChannelDataAccessor";
    private static final int Y=105;
    private final UiQaScript script;
    private final Mui2ClientQa qa;
    private Object world, controller, machine;
    private int x,z;
    private boolean mega;
    private String current;
    private double eyeX,eyeY,eyeZ;
    private float yaw,pitch;
    private final Map<Object,String> names=new HashMap<Object,String>();

    UiQaStructureGallery(UiQaScript script) {
        this.script=script;
        qa=script.q;
    }

    void execute(JsonObject step)throws Exception {
        String run=System.getProperty("gtsr.uiqa.ctmGallery");
        if(run==null || !run.equals(System.getProperty("miaotest.host.runId"))
                || !"gallery".equals(System.getProperty("gtsr.uiqa.mode")))
            throw new IllegalStateException("This fixture belongs only to the leased structure gallery");
        String stage=step.get("stage").getAsString();
        if("finish".equals(stage)) {
            // Both exhibits live exclusively in the fresh host-owned world. Let the normal
            // server stop and the owner's guarded world removal retire it as one unit.
            qa.check("ctm.only-owned-world",world==script.target("world") && owns(world),
                    "Both fixed stations are inside the disposable GTSR test dimension");
            return;
        }
        String kind=step.get("kind").getAsString();
        if("place".equals(stage)) {
            if(!("mega".equals(kind) && current==null || "hub".equals(kind) && "mega".equals(current)))
                throw new IllegalArgumentException("Expected a single turbine and a single hub, in order");
            current=kind;
            place();
            return;
        }
        if(!kind.equals(current))throw new IllegalStateException("No such active exhibit");
        if("inspect".equals(stage))inspect();
        else if("move".equals(stage))move(step.get("view").getAsString());
        else if("look".equals(stage))look();
        else if("capture".equals(stage))capture(step.get("name").getAsString());
        else throw new IllegalArgumentException(stage);
    }

    private boolean owns(Object level)throws Exception {
        return Boolean.TRUE.equals(call(type(LAB+"TestLabDimension"),"ownsWorld",level));
    }

    @SuppressWarnings({"unchecked","rawtypes"})
    private Object placeMachine(int dx,int dy,int dz,int id)throws Exception {
        Object tile=call(type(LAB+"TestLabFixtures"),"machine",world,x+dx,Y+dy,z+dz,id);
        Object south=Enum.valueOf((Class)type("net.minecraftforge.common.util.ForgeDirection"),"SOUTH");
        call(tile,"setFrontFacing",south);
        qa.check(current+".part."+id, call(tile,"getFrontFacing")==south && qa.number(call(tile,"getMetaTileID"))==id,
                "SOUTH @ "+dx+","+dy+","+dz);
        call(world,"markBlockForUpdate|func_147471_g",x+dx,Y+dy,z+dz);
        return tile;
    }

    private void place()throws Exception {
        world=script.target("world");
        if(!owns(world))throw new IllegalStateException("Refusing to touch a non-Testlab world");
        mega="mega".equals(current);
        x=mega?64:-96;z=mega?80:-96;
        Object player=qa.serverPlayer;
        call(player,"closeScreen|func_71053_j");
        flight(player);
        call(player,"sendPlayerAbilities|func_71016_p");
        call(player,"setPositionAndUpdate|func_70634_a",x+.5,Y+32d,z+9.5);
        call(world,"setWorldTime|func_72877_b",6000L);
        for(int a=(x-24)>>4;a<=((x+36)>>4);a++)for(int c=(z-80)>>4;c<=((z+2)>>4);c++)
            call(type(LAB+"TestLabFixtures"),"requireChunk",world,a,c);
        int meta=mega?14859:14753;
        controller=placeMachine(0,0,0,meta);
        machine=call(controller,"getMetaTileEntity");
        Object trigger=call(machine,"getStackForm",1L);
        call(type(CHANNEL),"setChannelData",trigger,"casing",mega?1:2);
        if(mega) {
            call(type(CHANNEL),"setChannelData",trigger,"length",1);
            call(type(CHANNEL),"setChannelData",trigger,"material",1);
            call(type(CHANNEL),"setChannelData",trigger,"glass",1);
        } else call(type(CHANNEL),"setChannelData",trigger,"height",14);
        call(machine,"construct",trigger,false);
        int[][] ports=mega?new int[][]{{-2,0,0,31},{-1,0,0,14952},{1,0,0,61},{2,0,0,14955}}
                :new int[][]{{-5,2,-5,14959},{5,2,-5,14960},{0,14,-3,14965}};
        for(int[] part:ports)placeMachine(part[0],part[1],part[2],part[3]);
        qa.record(current+".native-build",true,"Controller="+meta+", SOUTH, x="+x+", y="+Y+", z="+z+
                ", trigger="+trigger+", ports="+ports.length+"; no running or production action requested");
    }

    private static Method lookup(Object instance,String names)throws Exception {
        for(String name:names.split("\\|"))try {
            return instance.getClass().getMethod(name,int.class,int.class,int.class);
        } catch(NoSuchMethodException ignored) {}
        throw new NoSuchMethodException(names);
    }

    private void inspect()throws Exception {
        if(!owns(world)||world!=script.target("world"))throw new IllegalStateException("Station world changed");
        boolean valid=Boolean.TRUE.equals(call(type(LAB+"TestLabStructure"),"checkStructure",machine,controller));
        qa.record(current+".native-formation",valid,"GregTech checkStructure(true, controller), no fuel or mechanic override");
        Path out=Paths.get(System.getProperty("gtsr.uiqa.receipt")).getParent().resolve(current+"-actual.tsv");
        Method blockAt=lookup(world,"getBlock|func_147439_a"),metaAt=lookup(world,"getBlockMetadata|func_72805_g");
        Object registry=field(type("net.minecraft.block.Block"),"blockRegistry|field_149771_c");
        int total=0;
        try(BufferedWriter file=Files.newBufferedWriter(out,StandardCharsets.UTF_8)) {
            for(int dx=mega?-22:-7;dx<=(mega?33:7);dx++)for(int dy=mega?-3:-1;dy<=(mega?26:17);dy++)
            for(int dz=mega?-78:-7;dz<=0;dz++) {
                int px=x+dx,py=Y+dy,pz=z+dz;
                Object block=blockAt.invoke(world,px,py,pz);
                if(!names.containsKey(block))names.put(block,String.valueOf(call(registry,"getNameForObject|func_148750_c",block)));
                String name=names.get(block);
                if("minecraft:air".equals(name))continue;
                int meta=qa.number(metaAt.invoke(world,px,py,pz));
                if("gregtech:gt.blockmachines".equals(name))
                    meta=qa.number(call(call(world,"getTileEntity|func_147438_o",px,py,pz),"getMetaTileID"));
                if("gregtech:gt.blockframes".equals(name))
                    meta=qa.number(call(block,"getDamageValue|func_149643_k",world,px,py,pz));
                file.write(dx+"\t"+dy+"\t"+dz+"\t"+name+"\t"+meta+"\n");
                total++;
            }
        }
        qa.record(current+".block-count",total==(mega?30847:735),"Non-air blocks="+total+"; inspect "+out.getFileName());
    }

    private static void flight(Object player)throws Exception {
        Object caps=field(player,"capabilities|field_71075_bZ");
        set(caps,"allowFlying|field_75101_c",true);
        set(caps,"isFlying|field_75100_b",true);
    }

    private void pose(double a,double b,double c,double dist,double bearing,double elevation) {
        yaw=(float)(180-bearing);pitch=(float)elevation;
        double angle=Math.toRadians(bearing),slope=Math.toRadians(elevation);
        eyeX=x+.5+a+dist*Math.cos(slope)*Math.sin(angle);
        eyeY=Y+.5+b+dist*Math.sin(slope);
        eyeZ=z+.5+c+dist*Math.cos(slope)*Math.cos(angle);
    }

    private void move(String view)throws Exception {
        if(!owns(world))throw new IllegalStateException("Not the fixture dimension");
        switch(current+"-"+view) {
            case "mega-overview":pose(5.5,11.5,-39,101,35,25);break;
            case "mega-glass":pose(13,10,-4,18,20,8);break;
            case "mega-shell":pose(24,11,-15,25,61,19);break;
            case "mega-gear":pose(16,4,-2,11,25,11);break;
            case "mega-face":pose(0,1,0,9,15,10);break;
            case "hub-overview":pose(0,8,-3.5,27,35,25);break;
            case "hub-pipe":pose(1,9,-3,11,29,18);break;
            case "hub-frame":pose(4,14,-2,9,28,18);break;
            case "hub-face":pose(0,1,0,8,12,9);break;
            default:throw new IllegalArgumentException(view);
        }
        Object player=qa.serverPlayer;
        flight(player);
        call(player,"sendPlayerAbilities|func_71016_p");
        call(field(player,"playerNetServerHandler|field_71135_a"),"setPlayerLocation|func_147364_a",eyeX,eyeY-1.62,eyeZ,yaw,pitch);
    }

    private void look()throws Exception {
        Object player=script.target("player");
        flight(player);
        set(player,"rotationYaw|field_70177_z",yaw);
        set(player,"prevRotationYaw|field_70126_B",yaw);
        set(player,"rotationPitch|field_70125_A",pitch);
        set(player,"prevRotationPitch|field_70127_C",pitch);
        Object opts=field(qa.mc,"gameSettings|field_71474_y");
        set(opts,"hideGUI|field_74319_N",true);
        set(opts,"clouds|field_74345_l",false);
        set(opts,"thirdPersonView|field_74320_O",0);
        set(opts,"fovSetting|field_74334_X",52f);
    }

    private double coord(Object player,String fieldName)throws Exception {
        return ((Number)field(player,fieldName)).doubleValue();
    }

    private void capture(String name)throws Exception {
        Object player=script.target("player");
        double px=coord(player,"posX|field_70165_t"),py=coord(player,"posY|field_70163_u"),pz=coord(player,"posZ|field_70161_v");
        double ry=coord(player,"rotationYaw|field_70177_z"),rp=coord(player,"rotationPitch|field_70125_A");
        qa.record(name+".view", Math.abs(px-eyeX)<.25 && Math.abs(py-eyeY)<2 && Math.abs(pz-eyeZ)<.25
                && Math.abs(ry-yaw)<.5 && Math.abs(rp-pitch)<.5 && field(qa.mc,"currentScreen|field_71462_r")==null,
                String.format(Locale.ROOT,"player=(%.3f, %.3f, %.3f), yaw=%.2f pitch=%.2f FOV=52",px,py,pz,ry,rp));
        qa.shot(name);
    }
}
