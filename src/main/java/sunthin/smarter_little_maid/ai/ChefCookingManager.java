package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityChair;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.item.crafting.SmokingRecipe;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.entity.SmokerBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.items.IItemHandler;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.ai.cook.TablePlacer;
import sunthin.smarter_little_maid.config.AiConfigData;
import sunthin.smarter_little_maid.config.AiConfigRegistry;
import sunthin.smarter_little_maid.item.OrderMenuItem;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * 厨师烹饪：点菜单确认后，女仆按点的菜查询烧炼/烟熏配方，从存储方块取食材和燃料，放到熔炉/烟熏炉里烹饪，
 * 再把成品丢给主人。多个炉子会并行做菜（每轮同时用满空闲炉子）。箱子里已有成品则直接取走；
 * 缺食材/缺燃料/做不了会向主人报告（开启主动聊天时）。燃料常态放在炉子里，只有燃料槽空时才补充。
 */
@EventBusSubscriber(modid = Smarter_little_maid.MODID)
public final class ChefCookingManager {

    private static final double ARRIVE_RADIUS = 3.0;
    private static final long JOB_TIMEOUT_TICKS = 20L * 600;   // 整个任务 10 分钟兜底
    private static final long COOK_TIMEOUT_TICKS = 20L * 60;   // 单轮烹饪等待 60 秒兜底

    /** 女仆 UUID → 烹饪任务队列（先进先出，同一时刻只跑队首一个） */
    private static final Map<UUID, ArrayDeque<CookingJob>> JOBS = new ConcurrentHashMap<>();
    /** 女仆 UUID → 烹饪期间被禁用的坐垫（烹饪结束后恢复被动骑乘） */
    private static final Map<UUID, EntityChair> LOCKED_CHAIRS = new ConcurrentHashMap<>();

    private ChefCookingManager() {
    }

    /** 该女仆当前是否正在烹饪（坐垫行为借此避免和烹饪抢导航）。 */
    public static boolean isCooking(EntityMaid maid) {
        ArrayDeque<CookingJob> queue = JOBS.get(maid.getUUID());
        return queue != null && !queue.isEmpty();
    }

    /** 禁用女仆自己坐垫的被动骑乘（烹饪期间避免走向主人/炉子时被强制坐下）。 */
    private static void lockChair(EntityMaid maid) {
        EntityChair chair = findChair(maid);
        if (chair != null) {
            chair.setTameableCanRide(false);
            LOCKED_CHAIRS.put(maid.getUUID(), chair);
        }
    }

    /** 恢复女仆坐垫的被动骑乘（烹饪结束）。 */
    private static void restoreChair(UUID maidUuid) {
        EntityChair chair = LOCKED_CHAIRS.remove(maidUuid);
        if (chair != null && !chair.isRemoved()) {
            chair.setTameableCanRide(true);
        }
    }

    /** 找到女仆绑定的坐垫实体（当前维度）。 */
    private static EntityChair findChair(EntityMaid maid) {
        BlockPos sit = MaidChef.sitPosition(maid);
        if (sit == null) {
            return null;
        }
        List<EntityChair> chairs = maid.level().getEntitiesOfClass(EntityChair.class, new AABB(sit), e -> true);
        return chairs.isEmpty() ? null : chairs.get(0);
    }

    /** 提交一次烹饪：把 {@code order}（每项是菜类型 + 数量）交给女仆逐个完成。 */
    public static void submit(EntityMaid maid, List<ItemStack> order, ServerPlayer owner, ItemStack orderMenu) {
        if (order == null || order.isEmpty()) {
            return;
        }
        if (maid.isPassenger()) {
            maid.stopRiding();
        }
        // 烹饪期间禁用坐垫被动骑乘，避免女仆走向主人/炉子时被自己的坐垫强制坐下
        lockChair(maid);
        List<BlockPos> storeBlocks = MaidChef.storePositions(maid);
        List<BlockPos> workPositions = MaidChef.workPositions(maid);
        ArrayDeque<CookingJob> queue = JOBS.computeIfAbsent(maid.getUUID(), k -> new ArrayDeque<>());
        for (ItemStack dish : order) {
            if (dish.isEmpty()) {
                continue;
            }
            queue.add(new CookingJob(maid, owner.getUUID(), dish.copy(), storeBlocks, workPositions, orderMenu,
                    maid.level().getGameTime() + JOB_TIMEOUT_TICKS));
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (!JOBS.isEmpty()) {
            Iterator<Map.Entry<UUID, ArrayDeque<CookingJob>>> it = JOBS.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, ArrayDeque<CookingJob>> e = it.next();
                UUID maidUuid = e.getKey();
                ArrayDeque<CookingJob> queue = e.getValue();
                if (queue.isEmpty()) {
                    it.remove();
                    restoreChair(maidUuid);
                    continue;
                }
                CookingJob job = queue.peek();
                if (job.tick()) {
                    queue.poll();
                    if (queue.isEmpty()) {
                        it.remove();
                        restoreChair(maidUuid);
                        // 整单结束（完成或失败）才清空点菜单的订单记录
                        OrderMenuItem.clearOrderItems(job.orderMenu);
                    }
                }
            }
        }
    }

