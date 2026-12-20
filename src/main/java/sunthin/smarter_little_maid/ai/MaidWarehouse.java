package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.api.bauble.IChestType;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.inventory.chest.ChestManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import sunthin.smarter_little_maid.data.MaidUuid;
import sunthin.smarter_little_maid.item.ModItems;
import sunthin.smarter_little_maid.item.WarehouseBookItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * 女仆仓管的共用逻辑：读取绑定器饰品里的坐标、汇总存取方块物品、按稳定 UUID 找女仆。
 * 点货单菜单（服务端）和仓管任务/搬运都复用这里。
 */
public final class MaidWarehouse {

    /** 点货单界面上每种物品显示的数量上限（超过也只显示这么多，但实际数量单独记录）。 */
    public static final int DISPLAY_CAP = 999;

    private MaidWarehouse() {
    }

    /** 女仆当前是否处于「更聪明的仓管」工作模式。 */
    public static boolean isWarehouseMode(EntityMaid maid) {
        return maid.getTask() instanceof SmartWarehouseTask;
    }

    /** 找到女仆饰品栏里的仓库簿；没有返回 EMPTY。 */
    public static ItemStack findBinder(EntityMaid maid) {
        var baubles = maid.getMaidBauble();
        for (int i = 0; i < baubles.getSlots(); i++) {
            ItemStack stack = baubles.getStackInSlot(i);
            if (!stack.isEmpty() && stack.getItem() == ModItems.WAREHOUSE_BOOK.get()) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    /** 读取绑定器记录的存入区域内的所有方块（当前维度，下游遍历过滤）。 */
    public static List<BlockPos> storePositions(EntityMaid maid) {
        ItemStack binder = findBinder(maid);
        return binder.isEmpty() ? List.of()
                : WarehouseBookItem.readRegionPositions(binder, WarehouseBookItem.TAG_STORE, maid.level().dimension());
    }

    /** 读取绑定器记录的取出区域内的所有方块（当前维度，下游遍历过滤）。 */
    public static List<BlockPos> retrievePositions(EntityMaid maid) {
        ItemStack binder = findBinder(maid);
        return binder.isEmpty() ? List.of()
                : WarehouseBookItem.readRegionPositions(binder, WarehouseBookItem.TAG_RETRIEVE, maid.level().dimension());
    }

    /** 读取绑定器记录的坐垫坐标（当前维度）；没有返回 null。 */
    public static BlockPos sitPosition(EntityMaid maid) {
        ItemStack binder = findBinder(maid);
        return binder.isEmpty() ? null
                : WarehouseBookItem.readSitPos(binder, maid.level().dimension());
    }

    /** 汇总多个方块位置里的物品，按「物品类型」聚合成一行一个（数量不封顶）。 */
    public static List<ItemStack> aggregate(ServerLevel level, List<BlockPos> positions) {
        List<ItemStack> result = new ArrayList<>();
        for (BlockPos pos : positions) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be == null || !isStorage(be)) {
                continue;
            }
            if (isDuplicateChestHalf(level, pos)) {
                continue; // 双箱子右半边，与左半边共享容器，跳过
            }
            IItemHandler inv = StorageAccess.get(level, pos);
            if (inv == null) {
                continue;
            }
            for (int i = 0; i < inv.getSlots(); i++) {
                ItemStack stack = inv.getStackInSlot(i);
                if (!stack.isEmpty()) {
                    mergeInto(result, stack.copy());
                }
            }
        }
        return result;
    }

    /** 把同类型物品合并进列表；不同物品（含 NBT 不同）分开一格。 */
    private static void mergeInto(List<ItemStack> list, ItemStack stack) {
        for (ItemStack existing : list) {
            if (ItemStack.isSameItemSameComponents(existing, stack)) {
                existing.grow(stack.getCount());
                return;
            }
        }
        list.add(stack);
    }

    /** 把聚合列表复制成显示版：每种物品数量封顶到 {@link #DISPLAY_CAP}。 */
    public static List<ItemStack> cappedCopy(List<ItemStack> source) {
        List<ItemStack> result = new ArrayList<>(source.size());
        for (ItemStack s : source) {
            ItemStack c = s.copy();
            if (c.getCount() > DISPLAY_CAP) {
                c.setCount(DISPLAY_CAP);
            }
            result.add(c);
        }
        return result;
    }

    /** 在给定中心附近按稳定 UUID 找主人的女仆。 */
    public static EntityMaid findMaid(ServerLevel level, BlockPos center, UUID ownerId, UUID maidUuid, double radius) {
        List<EntityMaid> maids = level.getEntitiesOfClass(EntityMaid.class,
                new AABB(center).inflate(radius),
                m -> Objects.equals(ownerId, m.getOwnerUUID()));
        for (EntityMaid maid : maids) {
            UUID stable = MaidUuid.get(maid);
            if (stable != null && stable.equals(maidUuid)) {
                return maid;
            }
        }
        return null;
    }

    /** 用前置 ChestManager 判定是否是存储方块（兼容模组存储）。 */
    public static boolean isStorage(BlockEntity be) {
        for (IChestType type : ChestManager.getAllChestTypes()) {
            if (type.isChest(be)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 双箱子（大箱子）的两个半格共享同一个 54 格容器，遍历时若两半都读会重复计数。
     * 这里对右半边返回 true，让调用方跳过，只读左半边/单个箱子。
     */
    public static boolean isDuplicateChestHalf(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) == ChestType.RIGHT;
    }
}
