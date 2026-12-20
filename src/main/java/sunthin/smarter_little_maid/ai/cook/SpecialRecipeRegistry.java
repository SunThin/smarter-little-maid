package sunthin.smarter_little_maid.ai.cook;

import java.util.ArrayList;
import java.util.List;

/** 特殊配方注册表：兼容模块在启动时注册各自模组的「物品转换」配方。 */
public final class SpecialRecipeRegistry {

    private static final List<SpecialRecipe> RECIPES = new ArrayList<>();

    private SpecialRecipeRegistry() {
    }

    public static void register(SpecialRecipe recipe) {
        RECIPES.add(recipe);
    }

    public static List<SpecialRecipe> all() {
        return List.copyOf(RECIPES);
    }
}
