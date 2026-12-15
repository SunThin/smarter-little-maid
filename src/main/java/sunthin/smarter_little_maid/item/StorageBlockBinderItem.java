package sunthin.smarter_little_maid.item;

import com.github.tartaricacid.touhoulittlemaid.api.bauble.IChestType;
import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityChair;
import com.github.tartaricacid.touhoulittlemaid.inventory.chest.ChestManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import sunthin.smarter_little_maid.Smarter_little_maid;

import java.util.ArrayList;
import java.util.List;

/**
 * 存储方块绑定器：拿在手上右键存储方块记录「存入」位置（可多个），蹲下 + 右键记录「取出」位置（单个）。
 * 存入和取出不能是同一个坐标：后记录的会覆盖先记录的。拿着它时无法打开存储方块。
 * 记录的位置存在物品的 custom_data 里，供后续「仓管」功能读取。
 */
@EventBusSubscriber(modid = Smarter_little_maid.MODID)
public class StorageBlockBinderItem extends Item {

    /** 存入位置列表的 NBT 键（ListTag，每个元素是 x/y/z/dim 的 CompoundTag） */
    public static final String TAG_STORE = "StorePos";
    /** 取出位置的 NBT 键（单个 CompoundTag） */
    public static final String TAG_RETRIEVE = "RetrievePos";
    /** 坐垫位置的 NBT 键（单个 CompoundTag） */
    public static final String TAG_SIT = "SitPos";

