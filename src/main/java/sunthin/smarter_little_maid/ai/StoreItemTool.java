package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.agent.tool.ITool;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.LLMCallback;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.IntegerParameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.ObjectParameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.Parameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.StringParameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.LLMClient;
import com.github.tartaricacid.touhoulittlemaid.api.bauble.IChestType;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.inventory.chest.ChestManager;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;
import sunthin.smarter_little_maid.Smarter_little_maid;

import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 存取物品：女仆走到指定位置的存储方块（箱子/木桶/其它模组存储），开箱（原版箱子走动画）、取放、再关箱。
 * 识别走前置 ChestManager（兼容模组），读写走 IItemHandler 能力（兼容模组）；开箱动画只对原版箱子/木桶生效。
 */
@EventBusSubscriber(modid = Smarter_little_maid.MODID)
public class StoreItemTool implements ITool<StoreItemTool.Result> {

    public static final String TOOL_ID = "store_item";
    private static final double ARRIVE_RADIUS = 3.0;
    private static final long TIMEOUT_TICKS = 20 * 30;
    private static final long CLOSE_DELAY_TICKS = 20 * 2;

    /** 待转移任务：女仆 UUID → 任务 */
    private static final Map<UUID, PendingTask> PENDING = new ConcurrentHashMap<>();
    /** 待关箱：坐标 → (世界, 主人, 关闭时刻) */
    private static final Map<BlockPos, CloseTask> CLOSE = new ConcurrentHashMap<>();

    private static final String TOOL_DESC = """
            Store or retrieve items between the maid's backpack and the storage block at the given x/y/z.
            x/y/z: the storage block's coordinates (get them from find_block first).
            item: the English item id or display name.
            action: "store" to put items from backpack into storage (default), or "retrieve" to take items from storage into backpack.
            count: (optional) how many. Leave empty to move all of that item.
            The maid will walk to the storage, open it, move the items, and close it.
            """.trim();

