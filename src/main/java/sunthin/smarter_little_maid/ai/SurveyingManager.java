package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityChair;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.config.AiConfigData;
import sunthin.smarter_little_maid.config.AiConfigRegistry;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 测量模式的实际功能：主人通过聊天栏文字指令指挥女仆使用测量学的全站仪/棱镜测距。
 * 单向兼容——运行时按注册名找测量学的方块，测距数学和已知坐标都复刻测量学的逻辑，不硬依赖测量学类。
 */
@Mod.EventBusSubscriber(modid = Smarter_little_maid.MODID)
public final class SurveyingManager {

    private static final double ARRIVE_RADIUS = 3.0;
    private static final long TIMEOUT_TICKS = 20L * 120;
    private static final int STATION_RADIUS = 64;
    private static final int PRISM_RADIUS = 32;
    private static final int Y_RANGE = 8;

    /** 女仆 UUID → 当前使用的全站仪（observe 标记，finish 清除） */
    private static final Map<UUID, BlockPos> CURRENT_STATION = new ConcurrentHashMap<>();
    /** 女仆 UUID → 待执行任务队列 */
    private static final Map<UUID, ArrayDeque<Job>> JOBS = new ConcurrentHashMap<>();
    /** 女仆 UUID → 任务期间被禁用的坐垫 */
    private static final Map<UUID, EntityChair> LOCKED_CHAIRS = new ConcurrentHashMap<>();

    private static Block totalStationBlock;
    private static Block prismBlock;

    private SurveyingManager() {
    }

    /** 主人聊天栏指令入口（PlayerChat 调用）；命中并触发行为返回 true。 */
    public static boolean handleCommand(EntityMaid maid, ServerPlayer owner, String raw) {
        if (!(maid.getTask() instanceof SmartSurveyingTask)) {
            return false; // 不在测量模式，不响应测量指令
        }
        String lower = raw.toLowerCase(Locale.ROOT);
        if (lower.contains("全站仪")) {
            observe(maid);
            return true;
        }
        if (lower.contains("测距") || lower.contains("测吧")) {
            measure(maid, owner);
            return true;
        }
        if (lower.contains("好了") || lower.contains("结束") || lower.contains("过来")) {
            finish(maid);
            return true;
        }
        return false;
    }

    /** 找附近全站仪并走过去标记。 */
    public static void observe(EntityMaid maid) {
        Block station = totalStationBlock();
        BlockPos pos = findBlockNear(maid.level(), maid.blockPosition(), station, STATION_RADIUS);
        if (pos == null) {
            report(maid, "（系统：你附近没有找到全站仪。请主动告诉主人没找到全站仪。只输出你要说的话本身。）");
            return;
        }
        submit(maid, new ObserveJob(maid, pos));
    }

    /** 用标记的全站仪对主人附近的棱镜测距并报告。 */
    public static void measure(EntityMaid maid, ServerPlayer owner) {
        BlockPos station = CURRENT_STATION.get(maid.getUUID());
        if (station == null) {
            report(maid, "（系统：你还没有找到全站仪。请主动告诉主人先让你找全站仪。只输出你要说的话本身。）");
            return;
        }
        BlockPos prism = findBlockNear(owner.level(), owner.blockPosition(), prismBlock(), PRISM_RADIUS);
        if (prism == null) {
            report(maid, "（系统：主人身边没有棱镜。请主动告诉主人主人身边没有棱镜。只输出你要说的话本身。）");
            return;
        }
        if (!canAim(maid.level(), maid, station, prism)) {
            report(maid, "（系统：你无法瞄准那个棱镜。请主动告诉主人无法瞄准。只输出你要说的话本身。）");
            return;
        }
        // 测距数学（复刻测量学 TotalStationViewClient）
        Vec3 eye = new Vec3(station.getX() + 0.5, station.getY() + 1.0, station.getZ() + 0.5);
        Vec3 target = new Vec3(prism.getX() + 0.5, prism.getY() + 1.0, prism.getZ() + 0.5);
        Vec3 d = target.subtract(eye);
        double dist = d.length();
        double yaw = Math.toDegrees(Math.atan2(-d.x, d.z));
        double azimuth = ((yaw - 180) % 360 + 360) % 360;
        double elevation = Math.toDegrees(Math.asin(d.y / dist));

        // 全站仪三脚架放在已知坐标方块上时，额外报告棱镜三脚架所放的方块坐标（作弊）
        boolean knownBase = isKnownCoordinate((ServerLevel) maid.level(), station.below(2));
        BlockPos prismBase = prism.below(2);
        String extra = knownBase
                ? "，你根据全站仪的已知坐标算出棱镜所在的坐标是 (" + prismBase.getX() + ", " + prismBase.getY() + ", " + prismBase.getZ() + ")"
                : "";
        String ask = knownBase
                ? "请把方位角、距离和棱镜坐标都完整告诉主人，不要省略。只输出你要说的话本身。"
                : "请主动告诉主人测距结果。只输出你要说的话本身。";

        report(maid, "（系统：你测距完成，方位角 " + fmtAngle(azimuth) + "，高度角 " + fmtAngle(elevation)
                + "，距离 " + String.format(Locale.ROOT, "%.2f", dist) + " 米" + extra
                + "。" + ask + "）");
    }

