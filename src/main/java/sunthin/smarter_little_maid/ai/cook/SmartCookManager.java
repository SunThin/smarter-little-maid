package sunthin.smarter_little_maid.ai.cook;

import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityChair;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.ai.ChatRoute;
import sunthin.smarter_little_maid.ai.ChestIndex;
import sunthin.smarter_little_maid.ai.GiveItemTool;
import sunthin.smarter_little_maid.ai.MaidChatRouter;
import sunthin.smarter_little_maid.ai.MaidChef;
import sunthin.smarter_little_maid.ai.MaidNoPickup;
import sunthin.smarter_little_maid.ai.MaidToolHelper;
import sunthin.smarter_little_maid.ai.StorageAccess;
import sunthin.smarter_little_maid.config.AiConfigData;
import sunthin.smarter_little_maid.config.AiConfigRegistry;
import sunthin.smarter_little_maid.item.OrderMenuItem;
import org.slf4j.Logger;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * 更聪明的大厨：点菜单确认后，把每道菜展开成配方依赖树（先做子配料再做本道菜），
 * 女仆逐个动作执行：从存储取料 → 走到烹饪方块 → 按各方块的特殊操作做菜 → 成品交给主人。
 * 不做任务并行（同一女仆同一时刻只做一个动作）。
 */
@Mod.EventBusSubscriber(modid = Smarter_little_maid.MODID)
public final class SmartCookManager {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final double ARRIVE_RADIUS = 3.0;
    private static final long JOB_TIMEOUT_TICKS = 20L * 900; // 整单 15 分钟兜底
    /** 1.20.1 的 ItemTags 没有 MEAT（1.21 才有），这里按注册名取同一个标签键；缺失时只是显示回落为物品名 */
    private static final TagKey<net.minecraft.world.item.Item> MEAT =
            TagKey.create(Registries.ITEM, new ResourceLocation("minecraft", "meat"));

    private static final Map<UUID, ArrayDeque<CookJob>> JOBS = new ConcurrentHashMap<>();
    private static final Map<UUID, EntityChair> LOCKED_CHAIRS = new ConcurrentHashMap<>();
    private static final Map<ServerLevel, CookRecipeIndex> INDEX_CACHE = new ConcurrentHashMap<>();

    private SmartCookManager() {
    }

    public static boolean isCooking(EntityMaid maid) {
        ArrayDeque<CookJob> queue = JOBS.get(maid.getUUID());
        return queue != null && !queue.isEmpty();
    }

    /** 提交一次烹饪：{@code order} 每项是菜类型 + 数量，逐个展开成配方树执行。 */
    public static void submit(EntityMaid maid, List<ItemStack> order, ServerPlayer owner, ItemStack orderMenu) {
        if (order == null || order.isEmpty() || !(maid.level() instanceof ServerLevel level)) {
            return;
        }
        if (maid.isPassenger()) {
            maid.stopRiding();
        }
        lockChair(maid);
        CookRecipeIndex index = index(level);
        List<BlockPos> storeBlocks = MaidChef.storePositions(maid);
        List<BlockPos> workBlocks = MaidChef.workPositions(maid);
        ArrayDeque<CookJob> queue = JOBS.computeIfAbsent(maid.getUUID(), k -> new ArrayDeque<>());
        for (ItemStack dish : order) {
            if (dish.isEmpty()) {
                continue;
            }
            // 规划时「现成的优先」：某个食材（含中间产物）在背包/存储里已有，就直接取、不再往下拆
            Predicate<Ingredient> available = ing -> CookItemUtil.count(maid, ing::test) > 0
                    || hasInStorage(maid, ing::test, storeBlocks);
            List<CookAction> actions = CookPlanner.plan(level, dish, dish.getCount(), index, available);
            LOGGER.info("[Cook] dish={} actions={}", dish, actions);
            queue.add(new CookJob(maid, owner.getUUID(), dish.copy(), actions, storeBlocks, workBlocks,
                    orderMenu, level.getGameTime() + JOB_TIMEOUT_TICKS));
        }
    }

