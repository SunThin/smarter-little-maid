package sunthin.smarter_little_maid.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import sunthin.smarter_little_maid.inventory.OrderMenu;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：点菜单点击「点菜」，让服务端按当前点菜单让女仆开始烹饪。
 */
public record ConfirmOrderPayload(int containerId) {

    public static void encode(ConfirmOrderPayload p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.containerId);
    }

    public static ConfirmOrderPayload decode(FriendlyByteBuf buf) {
        return new ConfirmOrderPayload(buf.readVarInt());
    }

    public static void handle(ConfirmOrderPayload p, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null
                    && player.containerMenu instanceof OrderMenu menu
                    && menu.containerId == p.containerId) {
                menu.confirm(player);
            }
        });
        context.setPacketHandled(true);
    }
}
