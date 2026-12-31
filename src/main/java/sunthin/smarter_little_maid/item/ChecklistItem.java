package sunthin.smarter_little_maid.item;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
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
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.ai.MaidWarehouse;
import sunthin.smarter_little_maid.data.MaidUuid;
import sunthin.smarter_little_maid.inventory.ChecklistMenu;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 点货单：蹲下 + 右键「仓管模式」的女仆把它绑定到该女仆；右键打开点货界面。
 * 绑定的是女仆的稳定 UUID（存物品 NBT），界面据此找到女仆、读它的仓库簿坐标。
 */
@Mod.EventBusSubscriber(modid = Smarter_little_maid.MODID)
public class ChecklistItem extends Item {

    private static final String TAG_MAID = "MaidUuid";
    private static final String TAG_KEEP = "KeepItems";
    private static final String TAG_SIT = "SitPos";

    public ChecklistItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer sp && level instanceof ServerLevel serverLevel) {
            UUID maidUuid = readBoundMaid(stack);
            if (maidUuid == null) {
                sp.displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.checklist.not_bound"), true);
                return InteractionResultHolder.success(stack);
            }
            EntityMaid maid = MaidWarehouse.findMaid(serverLevel, sp.blockPosition(), sp.getUUID(), maidUuid, 512.0);
            if (maid == null) {
                sp.displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.checklist.maid_missing"), true);
                return InteractionResultHolder.success(stack);
            }
            if (!MaidWarehouse.isWarehouseMode(maid)) {
                sp.displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.checklist.off_duty"), true);
                return InteractionResultHolder.success(stack);
            }
            BlockPos sit = MaidWarehouse.sitPosition(maid);
            if (sit != null) {
                writeSitPos(stack, sit); // 打开时顺便刷新坐垫坐标
            }
            final EntityMaid bound = maid;
            final ItemStack checklistStack = stack;
            player.openMenu(new SimpleMenuProvider(
                    (id, inv, p) -> new ChecklistMenu(id, inv, maidUuid, bound, checklistStack),
                    Component.translatable("item.smarter_little_maid.checklist")));
        }
        return InteractionResultHolder.success(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        super.appendHoverText(stack, level, tooltipComponents, tooltipFlag);
        BlockPos sit = readSitPos(stack);
        if (sit != null) {
            tooltipComponents.add(Component.translatable("item.smarter_little_maid.checklist.sit_pos",
                    sit.toShortString()).withStyle(ChatFormatting.BLUE));
        }
    }

    /** 蹲下 + 右键仓管模式的女仆：把该女仆的稳定 UUID 记到点货单上。 */
    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getTarget() instanceof EntityMaid maid)) {
            return;
        }
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof ChecklistItem)) {
            return;
        }
        if (!event.getEntity().isShiftKeyDown()) {
            return; // 只有蹲下右键才绑定/解绑
        }
        // 蹲下右键女仆：总是取消默认交互，不打开女仆界面，也不回退到点货单 use 打开界面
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
                        "item.smarter_little_maid.checklist.unbind"), true);
            } else if (MaidWarehouse.isWarehouseMode(maid)) {
                // 绑定到新的仓管女仆
                writeBoundMaid(stack, stable);
                BlockPos sit = MaidWarehouse.sitPosition(maid);
                if (sit != null) {
                    writeSitPos(stack, sit);
                }
                event.getEntity().displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.checklist.bind"), true);
            }
        }
    }

    public static UUID readBoundMaid(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.hasUUID(TAG_MAID)) {
            return null;
        }
        return tag.getUUID(TAG_MAID);
    }

    private static void writeBoundMaid(ItemStack stack, UUID uuid) {
        stack.getOrCreateTag().putUUID(TAG_MAID, uuid);
    }

    /** 取消绑定：清掉女仆 UUID、坐垫坐标和保留物品列表。 */
    private static void clearBinding(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null) {
            return;
        }
        tag.remove(TAG_MAID);
        tag.remove(TAG_SIT);
        tag.remove(TAG_KEEP);
    }

    /** 把女仆坐垫坐标写进点货单（用于物品栏提示）。 */
    private static void writeSitPos(ItemStack stack, BlockPos pos) {
        CompoundTag sit = new CompoundTag();
        sit.putInt("x", pos.getX());
        sit.putInt("y", pos.getY());
        sit.putInt("z", pos.getZ());
        stack.getOrCreateTag().put(TAG_SIT, sit);
    }

    /** 读取点货单上记录的坐垫坐标；没有返回 null。 */
    private static BlockPos readSitPos(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_SIT, Tag.TAG_COMPOUND)) {
            return null;
        }
        CompoundTag sit = tag.getCompound(TAG_SIT);
        return new BlockPos(sit.getInt("x"), sit.getInt("y"), sit.getInt("z"));
    }

    /** 读取九宫格「保留物品」列表（按物品注册名保存，只留类型、不保留数量）。 */
    public static List<ItemStack> readKeepList(ItemStack stack) {
        List<ItemStack> result = new ArrayList<>();
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_KEEP, Tag.TAG_LIST)) {
            return result;
        }
        ListTag list = tag.getList(TAG_KEEP, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            ResourceLocation rl = ResourceLocation.tryParse(list.getString(i));
            Item item = rl == null ? null : BuiltInRegistries.ITEM.get(rl);
            if (item != null) {
                result.add(new ItemStack(item));
            }
        }
        return result;
    }

    /** 把九宫格「保留物品」列表写回点货单。 */
    public static void writeKeepList(ItemStack stack, List<ItemStack> keeps) {
        ListTag list = new ListTag();
        for (ItemStack keep : keeps) {
            if (keep.isEmpty()) {
                continue;
            }
            list.add(StringTag.valueOf(BuiltInRegistries.ITEM.getKey(keep.getItem()).toString()));
        }
        stack.getOrCreateTag().put(TAG_KEEP, list);
    }
}