    private enum Phase { CHECK_CHEST, RESOLVE, GATHER, FILL, COOK, DELIVER }

    private static final class CookingJob {
        final EntityMaid maid;
        final UUID ownerId;
        final ItemStack dish;          // 菜类型（count 作为 remaining 使用）
        final List<BlockPos> storeBlocks;
        final List<BlockPos> workPositions;
        final ItemStack orderMenu;     // 下单的点菜单，完成后清空它的订单记录
        final long deadline;

        int remaining;
        boolean resolved;
        RecipeHolder<? extends AbstractCookingRecipe> recipe;
        Ingredient ingredient;
        ItemStack ingredientDisplay = ItemStack.EMPTY;
        List<BlockPos> workBlocks = List.of();  // 过滤后的炉子（烟熏炉或熔炉）

        Phase phase = Phase.CHECK_CHEST;
        BlockPos targetStore;          // 当前要走的存储方块
        ItemStack carry = ItemStack.EMPTY;       // 要丢给主人的成品（累计）

        // 轮次状态：每轮同时用 min(remaining, 炉子数) 个炉子并行做菜
        int roundSize;
        int roundIndex;
        int fuelNeeded;
        final List<ItemStack> gatheredIngredients = new ArrayList<>();
        final List<ItemStack> gatheredFuel = new ArrayList<>();
        long cookWaitUntil;

        CookingJob(EntityMaid maid, UUID ownerId, ItemStack dish, List<BlockPos> storeBlocks,
                   List<BlockPos> workPositions, ItemStack orderMenu, long deadline) {
            this.maid = maid;
            this.ownerId = ownerId;
            this.dish = dish;
            this.remaining = dish.getCount();
            this.storeBlocks = storeBlocks;
            this.workPositions = workPositions;
            this.orderMenu = orderMenu;
            this.deadline = deadline;
        }

