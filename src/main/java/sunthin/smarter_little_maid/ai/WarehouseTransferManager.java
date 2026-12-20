package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityChair;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import sunthin.smarter_little_maid.Smarter_little_maid;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 仓管搬运：点货单确认后，女仆「像玩家一样」把物品从来源方块一次性塞满背包，再走到目标方块放下；
 * 背包装不下就多跑几趟。每个任务可以带多个物品类型（同一方向），一次塞满背包再走。
 */
@EventBusSubscriber(modid = Smarter_little_maid.MODID)
public final class WarehouseTransferManager {

    private static final double ARRIVE_RADIUS = 3.0;
    private static final long TIMEOUT_TICKS = 20L * 120;

    /** 女仆 UUID → 待搬运任务队列（先进先出，同一时刻只跑队首一个） */
    private static final Map<UUID, ArrayDeque<TransferJob>> JOBS = new ConcurrentHashMap<>();
    /** 女仆 UUID → 搬运期间被禁用的坐垫（搬运结束后恢复被动骑乘） */
    private static final Map<UUID, EntityChair> LOCKED_CHAIRS = new ConcurrentHashMap<>();

    private WarehouseTransferManager() {
    }

    /** 该女仆当前是否正在搬运（坐垫行为借此避免和搬运抢导航）。 */
    public static boolean isTransferring(EntityMaid maid) {
        ArrayDeque<TransferJob> queue = JOBS.get(maid.getUUID());
        return queue != null && !queue.isEmpty();
    }

    /** 禁用女仆自己坐垫的被动骑乘（搬运期间避免走向箱子时被强制坐下）。 */
    private static void lockChair(EntityMaid maid) {
        EntityChair chair = findChair(maid);
        if (chair != null) {
            chair.setTameableCanRide(false);
            LOCKED_CHAIRS.put(maid.getUUID(), chair);
        }
    }

    private static void restoreChair(UUID maidUuid) {
        EntityChair chair = LOCKED_CHAIRS.remove(maidUuid);
        if (chair != null && !chair.isRemoved()) {
            chair.setTameableCanRide(true);
        }
    }

    private static EntityChair findChair(EntityMaid maid) {
        BlockPos sit = MaidWarehouse.sitPosition(maid);
        if (sit == null) {
            return null;
        }
        List<EntityChair> chairs = maid.level().getEntitiesOfClass(EntityChair.class, new AABB(sit), e -> true);
        return chairs.isEmpty() ? null : chairs.get(0);
    }

    /**
     * 提交一次搬运：把 {@code items}（多类物品）从 {@code sources} 搬到 {@code dests}。
     * 女仆若正坐在坐垫上会先下来。
     */
    public static void submit(EntityMaid maid, List<BlockPos> sources, List<BlockPos> dests, List<TransferItem> items) {
        if (sources == null || sources.isEmpty() || dests == null || dests.isEmpty() || items == null || items.isEmpty()) {
            return;
        }
        if (maid.isPassenger()) {
            maid.stopRiding();
        }
        // 搬运期间禁用坐垫被动骑乘，避免女仆走向箱子时被自己的坐垫强制坐下
        lockChair(maid);
        // 新的一轮搬运，失效箱子索引以便重建
        ChestIndex.invalidate(maid);
        // 来源箱子：含目标物品的优先；目标箱子：有空位的优先。其余放后面兜底（索引陈旧时仍能搬全）
        List<ItemStack> types = new ArrayList<>();
        for (TransferItem item : items) {
            types.add(item.type);
        }
        List<BlockPos> relevantSources = ChestIndex.chestsWithAny(maid, sources, types);
        List<BlockPos> spaceDests = ChestIndex.chestsWithSpace(maid, dests);
        List<BlockPos> orderedSources = reorder(sources, relevantSources);
        List<BlockPos> orderedDests = reorder(dests, spaceDests);
        JOBS.computeIfAbsent(maid.getUUID(), k -> new ArrayDeque<>())
                .add(new TransferJob(maid, orderedSources, orderedDests, items, maid.level().getGameTime() + TIMEOUT_TICKS));
    }

