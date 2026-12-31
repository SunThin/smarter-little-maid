package sunthin.smarter_little_maid.compat.kaleidoscope;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.ysbbbbbb.kaleidoscopecookery.api.blockentity.IStockpot;
import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.StockpotBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.FlexStockpotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.StockpotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.soupbase.SoupBaseManager;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModRecipes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import sunthin.smarter_little_maid.ai.cook.CookItemUtil;
import sunthin.smarter_little_maid.ai.cook.CookResult;
import sunthin.smarter_little_maid.ai.cook.ICookCapability;
import sunthin.smarter_little_maid.ai.cook.RecipeStep;

import java.util.ArrayList;
import java.util.List;

/** 姹ら攨锛氬姞姹ゅ簳 鈫?鏀炬枡 鈫?鐩栫洊 鈫?鐑归オ 鈫?鍙栨垚鍝併€傝鐩栨櫘閫?+ Flex 閰嶆柟銆?*/
public final class StockpotCapability implements ICookCapability {

    private static final ResourceLocation ID =
            new ResourceLocation("kaleidoscope_cookery", "stockpot");

    @Override
    public ResourceLocation getId() {
        return ID;
    }

    @Override
    public ItemStack getIcon() {
        return new ItemStack(ModItems.STOCKPOT.get());
    }

    @Override
    public List<RecipeType<?>> getRecipeTypes() {
        return List.of(ModRecipes.STOCKPOT_RECIPE, ModRecipes.FLEX_STOCKPOT_RECIPE);
    }

    @Override
    public int getTickInterval() {
        return 20;
    }

    @Override
    public boolean consumesWaterBucket() {
        return true; // 鍔犳堡搴曚細娑堣€楁按妗?濂舵《锛堣繑杩樼┖妗讹級
    }

    @Override
    public ItemStack getResult(ServerLevel level, RecipeStep step) {
        StockData d = data(level, step);
        return d == null ? ItemStack.EMPTY : d.result().copy();
    }

    @Override
    public List<Ingredient> getRequiredIngredients(ServerLevel level, RecipeStep step) {
        StockData d = data(level, step);
        if (d == null) {
            return List.of();
        }
        List<Ingredient> out = new ArrayList<>();
        if (d.soupBase() != null) {
            var soup = SoupBaseManager.getSoupBase(d.soupBase());
            if (soup != null) {
                out.add(Ingredient.of(soup.getDisplayStack()));
            }
        }
        out.addAll(d.ingredients());
        if (!d.carrier().isEmpty()) {
            out.add(d.carrier());
        }
        return out;
    }

    @Override
    public boolean isValidWorkBlock(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof StockpotBlockEntity stockpot
                && stockpot.hasHeatSource(level);
    }