    public StorageBlockBinderItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
        for (BlockPos store : readStorePositions(stack)) {
            tooltipComponents.add(Component.translatable("item.smarter_little_maid.storage_block_binder.store_pos",
                    store.toShortString()).withStyle(ChatFormatting.GREEN));
        }
        BlockPos retrieve = readRetrievePos(stack);
        if (retrieve != null) {
            tooltipComponents.add(Component.translatable("item.smarter_little_maid.storage_block_binder.retrieve_pos",
                    retrieve.toShortString()).withStyle(ChatFormatting.RED));
        }
        BlockPos sit = readSitPos(stack);
        if (sit != null) {
            tooltipComponents.add(Component.translatable("item.smarter_little_maid.storage_block_binder.sit_pos",
                    sit.toShortString()).withStyle(ChatFormatting.BLUE));
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return; // 只处理主手
        }
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof StorageBlockBinderItem)) {
            return;
        }
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null || !isStorage(be)) {
            return; // 不是存储方块，走默认行为
        }

        if (!level.isClientSide) {
            Player player = event.getEntity();
            boolean retrieve = player.isShiftKeyDown(); // 蹲下 = 取出
            if (retrieve) {
                recordRetrieve(stack, pos, level);
            } else {
                recordStore(stack, pos, level);
            }
            player.displayClientMessage(Component.translatable(
                    retrieve ? "item.smarter_little_maid.storage_block_binder.record_retrieve"
                            : "item.smarter_little_maid.storage_block_binder.record_store",
                    pos.toShortString()), true);
        }
        // 拿着绑定器时不允许打开存储方块
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof StorageBlockBinderItem)) {
            return;
        }
        BlockPos pos = event.getPos();
        ResourceKey<Level> dim = event.getLevel().dimension();
        boolean isStore = readStorePositions(stack, dim).contains(pos);
        boolean isRetrieve = pos.equals(readRetrievePos(stack, dim));
        boolean isSit = pos.equals(readSitPos(stack, dim));
        if (!isStore && !isRetrieve && !isSit) {
            return; // 不是已记录的方块
        }
        if (!event.getLevel().isClientSide) {
            Player player = event.getEntity();
            if (isStore) {
                clearStorePos(stack, pos);
                player.displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.storage_block_binder.clear_store"), true);
            }
            if (isRetrieve) {
                clearRetrievePos(stack);
                player.displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.storage_block_binder.clear_retrieve"), true);
            }
            if (isSit) {
                clearSitPos(stack);
                player.displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.storage_block_binder.clear_sit"), true);
            }
        }
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onAttackEntity(AttackEntityEvent event) {
        if (!(event.getTarget() instanceof EntityChair)) {
            return;
        }
        Player player = event.getEntity();
        ItemStack stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof StorageBlockBinderItem)) {
            return;
        }
        BlockPos pos = event.getTarget().blockPosition();
        if (!pos.equals(readSitPos(stack, player.level().dimension()))) {
            return; // 不是已记录的坐垫，走默认（可打掉坐垫）
        }
        if (!player.level().isClientSide) {
            clearSitPos(stack);
            player.displayClientMessage(Component.translatable(
                    "item.smarter_little_maid.storage_block_binder.clear_sit"), true);
        }
        // 拿绑定器左键已记录的坐垫：清除记录，不打掉坐垫
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return; // 只处理主手
        }
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof StorageBlockBinderItem)) {
            return;
        }
        if (!(event.getTarget() instanceof EntityChair)) {
            return;
        }
        if (!event.getLevel().isClientSide) {
            Player player = event.getEntity();
            BlockPos pos = event.getTarget().blockPosition();
            recordSit(stack, pos, event.getLevel());
            player.displayClientMessage(Component.translatable(
                    "item.smarter_little_maid.storage_block_binder.record_sit",
                    pos.toShortString()), true);
        }
        // 拿着绑定器时右键坐垫：只记录，不坐上去 / 不打开坐垫 GUI，也不回退到物品使用
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    /** 记录一个存入位置（可多个，去重）；若和取出位置相同，则覆盖掉取出。 */
    private static void recordStore(ItemStack stack, BlockPos pos, Level level) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            if (tag.contains(TAG_RETRIEVE) && samePos(tag.getCompound(TAG_RETRIEVE), pos)) {
                tag.remove(TAG_RETRIEVE); // 后记录的存入覆盖先记录的取出
            }
            ListTag list = tag.getList(TAG_STORE, Tag.TAG_COMPOUND);
            if (!containsPos(list, pos)) {
                list.add(posToTag(pos, level));
            }
            tag.put(TAG_STORE, list);
            return CustomData.of(tag);
        });
    }

    /** 记录取出位置（单个）；若和某个存入位置相同，则从存入列表里移除它。 */
    private static void recordRetrieve(ItemStack stack, BlockPos pos, Level level) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            ListTag list = tag.getList(TAG_STORE, Tag.TAG_COMPOUND);
            for (int i = list.size() - 1; i >= 0; i--) {
                if (samePos(list.getCompound(i), pos)) {
                    list.remove(i); // 后记录的取出覆盖先记录的存入
                }
            }
            tag.put(TAG_STORE, list);
            tag.put(TAG_RETRIEVE, posToTag(pos, level));
            return CustomData.of(tag);
        });
    }

    /** 记录坐垫位置（单个，覆盖旧的）。 */
    private static void recordSit(ItemStack stack, BlockPos pos, Level level) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            tag.put(TAG_SIT, posToTag(pos, level));
            return CustomData.of(tag);
        });
    }

    /** 读取所有存入位置；没有返回空列表。 */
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

    /** 读取取出位置；没有返回 null。 */
    public static BlockPos readRetrievePos(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        CompoundTag tag = data.copyTag();
        if (!tag.contains(TAG_RETRIEVE)) {
            return null;
        }
        return tagToPos(tag.getCompound(TAG_RETRIEVE));
    }

    /** 读取坐垫位置；没有返回 null。 */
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

    /** 读取指定维度内的所有存入位置（跨维度过滤）。 */
    public static List<BlockPos> readStorePositions(ItemStack stack, ResourceKey<Level> dim) {
        String dimStr = dim.location().toString();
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
            CompoundTag t = list.getCompound(i);
            if (dimStr.equals(t.getString("dim"))) {
                result.add(tagToPos(t));
            }
        }
        return result;
    }

    /** 读取指定维度内的取出位置；不在该维度返回 null（跨维度过滤）。 */
    public static BlockPos readRetrievePos(ItemStack stack, ResourceKey<Level> dim) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        CompoundTag tag = data.copyTag();
        if (!tag.contains(TAG_RETRIEVE)) {
            return null;
        }
        CompoundTag t = tag.getCompound(TAG_RETRIEVE);
        if (!dim.location().toString().equals(t.getString("dim"))) {
            return null;
        }
        return tagToPos(t);
    }

    /** 读取指定维度内的坐垫位置；不在该维度返回 null（跨维度过滤）。 */
    public static BlockPos readSitPos(ItemStack stack, ResourceKey<Level> dim) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        CompoundTag tag = data.copyTag();
        if (!tag.contains(TAG_SIT)) {
            return null;
        }
        CompoundTag t = tag.getCompound(TAG_SIT);
        if (!dim.location().toString().equals(t.getString("dim"))) {
            return null;
        }
        return tagToPos(t);
    }

    /** 从存入列表里移除指定坐标。 */
    private static void clearStorePos(ItemStack stack, BlockPos pos) {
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

    /** 清除取出位置。 */
    private static void clearRetrievePos(ItemStack stack) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            tag.remove(TAG_RETRIEVE);
            return CustomData.of(tag);
        });
    }

    /** 清除坐垫位置。 */
    private static void clearSitPos(ItemStack stack) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            tag.remove(TAG_SIT);
            return CustomData.of(tag);
        });
    }

    private static CompoundTag posToTag(BlockPos pos, Level level) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("x", pos.getX());
        tag.putInt("y", pos.getY());
        tag.putInt("z", pos.getZ());
        tag.putString("dim", level.dimension().location().toString());
        return tag;
    }

    private static BlockPos tagToPos(CompoundTag tag) {
        return new BlockPos(tag.getInt("x"), tag.getInt("y"), tag.getInt("z"));
    }

    private static boolean samePos(CompoundTag tag, BlockPos pos) {
        return tag.getInt("x") == pos.getX()
                && tag.getInt("y") == pos.getY()
                && tag.getInt("z") == pos.getZ();
    }

    private static boolean containsPos(ListTag list, BlockPos pos) {
        for (int i = 0; i < list.size(); i++) {
            if (samePos(list.getCompound(i), pos)) {
                return true;
            }
        }
        return false;
    }

    /** 用前置 ChestManager 判定是否是存储方块（兼容模组存储）。 */
    private static boolean isStorage(BlockEntity be) {
        for (IChestType type : ChestManager.getAllChestTypes()) {
            if (type.isChest(be)) {
                return true;
            }
        }
        return false;
    }
}
