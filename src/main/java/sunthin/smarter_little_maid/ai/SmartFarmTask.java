package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.task.TaskNormalFarm;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.config.AiConfigData;
import sunthin.smarter_little_maid.config.AiConfigRegistry;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 更智能的种地：女仆收获时记录「这块耕地原本种的作物」，补种时优先用对应种子；
 * 没有对应种子就种其它有的种子，并（开启主动回复时）向主人报告缺少什么种子。
 * 记忆只保留「收获 → 补种」这一短暂过程，按女仆 + 维度隔离，不持久化。
 */
public class SmartFarmTask extends TaskNormalFarm {

    private static final ResourceLocation UID =
            ResourceLocation.fromNamespaceAndPath(Smarter_little_maid.MODID, "smart_farm");

    private static final String FEATURE = "missing_seed";
    private static final int REPORT_COOLDOWN_SECONDS = 30;

    /** 女仆 UUID → 维度 → 耕地坐标 → 原本的作物种子 */
    private static final Map<UUID, Map<ResourceKey<Level>, Map<BlockPos, Item>>> MEMORY = new ConcurrentHashMap<>();

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public boolean isHidden(EntityMaid maid) {
        return !isSmartFarming(maid);
    }

    @Override
    public void harvest(EntityMaid maid, BlockPos cropPos, BlockState cropState) {
        if (isSmartFarming(maid)) {
            ItemStack seed = cropState.getBlock().getCloneItemStack(maid.level(), cropPos, cropState);
            if (!seed.isEmpty()) {
                memoryOf(maid).put(cropPos.below(), seed.getItem());
            }
        }
        super.harvest(maid, cropPos, cropState);
    }

    @Override
    public boolean canPlant(EntityMaid maid, BlockPos basePos, BlockState baseState, ItemStack seed) {
        if (!isSmartFarming(maid)) {
            return super.canPlant(maid, basePos, baseState, seed);
        }
        Item recorded = memoryOf(maid).get(basePos);
        if (recorded == null) {
            return super.canPlant(maid, basePos, baseState, seed);
        }
        if (seed.getItem() == recorded) {
            return super.canPlant(maid, basePos, baseState, seed);
        }
        // 手里不是原本种子：有原本种子就先不种这个；没有就种这个（fallback）
        return !hasItem(maid, recorded) && super.canPlant(maid, basePos, baseState, seed);
    }

    @Override
    public ItemStack plant(EntityMaid maid, BlockPos basePos, BlockState baseState, ItemStack seed) {
        Item recorded = memoryOf(maid).get(basePos);
        boolean fallback = recorded != null && seed.getItem() != recorded;
        ItemStack result = super.plant(maid, basePos, baseState, seed);
        if (fallback) {
            reportMissingSeed(maid, recorded);
        }
        memoryOf(maid).remove(basePos);
        return result;
    }

    private static Map<BlockPos, Item> memoryOf(EntityMaid maid) {
        return MEMORY
                .computeIfAbsent(maid.getUUID(), k -> new ConcurrentHashMap<>())
                .computeIfAbsent(maid.level().dimension(), k -> new ConcurrentHashMap<>());
    }

    private static boolean hasItem(EntityMaid maid, Item item) {
        IItemHandler inv = maid.getAllInv();
        for (int slot = 0; slot < inv.getSlots(); slot++) {
            ItemStack stack = inv.getStackInSlot(slot);
            if (!stack.isEmpty() && stack.getItem() == item) {
                return true;
            }
        }
        return false;
    }

    private static void reportMissingSeed(EntityMaid maid, Item recorded) {
        AiConfigData config = AiConfigRegistry.resolve(maid);
        if (config == null || !config.proactiveChat) {
            return;
        }
        if (!AutoChatCooldown.ready(FEATURE, maid.getUUID())) {
            return;
        }
        AutoChatCooldown.mark(FEATURE, maid.getUUID(), REPORT_COOLDOWN_SECONDS);
        String seedName = new ItemStack(recorded).getDisplayName().getString();
        ChatRoute route = config.privateChat ? ChatRoute.PRIVATE : ChatRoute.OWNER_ONLY;
        MaidChatRouter.send(maid,
                "（系统：你补种时发现缺少「" + seedName + "」的种子，请主动告诉你的主人缺少这种种子。只输出你要说的话本身。）",
                route);
    }

    private static boolean isSmartFarming(EntityMaid maid) {
        AiConfigData config = AiConfigRegistry.resolve(maid);
        return config != null && config.smartFarming;
    }
}
