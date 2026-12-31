package sunthin.smarter_little_maid.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;

/**
 * 统一的「方块物品栏」访问入口：优先走兼容层注册的特殊存储（如森罗物语厨房的厨架，它不暴露标准
 * ItemHandler 能力），拿不到再退回标准的物品栏能力。
 * Forge 1.20.1 没有 Level.getCapability，方块能力直接问 BlockEntity。
 */
public final class StorageAccess {

    /** 额外方块物品栏提供者（兼容层注册）。 */
    public interface BlockHandler {
        IItemHandler get(Level level, BlockPos pos);
    }

    private static BlockHandler extra = (level, pos) -> null;

    private StorageAccess() {
    }

    public static void register(BlockHandler handler) {
        extra = handler;
    }

    public static IItemHandler get(Level level, BlockPos pos) {
        IItemHandler h = extra.get(level, pos);
        if (h != null) {
            return h;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) {
            return null;
        }
        return be.getCapability(ForgeCapabilities.ITEM_HANDLER, null).resolve().orElse(null);
    }
}
