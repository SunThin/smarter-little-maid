package sunthin.smarter_little_maid.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import sunthin.smarter_little_maid.inventory.ChecklistMenu;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：点货单界面滚轮滚动，服务端据此改变主存储区 / 下方区的滚动窗口。
 */
public record ScrollChecklistPayload(int mainDelta, int keepDelta) {

    public static void encode(ScrollChecklistPayload p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.mainDelta);
        buf.writeVarInt(p.keepDelta);
    }

    public static ScrollChecklistPayload decode(FriendlyByteBuf buf) {
        return new ScrollChecklistPayload(buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(ScrollChecklistPayload p, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null && player.containerMenu instanceof ChecklistMenu menu) {
                menu.scrollBy(p.mainDelta, p.keepDelta);
            }
        });
        context.setPacketHandled(true);
    }
}
