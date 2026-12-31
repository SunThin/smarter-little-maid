package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 女仆的「箱子 → 物品 / 空位」会话内索引缓存：把给定箱子列表里每个物品出现在哪些箱子、
 * 以及哪些箱子还有空位记下来，让找物品/找空位时直接定位，避免反复遍历读物品栏。
 * 索引只是提示，真正取物/放物仍读箱子，所以索引陈旧也不会拿错（调用方 verify + 回退兜底）。
 * 重启后清空，不持久化。
 */
public final class ChestIndex {

    /** 索引兜底过期时间（外部改动会在大约这个时长后被重建捡到）。 */
    private static final long TTL_TICKS = 20L * 15;

    private static final Map<UUID, IndexData> CACHE = new ConcurrentHashMap<>();
    private static final Map<UUID, List<BlockPos>> SOURCES = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> BUILT_AT = new ConcurrentHashMap<>();

    private ChestIndex() {
    }

    /** 获取或构建女仆在 {@code positions} 上的物品索引（物品 → 箱子位置列表）。 */
    public static Map<ItemKey, List<BlockPos>> index(EntityMaid maid, List<BlockPos> positions) {
        return data(maid, positions).itemToChests;
    }

    /**
     * 过滤 {@code positions}，只保留含任一 {@code types} 物品的箱子（保持 positions 原顺序）。
     * 索引里没有命中时返回空列表，调用方回退全量兜底。
     */
    public static List<BlockPos> chestsWithAny(EntityMaid maid, List<BlockPos> positions, List<ItemStack> types) {
        if (types == null || types.isEmpty()) {
            return positions;
        }
        Map<ItemKey, List<BlockPos>> index = data(maid, positions).itemToChests;
        Set<BlockPos> has = new HashSet<>();
        for (ItemStack type : types) {
            List<BlockPos> chests = index.get(new ItemKey(type));
            if (chests != null) {
                has.addAll(chests);
            }
        }
        if (has.isEmpty()) {
            return List.of();
        }
        List<BlockPos> result = new ArrayList<>();
        for (BlockPos pos : positions) {
            if (has.contains(pos)) {
                result.add(pos);
            }
        }
        return result;
    }

    /** 过滤 {@code positions}，只保留还有空位（空槽或部分堆叠）的箱子（保持 positions 原顺序）。 */
    public static List<BlockPos> chestsWithSpace(EntityMaid maid, List<BlockPos> positions) {
        Set<BlockPos> space = data(maid, positions).spaceChests;
        List<BlockPos> result = new ArrayList<>();
        for (BlockPos pos : positions) {
            if (space.contains(pos)) {
                result.add(pos);
            }
        }
        return result;
    }

    /** 失效某女仆的索引（下次重建）。 */
    public static void invalidate(EntityMaid maid) {
        UUID id = maid.getUUID();
        CACHE.remove(id);
        SOURCES.remove(id);
        BUILT_AT.remove(id);
    }

    private static IndexData data(EntityMaid maid, List<BlockPos> positions) {
        UUID id = maid.getUUID();
        long now = maid.level().getGameTime();
        IndexData cached = CACHE.get(id);
        List<BlockPos> cachedSources = SOURCES.get(id);
        Long builtAt = BUILT_AT.get(id);
        if (cached != null && cachedSources != null && builtAt != null
                && cachedSources.equals(positions) && now - builtAt < TTL_TICKS) {
            return cached;
        }
        IndexData built = build(maid, positions);
        CACHE.put(id, built);
        SOURCES.put(id, new ArrayList<>(positions));
        BUILT_AT.put(id, now);
        return built;
    }

    private static IndexData build(EntityMaid maid, List<BlockPos> positions) {
        Map<ItemKey, List<BlockPos>> itemToChests = new HashMap<>();
        Set<BlockPos> spaceChests = new HashSet<>();
        Level level = maid.level();
        for (BlockPos pos : positions) {
            IItemHandler inv = StorageAccess.get(level, pos);
            if (inv == null) {
                continue;
            }
            if (MaidWarehouse.isDuplicateChestHalf(level, pos)) {
                continue; // 双箱子右半边，与左半边共享容器，跳过
            }
            boolean hasSpace = false;
            for (int i = 0; i < inv.getSlots(); i++) {
                ItemStack stack = inv.getStackInSlot(i);
                if (stack.isEmpty()) {
                    hasSpace = true;
                } else {
                    itemToChests.computeIfAbsent(new ItemKey(stack), k -> new ArrayList<>()).add(pos);
                    if (stack.getCount() < stack.getMaxStackSize()) {
                        hasSpace = true;
                    }
                }
            }
            if (hasSpace) {
                spaceChests.add(pos);
            }
        }
        return new IndexData(itemToChests, spaceChests);
    }

    private record IndexData(Map<ItemKey, List<BlockPos>> itemToChests, Set<BlockPos> spaceChests) {
    }

    /** 索引键：数量归一为 1 的物品类型。{@link ItemStack} 没覆写 equals/hashCode，这里用标签语义。 */
    public record ItemKey(ItemStack stack) {
        public ItemKey {
            stack = stack.copyWithCount(1);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof ItemKey key && ItemStack.isSameItemSameTags(stack, key.stack);
        }

        @Override
        public int hashCode() {
            // 1.20.1 没有 hashItemAndComponents；用与 isSameItemSameTags 一致的「物品 + 标签」哈希
            return java.util.Objects.hash(stack.getItem(), stack.getTag());
        }
    }
}