    /** 结束：清除标记，若有铁镐及以上则拆下仪器，走到主人。 */
    public static void finish(EntityMaid maid) {
        BlockPos station = CURRENT_STATION.remove(maid.getUUID());
        maid.setInSittingPose(false); // 起身
        boolean hasPickaxe = station != null && hasPickaxe(maid);
        submit(maid, new FinishJob(maid, station, hasPickaxe));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (JOBS.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, ArrayDeque<Job>>> it = JOBS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ArrayDeque<Job>> e = it.next();
            UUID maidUuid = e.getKey();
            ArrayDeque<Job> queue = e.getValue();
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

    private static void submit(EntityMaid maid, Job job) {
        if (maid.isPassenger()) {
            maid.stopRiding();
        }
        lockChair(maid);
        JOBS.computeIfAbsent(maid.getUUID(), k -> new ArrayDeque<>()).add(job);
    }

    private abstract static class Job {
        final EntityMaid maid;
        final long deadline;

        Job(EntityMaid maid) {
            this.maid = maid;
            this.deadline = maid.level().getGameTime() + TIMEOUT_TICKS;
        }

        boolean dead() {
            return maid.isRemoved() || !maid.isAlive() || maid.level().getGameTime() > deadline;
        }

        abstract boolean tick();
    }

    private static final class ObserveJob extends Job {
        final BlockPos station;
        boolean arrived;

        ObserveJob(EntityMaid maid, BlockPos station) {
            super(maid);
            this.station = station;
        }

        @Override
        boolean tick() {
            if (dead()) {
                return true;
            }
            if (!arrived) {
                if (walkTo(maid, station)) {
                    return false;
                }
                arrived = true;
            }
            CURRENT_STATION.put(maid.getUUID(), station);
            maid.setInSittingPose(true); // 坐下保持不动
            report(maid, "（系统：你找到了全站仪。请主动告诉主人你找到全站仪了。只输出你要说的话本身。）");
            return true;
        }
    }

    private static final class FinishJob extends Job {
        final BlockPos station;
        final boolean hasPickaxe;
        boolean demolished;

        FinishJob(EntityMaid maid, BlockPos station, boolean hasPickaxe) {
            super(maid);
            this.station = station;
            this.hasPickaxe = hasPickaxe;
        }

        @Override
        boolean tick() {
            if (dead()) {
                return true;
            }
            if (station != null && hasPickaxe && !demolished) {
                if (walkTo(maid, station)) {
                    return false;
                }
                equipPickaxe(maid); // 把镐切到主手
                demolish(maid, station);         // 全站仪直接进背包
                demolish(maid, station.below()); // 三脚架直接进背包
                demolished = true;
                return false;
            }
            if (walkToOwner(maid)) {
                return false;
            }
            return true;
        }
    }

    // ---- 方块查找与测距 ----

    private static Block totalStationBlock() {
        if (totalStationBlock == null) {
            totalStationBlock = BuiltInRegistries.BLOCK.get(
                    new ResourceLocation("surveying", "total_station"));
        }
        return totalStationBlock;
    }

    private static Block prismBlock() {
        if (prismBlock == null) {
            prismBlock = BuiltInRegistries.BLOCK.get(
                    new ResourceLocation("surveying", "prism"));
        }
        return prismBlock;
    }

    /** 在 center 附近（半径 radius、y 上下 Y_RANGE）找第一个 target 方块；没有返回 null。 */
    private static BlockPos findBlockNear(Level level, BlockPos center, Block target, int radius) {
        if (target == null) {
            return null;
        }
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                for (int y = -Y_RANGE; y <= Y_RANGE; y++) {
                    BlockPos pos = center.offset(x, y, z);
                    if (level.getBlockState(pos).is(target)) {
                        return pos;
                    }
                }
            }
        }
        return null;
    }

