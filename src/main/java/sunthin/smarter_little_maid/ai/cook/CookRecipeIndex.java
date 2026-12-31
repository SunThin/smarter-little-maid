package sunthin.smarter_little_maid.ai.cook;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 反向索引：成品物品 → 能做出它的所有 RecipeStep。
 * 同一成品有多个配方时，选「一锅产量最大」的那个，尽量一次做多个、减少来回取料/打水。
 */
public final class CookRecipeIndex {

    private final ServerLevel level;
    private final Map<ItemKey, List<RecipeStep>> byResult = new HashMap<>();

    private CookRecipeIndex(ServerLevel level) {
        this.level = level;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static CookRecipeIndex build(ServerLevel level) {
        CookRecipeIndex index = new CookRecipeIndex(level);
        for (ICookCapability cap : CookCapabilityRegistry.all()) {
            for (RecipeType<?> type : cap.getRecipeTypes()) {
                // Forge 1.20.1 的配方列表直接是 Recipe<?>，没有 RecipeHolder 包装
                List<?> recipes = (List<?>) level.getRecipeManager().getAllRecipesFor((RecipeType) type);
                for (Object o : recipes) {
                    if (!(o instanceof Recipe<?> recipe)) {
                        continue;
                    }
                    RecipeStep step = new RecipeStep(cap.getId(), recipe.getId());
                    ItemStack result = cap.getResult(level, step);
                    if (result.isEmpty()) {
                        continue;
                    }
                    index.byResult.computeIfAbsent(new ItemKey(result), k -> new ArrayList<>()).add(step);
                }
            }
        }
        return index;
    }

    /** 找「成品能满足该 ingredient 谓词」的配方里，一锅产量最接近需求量的一个（既不多取料、又尽量一次做够）。 */
    @Nullable
    public RecipeRef findRecipeFor(Ingredient ingredient, int needCount) {
        RecipeRef best = null;
        int bestDiff = Integer.MAX_VALUE;
        int bestCount = Integer.MAX_VALUE; // 差值相同时选产量小的，避免多取料

        for (SpecialRecipe special : SpecialRecipeRegistry.all()) {
            if (!ingredient.test(special.output())) {
                continue;
            }
            int count = Math.max(1, special.output().getCount());
            int diff = Math.abs(count - needCount);
            if (diff < bestDiff || (diff == bestDiff && count < bestCount)) {
                bestDiff = diff;
                bestCount = count;
                best = new RecipeRef.Transform(special);
            }
        }
        for (Map.Entry<ItemKey, List<RecipeStep>> e : byResult.entrySet()) {
            if (!ingredient.test(e.getKey().stack)) {
                continue;
            }
            for (RecipeStep step : e.getValue()) {
                int count = resultCount(step);
                int diff = Math.abs(count - needCount);
                if (diff < bestDiff || (diff == bestDiff && count < bestCount)) {
                    bestDiff = diff;
                    bestCount = count;
                    best = new RecipeRef.Step(step);
                }
            }
        }
        return best;
    }

    private int resultCount(RecipeStep step) {
        ICookCapability cap = CookCapabilityRegistry.get(step.capabilityId());
        if (cap == null) {
            return Integer.MAX_VALUE;
        }
        return Math.max(1, cap.getResult(level, step).getCount());
    }

    private static final class ItemKey {
        final ItemStack stack;
        private final int hash;

        ItemKey(ItemStack stack) {
            this.stack = stack.copyWithCount(1);
            this.hash = java.util.Objects.hash(this.stack.getItem(), this.stack.getTag());
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof ItemKey other)) {
                return false;
            }
            return ItemStack.isSameItemSameTags(this.stack, other.stack);
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }
}
