package sunthin.smarter_little_maid.item;

import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import sunthin.smarter_little_maid.inventory.OrderMenu;

/**
 * 点菜单：右键打开点菜界面（界面内容后续实现，目前为占位）。
 */
public class OrderMenuItem extends Item {

    public OrderMenuItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            player.openMenu(new SimpleMenuProvider(
                    (id, inv, p) -> new OrderMenu(id, inv),
                    Component.translatable("item.smarter_little_maid.order_menu")));
        }
        return InteractionResultHolder.success(stack);
    }
}
