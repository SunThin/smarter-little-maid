package sunthin.smarter_little_maid.ai.cook;

import net.minecraft.world.item.crafting.Ingredient;

/** 规划器产出的「一个可执行动作」，按顺序执行。 */
public sealed interface CookAction {

    /** 从存储取料：把 count 个匹配 ingredient 的物品取进女仆背包。 */
    record Fetch(Ingredient ingredient, int count) implements CookAction {
    }

    /** 执行一步烹饪 crafts 次（所需食材此时已在女仆背包）。 */
    record Cook(RecipeStep step, int crafts) implements CookAction {
    }

    /** 特殊转换 times 次（如面团拉面条），无需方块，直接从背包转换。 */
    record Transform(SpecialRecipe special, int times) implements CookAction {
    }
}
