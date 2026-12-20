package sunthin.smarter_little_maid.ai.cook;

/** 反向索引查到的「能做出某物品」的配方引用：可能是烹饪/合成配方，也可能是特殊转换。 */
public sealed interface RecipeRef {

    /** 烹饪方块 / 合成台的配方。 */
    record Step(RecipeStep step) implements RecipeRef {
    }

    /** 特殊转换（如面团拉面条）。 */
    record Transform(SpecialRecipe special) implements RecipeRef {
    }
}
