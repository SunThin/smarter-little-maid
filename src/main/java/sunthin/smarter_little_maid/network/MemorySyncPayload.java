package sunthin.smarter_little_maid.network;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import sunthin.smarter_little_maid.ai.Maintenance;
import sunthin.smarter_little_maid.data.MaidUuid;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 客户端 → 服务端：请求把指定女仆的记忆同步（用当前绑定的 AI 配置里的 memory.md 覆盖女仆 NBT）。
 */
public final class MemorySyncPayload {

    public final UUID maidUuid;

    public MemorySyncPayload(UUID maidUuid) {
        this.maidUuid = maidUuid;
    }

    public static void encode(MemorySyncPayload p, FriendlyByteBuf buf) {
        buf.writeUUID(p.maidUuid);
    }

    public static MemorySyncPayload decode(FriendlyByteBuf buf) {
        return new MemorySyncPayload(buf.readUUID());
    }

    public static void handle(MemorySyncPayload p, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null) {
                List<EntityMaid> maids = player.level().getEntitiesOfClass(
                        EntityMaid.class, player.getBoundingBox().inflate(64), m -> true);
                for (EntityMaid maid : maids) {
                    if (!player.getUUID().equals(maid.getOwnerUUID())) {
                        continue; // 只能同步自己的女仆
                    }
                    UUID stable = MaidUuid.get(maid);
                    if (stable != null && stable.equals(p.maidUuid)) {
                        Maintenance.syncMemory(maid);
                        break;
                    }
                }
            }
        });
        context.setPacketHandled(true);
    }
}
