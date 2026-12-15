package sunthin.smarter_little_maid.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import sunthin.smarter_little_maid.Smarter_little_maid;

import java.util.UUID;

/**
 * 客户端 → 服务端：请求把指定女仆的记忆同步（用当前绑定的 AI 配置里的 memory.md 覆盖女仆 NBT）。
 */
public record MemorySyncPayload(UUID maidUuid) implements CustomPacketPayload {

    public static final Type<MemorySyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Smarter_little_maid.MODID, "memory_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MemorySyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> buf.writeUUID(p.maidUuid),
            buf -> new MemorySyncPayload(buf.readUUID())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