    private static final Codec<Result> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                            Codec.INT.fieldOf("x").forGetter(Result::x),
                            Codec.INT.fieldOf("y").forGetter(Result::y),
                            Codec.INT.fieldOf("z").forGetter(Result::z),
                            Codec.STRING.fieldOf("item").forGetter(Result::item),
                            Codec.STRING.optionalFieldOf("action").forGetter(r -> Optional.ofNullable(r.action())),
                            Codec.INT.optionalFieldOf("count").forGetter(r -> Optional.ofNullable(r.count()))
                    )
                    .apply(instance, (x, y, z, item, action, count) ->
                            new Result(x, y, z, item, action.orElse(null), count.orElse(null))));

    @Override
    public String id() {
        return TOOL_ID;
    }

    @Override
    public String summary(EntityMaid maid) {
        return TOOL_DESC;
    }

    @Override
    public Parameter parameters(ObjectParameter root, EntityMaid maid) {
        IntegerParameter x = IntegerParameter.create();
        x.setDescription("X coordinate of the storage");
        root.addProperties("x", x);
        IntegerParameter y = IntegerParameter.create();
        y.setDescription("Y coordinate of the storage");
        root.addProperties("y", y);
        IntegerParameter z = IntegerParameter.create();
        z.setDescription("Z coordinate of the storage");
        root.addProperties("z", z);

        StringParameter item = StringParameter.create();
        item.setDescription("English item id or display name");
        root.addProperties("item", item);

        StringParameter action = StringParameter.create();
        action.setDescription("\"store\" (default) or \"retrieve\"");
        root.addProperties("action", action, false);

        IntegerParameter count = IntegerParameter.create();
        count.setDescription("How many (optional, leave empty for all)");
        root.addProperties("count", count, false);
        return root;
    }

    @Override
    public Codec<Result> codec() {
        return CODEC;
    }

    @Override
    public LLMCallback onCall(String toolId, Result result, LLMCallback callback) {
        // 同步回退：不移动，直接对指定坐标的存储取放
        EntityMaid maid = callback.getMaid();
        BlockPos pos = new BlockPos(result.x(), result.y(), result.z());
        return callback.addToolResult(transferAt(maid, pos, result.item(), result.action(), result.count()), toolId);
    }

    @Override
    public CompletableFuture<LLMCallback> onCallAsync(String toolId, Result result, LLMCallback callback, LLMClient client) {
        EntityMaid maid = callback.getMaid();
        BlockPos pos = new BlockPos(result.x(), result.y(), result.z());
        BlockEntity be = maid.level().getBlockEntity(pos);
        if (be == null || !isStorage(be)) {
            return CompletableFuture.completedFuture(callback.addToolResult(
                    "No storage block at (" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + ")", toolId));
        }
        IItemHandler storageInv = maid.level().getCapability(Capabilities.ItemHandler.BLOCK, pos, null);
        if (storageInv == null) {
            return CompletableFuture.completedFuture(callback.addToolResult("Storage inventory unavailable", toolId));
        }
        maid.getNavigation().moveTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, MaidToolHelper.MOVE_SPEED);
        CompletableFuture<LLMCallback> future = new CompletableFuture<>();
        PENDING.put(maid.getUUID(), new PendingTask(maid, pos, result.item(), result.action(), result.count(),
                callback, toolId, future, maid.level().getGameTime() + TIMEOUT_TICKS));
        return future;
    }

    @Override
    public String invocationSummary(Result result) {
        return (isRetrieve(result.action()) ? "retrieve " : "store ") + result.item() + " at " + result.x() + " " + result.y() + " " + result.z();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        // 走到后执行取放
        if (!PENDING.isEmpty()) {
            Iterator<Map.Entry<UUID, PendingTask>> it = PENDING.entrySet().iterator();
            while (it.hasNext()) {
                PendingTask p = it.next().getValue();
                EntityMaid maid = p.maid();
                if (maid.isRemoved() || !maid.isAlive()) {
                    it.remove();
                    p.future().complete(p.callback().addToolResult("Maid is gone", p.toolId()));
                    continue;
                }
                if (maid.level().getGameTime() > p.deadline()) {
                    it.remove();
                    p.future().complete(p.callback().addToolResult("Could not reach the storage in time", p.toolId()));
                    continue;
                }
                BlockPos pos = p.pos();
                double distSqr = maid.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                if (distSqr > ARRIVE_RADIUS * ARRIVE_RADIUS) {
                    continue; // 还没走到
                }
                it.remove();

                // 开箱（原版箱子/木桶走动画）
                BlockEntity be = maid.level().getBlockEntity(pos);
                if (be != null && maid.getOwner() instanceof Player owner && maid.level() instanceof ServerLevel level) {
                    openStorage(be, owner);
                    CLOSE.put(pos, new CloseTask(level, owner, level.getGameTime() + CLOSE_DELAY_TICKS));
                }
                String msg = transferAt(maid, pos, p.item(), p.action(), p.count());
                p.future().complete(p.callback().addToolResult(msg, p.toolId()));
            }
        }

        // 到时间关箱
        if (!CLOSE.isEmpty()) {
            Iterator<Map.Entry<BlockPos, CloseTask>> it = CLOSE.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<BlockPos, CloseTask> e = it.next();
                CloseTask c = e.getValue();
                if (c.level().getGameTime() >= c.deadline()) {
                    it.remove();
                    BlockEntity be = c.level().getBlockEntity(e.getKey());
                    closeStorage(be, c.owner());
                }
            }
        }
    }

    private static boolean isRetrieve(String action) {
        if (action == null) {
            return false;
        }
        String a = action.toLowerCase(Locale.ROOT);
        return a.contains("retrieve") || a.contains("take") || a.contains("get") || a.contains("取");
    }

    private static String transferAt(EntityMaid maid, BlockPos pos, String item, String action, Integer count) {
        BlockEntity be = maid.level().getBlockEntity(pos);
        if (be == null || !isStorage(be)) {
            return "No storage block at (" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + ")";
        }
        IItemHandler storageInv = maid.level().getCapability(Capabilities.ItemHandler.BLOCK, pos, null);
        if (storageInv == null) {
            return "Storage inventory unavailable";
        }
        boolean retrieve = isRetrieve(action);
        // 存入时源物品栏 = 背包 + 主副手（否则拿在手上的东西存不进去）；取出时目标仍是背包
        IItemHandler from = retrieve ? storageInv
                : new CombinedInvWrapper(maid.getAvailableBackpackInv(), maid.getHandsInvWrapper());
        IItemHandler to = retrieve ? maid.getAvailableBackpackInv() : storageInv;
        int moved = moveItems(maid, from, to, item, count);
        if (moved <= 0) {
            return "No matching item found: " + item;
        }
        return (retrieve ? "Retrieved " : "Stored ") + moved + " " + item;
    }

    private static int moveItems(EntityMaid maid, IItemHandler from, IItemHandler to, String item, Integer count) {
        String lower = item == null ? "" : item.toLowerCase(Locale.ROOT);
        int target = count == null || count <= 0 ? Integer.MAX_VALUE : count;
        int moved = 0;
        for (int slot = 0; slot < from.getSlots() && moved < target; slot++) {
            ItemStack stack = from.getStackInSlot(slot);
            if (stack.isEmpty() || !matchesItem(stack, lower)) {
                continue;
            }
            int toMove = Math.min(target - moved, stack.getCount());
            ItemStack extracted = from.extractItem(slot, toMove, false);
            ItemStack leftover = ItemHandlerHelper.insertItemStacked(to, extracted, false);
            moved += toMove - leftover.getCount();
            if (!leftover.isEmpty()) {
                ItemStack back = ItemHandlerHelper.insertItemStacked(from, leftover, false);
                if (!back.isEmpty()) {
                    maid.spawnAtLocation(back);
                }
            }
        }
        return moved;
    }

    private static boolean matchesItem(ItemStack stack, String lower) {
        if (lower.isEmpty()) {
            return true;
        }
        String registryName = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().toLowerCase(Locale.ROOT);
        String displayName = stack.getDisplayName().getString().toLowerCase(Locale.ROOT);
        return registryName.contains(lower) || displayName.contains(lower);
    }

    private static boolean isStorage(BlockEntity te) {
        for (IChestType type : ChestManager.getAllChestTypes()) {
            if (type.isChest(te)) {
                return true;
            }
        }
        return false;
    }

    private static void openStorage(BlockEntity be, Player owner) {
        if (be instanceof ChestBlockEntity chest) {
            chest.startOpen(owner);
        } else if (be instanceof BarrelBlockEntity barrel) {
            barrel.startOpen(owner);
        }
    }

    private static void closeStorage(BlockEntity be, Player owner) {
        if (be instanceof ChestBlockEntity chest) {
            chest.stopOpen(owner);
        } else if (be instanceof BarrelBlockEntity barrel) {
            barrel.stopOpen(owner);
        }
    }

    private record PendingTask(EntityMaid maid, BlockPos pos, String item, String action, Integer count,
                               LLMCallback callback, String toolId, CompletableFuture<LLMCallback> future, long deadline) {
    }

    private record CloseTask(ServerLevel level, Player owner, long deadline) {
    }

    public record Result(int x, int y, int z, String item, String action, Integer count) {
    }
}
