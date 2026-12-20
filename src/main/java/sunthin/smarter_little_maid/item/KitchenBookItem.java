package sunthin.smarter_little_maid.item;

import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityChair;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.client.BinderModeScreen;

import java.util.ArrayList;
import java.util.List;

/**
 * 厨房簿：蹲下右键弹出界面选择要绑定的类型（烹饪方块/存储方块/坐垫，默认烹饪）；
 * 右键方块两次，第一次记第一个对角点、第二次记第二个对角点，两对角之间的长方体区域内的方块被绑定；
 * 一个类型可以绑定多个区域；右键坐垫实体记录坐垫（单个）；左键打边框取消该区域。
 * 记录的是「区域列表（两个对角点）+ 类型 + 坐垫」，存物品 custom_data，下游读取时遍历区域过滤。
 */
@EventBusSubscriber(modid = Smarter_little_maid.MODID)
public class KitchenBookItem extends Item {

    /** 工作区域的 NBT 键 */
    public static final String TAG_WORK = "WorkPos";
    /** 存储区域的 NBT 键 */
    public static final String TAG_STORE = "StorePos";
    /** 坐垫位置的 NBT 键（单个） */
    public static final String TAG_SIT = "SitPos";
    /** 餐桌位置的 NBT 键（单个） */
    public static final String TAG_TABLE = "TablePos";
    /** 当前选择的绑定类型 */
    public static final String TAG_MODE = "Mode";

    public static final String MODE_WORK = "work";
    public static final String MODE_STORE = "store";
    public static final String MODE_SIT = "sit";