    @Override
    public CookResult cookTick(ServerLevel level, EntityMaid maid, BlockPos pos, RecipeStep step) {
        if (!(level.getBlockEntity(pos) instanceof StockpotBlockEntity stockpot)) {
            return CookResult.INTERRUPTED;
        }
        StockData d = data(level, step);
        if (d == null) {
            return CookResult.INTERRUPTED;
        }
        int status = stockpot.getStatus();

        if (status == IStockpot.FINISHED) {
            // 鍙栨垚鍝佸墠蹇呴』鍏堟彮鐩栵紙takeOutProduct 瑕佹眰鏃犵洊锛?
            if (stockpot.hasLid()) {
                stockpot.onLitClick(level, maid, ItemStack.EMPTY);
                maid.swing(InteractionHand.MAIN_HAND);
                CookItemUtil.sweepHandsToBackpack(maid);
                return CookResult.PROGRESS;
            }
            CookItemUtil.sweepHandsToBackpack(maid);
            ItemStack tool = d.carrier().isEmpty()
                    ? ItemStack.EMPTY : CookItemUtil.extract(maid, d.carrier());
            if (!d.carrier().isEmpty() && tool.isEmpty()) {
                return CookResult.INTERRUPTED;
            }
            if (stockpot.takeOutProduct(level, maid, tool)) {
                CookItemUtil.sweepHandsToBackpack(maid);
                maid.swing(InteractionHand.MAIN_HAND);
                return CookResult.DONE;
            }
            return CookResult.PROGRESS;
        }

        // 鍔犳堡搴曪紙姹ら攨鍒濆鐘舵€佹槸 PUT_SOUP_BASE锛屽繀椤?addSoupBase 鎵嶈兘鍒囧埌 PUT_INGREDIENT锛?
        if (status == IStockpot.PUT_SOUP_BASE) {
            var soup = SoupBaseManager.getSoupBase(d.soupBase());
            if (soup == null) {
                return CookResult.INTERRUPTED;
            }
            ItemStack sb = CookItemUtil.extract(maid, soup::isSoupBase);
            if (sb.isEmpty()) {
                return CookResult.INTERRUPTED;
            }
            stockpot.addSoupBase(level, maid, sb);
            maid.swing(InteractionHand.MAIN_HAND);
            return CookResult.PROGRESS;
        }

        if (status == IStockpot.PUT_INGREDIENT) {
            // 鏀炬枡
            int filled = filledCount(stockpot);
            if (filled < d.ingredients().size()) {
                Ingredient need = d.ingredients().get(filled);
                ItemStack ing = CookItemUtil.extract(maid, need);
                if (ing.isEmpty()) {
                    return CookResult.INTERRUPTED;
                }
                stockpot.addIngredient(level, maid, ing);
                maid.swing(InteractionHand.MAIN_HAND);
                return CookResult.PROGRESS;
            }
            // 鐩栫洊锛堝紑鐏級锛氭秷鑰楄儗鍖呴噷鐨勬堡閿呯洊锛坥nLitClick 鍐呴儴浼?split(1) 鎷胯蛋涓€涓級
            if (!stockpot.hasLid()) {
                ItemStack lid = CookItemUtil.ensureToolEquipped(maid, s -> s.is(ModItems.STOCKPOT_LID.get()));
                if (lid.isEmpty()) {
                    return CookResult.INTERRUPTED; // 缂烘堡閿呯洊
                }
                stockpot.onLitClick(level, maid, lid);
                maid.swing(InteractionHand.MAIN_HAND);
                return CookResult.PROGRESS;
            }
        }

        return CookResult.PROGRESS; // COOKING锛氱瓑瀹冭嚜宸辩叜鐔?
    }

    private static int filledCount(StockpotBlockEntity stockpot) {
        int n = 0;
        for (ItemStack s : stockpot.getInputs()) {
            if (!s.isEmpty()) {
                n++;
            }
        }
        return n;
    }

    private record StockData(ResourceLocation soupBase, Ingredient carrier,
                             List<Ingredient> ingredients, ItemStack result) {
    }

    private static StockData data(ServerLevel level, RecipeStep step) {
        var holder = level.getRecipeManager().byKey(step.recipeId()).orElse(null);
        if (holder == null) {
            return null;
        }
        if (holder instanceof StockpotRecipe p) {
            return new StockData(p.soupBase(), p.carrier(), nonEmpty(p.ingredients()), p.result());
        }
        if (holder instanceof FlexStockpotRecipe f) {
            return new StockData(f.soupBase(), f.carrier(), nonEmpty(f.ingredients()), f.result());
        }
        return null;
    }

    /** 杩囨护鎺夐厤鏂?ingredients 閲屽～鍏呯殑绌轰綅銆?*/
    private static List<Ingredient> nonEmpty(List<Ingredient> ingredients) {
        List<Ingredient> out = new ArrayList<>();
        for (Ingredient ing : ingredients) {
            if (!ing.isEmpty()) {
                out.add(ing);
            }
        }
        return out;
    }
}
