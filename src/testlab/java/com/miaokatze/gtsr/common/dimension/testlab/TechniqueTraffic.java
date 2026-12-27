// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.util.concurrent.atomic.AtomicLongArray;

import net.minecraft.client.Minecraft;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.network.play.server.S12PacketEntityVelocity;
import net.minecraft.network.play.server.S14PacketEntity;
import net.minecraft.network.play.server.S18PacketEntityTeleport;
import net.minecraft.network.play.server.S19PacketEntityHeadLook;
import net.minecraft.network.play.server.S1CPacketEntityMetadata;
import net.minecraft.network.play.server.S29PacketSoundEffect;
import net.minecraft.network.play.server.S3FPacketCustomPayload;

import cpw.mods.fml.common.network.internal.FMLProxyPacket;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;

/** Read-only observation at a single point before vanilla packet handling. No payload bytes are retained. */
@SideOnly(Side.CLIENT)
final class TechniqueTraffic extends ChannelInboundHandlerAdapter {

    static final String COLUMNS = "combatN\tcombatB\tfictionN\tfictionB\tencounterN\tencounterB\twatchN\twatchB"
        + "\tpositionN\tpositionB\tvelocityN\tvelocityB\totherMetaN\totherMetaB\tcorpseN\tcorpseB"
        + "\tmovementN\tmovementB\tworldSoundN\tworldSoundB\tpacketN\tnearVelocityN\tnearVelocityB\totherPayloadN\totherPayloadB";
    private final AtomicLongArray counts = new AtomicLongArray(25);
    private final PacketBuffer scratch = new PacketBuffer(Unpooled.buffer(128));
    private final ChannelPipeline pipeline;
    private volatile int entity = -1;
    private volatile int receiver = -1;

    TechniqueTraffic(Minecraft mc) {
        NetworkManager manager = mc.thePlayer.sendQueue.getNetworkManager();
        pipeline = manager.channel()
            .pipeline();
        ChannelHandlerContext target = pipeline.context(manager);
        if (target == null) throw new IllegalStateException("Missing client packet handler");
        pipeline.addBefore(target.name(), "gtsr-technique-receipts", this);
    }

    void sample(int owner, int player) {
        receiver = player;
        entity = owner;
    }

    void close() {
        entity = -1;
        if (pipeline.context(this) != null) pipeline.remove(this);
    }

    @Override
    public void handlerRemoved(ChannelHandlerContext ctx) {
        scratch.release();
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object message) throws Exception {
        int current = entity;
        if (current >= 0) {
            counts.incrementAndGet(20);
            if (message instanceof S3FPacketCustomPayload p) {
                byte[] bytes = p.func_149168_d();
                if (bytes != null) count(p.func_149169_c(), bytes.length);
            } else if (message instanceof FMLProxyPacket p) {
                ByteBuf payload = p.payload();
                if (payload != null) count(p.channel(), payload.readableBytes());
            } else if (message instanceof S1CPacketEntityMetadata p) {
                if (p.func_149375_d() == current) measure(6, p);
                else {
                    measure(12, p);
                    // Subset of otherMeta. Count the whole packet containing the clock exactly once.
                    if (p.func_149376_c() != null) for (var value : p.func_149376_c()) {
                        if (value.getDataValueId() == 31 && value.getObject() instanceof Integer n && n < 0) {
                            add(14, scratch.readableBytes());
                            break;
                        }
                    }
                }
            } else if (message instanceof S14PacketEntity || message instanceof S18PacketEntityTeleport
                || message instanceof S19PacketEntityHeadLook) {
                    measure(16, (net.minecraft.network.Packet) message);
                } else if (message instanceof S29PacketSoundEffect p) {
                    measure(18, p);
                } else if (message instanceof S08PacketPlayerPosLook p) {
                    measure(8, p);
                } else if (message instanceof S12PacketEntityVelocity p) {
                    // Vanilla also sends velocities for changes to the ordinary motion of tracked mobs.
                    measure(p.func_149412_c() == receiver ? 10 : 21, p);
                }
        }
        ctx.fireChannelRead(message);
    }

    private void measure(int slot, net.minecraft.network.Packet packet) throws java.io.IOException {
        scratch.clear();
        packet.writePacketData(scratch);
        add(slot, scratch.readableBytes());
    }

    private void count(String id, int size) {
        if ("gtsr_combatfx".equals(id)) add(0, size);
        else if ("gtsr_fiction".equals(id)) add(2, size);
        else if ("gtsr_encounter".equals(id)) add(4, size);
        else add(23, size);
    }

    private void add(int slot, int bytes) {
        counts.incrementAndGet(slot);
        counts.addAndGet(slot + 1, bytes);
    }

    void append(StringBuilder out) {
        for (int i = 0; i < counts.length(); i++) out.append('\t')
            .append(counts.get(i));
    }
}