        /** 每 tick 推进；返回 true 表示任务结束（完成/失败），应从队列移除。 */
        boolean tick() {
            if (maid.isRemoved() || !maid.isAlive() || maid.level().getGameTime() > deadline) {
                return true;
            }
            switch (phase) {
                case CHECK_CHEST -> {
                    // 快路径：箱子里已有成品，直接取
                    if (remaining <= 0) {
                        phase = Phase.DELIVER;
                        return false;
                    }
                    if (targetStore == null) {
                        targetStore = findStoreWith(s -> ItemStack.isSameItemSameComponents(s, dish));
                        if (targetStore == null) {
                            phase = Phase.DELIVER; // 箱子里没有，去交付（可能没东西）
                            return false;
                        }
                    }
                    if (walkTo(targetStore)) {
                        return false;
                    }
                    openStorage(maid, targetStore);
                    int taken = extractDish(targetStore);
                    targetStore = null;
                    if (taken > 0) {
                        if (carry.isEmpty()) {
                            carry = dish.copyWithCount(taken);
                        } else {
                            carry.grow(taken);
                        }
                        remaining -= taken;
                    }
                    return false;
                }
                case RESOLVE -> {
                    if (!resolve()) {
                        return true; // 做不了，已报告
                    }
                    resolved = true;
                    phase = Phase.GATHER;
                    return false;
                }
                case GATHER -> {
                    if (roundSize == 0) {
                        // 开新一轮：并行用满空闲炉子
                        roundSize = Math.min(remaining, workBlocks.size());
                        roundIndex = 0;
                        gatheredIngredients.clear();
                        gatheredFuel.clear();
                        fuelNeeded = 0;
                        for (int i = 0; i < roundSize; i++) {
                            IItemHandler inv = handler(workBlocks.get(i));
                            if (inv == null || inv.getStackInSlot(1).isEmpty()) {
                                fuelNeeded++;
                            }
                        }
                    }
                    if (gatheredIngredients.size() < roundSize) {
                        if (targetStore == null) {
                            targetStore = findStoreWith(ingredient::test);
                            if (targetStore == null) {
                                report("（系统：你缺少「" + ingredientDisplay.getDisplayName().getString()
                                        + "」，无法继续烹饪。请主动告诉主人你缺少什么材料。只输出你要说的话本身。）");
                                return true;
                            }
                        }
                        if (walkTo(targetStore)) {
                            return false;
                        }
                        openStorage(maid, targetStore);
                        // 到达后一次性取完这个箱子里的食材，避免反复开箱累积开箱计数
                        while (gatheredIngredients.size() < roundSize) {
                            ItemStack ing = extractOne(targetStore, ingredient::test);
                            if (ing.isEmpty()) {
                                break;
                            }
                            gatheredIngredients.add(ing);
                        }
                        targetStore = null;
                        return false;
                    }
                    if (gatheredFuel.size() < fuelNeeded) {
                        if (targetStore == null) {
                            targetStore = findStoreWith(AbstractFurnaceBlockEntity::isFuel);
                            if (targetStore == null) {
                                report("（系统：你缺少燃料，无法继续烹饪。请主动告诉主人缺少燃料。只输出你要说的话本身。）");
                                return true;
                            }
                        }
                        if (walkTo(targetStore)) {
                            return false;
                        }
                        openStorage(maid, targetStore);
                        while (gatheredFuel.size() < fuelNeeded) {
                            ItemStack fuel = extractOne(targetStore, AbstractFurnaceBlockEntity::isFuel);
                            if (fuel.isEmpty()) {
                                break;
                            }
                            gatheredFuel.add(fuel);
                        }
                        targetStore = null;
                        return false;
                    }
                    phase = Phase.FILL;
                    return false;
                }
                case FILL -> {
                    if (roundIndex >= roundSize) {
                        cookWaitUntil = maid.level().getGameTime() + COOK_TIMEOUT_TICKS;
                        roundIndex = 0;
                        phase = Phase.COOK;
                        return false;
                    }
                    BlockPos furnace = workBlocks.get(roundIndex);
                    if (walkTo(furnace)) {
                        return false;
                    }
                    IItemHandler inv = handler(furnace);
                    if (inv == null) {
                        roundIndex++;
                        return false;
                    }
                    // 取走 result 槽里残留的成品（可能是上一轮没取走的），放进 carry 一起交付，避免和这次烤的混淆
                    ItemStack stale = inv.getStackInSlot(2);
                    if (!stale.isEmpty()) {
                        ItemStack taken = inv.extractItem(2, stale.getCount(), false);
                        if (!taken.isEmpty()) {
                            if (carry.isEmpty()) {
                                carry = taken.copy();
                            } else {
                                carry.grow(taken.getCount());
                            }
                        }
                    }
                    if (inv.getStackInSlot(1).isEmpty() && !gatheredFuel.isEmpty()) {
                        ItemStack fuel = gatheredFuel.remove(gatheredFuel.size() - 1);
                        ItemStack leftover = inv.insertItem(1, fuel, false);
                        if (!leftover.isEmpty()) {
                            gatheredFuel.add(leftover);
                        }
                    }
                    if (!gatheredIngredients.isEmpty()) {
                        ItemStack ing = gatheredIngredients.remove(gatheredIngredients.size() - 1);
                        ItemStack leftover = inv.insertItem(0, ing, false);
                        if (!leftover.isEmpty()) {
                            gatheredIngredients.add(leftover);
                        }
                    }
                    roundIndex++;
                    return false;
                }
                case COOK -> {
                    if (roundIndex >= roundSize) {
                        phase = Phase.DELIVER;
                        return false;
                    }
                    BlockPos furnace = workBlocks.get(roundIndex);
                    if (walkTo(furnace)) {
                        return false;
                    }
                    IItemHandler inv = handler(furnace);
                    if (inv == null) {
                        roundIndex++;
                        return false;
                    }
                    ItemStack result = inv.getStackInSlot(2);
                    if (!result.isEmpty()) {
                        // 每个炉子每轮只取 1 个（避免 result 槽残留/堆叠导致 remaining 减多）
                        ItemStack ex = inv.extractItem(2, 1, false);
                        if (!ex.isEmpty()) {
                            if (carry.isEmpty()) {
                                carry = ex.copy();
                            } else {
                                carry.grow(1);
                            }
                            remaining -= 1;
                            roundIndex++;
                        }
                    } else if (maid.level().getGameTime() > cookWaitUntil) {
                        roundIndex++; // 超时，放弃这个炉子这轮
                    }
                    return false;
                }
                case DELIVER -> {
                    if (carry.isEmpty()) {
                        if (remaining > 0) {
                            resetRound();
                            phase = resolved ? Phase.GATHER : Phase.RESOLVE;
                            return false;
                        }
                        return true;
                    }
                    // 绑定了餐桌 → 优先放餐桌；餐桌满了或没绑定 → 丢给主人
                    BlockPos table = MaidChef.tablePosition(maid);
                    if (table != null) {
                        if (walkTo(table)) {
                            return false; // 还在走向餐桌
                        }
                        if (TablePlacer.place(maid.level(), table, carry)) {
                            carry = ItemStack.EMPTY;
                            if (remaining > 0) {
                                resetRound();
                                phase = resolved ? Phase.GATHER : Phase.RESOLVE;
                                return false;
                            }
                            return true;
                        }
                        // 餐桌满，退回丢给主人
                    }
                    if (!walkToOwner()) {
                        throwCarry();
                        carry = ItemStack.EMPTY;
                        if (remaining > 0) {
                            resetRound();
                            phase = resolved ? Phase.GATHER : Phase.RESOLVE;
                            return false;
                        }
                        return true;
                    }
                    return false;
                }
            }
            return false;
        }

