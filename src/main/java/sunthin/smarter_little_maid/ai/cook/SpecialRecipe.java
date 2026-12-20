package sunthin.smarter_little_maid.ai.cook;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;

/**
 * 特殊配方：拿着 input 直接转换成 output（如面团拉成面条），不用任何方块。
 * 物品用 {@link ResourceLocation} 存，运行时懒解析——避免在模组构造阶段访问前置模组尚未注册的 DeferredItem。
 * <p>
 * {@code requiresWaterSource} 为 true 时表示「需要走到水源旁才能转换」（如空桶打水），
 * 此时执行器会先找附近水源并走过去，再完成 input→output。
 */
public record SpecialRecipe(ResourceLocation inputItem, ResourceLocation outputItem, int outputCount,
                            boolean requiresWaterSource) {

    public SpecialRecipe(ResourceLocation inputItem, ResourceLocation outputItem, int outputCount) {
        this(inputItem, outputItem, outputCount, false);
    }

    public Ingredient input() {
        Item item = BuiltInRegistries.ITEM.get(inputItem);
        return item == null || item == Items.AIR ? Ingredient.EMPTY : Ingredient.of(item);
    }

    public ItemStack output() {
        Item item = BuiltInRegistries.ITEM.get(outputItem);
        return item == null || item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item, Math.max(1, outputCount));
    }
}
