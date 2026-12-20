package sunthin.smarter_little_maid.compat.kaleidoscope;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.ysbbbbbb.kaleidoscopecookery.block.kitchen.SteamerBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.SteamerBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.SteamerRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModRecipes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import sunthin.smarter_little_maid.ai.cook.CookItemUtil;
import sunthin.smarter_little_maid.ai.cook.CookResult;
import sunthin.smarter_little_maid.ai.cook.ICookCapability;
import sunthin.smarter_little_maid.ai.cook.RecipeStep;

import java.util.List;

/** 蒸锅：盖盖 → 放生食 → 蒸熟 → 取出。一次蒸一格（不做并行）。 */
public final class SteamerCapability implements ICookCapability {

    private static final ResourceLocation ID =
            ResourceLocation.fromNamespaceAndPath("kaleidoscope_cookery", "steamer");

    @Override
    public ResourceLocation getId() {
        return ID;
    }

    @Override
    public ItemStack getIcon() {
        return new ItemStack(ModItems.STEAMER.get());
    }

    @Override
    public List<RecipeType<?>> getRecipeTypes() {
        return List.of(ModRecipes.STEAMER_RECIPE);
    }

    @Override
    public int getTickInterval() {
        return 40;
    }

    @Override
    public ItemStack getResult(ServerLevel level, RecipeStep step) {
        SteamerRecipe recipe = recipe(level, step);
        return recipe == null ? ItemStack.EMPTY : recipe.getResult().copy();
    }

    @Override
    public List<Ingredient> getRequiredIngredients(ServerLevel level, RecipeStep step) {
        SteamerRecipe recipe = recipe(level, step);
        return recipe == null ? List.of() : List.of(recipe.getIngredient());
    }

    @Override
    public boolean isValidWorkBlock(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof SteamerBlockEntity steamer
                && steamer.hasHeatSource(level);
    }

    @Override
    public CookResult cookTick(ServerLevel level, EntityMaid maid, BlockPos pos, RecipeStep step) {
        if (!(level.getBlockEntity(pos) instanceof SteamerBlockEntity steamer)) {
            return CookResult.INTERRUPTED;
        }
        SteamerRecipe recipe = recipe(level, step);
        if (recipe == null) {
            return CookResult.INTERRUPTED;
        }
        // 顶层无盖且上方不是蒸笼时，先盖上盖子（空手潜行右键的效果），否则蒸不了
        if (!hasLid(steamer) && !isSteamerAbove(level, pos)) {
            level.setBlock(pos, level.getBlockState(pos).setValue(SteamerBlock.HAS_LID, true), Block.UPDATE_ALL);
            maid.swing(InteractionHand.MAIN_HAND);
            return CookResult.PROGRESS;
        }
        // 有蒸熟的先取（cookingTime == -1 表示已蒸熟）
        if (hasCooked(steamer)) {
            steamer.takeFood(level, maid);
            CookItemUtil.sweepHandsToBackpack(maid);
            maid.swing(InteractionHand.MAIN_HAND);
            return CookResult.DONE;
        }
        // 全空则放一个生食（串行，一次只蒸一个）
        if (allEmpty(steamer)) {
            ItemStack food = CookItemUtil.extract(maid, recipe.getIngredient());
            if (food.isEmpty()) {
                return CookResult.INTERRUPTED;
            }
            steamer.placeFood(level, maid, food);
            maid.swing(InteractionHand.MAIN_HAND);
        }
        return CookResult.PROGRESS;
    }

    private static boolean hasLid(SteamerBlockEntity steamer) {
        return steamer.getBlockState().getValue(SteamerBlock.HAS_LID);
    }

    private static boolean isSteamerAbove(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos.above()).getBlock() instanceof SteamerBlock;
    }

    private static boolean hasCooked(SteamerBlockEntity steamer) {
        int[] times = steamer.getCookingTime();
        for (int i = 0; i < times.length; i++) {
            if (times[i] == -1 && !steamer.getItems().get(i).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static boolean allEmpty(SteamerBlockEntity steamer) {
        for (ItemStack s : steamer.getItems()) {
            if (!s.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static SteamerRecipe recipe(ServerLevel level, RecipeStep step) {
        var holder = level.getRecipeManager().byKey(step.recipeId()).orElse(null);
        return holder != null && holder.value() instanceof SteamerRecipe p ? p : null;
    }
}
