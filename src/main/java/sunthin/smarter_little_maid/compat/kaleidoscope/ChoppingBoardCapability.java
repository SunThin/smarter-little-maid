package sunthin.smarter_little_maid.compat.kaleidoscope;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.ChoppingBoardBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.ChoppingBoardRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModRecipes;
import com.github.ysbbbbbb.kaleidoscopecookery.init.tag.TagMod;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.phys.AABB;
import sunthin.smarter_little_maid.ai.cook.CookItemUtil;
import sunthin.smarter_little_maid.ai.cook.CookResult;
import sunthin.smarter_little_maid.ai.cook.ICookCapability;
import sunthin.smarter_little_maid.ai.cook.RecipeStep;

import java.util.List;

/** 鐮ф澘锛氭斁鏂?鈫?鍒?N 鍒€锛堢 N+1 鍒€鎺夋垚鍝侊級鈫?鎹¤捣鎴愬搧銆?*/
public final class ChoppingBoardCapability implements ICookCapability {

    private static final ResourceLocation ID =
            new ResourceLocation("kaleidoscope_cookery", "chopping_board");

    @Override
    public ResourceLocation getId() {
        return ID;
    }

    @Override
    public ItemStack getIcon() {
        return new ItemStack(ModItems.CHOPPING_BOARD.get());
    }

    @Override
    public List<RecipeType<?>> getRecipeTypes() {
        return List.of(ModRecipes.CHOPPING_BOARD_RECIPE);
    }

    @Override
    public int getTickInterval() {
        return 5;
    }

    @Override
    public String getRequiredToolName() {
        return ModItems.IRON_KITCHEN_KNIFE.get().getDefaultInstance().getDisplayName().getString();
    }

    @Override
    public ItemStack getResult(ServerLevel level, RecipeStep step) {
        ChoppingBoardRecipe recipe = recipe(level, step);
        if (recipe == null) {
            return ItemStack.EMPTY;
        }
        List<ItemStack> results = recipe.getResults();
        return results.isEmpty() ? ItemStack.EMPTY : results.get(0).copy();
    }

    @Override
    public List<Ingredient> getRequiredIngredients(ServerLevel level, RecipeStep step) {
        ChoppingBoardRecipe recipe = recipe(level, step);
        return recipe == null ? List.of() : List.of(recipe.getIngredient());
    }

    @Override
    public boolean isValidWorkBlock(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof ChoppingBoardBlockEntity;
    }

    @Override
    public CookResult cookTick(ServerLevel level, EntityMaid maid, BlockPos pos, RecipeStep step) {
        if (!(level.getBlockEntity(pos) instanceof ChoppingBoardBlockEntity board)) {
            return CookResult.INTERRUPTED;
        }
        ChoppingBoardRecipe recipe = recipe(level, step);
        if (recipe == null) {
            return CookResult.INTERRUPTED;
        }
        if (board.getCurrentCutStack().isEmpty()) {
            ItemStack ing = CookItemUtil.extract(maid, recipe.getIngredient());
            if (ing.isEmpty()) {
                return CookResult.INTERRUPTED;
            }
            board.onPutItem(level, maid, ing);
            maid.swing(InteractionHand.MAIN_HAND);
            return CookResult.PROGRESS;
        }
        // 鍒囦竴鍒€锛涘垏婊″悗鍐嶅垏涓€鍒€浼氭妸鎴愬搧鎺夊埌鍦颁笂锛堝師鐗?onCutItem 鍦?currentCutCount >= maxCutCount 鏃?popResource锛?
        ItemStack knife = CookItemUtil.ensureToolEquipped(maid, s -> s.is(TagMod.KITCHEN_KNIFE));
        if (knife.isEmpty()) {
            return CookResult.MISSING_TOOL;
        }
        board.onCutItem(level, maid, knife);
        maid.swing(InteractionHand.MAIN_HAND);
        if (board.getCurrentCutStack().isEmpty()) {
            collectDrops(level, maid, pos);
            return CookResult.DONE;
        }
        return CookResult.PROGRESS;
    }

    /** 鎶婂垏鍑烘潵鐨勬垚鍝侊紙鎺夎惤鍦ㄧ牕鏉块檮杩戯級鎹¤繘濂充粏鑳屽寘銆?*/
    private static void collectDrops(ServerLevel level, EntityMaid maid, BlockPos pos) {
        List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class,
                new AABB(pos).inflate(2.5), e -> !e.isRemoved());
        for (ItemEntity item : items) {
            ItemStack stack = item.getItem().copy();
            item.discard();
            CookItemUtil.insertToBackpack(maid, stack);
        }
    }

    private static ChoppingBoardRecipe recipe(ServerLevel level, RecipeStep step) {
        var holder = level.getRecipeManager().byKey(step.recipeId()).orElse(null);
        return holder != null && holder instanceof ChoppingBoardRecipe p ? p : null;
    }
}
