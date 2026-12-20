package sunthin.smarter_little_maid.ai.cook;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 把「做 N 个成品」展开成按依赖顺序排列的动作列表（后序：先做子配料，再做本道菜）。
 * 有子配方的食材递归成子步骤；无配方的食材变成 Fetch（从存储取）。
 * <p>
 * 两个关键倾向：
 * 1. 拆某个食材前，先看背包/存储里有没有现成的（{@code available}），有就直接取，不再往下拆——避免「有米饭却去凑稻米」；
 * 2. 递归带环检测：原版合成配方存在「蜂蜜瓶↔蜂蜜块」这类循环，遇到环就当作叶子（从存储取）。
 */
public final class CookPlanner {

    private static final int MAX_DEPTH = 32;
    private static final String WATER_KEY = "minecraft:water_bucket";

    private CookPlanner() {
    }

    public static List<CookAction> plan(ServerLevel level, ItemStack dish, int count,
                                        CookRecipeIndex index, Predicate<Ingredient> available) {
        List<CookAction> actions = new ArrayList<>();
        planIngredient(level, Ingredient.of(dish.getItem()), count, index, actions, available, new HashSet<>(), new HashSet<>(), 0);
        return actions;
    }

    private static void planIngredient(ServerLevel level, Ingredient need, int count,
                                       CookRecipeIndex index, List<CookAction> actions,
                                       Predicate<Ingredient> available, Set<String> visiting, Set<String> plannedWater, int depth) {
        // 水桶循环（消耗返还空桶）：整份订单里只规划 1 个水桶，后续靠执行器自动打水补足
        if (isWaterBucket(need)) {
            if (!plannedWater.add(WATER_KEY)) {
                return; // 已规划过水桶，跳过（执行器循环打水补足）
            }
            // 内联规划 1 个水桶：现成则 Fetch，否则拆「空桶打水」
            if (available.test(need)) {
                actions.add(new CookAction.Fetch(need, 1));
            } else {
                RecipeRef ref = index.findRecipeFor(need, 1);
                if (ref instanceof RecipeRef.Transform t) {
                    planIngredient(level, t.special().input(), 1, index, actions, available, visiting, plannedWater, depth + 1);
                    actions.add(new CookAction.Transform(t.special(), 1));
                } else {
                    actions.add(new CookAction.Fetch(need, 1));
                }
            }
            return;
        }
        // 现成的（背包/存储里有）→ 直接取，不再拆
        if (available.test(need)) {
            actions.add(new CookAction.Fetch(need, count));
            return;
        }
        if (depth > MAX_DEPTH) {
            actions.add(new CookAction.Fetch(need, count));
            return;
        }
        String key = visitKey(need);
        boolean added = key != null && visiting.add(key);
        RecipeRef ref = index.findRecipeFor(need, count);
        if (ref == null || !added) {
            // 无配方，或已经在规划链上（成环）→ 当作叶子，从存储取
            actions.add(new CookAction.Fetch(need, count));
            return;
        }
        try {
            if (ref instanceof RecipeRef.Transform t) {
                // 特殊转换：先取输入，再转换
                int perCraft = Math.max(1, t.special().output().getCount());
                int crafts = (count + perCraft - 1) / perCraft;
                planIngredient(level, t.special().input(), crafts, index, actions, available, visiting, plannedWater, depth + 1);
                actions.add(new CookAction.Transform(t.special(), crafts));
                return;
            }
            RecipeStep step = ((RecipeRef.Step) ref).step();
            ICookCapability cap = CookCapabilityRegistry.get(step.capabilityId());
            if (cap == null) {
                actions.add(new CookAction.Fetch(need, count));
                return;
            }
            ItemStack result = cap.getResult(level, step);
            int perCraft = Math.max(1, result.getCount());
            int crafts = (count + perCraft - 1) / perCraft;

            // 先规划所有子配料（后序）。相同食材聚合，避免反复来回取料。
            for (Need n : aggregate(cap.getRequiredIngredients(level, step))) {
                planIngredient(level, n.ingredient, crafts * n.count, index, actions, available, visiting, plannedWater, depth + 1);
            }
            actions.add(new CookAction.Cook(step, crafts));
        } finally {
            if (key != null) {
                visiting.remove(key);
            }
        }
    }

    /** 该 ingredient 是否是「水桶」（会返还空桶、可循环打水的物品）。 */
    private static boolean isWaterBucket(Ingredient ing) {
        return ing.test(new ItemStack(Items.WATER_BUCKET));
    }

    /** 用代表物品的注册名作为环检测 key。 */
    private static String visitKey(Ingredient ing) {
        ItemStack[] items = ing.getItems();
        if (items.length == 0) {
            return null;
        }
        return BuiltInRegistries.ITEM.getKey(items[0].getItem()).toString();
    }

    private static List<Need> aggregate(List<Ingredient> reqs) {
        List<Need> out = new ArrayList<>();
        for (Ingredient ing : reqs) {
            if (ing.isEmpty()) {
                continue; // 跳过空食材（固定槽位配方里未用到的 Ingredient.EMPTY）
            }
            ItemStack rep = representative(ing);
            Need merged = null;
            if (!rep.isEmpty()) {
                for (Need n : out) {
                    if (ItemStack.isSameItemSameComponents(rep, n.representative)) {
                        merged = n;
                        break;
                    }
                }
            }
            if (merged != null) {
                merged.count++;
            } else {
                out.add(new Need(ing, rep, 1));
            }
        }
        return out;
    }

    private static ItemStack representative(Ingredient ing) {
        ItemStack[] items = ing.getItems();
        return items.length > 0 ? items[0] : ItemStack.EMPTY;
    }

    private static final class Need {
        final Ingredient ingredient;
        final ItemStack representative;
        int count;

        Need(Ingredient ingredient, ItemStack representative, int count) {
            this.ingredient = ingredient;
            this.representative = representative;
            this.count = count;
        }
    }
}
