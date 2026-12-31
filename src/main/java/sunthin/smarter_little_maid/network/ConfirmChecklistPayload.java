package sunthin.smarter_little_maid.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import sunthin.smarter_little_maid.inventory.ChecklistMenu;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：点货单点击「确认」，让服务端按当前点货单结算女仆搬运。
 */
public record ConfirmChecklistPayload(int containerId) {

    public static void encode(ConfirmChecklistPayload p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.containerId);
    }

    public static ConfirmChecklistPayload decode(FriendlyByteBuf buf) {
        return new ConfirmChecklistPayload(buf.readVarInt());
    }

    public static void handle(ConfirmChecklistPayload p, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null
                    && player.containerMenu instanceof ChecklistMenu menu
                    && menu.containerId == p.containerId) {
                menu.confirm(player);
            }
        });
        context.setPacketHandled(true);
    }
}