    public KitchenBookItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide && player.isShiftKeyDown()) {
            Minecraft.getInstance().setScreen(new BinderModeScreen(BinderModeScreen.Type.WORK));
        }
        return InteractionResultHolder.success(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
        String mode = readMode(stack);
        tooltipComponents.add(Component.translatable("item.smarter_little_maid.binder.select_bind")
                .append(Component.translatable(modeNameKey(mode))).withStyle(ChatFormatting.GRAY));
        BlockPos sit = readSitPos(stack);
        if (sit != null) {
            tooltipComponents.add(Component.translatable("item.smarter_little_maid.kitchen_book.sit_pos",
                    sit.toShortString()).withStyle(ChatFormatting.BLUE));
        }
        BlockPos table = readTablePos(stack);
        if (table != null) {
            tooltipComponents.add(Component.translatable("item.smarter_little_maid.kitchen_book.table_pos",
                    table.toShortString()).withStyle(ChatFormatting.BLUE));
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof KitchenBookItem)) {
            return;
        }
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        // 右键餐桌 → 绑定餐桌（单个，一格一个），优先级高于区域记录
        if (isTableBlock(level, pos)) {
            if (!level.isClientSide) {
                Player player = event.getEntity();
                recordTable(stack, pos, level);
                player.displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.kitchen_book.record_table", pos.toShortString()), true);
            }
            event.setCanceled(true);
            return;
        }
        String mode = readMode(stack);
        if (MODE_SIT.equals(mode)) {
            return; // 坐垫用右键坐垫实体记录，不是右键方块
        }
        String key = MODE_STORE.equals(mode) ? TAG_STORE : TAG_WORK;
        int step = recordRegion(stack, key, pos, level);
        if (!level.isClientSide) {
            event.getEntity().displayClientMessage(Component.translatable(
                    step == 1 ? "item.smarter_little_maid.binder.corner_first"
                            : "item.smarter_little_maid.binder.region_done"), true);
        }
        event.setCanceled(true); // 拿着绑定器时不打开方块
    }

    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof KitchenBookItem)) {
            return;
        }
        BlockPos pos = event.getPos();
        ResourceKey<Level> dim = event.getLevel().dimension();
        boolean isWork = inRegion(stack, TAG_WORK, pos, dim);
        boolean isStore = inRegion(stack, TAG_STORE, pos, dim);
        boolean isSit = pos.equals(readSitPos(stack, dim));
        boolean isTable = pos.equals(readTablePos(stack, dim));
        if (!isWork && !isStore && !isSit && !isTable) {
            return;
        }
        if (!event.getLevel().isClientSide) {
            Player player = event.getEntity();
            if (isWork) {
                clearRegion(stack, TAG_WORK, pos, dim);
                player.displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.kitchen_book.clear_work"), true);
            }
            if (isStore) {
                clearRegion(stack, TAG_STORE, pos, dim);
                player.displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.kitchen_book.clear_store"), true);
            }
            if (isSit) {
                clearSit(stack);
                player.displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.kitchen_book.clear_sit"), true);
            }
            if (isTable) {
                clearTable(stack);
                player.displayClientMessage(Component.translatable(
                        "item.smarter_little_maid.kitchen_book.clear_table"), true);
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
        if (!(stack.getItem() instanceof KitchenBookItem)) {
            return;
        }
        BlockPos pos = event.getTarget().blockPosition();
        if (!pos.equals(readSitPos(stack, player.level().dimension()))) {
            return;
        }
        if (!player.level().isClientSide) {
            clearSit(stack);
            player.displayClientMessage(Component.translatable(
                    "item.smarter_little_maid.kitchen_book.clear_sit"), true);
        }
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof KitchenBookItem)) {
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
                    "item.smarter_little_maid.kitchen_book.record_sit", pos.toShortString()), true);
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    // ---- NBT 读写 ----

    /** 当前选择的绑定类型；缺省「工作」。 */
    public static String readMode(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return MODE_WORK;
        }
        String mode = data.copyTag().getString(TAG_MODE);
        return mode.isBlank() ? MODE_WORK : mode;
    }

    /** 设置当前选择的绑定类型。 */
    public static void writeMode(ItemStack stack, String mode) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            tag.putString(TAG_MODE, mode);
            return CustomData.of(tag);
        });
    }

    /** 读取所有区域；每个区域是 [c1, c2]，未完成区域 c2 为 null。 */
    public static List<BlockPos[]> readRegions(ItemStack stack, String key) {
        List<BlockPos[]> result = new ArrayList<>();
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return result;
        }
        ListTag list = data.copyTag().getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag region = list.getCompound(i);
            if (!region.contains("x1")) {
                continue;
            }
            BlockPos c1 = new BlockPos(region.getInt("x1"), region.getInt("y1"), region.getInt("z1"));
            BlockPos c2 = region.contains("x2")
                    ? new BlockPos(region.getInt("x2"), region.getInt("y2"), region.getInt("z2"))
                    : null;
            result.add(new BlockPos[]{c1, c2});
        }
        return result;
    }

    /** 读取指定维度内的所有区域（跨维度过滤）。 */
    public static List<BlockPos[]> readRegions(ItemStack stack, String key, ResourceKey<Level> dim) {
        List<BlockPos[]> result = new ArrayList<>();
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return result;
        }
        String dimStr = dim.location().toString();
        ListTag list = data.copyTag().getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag region = list.getCompound(i);
            if (!region.contains("x1") || !dimStr.equals(region.getString("dim"))) {
                continue;
            }
            BlockPos c1 = new BlockPos(region.getInt("x1"), region.getInt("y1"), region.getInt("z1"));
            BlockPos c2 = region.contains("x2")
                    ? new BlockPos(region.getInt("x2"), region.getInt("y2"), region.getInt("z2"))
                    : null;
            result.add(new BlockPos[]{c1, c2});
        }
        return result;
    }

    /** 判断 pos 是否在任意一个区域（含单角退化）内。 */
    private static boolean inRegion(ItemStack stack, String key, BlockPos pos, ResourceKey<Level> dim) {
        for (BlockPos[] region : readRegions(stack, key, dim)) {
            BlockPos c2 = region[1] == null ? region[0] : region[1];
            if (boxContains(region[0], c2, pos)) {
                return true;
            }
        }
        return false;
    }

    private static boolean boxContains(BlockPos c1, BlockPos c2, BlockPos pos) {
        return pos.getX() >= Math.min(c1.getX(), c2.getX()) && pos.getX() <= Math.max(c1.getX(), c2.getX())
                && pos.getY() >= Math.min(c1.getY(), c2.getY()) && pos.getY() <= Math.max(c1.getY(), c2.getY())
                && pos.getZ() >= Math.min(c1.getZ(), c2.getZ()) && pos.getZ() <= Math.max(c1.getZ(), c2.getZ());
    }

    /** 记录区域对角点；返回 1=记了第一个角，2=形成了一个区域。 */
    private static int recordRegion(ItemStack stack, String key, BlockPos pos, Level level) {
        final int[] step = {1};
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
            int pending = -1;
            for (int i = list.size() - 1; i >= 0; i--) {
                CompoundTag region = list.getCompound(i);
                if (region.contains("x1") && !region.contains("x2")) {
                    pending = i;
                    break;
                }
            }
            if (pending >= 0) {
                list.getCompound(pending).putInt("x2", pos.getX());
                list.getCompound(pending).putInt("y2", pos.getY());
                list.getCompound(pending).putInt("z2", pos.getZ());
                step[0] = 2;
            } else {
                CompoundTag region = new CompoundTag();
                region.putInt("x1", pos.getX());
                region.putInt("y1", pos.getY());
                region.putInt("z1", pos.getZ());
                region.putString("dim", level.dimension().location().toString());
                list.add(region);
                step[0] = 1;
            }
            tag.put(key, list);
            return CustomData.of(tag);
        });
        return step[0];
    }

    /** 取消包含 pos 的那个区域。 */
    private static void clearRegion(ItemStack stack, String key, BlockPos pos, ResourceKey<Level> dim) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
            ListTag kept = new ListTag();
            for (int i = 0; i < list.size(); i++) {
                CompoundTag region = list.getCompound(i);
                if (!regionTagContains(region, pos, dim)) {
                    kept.add(region.copy());
                }
            }
            if (kept.isEmpty()) {
                tag.remove(key);
            } else {
                tag.put(key, kept);
            }
            return CustomData.of(tag);
        });
    }

    private static boolean regionTagContains(CompoundTag region, BlockPos pos, ResourceKey<Level> dim) {
        if (!region.contains("x1") || !dim.location().toString().equals(region.getString("dim"))) {
            return false;
        }
        BlockPos c1 = new BlockPos(region.getInt("x1"), region.getInt("y1"), region.getInt("z1"));
        BlockPos c2 = region.contains("x2")
                ? new BlockPos(region.getInt("x2"), region.getInt("y2"), region.getInt("z2"))
                : c1;
        return boxContains(c1, c2, pos);
    }

    private static void recordSit(ItemStack stack, BlockPos pos, Level level) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            CompoundTag sit = new CompoundTag();
            sit.putInt("x", pos.getX());
            sit.putInt("y", pos.getY());
            sit.putInt("z", pos.getZ());
            sit.putString("dim", level.dimension().location().toString());
            tag.put(TAG_SIT, sit);
            return CustomData.of(tag);
        });
    }

    private static void clearSit(ItemStack stack) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            tag.remove(TAG_SIT);
            return CustomData.of(tag);
        });
    }

    /** 读取坐垫位置；没有返回 null。 */
    public static BlockPos readSitPos(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        CompoundTag sit = data.copyTag().getCompound(TAG_SIT);
        if (!sit.contains("x")) {
            return null;
        }
        return new BlockPos(sit.getInt("x"), sit.getInt("y"), sit.getInt("z"));
    }

    /** 读取指定维度内的坐垫位置；不在该维度返回 null。 */
    public static BlockPos readSitPos(ItemStack stack, ResourceKey<Level> dim) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        CompoundTag sit = data.copyTag().getCompound(TAG_SIT);
        if (!sit.contains("x") || !dim.location().toString().equals(sit.getString("dim"))) {
            return null;
        }
        return new BlockPos(sit.getInt("x"), sit.getInt("y"), sit.getInt("z"));
    }

    private static void recordTable(ItemStack stack, BlockPos pos, Level level) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            CompoundTag table = new CompoundTag();
            table.putInt("x", pos.getX());
            table.putInt("y", pos.getY());
            table.putInt("z", pos.getZ());
            table.putString("dim", level.dimension().location().toString());
            tag.put(TAG_TABLE, table);
            return CustomData.of(tag);
        });
    }

    private static void clearTable(ItemStack stack) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> {
            CompoundTag tag = data.copyTag();
            tag.remove(TAG_TABLE);
            return CustomData.of(tag);
        });
    }

    /** 读取餐桌位置；没有返回 null。 */
    public static BlockPos readTablePos(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        CompoundTag table = data.copyTag().getCompound(TAG_TABLE);
        if (!table.contains("x")) {
            return null;
        }
        return new BlockPos(table.getInt("x"), table.getInt("y"), table.getInt("z"));
    }

    /** 读取指定维度内的餐桌位置；不在该维度返回 null。 */
    public static BlockPos readTablePos(ItemStack stack, ResourceKey<Level> dim) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        CompoundTag table = data.copyTag().getCompound(TAG_TABLE);
        if (!table.contains("x") || !dim.location().toString().equals(table.getString("dim"))) {
            return null;
        }
        return new BlockPos(table.getInt("x"), table.getInt("y"), table.getInt("z"));
    }

    /** 该方块是不是森罗物语：厨房的餐桌（table_*）。用注册名判断，不直接引用其类，避免硬依赖。 */
    private static boolean isTableBlock(Level level, BlockPos pos) {
        Block block = level.getBlockState(pos).getBlock();
        ResourceLocation key = BuiltInRegistries.BLOCK.getKey(block);
        return key != null && "kaleidoscope_cookery".equals(key.getNamespace()) && key.getPath().startsWith("table_");
    }

    /** 读取所有已形成区域内的方块（下游遍历过滤用）。 */
    public static List<BlockPos> readRegionPositions(ItemStack stack, String key, ResourceKey<Level> dim) {
        List<BlockPos> result = new ArrayList<>();
        for (BlockPos[] region : readRegions(stack, key, dim)) {
            if (region[1] == null) {
                continue;
            }
            for (BlockPos p : BlockPos.betweenClosed(region[0], region[1])) {
                result.add(p.immutable());
            }
        }
        return result;
    }

    private static String modeNameKey(String mode) {
        return switch (mode) {
            case MODE_STORE -> "item.smarter_little_maid.binder.mode_work_store";
            case MODE_SIT -> "item.smarter_little_maid.binder.mode_sit";
            default -> "item.smarter_little_maid.binder.mode_work";
        };
    }
}