    /** 复刻测量学的「棱镜能否瞄准」：棱镜面向全站仪（±45°）且无遮挡。 */
    private static boolean canAim(Level level, EntityMaid maid, BlockPos station, BlockPos prism) {
        // 棱镜朝向
        BlockState prismState = level.getBlockState(prism);
        int rotation = readRotation(prismState);
        double prismFacing = rotation * 45.0;
        Vec3 eye = new Vec3(station.getX() + 0.5, station.getY() + 1.0, station.getZ() + 0.5);
        Vec3 target = new Vec3(prism.getX() + 0.5, prism.getY() + 1.0, prism.getZ() + 0.5);
        double viewAzimuth = Math.toDegrees(Math.atan2(target.x - eye.x, -(target.z - eye.z)));
        double diff = Math.abs(prismFacing - ((viewAzimuth + 180) % 360));
        diff = Math.min(diff, 360 - diff);
        if (diff > 45.0) {
            return false; // 棱镜没有面向全站仪
        }
        // 无遮挡：从眼点到棱镜中心，射线不应命中别的方块
        // 1.20.1 的 ClipContext 第五个参数是 Entity（碰撞上下文由实体决定），传女仆自己
        ClipContext ctx = new ClipContext(eye, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, maid);
        BlockHitResult hit = level.clip(ctx);
        if (hit.getType() == HitResult.Type.BLOCK) {
            BlockPos hitPos = hit.getBlockPos();
            if (!hitPos.equals(prism) && !hitPos.equals(prism.below())) {
                return false; // 中间有方块遮挡
            }
        }
        return true;
    }

    /** 从 BlockState 读名为 rotation 的 IntegerProperty（不硬依赖测量学类）。 */
    private static int readRotation(BlockState state) {
        for (Property<?> prop : state.getProperties()) {
            if ("rotation".equals(prop.getName()) && prop instanceof IntegerProperty intProp) {
                return state.getValue(intProp);
            }
        }
        return 0;
    }

    private static String fmtAngle(double deg) {
        int d = (int) Math.floor(deg);
        double m = (deg - d) * 60.0;
        return d + "°" + Math.round(m) + "'";
    }

    /** 读测量学的 KnownCoordinates SavedData（data/surveying_coordinates.dat），判断 pos 是否已知坐标。 */
    private static boolean isKnownCoordinate(ServerLevel level, BlockPos pos) {
        for (BlockPos known : readKnownCoordinates(level)) {
            if (known.equals(pos)) {
                return true;
            }
        }
        return false;
    }

    private static List<BlockPos> readKnownCoordinates(ServerLevel level) {
        List<BlockPos> result = new ArrayList<>();
        try {
            Path file = level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                    .resolve("data").resolve("surveying_coordinates.dat");
            if (!Files.exists(file)) {
                return result;
            }
            try (InputStream in = Files.newInputStream(file)) {
                CompoundTag root = NbtIo.readCompressed(in); // 1.20.1 没有带 NbtAccounter 的重载
                CompoundTag data = root.getCompound("data");
                ListTag list = data.getList("coordinates", Tag.TAG_COMPOUND);
                for (int i = 0; i < list.size(); i++) {
                    CompoundTag entry = list.getCompound(i);
                    if (entry.contains("pos", Tag.TAG_LONG)) {
                        result.add(BlockPos.of(entry.getLong("pos")));
                    }
                }
            }
        } catch (IOException ignored) {
        }
        return result;
    }

