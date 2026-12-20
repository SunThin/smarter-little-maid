package sunthin.smarter_little_maid.ai.cook;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;

import java.util.List;

/**
 * 一个「烹饪方块类型」的抽象：知道如何把某配方的一锅菜做出来。
 * 核心编排（规划器/管理器）不依赖具体模组；森罗物语厨房的实现放在 compat 包。
 */
public interface ICookCapability {

    ResourceLocation getId();

    ItemStack getIcon();

    /** 该能力覆盖的配方类型（炒锅/汤锅各含普通 + Flex 两种）。 */
    List<RecipeType<?>> getRecipeTypes();

    /** 该配方一次做出的成品（count = 每锅出几份）。 */
    ItemStack getResult(ServerLevel level, RecipeStep step);

    /**
     * 做一锅需要的全部要求（含油/锅铲/盛具/汤底/锅盖等特殊项），每项 1 单位、允许重复。
     * 规划器据此决定要取哪些料，以及哪些料本身还要先做出来（反向配方）。
     */
    List<Ingredient> getRequiredIngredients(ServerLevel level, RecipeStep step);

    /** 该位置是否是可用的烹饪方块（含热源判断）。 */
    boolean isValidWorkBlock(ServerLevel level, BlockPos pos);

    /** 推进一步烹饪：从女仆背包取料放入方块、搅拌/盖盖等，成熟后取成品交给女仆。 */
    CookResult cookTick(ServerLevel level, EntityMaid maid, BlockPos pos, RecipeStep step);

    /** cookTick 的节流间隔（tick）。 */
    int getTickInterval();

    /** 做菜时主手需要的工具名（锅铲/菜刀等），用于「缺工具」报告；不需要工具返回 null。 */
    @org.jetbrains.annotations.Nullable
    default String getRequiredToolName() {
        return null;
    }

    /** 烹饪任务结束（正常或异常）时清理：如解绑石磨上还在绕圈的女仆。默认无操作。 */
    default void release(EntityMaid maid) {
    }

    /** 本能力做菜是否消耗「水桶」（水用掉、返还空桶），用于执行器在多次做菜之间自动打水补足。 */
    default boolean consumesWaterBucket() {
        return false;
    }
}
