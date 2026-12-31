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
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import sunthin.smarter_little_maid.ai.cook.CookItemUtil;
import sunthin.smarter_little_maid.ai.cook.CookResult;
import sunthin.smarter_little_maid.ai.cook.ICookCapability;
import sunthin.smarter_little_maid.ai.cook.RecipeStep;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** 鑼跺６锛氬€掓祦浣擄紙姘?濂讹級鈫?鏀捐尪鍙?鈫?闇€瑕佺儹婧愮叜 鈫?鎷嗗６鍙?12 鏉尪銆?*/
public final class TeapotCapability implements ICookCapability {

    private static final ResourceLocation ID =
            new ResourceLocation("kaleidoscope_cookery", "teapot");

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
        // 娴佷綋妗讹紙姘存《/濂舵《锛?
        out.add(Ingredient.of(bucketFor(r.teaFluid())));
        // 鍘熸枡 脳 ingredientCount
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
            // 鍙栨垚鍝侊細12 鏉尪鐩存帴杩涜儗鍖咃紝鐒跺悗鎷嗗６锛堝６鍙濂充粏鎹″洖閲嶅鐢級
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
            // 鏂瑰潡鑷繁鍦ㄧ叜锛堥渶瑕佺儹婧愶級锛岀瓑瀹冨畬鎴?
            return CookResult.PROGRESS;
        }

        // PUT_INGREDIENT
        if (teapot.getTeaFluidId().equals(TeapotRecipeSerializer.EMPTY_TEA_FLUID)) {
            // 鍏堝€掓祦浣?
            ItemStack bucket = CookItemUtil.ensureToolEquipped(maid, fluidBucket(r.teaFluid()));
            if (bucket.isEmpty()) {
                return CookResult.INTERRUPTED;
            }
            teapot.addTeaFluid(level, maid, bucket);
            maid.swing(InteractionHand.MAIN_HAND);
            return CookResult.PROGRESS;
        }
        if (teapot.getInput().isEmpty()) {
            // 鍐嶆斁鍘熸枡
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

    /** 鏍规嵁閰嶆柟娴佷綋鎸戝搴旂殑妗讹紙姘?鈫?姘存《锛屽ザ 鈫?濂舵《锛夈€?*/
    private static ItemStack bucketFor(ResourceLocation fluidId) {
        if (fluidId.equals(BuiltInRegistries.FLUID.getKey(Fluids.WATER))) {
            return new ItemStack(Items.WATER_BUCKET);
        }
        if (fluidId.equals(BuiltInRegistries.FLUID.getKey(ForgeMod.MILK.get()))) {
            return new ItemStack(Items.MILK_BUCKET);
        }
        return new ItemStack(Items.WATER_BUCKET);
    }

    /** 鍖归厤銆屾祦浣?ID == 閰嶆柟娴佷綋銆嶇殑妗讹紙姘存《/濂舵《绛夊甫娴佷綋鑳藉姏鐨勫鍣級銆?*/
    private static Predicate<ItemStack> fluidBucket(ResourceLocation fluidId) {
        // Forge 1.20.1 的 getCapability 返回 LazyOptional，需要从里面取流体处理器
        return stack -> stack.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).map(cap -> {
            FluidStack fs = cap.getFluidInTank(0);
            if (fs.isEmpty()) {
                return false;
            }
            return fluidId.equals(BuiltInRegistries.FLUID.getKey(fs.getFluid()));
        }).orElse(false);
    }

    private static TeapotRecipe recipe(ServerLevel level, RecipeStep step) {
        var holder = level.getRecipeManager().byKey(step.recipeId()).orElse(null);
        return holder != null && holder instanceof TeapotRecipe r ? r : null;
    }
}
