package sunthin.smarter_little_maid.compat.kaleidoscope;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.ysbbbbbb.kaleidoscopecookery.api.blockentity.ITeapot;
import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.TeapotBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.TeapotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.serializer.TeapotRecipeSerializer;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModRecipes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.fluids.FluidStack;
import sunthin.smarter_little_maid.ai.cook.CookItemUtil;
import sunthin.smarter_little_maid.ai.cook.CookResult;
import sunthin.smarter_little_maid.ai.cook.ICookCapability;
import sunthin.smarter_little_maid.ai.cook.RecipeStep;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** 茶壶：倒流体（水/奶）→ 放茶叶 → 需要热源煮 → 拆壶取 12 杯茶。 */
public final class TeapotCapability implements ICookCapability {

    private static final ResourceLocation ID =
            ResourceLocation.fromNamespaceAndPath("kaleidoscope_cookery", "teapot");

    @Override
    public ResourceLocation getId() {
        return ID;
    }

    @Override
    public ItemStack getIcon() {
        return new ItemStack(ModItems.TEAPOT.get());
    }

    @Override
    public List<RecipeType<?>> getRecipeTypes() {
        return List.of(ModRecipes.TEAPOT_RECIPE);
    }

    @Override
    public int getTickInterval() {
        return 20;
    }

    @Override
    public ItemStack getResult(ServerLevel level, RecipeStep step) {
        TeapotRecipe r = recipe(level, step);
        return r == null ? ItemStack.EMPTY : r.result().copyWithCount(TeapotRecipe.OUTPUT_COUNT);
    }

    @Override
    public List<Ingredient> getRequiredIngredients(ServerLevel level, RecipeStep step) {
        TeapotRecipe r = recipe(level, step);
        if (r == null) {
            return List.of();
        }
        List<Ingredient> out = new ArrayList<>();
        // 流体桶（水桶/奶桶）
        out.add(Ingredient.of(bucketFor(r.teaFluid())));
        // 原料 × ingredientCount
        for (int i = 0; i < r.ingredientCount(); i++) {
            out.add(r.ingredient());
        }
        return out;
    }

    @Override
    public boolean isValidWorkBlock(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof TeapotBlockEntity teapot && teapot.hasHeatSource(level);
    }

    @Override
    public CookResult cookTick(ServerLevel level, EntityMaid maid, BlockPos pos, RecipeStep step) {
        if (!(level.getBlockEntity(pos) instanceof TeapotBlockEntity teapot)) {
            return CookResult.INTERRUPTED;
        }
        TeapotRecipe r = recipe(level, step);
        if (r == null) {
            return CookResult.INTERRUPTED;
        }

        int status = teapot.getStatus();
        if (status == ITeapot.FINISHED) {
            // 取成品：12 杯茶直接进背包，然后拆壶（壶可被女仆捡回重复用）
            ItemStack tea = teapot.getResult().copy();
            if (tea.isEmpty()) {
                return CookResult.INTERRUPTED;
            }
            CookItemUtil.insertToBackpack(maid, tea);
            teapot.takeTeapot(level, maid);
            CookItemUtil.sweepHandsToBackpack(maid);
            maid.swing(InteractionHand.MAIN_HAND);
            return CookResult.DONE;
        }
        if (status == ITeapot.PROCESSING) {
            // 方块自己在煮（需要热源），等它完成
            return CookResult.PROGRESS;
        }

        // PUT_INGREDIENT
        if (teapot.getTeaFluidId().equals(TeapotRecipeSerializer.EMPTY_TEA_FLUID)) {
            // 先倒流体
            ItemStack bucket = CookItemUtil.ensureToolEquipped(maid, fluidBucket(r.teaFluid()));
            if (bucket.isEmpty()) {
                return CookResult.INTERRUPTED;
            }
            teapot.addTeaFluid(level, maid, bucket);
            maid.swing(InteractionHand.MAIN_HAND);
            return CookResult.PROGRESS;
        }
        if (teapot.getInput().isEmpty()) {
            // 再放原料
            ItemStack ing = CookItemUtil.ensureToolEquipped(maid, r.ingredient()::test);
            if (ing.isEmpty()) {
                return CookResult.INTERRUPTED;
            }
            teapot.addIngredient(level, maid, ing);
            maid.swing(InteractionHand.MAIN_HAND);
            return CookResult.PROGRESS;
        }
        return CookResult.PROGRESS;
    }

    /** 根据配方流体挑对应的桶（水 → 水桶，奶 → 奶桶）。 */
    private static ItemStack bucketFor(ResourceLocation fluidId) {
        if (fluidId.equals(BuiltInRegistries.FLUID.getKey(Fluids.WATER))) {
            return new ItemStack(Items.WATER_BUCKET);
        }
        if (fluidId.equals(BuiltInRegistries.FLUID.getKey(NeoForgeMod.MILK.get()))) {
            return new ItemStack(Items.MILK_BUCKET);
        }
        return new ItemStack(Items.WATER_BUCKET);
    }

    /** 匹配「流体 ID == 配方流体」的桶（水桶/奶桶等带流体能力的容器）。 */
    private static Predicate<ItemStack> fluidBucket(ResourceLocation fluidId) {
        return stack -> {
            var cap = stack.getCapability(Capabilities.FluidHandler.ITEM);
            if (cap == null) {
                return false;
            }
            FluidStack fs = cap.getFluidInTank(0);
            if (fs.isEmpty()) {
                return false;
            }
            return fluidId.equals(BuiltInRegistries.FLUID.getKey(fs.getFluid()));
        };
    }

    private static TeapotRecipe recipe(ServerLevel level, RecipeStep step) {
        var holder = level.getRecipeManager().byKey(step.recipeId()).orElse(null);
        return holder != null && holder.value() instanceof TeapotRecipe r ? r : null;
    }
}
