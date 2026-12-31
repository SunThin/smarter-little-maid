package sunthin.smarter_little_maid.ai.cook;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * 把成品放到「餐桌」上的入口。具体餐桌（森罗物语：厨房的 table_*）由 compat 层注册实现；
 * 未装该模组时默认实现永远返回 false（放不上，退回丢给主人）。
 */
public final class TablePlacer {

    /** 把 stack 放到 pos 的餐桌上；放不上（满了或不是餐桌）返回 false。 */
    public interface Placer {
        boolean place(Level level, BlockPos pos, ItemStack stack);
    }

    private static Placer placer = (level, pos, stack) -> false;

    private TablePlacer() {
    }

    public static void register(Placer p) {
        placer = p;
    }

    public static boolean place(Level level, BlockPos pos, ItemStack stack) {
        return placer.place(level, pos, stack);
    }
}