    /** 把 {@code first} 里的位置排到前面，{@code all} 里剩下的位置按原顺序接在后面。 */
    private static List<BlockPos> reorder(List<BlockPos> all, List<BlockPos> first) {
        Set<BlockPos> head = new HashSet<>(first);
        List<BlockPos> result = new ArrayList<>(first);
        for (BlockPos pos : all) {
            if (!head.contains(pos)) {
                result.add(pos);
            }
        }
        return result;
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (JOBS.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, ArrayDeque<TransferJob>>> it = JOBS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ArrayDeque<TransferJob>> e = it.next();
            UUID maidUuid = e.getKey();
            ArrayDeque<TransferJob> queue = e.getValue();
            if (queue.isEmpty()) {
                it.remove();
                restoreChair(maidUuid);
                continue;
            }
            if (queue.peek().tick()) {
                queue.poll();
                if (queue.isEmpty()) {
                    it.remove();
                    restoreChair(maidUuid);
                }
            }
        }
    }

    /** 一次搬运里的一项：物品类型 + 还要搬多少。 */
    public static final class TransferItem {
        final ItemStack type;
        int remaining;

        public TransferItem(ItemStack type, int remaining) {
            this.type = type.copyWithCount(1);
            this.remaining = remaining;
        }
    }

    private enum Phase { WALK_SOURCE, EXTRACT, WALK_DEST, INSERT }

    private static final class TransferJob {
        final EntityMaid maid;
        final List<BlockPos> sources;
        final List<BlockPos> dests;
        final List<TransferItem> items;
        final long deadline;
        Phase phase = Phase.WALK_SOURCE;
        int sourceIndex;
        int destIndex;
        boolean sourceExhausted;

        TransferJob(EntityMaid maid, List<BlockPos> sources, List<BlockPos> dests, List<TransferItem> items, long deadline) {
            this.maid = maid;
            this.sources = sources;
            this.dests = dests;
            this.items = items;
            this.deadline = deadline;
        }

        /** 每 tick 推进；返回 true 表示任务结束（完成/失败），应从队列移除。 */
        boolean tick() {
            if (maid.isRemoved() || !maid.isAlive() || maid.level().getGameTime() > deadline) {
                return true;
            }
            switch (phase) {
                case WALK_SOURCE -> {
                    if (walkTo(sources.get(sourceIndex))) {
                        return false;
                    }
                    phase = Phase.EXTRACT;
                    return false;
                }
                case EXTRACT -> {
                    IItemHandler inv = handler(sources.get(sourceIndex));
                    if (inv == null) {
                        if (sourceIndex + 1 < sources.size()) {
                            sourceIndex++; // 这个来源方块没了，去下一个
                            phase = Phase.WALK_SOURCE;
                            return false;
                        }
                        sourceExhausted = true;
                        phase = Phase.WALK_DEST;
                        return false;
                    }
                    openStorage(maid, sources.get(sourceIndex));
                    extractAll(inv);
                    if (!hasRemaining() || backpackFull()) {
                        phase = Phase.WALK_DEST; // 搬完 / 背包满了，去放
                        return false;
                    }
                    if (sourceIndex + 1 < sources.size()) {
                        sourceIndex++; // 这个来源空了，去下一个
                        phase = Phase.WALK_SOURCE;
                        return false;
                    }
                    sourceExhausted = true;
                    phase = Phase.WALK_DEST;
                    return false;
                }
                case WALK_DEST -> {
                    if (walkTo(dests.get(destIndex))) {
                        return false;
                    }
                    phase = Phase.INSERT;
                    return false;
                }
                case INSERT -> {
                    IItemHandler inv = handler(dests.get(destIndex));
                    if (inv == null) {
                        if (destIndex + 1 < dests.size()) {
                            destIndex++;
                            phase = Phase.WALK_DEST;
                            return false;
                        }
                        return true;
                    }
                    openStorage(maid, dests.get(destIndex));
                    dumpAll(inv);
                    if (destIndex + 1 < dests.size() && backpackHasTargetItems()) {
                        destIndex++; // 这个目标放满了，去下一个
                        phase = Phase.WALK_DEST;
                        return false;
                    }
                    if (hasRemaining() && !sourceExhausted) {
                        phase = Phase.WALK_SOURCE; // 还有没搬完的，回去继续
                        return false;
                    }
                    return true; // 全部搬完，或来源已空（找不到更多）
                }
            }
            return false;
        }

