package sunthin.smarter_little_maid.item;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.ai.MaidChef;
import sunthin.smarter_little_maid.ai.MaidWarehouse;
import sunthin.smarter_little_maid.data.MaidUuid;
import sunthin.smarter_little_maid.inventory.OrderMenu;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 点菜单：蹲下 + 右键「厨师模式」的女仆把它绑定到该厨师；右键打开点菜界面。
 * 绑定的是女仆的稳定 UUID（存 custom_data），界面据此找到女仆、点菜时让女仆烹饪。
 * 物品栏 tooltip 显示绑定厨师的坐垫坐标和当前下单的食物（含数量），无订单时显示「无」。
 */
@EventBusSubscriber(modid = Smarter_little_maid.MODID)
public class OrderMenuItem extends Item {

    private static final String TAG_MAID = "MaidUuid";
    private static final String TAG_SIT = "SitPos";
    private static final String TAG_ORDER = "OrderItems";

    public OrderMenuItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer sp && level instanceof ServerLevel serverLevel) {
            UUID maidUuid = readBoundMaid(stack);
            if (maidUuid == null) {
                sp.displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.order_menu.not_bound"), true);
                return InteractionResultHolder.success(stack);
            }
            EntityMaid maid = MaidWarehouse.findMaid(serverLevel, sp.blockPosition(), sp.getUUID(), maidUuid, 512.0);
            if (maid == null) {
                sp.displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.order_menu.maid_missing"), true);
                return InteractionResultHolder.success(stack);
            }
            if (!MaidChef.isKitchenMode(maid)) {
                sp.displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.order_menu.off_duty"), true);
                return InteractionResultHolder.success(stack);
            }
            final ItemStack orderStack = stack;
            boolean cookMode = MaidChef.isCookMode(maid);
            player.openMenu(new SimpleMenuProvider(
                    (id, inv, p) -> new OrderMenu(id, inv, maidUuid, orderStack, cookMode),
                    Component.translatable("item.smarter_little_maid.order_menu")));
        }
        return InteractionResultHolder.success(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
        BlockPos sit = readSitPos(stack);
        if (sit != null) {
            tooltipComponents.add(Component.translatable("item.smarter_little_maid.order_menu.sit_pos",
                    sit.toShortString()).withStyle(ChatFormatting.BLUE));
        }
        List<ItemStack> order = readOrderItems(stack);
        if (order.isEmpty()) {
            tooltipComponents.add(Component.translatable("item.smarter_little_maid.order_menu.order_items")
                    .append(Component.translatable("item.smarter_little_maid.order_menu.order_none"))
                    .withStyle(ChatFormatting.DARK_GRAY));
        } else {
            tooltipComponents.add(Component.translatable("item.smarter_little_maid.order_menu.order_items")
                    .withStyle(ChatFormatting.DARK_GRAY));
            for (ItemStack s : order) {
                tooltipComponents.add(s.getDisplayName().copy()
                        .append(Component.literal(" x" + s.getCount()))
                        .withStyle(ChatFormatting.GOLD));
            }
        }
    }

    /** 蹲下 + 右键厨师模式的女仆：把该女仆的稳定 UUID 记到点菜单上。 */
    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getTarget() instanceof EntityMaid maid)) {
            return;
        }
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof OrderMenuItem)) {
            return;
        }
        if (!event.getEntity().isShiftKeyDown()) {
            return; // 只有蹲下右键才绑定/解绑
        }
        // 蹲下右键女仆：总是取消默认交互，不打开女仆界面，也不回退到点菜单 use 打开界面
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!event.getLevel().isClientSide) {
            if (!event.getEntity().getUUID().equals(maid.getOwnerUUID())) {
                return; // 只有主人才能绑定/解绑
            }
            UUID stable = MaidUuid.getOrCreate(maid);
            if (stable.equals(readBoundMaid(stack))) {
                // 已绑定这个女仆：取消绑定
                clearBinding(stack);
                event.getEntity().displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.order_menu.unbind"), true);
            } else if (MaidChef.isKitchenMode(maid)) {
                // 绑定到新的厨师/大厨女仆
                writeBoundMaid(stack, stable);
                BlockPos sit = MaidChef.sitPosition(maid);
                if (sit != null) {
                    writeSitPos(stack, sit);
                }
                clearOrderItems(stack);
                event.getEntity().displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.order_menu.bind"), true);
            }
        }
    }

    public static UUID readBoundMaid(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        CompoundTag tag = data.copyTag();
        if (!tag.hasUUID(TAG_MAID)) {
            return null;
        }
        return tag.getUUID(TAG_MAID);
    }

    private static void writeBoundMaid(ItemStack stack, UUID uuid) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            tag.putUUID(TAG_MAID, uuid);
            return CustomData.of(tag);
        });
    }

    /** 取消绑定：清掉女仆 UUID、坐垫坐标和当前订单。 */
    private static void clearBinding(ItemStack stack) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            tag.remove(TAG_MAID);
            tag.remove(TAG_SIT);
            tag.remove(TAG_ORDER);
            return CustomData.of(tag);
        });
    }

    private static void writeSitPos(ItemStack stack, BlockPos pos) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            CompoundTag sit = new CompoundTag();
            sit.putInt("x", pos.getX());
            sit.putInt("y", pos.getY());
            sit.putInt("z", pos.getZ());
            tag.put(TAG_SIT, sit);
            return CustomData.of(tag);
        });
    }

    private static BlockPos readSitPos(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        CompoundTag tag = data.copyTag();
        if (!tag.contains(TAG_SIT, Tag.TAG_COMPOUND)) {
            return null;
        }
        CompoundTag sit = tag.getCompound(TAG_SIT);
        return new BlockPos(sit.getInt("x"), sit.getInt("y"), sit.getInt("z"));
    }

    /** 把当前下单的食物写进点菜单（存类型 + 数量）。 */
    public static void writeOrderItems(ItemStack stack, List<ItemStack> order) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            ListTag list = new ListTag();
            for (ItemStack s : order) {
                if (s.isEmpty()) {
                    continue;
                }
                CompoundTag entry = new CompoundTag();
                entry.putString("item", BuiltInRegistries.ITEM.getKey(s.getItem()).toString());
                entry.putInt("count", s.getCount());
                list.add(entry);
            }
            tag.put(TAG_ORDER, list);
            return CustomData.of(tag);
        });
    }

    /** 清空当前订单（订单完成后调用）。 */
    public static void clearOrderItems(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            tag.remove(TAG_ORDER);
            return CustomData.of(tag);
        });
    }

    private static List<ItemStack> readOrderItems(ItemStack stack) {
        List<ItemStack> result = new ArrayList<>();
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return result;
        }
        CompoundTag tag = data.copyTag();
        if (!tag.contains(TAG_ORDER, Tag.TAG_LIST)) {
            return result;
        }
        ListTag list = tag.getList(TAG_ORDER, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            ResourceLocation rl = ResourceLocation.tryParse(entry.getString("item"));
            Item item = rl == null ? null : BuiltInRegistries.ITEM.get(rl);
            if (item != null) {
                result.add(new ItemStack(item, Math.max(1, entry.getInt("count"))));
            }
        }
        return result;
    }
}
