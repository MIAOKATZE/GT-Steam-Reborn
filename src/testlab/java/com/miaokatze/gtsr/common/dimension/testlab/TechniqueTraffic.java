// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.util.concurrent.atomic.AtomicLongArray;

import net.minecraft.client.Minecraft;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.server.S1CPacketEntityMetadata;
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

    static final String COLUMNS = "combatN\tcombatB\tfictionN\tfictionB\tencounterN\tencounterB\twatchN\twatchB";
    private final AtomicLongArray counts = new AtomicLongArray(8);
    private final PacketBuffer metadata = new PacketBuffer(Unpooled.buffer(128));
    private final ChannelPipeline pipeline;
    private volatile int entity = -1;

    TechniqueTraffic(Minecraft mc) {
        NetworkManager manager = mc.thePlayer.sendQueue.getNetworkManager();
        pipeline = manager.channel()
            .pipeline();
        ChannelHandlerContext target = pipeline.context(manager);
        if (target == null) throw new IllegalStateException("Missing client packet handler");
        pipeline.addBefore(target.name(), "gtsr-technique-receipts", this);
    }

    void sample(int owner) {
        entity = owner;
    }

    void close() {
        entity = -1;
        if (pipeline.context(this) != null) pipeline.remove(this);
    }

    @Override
    public void handlerRemoved(ChannelHandlerContext ctx) {
        metadata.release();
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object message) throws Exception {
        int current = entity;
        if (current >= 0) {
            if (message instanceof S3FPacketCustomPayload p) {
                byte[] bytes = p.func_149168_d();
                if (bytes != null) count(p.func_149169_c(), bytes.length);
            } else if (message instanceof FMLProxyPacket p) {
                ByteBuf payload = p.payload();
                if (payload != null) count(p.channel(), payload.readableBytes());
            } else if (message instanceof S1CPacketEntityMetadata p && p.func_149375_d() == current) {
                metadata.clear();
                p.writePacketData(metadata);
                add(6, metadata.readableBytes());
            }
        }
        ctx.fireChannelRead(message);
    }

    private void count(String id, int size) {
        if ("gtsr_combatfx".equals(id)) add(0, size);
        else if ("gtsr_fiction".equals(id)) add(2, size);
        else if ("gtsr_encounter".equals(id)) add(4, size);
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