        /** 把当前来源方块里所有目标物品尽量塞进背包。 */
        private void extractAll(IItemHandler inv) {
            IItemHandler backpack = maid.getAvailableBackpackInv();
            for (TransferItem item : items) {
                if (item.remaining <= 0) {
                    continue;
                }
                item.remaining -= moveType(inv, backpack, item.type, item.remaining);
            }
        }

        /** 把背包里所有目标物品尽量放进当前目标方块。 */
        private void dumpAll(IItemHandler inv) {
            IItemHandler backpack = maid.getAvailableBackpackInv();
            for (TransferItem item : items) {
                moveType(backpack, inv, item.type, Integer.MAX_VALUE);
            }
        }

        private boolean hasRemaining() {
            for (TransferItem item : items) {
                if (item.remaining > 0) {
                    return true;
                }
            }
            return false;
        }

        private boolean backpackFull() {
            IItemHandler backpack = maid.getAvailableBackpackInv();
            for (int i = 0; i < backpack.getSlots(); i++) {
                if (backpack.getStackInSlot(i).isEmpty()) {
                    return false;
                }
            }
            return true;
        }

        /** 背包里是否还有「目标物品」（还没放进箱子里的）；用于判断当前目标箱子是否放满了。 */
        private boolean backpackHasTargetItems() {
            IItemHandler backpack = maid.getAvailableBackpackInv();
            for (int i = 0; i < backpack.getSlots(); i++) {
                ItemStack stack = backpack.getStackInSlot(i);
                if (stack.isEmpty()) {
                    continue;
                }
                for (TransferItem item : items) {
                    if (ItemStack.isSameItemSameComponents(stack, item.type)) {
                        return true;
                    }
                }
            }
            return false;
        }

        private boolean walkTo(BlockPos pos) {
            double d = maid.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (d > ARRIVE_RADIUS * ARRIVE_RADIUS) {
                net.minecraft.world.entity.ai.behavior.BehaviorUtils.setWalkAndLookTargetMemories(
                        maid, pos, (float) MaidToolHelper.MOVE_SPEED, 1);
                return true;
            }
            return false;
        }

        private IItemHandler handler(BlockPos pos) {
            return StorageAccess.get(maid.level(), pos);
        }
    }

    /**
     * 打开原版箱子/木桶（动画 + 音效）。这里只 startOpen，不手动 stopOpen：
     * MC 1.20+ 的 ContainerOpenersCounter 会在数 tick 后 recheck，因女仆并非真正打开箱子的玩家而自动归零关闭；
     * 手动 stopOpen 会把 openCount 减成负数，导致后续开箱动画反了（右键开却放关、退出反而放开）。
     */
    private static void openStorage(EntityMaid maid, BlockPos pos) {
        BlockEntity be = maid.level().getBlockEntity(pos);
        if (be == null || !(maid.getOwner() instanceof Player owner)) {
            return;
        }
        if (be instanceof ChestBlockEntity chest) {
            chest.startOpen(owner);
        } else if (be instanceof BarrelBlockEntity barrel) {
            barrel.startOpen(owner);
        }
    }

    /** 把 type 从 from 搬到 to（背包或方块），最多 max 个；返回实际搬动的数量。 */
    private static int moveType(IItemHandler from, IItemHandler to, ItemStack type, int max) {
        int moved = 0;
        for (int slot = 0; slot < from.getSlots() && moved < max; slot++) {
            ItemStack stack = from.getStackInSlot(slot);
            if (stack.isEmpty() || !ItemStack.isSameItemSameComponents(stack, type)) {
                continue;
            }
            int toMove = Math.min(max - moved, stack.getCount());
            ItemStack extracted = from.extractItem(slot, toMove, false);
            ItemStack leftover = ItemHandlerHelper.insertItemStacked(to, extracted, false);
            moved += toMove - leftover.getCount();
            if (!leftover.isEmpty()) {
                ItemStack back = ItemHandlerHelper.insertItemStacked(from, leftover, false);
                if (!back.isEmpty()) {
                    from.insertItem(slot, back, false);
                }
            }
        }
        return moved;
    }
}
