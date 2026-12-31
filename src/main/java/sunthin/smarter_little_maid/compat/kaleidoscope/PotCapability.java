package sunthin.smarter_little_maid.compat.kaleidoscope;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.ysbbbbbb.kaleidoscopecookery.api.blockentity.IPot;
import com.github.ysbbbbbb.kaleidoscopecookery.block.kitchen.PotBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.PotBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.FlexPotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.PotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModRecipes;
import com.github.ysbbbbbb.kaleidoscopecookery.init.tag.TagMod;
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

/** 鐐掗攨锛氭斁娌?鈫?鏀炬枡 鈫?鎼呮媽 鈫?鐢ㄧ/閾插彇鎴愬搧銆傝鐩栨櫘閫?+ Flex 閰嶆柟銆?*/
public final class PotCapability implements ICookCapability {

    private static final ResourceLocation ID =
            new ResourceLocation("kaleidoscope_cookery", "pot");

    @Override
    public ResourceLocation getId() {
        return ID;
    }

    @Override
    public ItemStack getIcon() {
        return new ItemStack(ModItems.POT.get());
    }

    @Override
    public List<RecipeType<?>> getRecipeTypes() {
        return List.of(ModRecipes.POT_RECIPE, ModRecipes.FLEX_POT_RECIPE);
    }

    @Override
    public int getTickInterval() {
        return 20;
    }

    @Override
    public String getRequiredToolName() {
        return ModItems.KITCHEN_SHOVEL.get().getDefaultInstance().getDisplayName().getString();
    }

    @Override
    public ItemStack getResult(ServerLevel level, RecipeStep step) {
        PotData d = data(level, step);
        return d == null ? ItemStack.EMPTY : d.result().copy();
    }

    @Override
    public List<Ingredient> getRequiredIngredients(ServerLevel level, RecipeStep step) {
        PotData d = data(level, step);
        if (d == null) {
            return List.of();
        }
        List<Ingredient> out = new ArrayList<>();
        out.add(Ingredient.of(TagMod.OIL));
        out.addAll(d.ingredients());
        if (!d.carrier().isEmpty()) {
            out.add(d.carrier());
        }
        return out;
    }

    @Override
    public boolean isValidWorkBlock(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof PotBlockEntity pot && pot.hasHeatSource(level);
    }

    @Override
    public CookResult cookTick(ServerLevel level, EntityMaid maid, BlockPos pos, RecipeStep step) {
        if (!(level.getBlockEntity(pos) instanceof PotBlockEntity pot)) {
            return CookResult.INTERRUPTED;
        }
        PotData d = data(level, step);
        if (d == null) {
            return CookResult.INTERRUPTED;
        }
        int status = pot.getStatus();
        if (status == IPot.BURNT) {
            pot.reset();
            return CookResult.INTERRUPTED;
        }
        if (status == IPot.PUT_INGREDIENT) {
            boolean hasOil = level.getBlockState(pos).getValue(PotBlock.HAS_OIL);
            if (!hasOil) {
                ItemStack oil = CookItemUtil.extract(maid, s -> s.is(TagMod.OIL));
                if (oil.isEmpty()) {
                    return CookResult.INTERRUPTED;
                }
                pot.onPlaceOil(level, maid, oil);
                maid.swing(InteractionHand.MAIN_HAND);
                return CookResult.PROGRESS;
            }
            int filled = filledCount(pot);
            if (filled < d.ingredients().size()) {
                Ingredient need = d.ingredients().get(filled);
                ItemStack ing = CookItemUtil.extract(maid, need);
                if (ing.isEmpty()) {
                    return CookResult.INTERRUPTED;
                }
                pot.addIngredient(level, maid, ing);
                maid.swing(InteractionHand.MAIN_HAND);
                return CookResult.PROGRESS;
            }
            ItemStack shovel = CookItemUtil.ensureToolEquipped(maid, s -> s.is(TagMod.KITCHEN_SHOVEL));
            if (shovel.isEmpty()) {
                return CookResult.MISSING_TOOL;
            }
            pot.onShovelHit(level, maid, shovel);
            maid.swing(InteractionHand.MAIN_HAND);
            return CookResult.PROGRESS;
        }
        if (status == IPot.COOKING) {
            ItemStack shovel = CookItemUtil.ensureToolEquipped(maid, s -> s.is(TagMod.KITCHEN_SHOVEL));
            if (shovel.isEmpty()) {
                return CookResult.MISSING_TOOL;
            }
            pot.onShovelHit(level, maid, shovel);
            maid.swing(InteractionHand.MAIN_HAND);
            return CookResult.PROGRESS;
        }
        if (status == IPot.FINISHED) {
            CookItemUtil.sweepHandsToBackpack(maid);
            ItemStack tool;
            if (pot.hasCarrier()) {
                // 鐩涘叿锛堢锛夊垏鍒颁富鎵嬬洓鍑烘潵
                tool = CookItemUtil.ensureToolEquipped(maid, d.carrier());
                if (tool.isEmpty()) {
                    return CookResult.MISSING_CARRIER;
                }
            } else {
                if (CookItemUtil.count(maid, s -> s.is(TagMod.KITCHEN_SHOVEL)) == 0) {
                    return CookResult.MISSING_TOOL;
                }
                // 閿呴摬涓嶆秷鑰楋紝鐢ㄦ柊瀹炰緥褰撳弬鏁帮紝涓嶅姩鑳屽寘閲岄偅鎶?
                tool = new ItemStack(ModItems.KITCHEN_SHOVEL.get());
            }
            if (pot.takeOutProduct(level, maid, tool)) {
                CookItemUtil.sweepHandsToBackpack(maid);
                maid.swing(InteractionHand.MAIN_HAND);
                return CookResult.DONE;
            }
            return CookResult.PROGRESS;
        }
        return CookResult.PROGRESS;
    }

    private static int filledCount(PotBlockEntity pot) {
        int n = 0;
        for (ItemStack s : pot.getInputs()) {
            if (!s.isEmpty()) {
                n++;
            }
        }
        return n;
    }

    private record PotData(Ingredient carrier, List<Ingredient> ingredients, ItemStack result) {
    }

    private static PotData data(ServerLevel level, RecipeStep step) {
        var holder = level.getRecipeManager().byKey(step.recipeId()).orElse(null);
        if (holder == null) {
            return null;
        }
        if (holder instanceof PotRecipe p) {
            return new PotData(p.carrier(), nonEmpty(p.ingredients()), p.result());
        }
        if (holder instanceof FlexPotRecipe f) {
            return new PotData(f.carrier(), nonEmpty(f.ingredients()), f.result());
        }
        return null;
    }

    /** 杩囨护鎺夐厤鏂?ingredients 閲屽～鍏呯殑绌轰綅锛堝浐瀹?9 鏍奸噷鏈敤鍒扮殑 Ingredient.EMPTY锛夈€?*/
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