        private void resetRound() {
            roundSize = 0;
            roundIndex = 0;
            gatheredIngredients.clear();
            gatheredFuel.clear();
        }

        /** 查询烧炼/烟熏配方，优先烟熏炉；确定食材和可用炉子。成功返回 true，做不了则报告并返回 false。 */
        private boolean resolve() {
            var level = maid.level();
            var manager = level.getRecipeManager();

            RecipeHolder<? extends AbstractCookingRecipe> smokingRecipe = null;
            for (RecipeHolder<SmokingRecipe> h : manager.getAllRecipesFor(RecipeType.SMOKING)) {
                if (ItemStack.isSameItemSameComponents(h.value().getResultItem(level.registryAccess()), dish)) {
                    smokingRecipe = h;
                    break;
                }
            }
            RecipeHolder<? extends AbstractCookingRecipe> smeltingRecipe = null;
            for (RecipeHolder<SmeltingRecipe> h : manager.getAllRecipesFor(RecipeType.SMELTING)) {
                if (ItemStack.isSameItemSameComponents(h.value().getResultItem(level.registryAccess()), dish)) {
                    smeltingRecipe = h;
                    break;
                }
            }

            List<BlockPos> furnaces = new ArrayList<>();
            List<BlockPos> smokers = new ArrayList<>();
            for (BlockPos pos : workPositions) {
                BlockEntity be = level.getBlockEntity(pos);
                if (be instanceof SmokerBlockEntity) {
                    smokers.add(pos);
                } else if (be instanceof FurnaceBlockEntity) {
                    furnaces.add(pos);
                }
            }

            // 收集所有可用的炉子：烟熏炉优先排前面，熔炉排后面，并行用满
            recipe = smokingRecipe != null ? smokingRecipe : smeltingRecipe;
            List<BlockPos> all = new ArrayList<>();
            if (smokingRecipe != null) {
                all.addAll(smokers);
            }
            if (smeltingRecipe != null) {
                all.addAll(furnaces);
            }
            if (recipe == null || all.isEmpty()) {
                report("（系统：你无法制作「" + dish.getDisplayName().getString()
                        + "」，因为没有对应的烹饪配方或没有合适的炉子。请主动告诉主人你做不了这道菜。只输出你要说的话本身。）");
                return false;
            }
            workBlocks = all;
            ingredient = recipe.value().getIngredients().get(0);
            ItemStack[] items = ingredient.getItems();
            ingredientDisplay = items.length > 0 ? items[0] : ItemStack.EMPTY;
            return true;
        }