    private static boolean hasInStorage(EntityMaid maid, Predicate<ItemStack> match, List<BlockPos> storeBlocks) {
        for (Map.Entry<ChestIndex.ItemKey, List<BlockPos>> e : ChestIndex.index(maid, storeBlocks).entrySet()) {
            if (!match.test(e.getKey().stack())) {
                continue;
            }
            for (BlockPos pos : e.getValue()) {
                IItemHandler inv = StorageAccess.get(maid.level(), pos);
                if (inv != null && hasMatching(inv, match)) {
                    return true;
                }
            }
        }
        ChestIndex.invalidate(maid);
        for (BlockPos store : storeBlocks) {
            IItemHandler inv = StorageAccess.get(maid.level(), store);
            if (inv != null && hasMatching(inv, match)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMatching(IItemHandler inv, Predicate<ItemStack> match) {
        for (int i = 0; i < inv.getSlots(); i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (!s.isEmpty() && match.test(s)) {
                return true;
            }
        }
        return false;
    }

    private static CookRecipeIndex index(ServerLevel level) {
        return INDEX_CACHE.computeIfAbsent(level, CookRecipeIndex::build);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (JOBS.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, ArrayDeque<CookJob>>> it = JOBS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ArrayDeque<CookJob>> e = it.next();
            UUID maidUuid = e.getKey();
            ArrayDeque<CookJob> queue = e.getValue();
            if (queue.isEmpty()) {
                it.remove();
                restoreChair(maidUuid);
                continue;
            }
            CookJob job = queue.peek();
            if (job.tick()) {
                // 单个菜结束（正常或异常），释放烹饪资源（如解绑石磨上还在绕圈的女仆）；正常结束已在能力内部解绑，这里是异常兜底
                for (ICookCapability cap : CookCapabilityRegistry.all()) {
                    cap.release(job.maid);
                }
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
        BlockPos sit = MaidChef.sitPosition(maid);
        if (sit == null) {
            return null;
        }
        List<EntityChair> chairs = maid.level().getEntitiesOfClass(EntityChair.class, new AABB(sit), e -> true);
        return chairs.isEmpty() ? null : chairs.get(0);
    }

    private static final class CookJob {
        final EntityMaid maid;
        final UUID ownerId;
        final ItemStack dish;              // 菜类型（count 用 orderedCount 单独记）
        final int orderedCount;
        final List<CookAction> actions;
        final List<BlockPos> storeBlocks;
        final List<BlockPos> workBlocks;
        final ItemStack orderMenu;
        final long deadline;

        int actionIndex;

        // Fetch 子状态
        BlockPos fetchTarget;

        // Cook 子状态
        BlockPos cookPos;
        int cookDone;
        long nextCookTick;

        // Transform 子状态
        int transformDone;
        // 打水子状态：当前要走去的水源方块
        BlockPos waterPos;
        // Cook 之间需要补一桶水（能力消耗水桶返还空桶后，自动打水补足）
        boolean needWaterRefill;
        // 剩余还需要水桶的 Cook 次数（跨 action 的水桶循环；每次消耗水桶的 Cook 完成后递减）
        int waterNeededLeft;

        // 交付子状态：已从背包取出、正在走向餐桌/主人的成品（跨 tick 保留，避免走路时丢失）
        ItemStack pendingCarry = ItemStack.EMPTY;

        CookJob(EntityMaid maid, UUID ownerId, ItemStack dish, List<CookAction> actions,
                List<BlockPos> storeBlocks, List<BlockPos> workBlocks, ItemStack orderMenu, long deadline) {
            this.maid = maid;
            this.ownerId = ownerId;
            this.dish = dish.copyWithCount(1);
            this.orderedCount = dish.getCount();
            this.actions = actions;
            this.storeBlocks = storeBlocks;
            this.workBlocks = workBlocks;
            this.orderMenu = orderMenu;
            this.deadline = deadline;
            int waterNeeded = 0;
            for (CookAction action : actions) {
                if (action instanceof CookAction.Cook c) {
                    ICookCapability cap = CookCapabilityRegistry.get(c.step().capabilityId());
                    if (cap != null && cap.consumesWaterBucket()) {
                        waterNeeded += c.crafts();
                    }
                }
            }
            this.waterNeededLeft = waterNeeded;
        }

        /** 每 tick 推进；返回 true 表示任务结束（完成/失败），应从队列移除。 */
        boolean tick() {
            if (maid.isRemoved() || !maid.isAlive() || maid.level().getGameTime() > deadline) {
                return true;
            }
            if (actionIndex >= actions.size()) {
                return deliver();
            }
            CookAction action = actions.get(actionIndex);
            if (action instanceof CookAction.Fetch fetch) {
                return fetch(fetch);
            }
            if (action instanceof CookAction.Cook cook) {
                return cook(cook);
            }
            if (action instanceof CookAction.Transform transform) {
                return transform(transform);
            }
            return false;
        }

        // ---- Transform：无需方块，直接从背包转换 ----

        private boolean transform(CookAction.Transform t) {
            if (transformDone >= t.times()) {
                actionIndex++;
                transformDone = 0;
                waterPos = null;
                return false;
            }
            SpecialRecipe special = t.special();
            if (special.requiresWaterSource()) {
                // 打水：先走到附近水源旁
                if (waterPos == null) {
                    waterPos = findWaterNearby();
                    if (waterPos == null) {
                        report("（系统：附近没有水源，你无法打水。请主动告诉主人附近缺水，只输出你要说的话本身。）");
                        return true;
                    }
                    equipEmptyBucket();
                }
                if (walkTo(waterPos)) {
                    return false; // 还在走向水源
                }
                if (!fillWaterBucket()) {
                    waterPos = null;
                    return true;
                }
                transformDone++;
                waterPos = null;
                return false;
            }
            ItemStack in = CookItemUtil.extract(maid, special.input()::test);
            if (in.isEmpty()) {
                report("（系统：你缺少做菜材料，找不到「" + display(special.input())
                        + "」。请主动告诉主人你缺什么材料。只输出你要说的话本身。）");
                return true;
            }
            CookItemUtil.insertToBackpack(maid, special.output().copy());
            transformDone++;
            return false;
        }

        /** Cook 之间补一桶水：走到水源旁，空桶 → 水桶。返回 true 表示任务结束（缺水），false 表示本 tick 结束或补完了。 */
        private boolean refillWater() {
            if (waterPos == null) {
                waterPos = findWaterNearby();
                if (waterPos == null) {
                    report("（系统：附近没有水源，你无法打水。请主动告诉主人附近缺水，只输出你要说的话本身。）");
                    return true; // 缺水，任务结束
                }
                equipEmptyBucket();
            }
            if (walkTo(waterPos)) {
                return false; // 还在走向水源
            }
            // 到了水源，空桶 → 水桶
            if (!fillWaterBucket()) {
                // 没空桶（返还机制没生效），跳过打水继续做菜，缺料时 cookTick 会报告
                needWaterRefill = false;
                waterPos = null;
                return false;
            }
            needWaterRefill = false;
            waterPos = null;
            return false;
        }

        /** 找女仆附近最近的水源方块（水平 24 格、上下 4 格）；找不到返回 null。 */
        private BlockPos findWaterNearby() {
            BlockPos center = maid.blockPosition();
            int r = 24;
            int yRange = 4;
            BlockPos best = null;
            double bestDist = Double.MAX_VALUE;
            for (int y = center.getY() - yRange; y <= center.getY() + yRange; y++) {
                for (int x = center.getX() - r; x <= center.getX() + r; x++) {
                    for (int z = center.getZ() - r; z <= center.getZ() + r; z++) {
                        BlockPos p = new BlockPos(x, y, z);
                        if (isWaterSource(p)) {
                            double d = p.distSqr(center);
                            if (d < bestDist) {
                                bestDist = d;
                                best = p;
                            }
                        }
                    }
                }
            }
            return best;
        }

        private boolean isWaterSource(BlockPos p) {
            FluidState fs = maid.level().getFluidState(p);
            return fs.is(Fluids.WATER) && fs.isSource();
        }

        /** 把空桶切到主手（从背包或副手拿一个），女仆拿着桶去打水。 */
        private void equipEmptyBucket() {
            if (maid.getMainHandItem().is(Items.BUCKET)) {
                return; // 主手已经是空桶
            }
            ItemStack bucket = CookItemUtil.extract(maid, s -> s.is(Items.BUCKET));
            if (bucket.isEmpty()) {
                return;
            }
            ItemStack oldHand = maid.getMainHandItem();
            if (!oldHand.isEmpty()) {
                CookItemUtil.insertToBackpack(maid, oldHand);
            }
            maid.setItemInHand(InteractionHand.MAIN_HAND, bucket);
        }

        /** 打水（空桶 → 水桶）：挥手动 + 打水音效，消耗一个空桶，水桶放回背包。主手没空桶返回 false。 */
        private boolean fillWaterBucket() {
            ItemStack hand = maid.getMainHandItem();
            if (hand.isEmpty() || !hand.is(Items.BUCKET)) {
                return false;
            }
            maid.swing(InteractionHand.MAIN_HAND);
            maid.level().playSound(null, waterPos, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 1.0F, 1.0F);
            hand.shrink(1);
            CookItemUtil.insertToBackpack(maid, new ItemStack(Items.WATER_BUCKET));
            return true;
        }

        // ---- Fetch：从存储取料进背包 ----

        private boolean fetch(CookAction.Fetch fetch) {
            int have = CookItemUtil.count(maid, fetch.ingredient()::test);
            if (have >= fetch.count()) {
                actionIndex++;
                fetchTarget = null;
                return false;
            }
            int need = fetch.count() - have;
            if (fetchTarget == null) {
                fetchTarget = findStoreWith(fetch.ingredient()::test);
                if (fetchTarget == null) {
                    report("（系统：你缺少做菜材料，找不到「"
                            + display(fetch.ingredient()) + "」。请主动告诉主人你缺什么材料。只输出你要说的话本身。）");
                    return true;
                }
            }
            if (walkTo(fetchTarget)) {
                return false;
            }
            openStorage(maid, fetchTarget);
            // 到达后尽量取，直到取满 need 或这个箱子取空
            int taken = 0;
            while (taken < need) {
                ItemStack got = extractOne(fetchTarget, fetch.ingredient()::test);
                if (got.isEmpty()) {
                    break;
                }
                ItemStack leftover = CookItemUtil.insertToBackpack(maid, got);
                if (!leftover.isEmpty()) {
                    putBack(fetchTarget, leftover);
                    break;
                }
                taken += got.getCount();
            }
            fetchTarget = null;
            return false;
        }

        // ---- Cook：走到烹饪方块并推进 ----

        private boolean cook(CookAction.Cook cook) {
            ICookCapability cap = CookCapabilityRegistry.get(cook.step().capabilityId());
            if (cap == null) {
                actionIndex++;
                return false;
            }
            // Cook 之间需要补一桶水（消耗水桶返还空桶后自动打水）；必须在「进入下一个 action」之前打水
            if (needWaterRefill) {
                return refillWater();
            }
            if (cookDone >= cook.crafts()) {
                actionIndex++;
                cookDone = 0;
                cookPos = null;
                return false;
            }
            if (cookPos == null) {
                cookPos = findWorkBlock(cap);
                if (cookPos == null) {
                    report("（系统：找不到可用的「" + cap.getIcon().getHoverName().getString()
                            + "」（可能没绑定这个方块，或没点燃灶台）。请主动告诉主人缺什么。只输出你要说的话本身。）");
                    return true;
                }
            }
            if (walkToBeside(cookPos)) {
                return false;
            }
            if (maid.level().getGameTime() < nextCookTick) {
                return false;
            }
            CookResult r = cap.cookTick((ServerLevel) maid.level(), maid, cookPos, cook.step());
            nextCookTick = maid.level().getGameTime() + cap.getTickInterval();
            if (r == CookResult.DONE) {
                cookDone++;
                cookPos = null;
                // 该能力消耗水桶 → 递减剩余水桶需求；后面还有需要水桶的 Cook，则自动打水补足（跨 action 循环）
                if (cap.consumesWaterBucket()) {
                    waterNeededLeft--;
                    if (waterNeededLeft > 0) {
                        needWaterRefill = true;
                    }
                }
            } else if (r == CookResult.INTERRUPTED) {
                List<Ingredient> required = cap.getRequiredIngredients((ServerLevel) maid.level(), cook.step());
                // 找出背包里真正缺的那些（count == 0），而不是把整道菜需要的都报一遍
                StringBuilder missing = new StringBuilder();
                for (Ingredient ing : required) {
                    if (CookItemUtil.count(maid, ing::test) == 0) {
                        if (missing.length() > 0) {
                            missing.append("、");
                        }
                        missing.append(display(ing));
                    }
                }
                String missText = missing.length() == 0 ? "某种材料" : missing.toString();
                report("（系统：做菜时缺材料，缺的是「" + missText + "」。请主动告诉主人缺了什么材料。只输出你要说的话本身。）");
                return true;
            } else if (r == CookResult.MISSING_TOOL) {
                String tool = cap.getRequiredToolName();
                report("（系统：你缺少做菜工具「" + (tool == null ? "工具" : tool)
                        + "」。请主动告诉主人你缺什么工具。只输出你要说的话本身。）");
                return true;
            } else if (r == CookResult.MISSING_CARRIER) {
                report("（系统：你缺少盛具（比如碗），无法取出成品。请主动告诉主人你缺什么盛具。只输出你要说的话本身。）");
                return true;
            }
            return false;
        }

        // ---- 交付：把所有成品丢给主人 ----

        private boolean deliver() {
            // 首次进入交付时，把成品从背包取到 pendingCarry（跨 tick 保留，走路时不会丢）
            if (pendingCarry.isEmpty()) {
                IItemHandler backpack = maid.getAvailableBackpackInv();
                for (int i = 0; i < backpack.getSlots(); i++) {
                    ItemStack s = backpack.getStackInSlot(i);
                    if (!s.isEmpty() && ItemStack.isSameItemSameTags(s, dish)) {
                        ItemStack ex = backpack.extractItem(i, s.getCount(), false);
                        if (!ex.isEmpty()) {
                            if (pendingCarry.isEmpty()) {
                                pendingCarry = ex;
                            } else {
                                pendingCarry.grow(ex.getCount());
                            }
                        }
                    }
                }
                if (pendingCarry.isEmpty()) {
                    return true; // 没成品
                }
            }
            // 绑定了餐桌 → 优先放餐桌；餐桌满了或没绑定 → 丢给主人
            BlockPos table = MaidChef.tablePosition(maid);
            if (table != null) {
                if (walkTo(table)) {
                    return false; // 还在走向餐桌
                }
                if (TablePlacer.place(maid.level(), table, pendingCarry)) {
                    pendingCarry = ItemStack.EMPTY;
                    return true; // 放上餐桌了
                }
                // 餐桌满，退回丢给主人
            }
            if (walkToOwner()) {
                return false;
            }
            throwCarry(pendingCarry);
            pendingCarry = ItemStack.EMPTY;
            return true;
        }

        // ---- 通用 ----

        private BlockPos findWorkBlock(ICookCapability cap) {
            for (BlockPos pos : workBlocks) {
                if (cap.isValidWorkBlock((ServerLevel) maid.level(), pos)) {
                    return pos;
                }
            }
            return null;
        }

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
            ChestIndex.invalidate(maid);
            for (BlockPos store : storeBlocks) {
                IItemHandler inv = handler(store);
                if (inv == null) {
                    continue;
                }
                if (hasMatching(inv, match)) {
                    return store;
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

        private void putBack(BlockPos store, ItemStack stack) {
            IItemHandler inv = handler(store);
            if (inv != null) {
                ItemHandlerHelper.insertItemStacked(inv, stack, false);
            }
        }

        private IItemHandler handler(BlockPos pos) {
            return StorageAccess.get(maid.level(), pos);
        }

        private String display(Ingredient ing) {
            ItemStack[] items = ing.getItems();
            if (items.length == 0) {
                return "?";
            }
            if (items.length == 1) {
                return items[0].getDisplayName().getString();
            }
            // 多物品（标签）：肉用「任意肉」，其余用第一个物品名（比「任意食材」更具体）
            if (items[0].is(MEAT)) {
                return "任意肉";
            }
            return items[0].getDisplayName().getString();
        }

        private void report(String prompt) {
            LOGGER.info("[Cook] report: {}", prompt);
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
                return true;
            }
            return false;
        }

        /** 走到烹饪方块旁边（不站到锅/灶台上）：锅在灶台上方，站在灶台那一层旁边；砧板直接放地上，站在砧板那层旁边。 */
        private boolean walkToBeside(BlockPos pos) {
            BlockPos base = isHeatSource(pos.below()) ? pos.below() : pos;
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos candidate = base.relative(dir);
                if (!maid.level().getBlockState(candidate.below()).isAir()
                        && maid.level().getBlockState(candidate).isAir()
                        && maid.level().getBlockState(candidate.above()).isAir()) {
                    return walkTo(candidate);
                }
            }
            return walkTo(pos);
        }

        /** 该格是不是热源（灶台/熔炉等，带 LIT 属性）。 */
        private boolean isHeatSource(BlockPos pos) {
            BlockState state = maid.level().getBlockState(pos);
            return state.hasProperty(BlockStateProperties.LIT);
        }

        private boolean walkToOwner() {
            ServerPlayer owner = resolveOwner();
            if (owner == null) {
                return false;
            }
            double d = maid.distanceToSqr(owner);
            if (d > ARRIVE_RADIUS * ARRIVE_RADIUS) {
                BehaviorUtils.setWalkAndLookTargetMemories(maid, owner, (float) MaidToolHelper.MOVE_SPEED, 1);
                return true;
            }
            return false;
        }

        private void throwCarry(ItemStack carry) {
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
    }

    /** 打开原版箱子/木桶动画（和厨师模式一致：只 startOpen，不手动 stopOpen）。 */
    private static void openStorage(EntityMaid maid, BlockPos pos) {
        net.minecraft.world.level.block.entity.BlockEntity be = maid.level().getBlockEntity(pos);
        if (be == null || !(maid.getOwner() instanceof Player owner)) {
            return;
        }
        if (be instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest) {
            chest.startOpen(owner);
        } else if (be instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity barrel) {
            barrel.startOpen(owner);
        }
    }
}
