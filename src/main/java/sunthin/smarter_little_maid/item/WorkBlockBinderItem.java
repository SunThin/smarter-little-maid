package sunthin.smarter_little_maid.item;

import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityChair;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlastFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.ai.MaidWarehouse;

import java.util.ArrayList;
import java.util.List;

/**
 * 工作方块绑定器：右键记录「工作方块」（熔炉/烟熏炉，排除高炉）坐标，蹲下 + 右键记录「存储方块」坐标，
 * 右键坐垫记录「坐垫」坐标。工作/存储各可记录多个（去重），坐垫单个；坐标存在物品 custom_data 里。
 */
@EventBusSubscriber(modid = Smarter_little_maid.MODID)
public class WorkBlockBinderItem extends Item {

    /** 工作方块坐标列表的 NBT 键（ListTag，每个元素是 x/y/z 的 CompoundTag） */
    public static final String TAG_WORK = "WorkPos";
    /** 存储方块坐标列表的 NBT 键（ListTag，每个元素是 x/y/z 的 CompoundTag） */
    public static final String TAG_STORE = "StorePos";
    /** 坐垫坐标的 NBT 键（单个 CompoundTag） */
    public static final String TAG_SIT = "SitPos";

    public WorkBlockBinderItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
        for (BlockPos work : readWorkPositions(stack)) {
            tooltipComponents.add(Component.translatable("item.smarter_little_maid.work_block_binder.work_pos",
                    work.toShortString()).withStyle(ChatFormatting.GREEN));
        }
        for (BlockPos store : readStorePositions(stack)) {
            tooltipComponents.add(Component.translatable("item.smarter_little_maid.work_block_binder.store_pos",
                    store.toShortString()).withStyle(ChatFormatting.RED));
        }
        BlockPos sit = readSitPos(stack);
        if (sit != null) {
            tooltipComponents.add(Component.translatable("item.smarter_little_maid.work_block_binder.sit_pos",
                    sit.toShortString()).withStyle(ChatFormatting.BLUE));
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof WorkBlockBinderItem)) {
            return;
        }
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockEntity be = level.getBlockEntity(pos);

        if (!event.getEntity().isShiftKeyDown()) {
            // 右键：记录工作方块（熔炉类，排除高炉）
            if (be == null || !(be instanceof AbstractFurnaceBlockEntity) || be instanceof BlastFurnaceBlockEntity) {
                return;
            }
            if (!level.isClientSide) {
                recordWork(stack, pos);
                event.getEntity().displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.work_block_binder.record_work", pos.toShortString()), true);
            }
            event.setCanceled(true); // 拦截打开熔炉
        } else {
            // 蹲下右键：记录存储方块
            if (be == null || !MaidWarehouse.isStorage(be)) {
                return;
            }
            if (!level.isClientSide) {
                recordStore(stack, pos);
                event.getEntity().displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.work_block_binder.record_store", pos.toShortString()), true);
            }
            event.setCanceled(true); // 拦截打开存储方块
        }
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof WorkBlockBinderItem)) {
            return;
        }
        if (!(event.getTarget() instanceof EntityChair)) {
            return;
        }
        if (!event.getLevel().isClientSide) {
            Player player = event.getEntity();
            BlockPos pos = event.getTarget().blockPosition();
            recordSit(stack, pos);
            player.displayClientMessage(Component.translatable(
                    "item.smarter_little_maid.work_block_binder.record_sit", pos.toShortString()), true);
        }
        event.setCanceled(true); // 拦截坐垫交互
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof WorkBlockBinderItem)) {
            return;
        }
        BlockPos pos = event.getPos();
        boolean isWork = readWorkPositions(stack).contains(pos);
        boolean isStore = readStorePositions(stack).contains(pos);
        boolean isSit = pos.equals(readSitPos(stack));
        if (!isWork && !isStore && !isSit) {
            return; // 不是已记录的方块
        }
        if (!event.getLevel().isClientSide) {
            Player player = event.getEntity();
            if (isWork) {
                removeWork(stack, pos);
                player.displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.work_block_binder.clear_work"), true);
            }
            if (isStore) {
                removeStore(stack, pos);
                player.displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.work_block_binder.clear_store"), true);
            }
            if (isSit) {
                clearSit(stack);
                player.displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.work_block_binder.clear_sit"), true);
            }
        }
        event.setCanceled(true); // 拦截破坏方块
    }

    @SubscribeEvent
    public static void onAttackEntity(AttackEntityEvent event) {
        if (!(event.getTarget() instanceof EntityChair)) {
            return;
        }
        Player player = event.getEntity();
        ItemStack stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof WorkBlockBinderItem)) {
            return;
        }
        BlockPos pos = event.getTarget().blockPosition();
        if (!pos.equals(readSitPos(stack))) {
            return; // 不是已记录的坐垫
        }
        if (!player.level().isClientSide) {
            clearSit(stack);
            player.displayClientMessage(Component.translatable(
                    "item.smarter_little_maid.work_block_binder.clear_sit"), true);
        }
        event.setCanceled(true); // 拦截打掉坐垫
    }

    /** 读取所有工作方块坐标；没有返回空列表。 */
    public static List<BlockPos> readWorkPositions(ItemStack stack) {
        List<BlockPos> result = new ArrayList<>();
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return result;
        }
        CompoundTag tag = data.copyTag();
        if (!tag.contains(TAG_WORK, Tag.TAG_LIST)) {
            return result;
        }
        ListTag list = tag.getList(TAG_WORK, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            result.add(tagToPos(list.getCompound(i)));
        }
        return result;
    }

    /** 读取所有存储方块坐标；没有返回空列表。 */
    public static List<BlockPos> readStorePositions(ItemStack stack) {
        List<BlockPos> result = new ArrayList<>();
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return result;
        }
        CompoundTag tag = data.copyTag();
        if (!tag.contains(TAG_STORE, Tag.TAG_LIST)) {
            return result;
        }
        ListTag list = tag.getList(TAG_STORE, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            result.add(tagToPos(list.getCompound(i)));
        }
        return result;
    }

    /** 读取坐垫坐标；没有返回 null。 */
    public static BlockPos readSitPos(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        CompoundTag tag = data.copyTag();
        if (!tag.contains(TAG_SIT)) {
            return null;
        }
        return tagToPos(tag.getCompound(TAG_SIT));
    }

    private static void recordWork(ItemStack stack, BlockPos pos) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            ListTag list = tag.getList(TAG_WORK, Tag.TAG_COMPOUND);
            if (!containsPos(list, pos)) {
                list.add(posToTag(pos));
            }
            tag.put(TAG_WORK, list);
            return CustomData.of(tag);
        });
    }

    private static void recordStore(ItemStack stack, BlockPos pos) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            ListTag list = tag.getList(TAG_STORE, Tag.TAG_COMPOUND);
            if (!containsPos(list, pos)) {
                list.add(posToTag(pos));
            }
            tag.put(TAG_STORE, list);
            return CustomData.of(tag);
        });
    }

    /** 记录坐垫坐标（单个，覆盖旧的）。 */
    private static void recordSit(ItemStack stack, BlockPos pos) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            tag.put(TAG_SIT, posToTag(pos));
            return CustomData.of(tag);
        });
    }

    /** 从工作方块列表里移除指定坐标。 */
    private static void removeWork(ItemStack stack, BlockPos pos) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            ListTag list = tag.getList(TAG_WORK, Tag.TAG_COMPOUND);
            for (int i = list.size() - 1; i >= 0; i--) {
                if (samePos(list.getCompound(i), pos)) {
                    list.remove(i);
                }
            }
            tag.put(TAG_WORK, list);
            return CustomData.of(tag);
        });
    }

    /** 从存储方块列表里移除指定坐标。 */
    private static void removeStore(ItemStack stack, BlockPos pos) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            ListTag list = tag.getList(TAG_STORE, Tag.TAG_COMPOUND);
            for (int i = list.size() - 1; i >= 0; i--) {
                if (samePos(list.getCompound(i), pos)) {
                    list.remove(i);
                }
            }
            tag.put(TAG_STORE, list);
            return CustomData.of(tag);
        });
    }

    /** 清除坐垫坐标。 */
    private static void clearSit(ItemStack stack) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            tag.remove(TAG_SIT);
            return CustomData.of(tag);
        });
    }

    private static CompoundTag posToTag(BlockPos pos) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("x", pos.getX());
        tag.putInt("y", pos.getY());
        tag.putInt("z", pos.getZ());
        return tag;
    }

    private static BlockPos tagToPos(CompoundTag tag) {
        return new BlockPos(tag.getInt("x"), tag.getInt("y"), tag.getInt("z"));
    }

    private static boolean containsPos(ListTag list, BlockPos pos) {
        for (int i = 0; i < list.size(); i++) {
            if (samePos(list.getCompound(i), pos)) {
                return true;
            }
        }
        return false;
    }

    private static boolean samePos(CompoundTag tag, BlockPos pos) {
        return tag.getInt("x") == pos.getX()
                && tag.getInt("y") == pos.getY()
                && tag.getInt("z") == pos.getZ();
    }
}