        /** 从某个存储方块取出所有与 dish 相同的成品，返回取到的数量。 */
        private int extractDish(BlockPos store) {
            IItemHandler inv = handler(store);
            if (inv == null) {
                return 0;
            }
            int taken = 0;
            for (int i = 0; i < inv.getSlots() && taken < remaining; i++) {
                ItemStack s = inv.getStackInSlot(i);
                if (s.isEmpty() || !ItemStack.isSameItemSameComponents(s, dish)) {
                    continue;
                }
                int n = Math.min(remaining - taken, s.getCount());
                taken += inv.extractItem(i, n, false).getCount();
            }
            return taken;
        }

        /** 从某个存储方块取出 1 个匹配的物品；没有返回 EMPTY。 */
        private ItemStack extractOne(BlockPos store, Predicate<ItemStack> match) {
            IItemHandler inv = handler(store);
            if (inv == null) {
                return ItemStack.EMPTY;
            }
            for (int i = 0; i < inv.getSlots(); i++) {
                ItemStack s = inv.getStackInSlot(i);
                if (!s.isEmpty() && match.test(s)) {
                    return inv.extractItem(i, 1, false);
                }
            }
            return ItemStack.EMPTY;
        }

        /** 在所有存储方块里找第一个含匹配物品的方块；没有返回 null。先查索引定位，verify 兜底陈旧。 */
        private BlockPos findStoreWith(Predicate<ItemStack> match) {
            for (Map.Entry<ChestIndex.ItemKey, List<BlockPos>> e : ChestIndex.index(maid, storeBlocks).entrySet()) {
                if (!match.test(e.getKey().stack())) {
                    continue;
                }
                for (BlockPos pos : e.getValue()) {
                    IItemHandler inv = handler(pos);
                    if (inv != null && hasMatching(inv, match)) {
                        return pos;
                    }
                }
            }
            // 索引没命中或已陈旧：失效后回退全扫描
            ChestIndex.invalidate(maid);
            for (BlockPos store : storeBlocks) {
                IItemHandler inv = handler(store);
                if (inv == null) {
                    continue;
                }
                for (int i = 0; i < inv.getSlots(); i++) {
                    ItemStack s = inv.getStackInSlot(i);
                    if (!s.isEmpty() && match.test(s)) {
                        return store;
                    }
                }
            }
            return null;
        }

        private boolean hasMatching(IItemHandler inv, Predicate<ItemStack> match) {
            for (int i = 0; i < inv.getSlots(); i++) {
                ItemStack s = inv.getStackInSlot(i);
                if (!s.isEmpty() && match.test(s)) {
                    return true;
                }
            }
            return false;
        }

        private void report(String prompt) {
            AiConfigData config = AiConfigRegistry.resolve(maid);
            if (config == null || !config.proactiveChat) {
                return;
            }
            ChatRoute route = config.privateChat ? ChatRoute.PRIVATE : ChatRoute.OWNER_ONLY;
            MaidChatRouter.send(maid, prompt, route);
        }

        private boolean walkTo(BlockPos pos) {
            double d = maid.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (d > ARRIVE_RADIUS * ARRIVE_RADIUS) {
                BehaviorUtils.setWalkAndLookTargetMemories(maid, pos, (float) MaidToolHelper.MOVE_SPEED, 1);
                return true; // 还在走
            }
            return false; // 到了
        }

        /** 走向主人，靠近后返回 false；主人不在线则原地丢出。 */
        private boolean walkToOwner() {
            ServerPlayer owner = resolveOwner();
            if (owner == null) {
                return false; // 主人不在线，原地丢
            }
            double d = maid.distanceToSqr(owner);
            if (d > ARRIVE_RADIUS * ARRIVE_RADIUS) {
                BehaviorUtils.setWalkAndLookTargetMemories(maid, owner, (float) MaidToolHelper.MOVE_SPEED, 1);
                return true;
            }
            return false;
        }

        /** 把 carry 丢给主人；主人不在线则原地丢出。 */
        private void throwCarry() {
            if (carry.isEmpty()) {
                return;
            }
            ServerPlayer owner = resolveOwner();
            if (owner != null) {
                GiveItemTool.dropToward(maid, owner, carry);
            } else {
                ItemEntity item = new ItemEntity(maid.level(), maid.getX(), maid.getEyeY() - 0.2, maid.getZ(), carry);
                item.setDefaultPickUpDelay();
                maid.level().addFreshEntity(item);
                MaidNoPickup.mark(maid);
            }
        }

        private ServerPlayer resolveOwner() {
            if (maid.level().getServer() == null) {
                return null;
            }
            return maid.level().getServer().getPlayerList().getPlayer(ownerId);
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
}