    private static boolean hasPickaxe(EntityMaid maid) {
        IItemHandler inv = maid.getAvailableInv(true);
        for (int i = 0; i < inv.getSlots(); i++) {
            if (isGoodPickaxe(inv.getStackInSlot(i))) {
                return true;
            }
        }
        return false;
    }

    /** 把背包里的铁镐及以上切到主手（主手已经是好镐则不动）。 */
    private static void equipPickaxe(EntityMaid maid) {
        if (isGoodPickaxe(maid.getItemInHand(InteractionHand.MAIN_HAND))) {
            return;
        }
        IItemHandler inv = maid.getAvailableInv(true);
        for (int i = 0; i < inv.getSlots(); i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (isGoodPickaxe(stack)) {
                ItemStack extracted = inv.extractItem(i, stack.getCount(), false);
                if (extracted.isEmpty()) {
                    continue;
                }
                ItemStack oldHand = maid.getItemInHand(InteractionHand.MAIN_HAND);
                maid.setItemInHand(InteractionHand.MAIN_HAND, extracted);
                if (!oldHand.isEmpty()) {
                    ItemStack leftover = ItemHandlerHelper.insertItemStacked(maid.getAvailableBackpackInv(), oldHand, false);
                    if (!leftover.isEmpty()) {
                        maid.spawnAtLocation(leftover);
                    }
                }
                return;
            }
        }
    }

    private static boolean isGoodPickaxe(ItemStack stack) {
        if (stack.getItem() instanceof PickaxeItem pickaxe) {
            return pickaxe.getTier() == Tiers.IRON
                    || pickaxe.getTier() == Tiers.DIAMOND
                    || pickaxe.getTier() == Tiers.NETHERITE;
        }
        return false;
    }

    /** 拆掉仪器：把方块对应的物品直接塞进女仆背包，再破坏方块（不掉落，避免重复掉落）。 */
    private static void demolish(EntityMaid maid, BlockPos pos) {
        Item item = maid.level().getBlockState(pos).getBlock().asItem();
        if (item != Items.AIR) {
            ItemStack leftover = ItemHandlerHelper.insertItemStacked(
                    maid.getAvailableBackpackInv(), new ItemStack(item), false);
            if (!leftover.isEmpty()) {
                maid.spawnAtLocation(leftover); // 背包放不下才丢地上
            }
        }
        maid.level().destroyBlock(pos, false, maid);
    }

    // ---- 报告 / 移动 / 坐垫锁定 ----

    private static void report(EntityMaid maid, String prompt) {
        AiConfigData config = AiConfigRegistry.resolve(maid);
        if (config == null || !config.proactiveChat) {
            return;
        }
        ChatRoute route = config.privateChat ? ChatRoute.PRIVATE : ChatRoute.OWNER_ONLY;
        MaidChatRouter.send(maid, prompt, route);
    }

    private static boolean walkTo(EntityMaid maid, BlockPos pos) {
        double d = maid.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        if (d > ARRIVE_RADIUS * ARRIVE_RADIUS) {
            maid.getNavigation().moveTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, MaidToolHelper.MOVE_SPEED);
            return true;
        }
        return false;
    }

    private static boolean walkToOwner(EntityMaid maid) {
        ServerPlayer owner = resolveOwner(maid);
        if (owner == null) {
            return false;
        }
        double d = maid.distanceToSqr(owner);
        if (d > ARRIVE_RADIUS * ARRIVE_RADIUS) {
            maid.getNavigation().moveTo(owner.getX(), owner.getY(), owner.getZ(), MaidToolHelper.MOVE_SPEED);
            return true;
        }
        return false;
    }

    private static ServerPlayer resolveOwner(EntityMaid maid) {
        if (maid.level().getServer() == null) {
            return null;
        }
        UUID ownerId = maid.getOwnerUUID();
        if (ownerId == null) {
            return null;
        }
        return maid.level().getServer().getPlayerList().getPlayer(ownerId);
    }

    private static void lockChair(EntityMaid maid) {
        BlockPos sit = MaidChef.sitPosition(maid);
        if (sit == null) {
            return;
        }
        List<EntityChair> chairs = maid.level().getEntitiesOfClass(EntityChair.class,
                new net.minecraft.world.phys.AABB(sit), e -> true);
        if (!chairs.isEmpty()) {
            EntityChair chair = chairs.get(0);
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
}
