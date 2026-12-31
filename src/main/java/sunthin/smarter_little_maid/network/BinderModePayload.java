package sunthin.smarter_little_maid.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;
import sunthin.smarter_little_maid.item.KitchenBookItem;
import sunthin.smarter_little_maid.item.WarehouseBookItem;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：仓库簿/厨房簿选择界面选中了某个绑定类型。
 */
public record BinderModePayload(String mode) {

    public static void encode(BinderModePayload p, FriendlyByteBuf buf) {
        buf.writeUtf(p.mode);
    }

    public static BinderModePayload decode(FriendlyByteBuf buf) {
        return new BinderModePayload(buf.readUtf());
    }

    public static void handle(BinderModePayload p, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null) {
                return;
            }
            ItemStack stack = player.getMainHandItem();
            if (stack.getItem() instanceof WarehouseBookItem) {
                WarehouseBookItem.writeMode(stack, p.mode);
            } else if (stack.getItem() instanceof KitchenBookItem) {
                KitchenBookItem.writeMode(stack, p.mode);
            }
            player.getInventory().setChanged();
            player.containerMenu.broadcastChanges();
        });
        context.setPacketHandled(true);
    }
}
