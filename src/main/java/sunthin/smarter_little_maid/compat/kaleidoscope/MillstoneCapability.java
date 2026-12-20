package sunthin.smarter_little_maid.compat.kaleidoscope;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.ysbbbbbb.kaleidoscopecookery.block.kitchen.MillstoneBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.block.kitchen.NinePart;
import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.MillstoneBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.MillstoneRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModRecipes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;
import sunthin.smarter_little_maid.ai.cook.CookItemUtil;
import sunthin.smarter_little_maid.ai.cook.CookResult;
import sunthin.smarter_little_maid.ai.cook.ICookCapability;
import sunthin.smarter_little_maid.ai.cook.RecipeStep;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 石磨：磨面/磨染料等。石磨是 3×3 多方块，必须有一个生物绕着它「推磨」才会研磨。
 * 这里让女仆充当推磨的生物：走到磨盘旁 → 绑到磨盘上绕圈 → 放料 → 等成品产出 → 取下成品并解绑。
 */
public final class MillstoneCapability implements ICookCapability {

    private static final ResourceLocation ID =
            ResourceLocation.fromNamespaceAndPath("kaleidoscope_cookery", "millstone");

    /** 女仆 UUID → 当前绑定着的磨盘（任务正常/异常结束时据此解绑）。 */
    private static final Map<UUID, MillstoneBlockEntity> BOUND = new ConcurrentHashMap<>();
    /** 女仆 UUID → 是否已放料（放料后、研磨完成前为 true，用于判断「该取成品/产物被自动丢出」）。 */
    private static final Map<UUID, Boolean> FED = new ConcurrentHashMap<>();

    @Override
    public ResourceLocation getId() {
        return ID;
    }

    @Override
    public ItemStack getIcon() {
        return new ItemStack(ModItems.MILLSTONE.get());
    }

    @Override
    public List<RecipeType<?>> getRecipeTypes() {
        return List.of(ModRecipes.MILLSTONE_RECIPE);
    }

    @Override
    public int getTickInterval() {
        // 每 tick 查一次，抢在磨盘「每 3 秒自动丢出成品」之前把 output 槽的成品取走
        return 1;
    }

    @Override
    public ItemStack getResult(ServerLevel level, RecipeStep step) {
        MillstoneRecipe r = recipe(level, step);
        return r == null ? ItemStack.EMPTY : r.results().getFirst().stack();
    }

    @Override
    public List<Ingredient> getRequiredIngredients(ServerLevel level, RecipeStep step) {
        MillstoneRecipe r = recipe(level, step);
        return r == null ? List.of() : List.of(r.ingredient());
    }

    @Override
    public boolean isValidWorkBlock(ServerLevel level, BlockPos pos) {
        return millstoneAt(level, pos) != null;
    }

    @Override
    public CookResult cookTick(ServerLevel level, EntityMaid maid, BlockPos pos, RecipeStep step) {
        MillstoneBlockEntity millstone = millstoneAt(level, pos);
        if (millstone == null) {
            return CookResult.INTERRUPTED;
        }
        MillstoneRecipe r = recipe(level, step);
        if (r == null) {
            return CookResult.INTERRUPTED;
        }

        // 1. 绑到磨盘上推磨（磨盘会强制女仆绕圈，直到解绑）
        if (!millstone.isBoundTo(maid)) {
            millstone.bindEntity(maid);
            BOUND.put(maid.getUUID(), millstone);
            return CookResult.PROGRESS;
        }

        // 2. 磨盘里已有料（含磨盘自动投料，它也会往 input 里放料）→ 标记「放料过」，避免后面误判缺料
        if (!millstone.getInput().isEmpty()) {
            FED.put(maid.getUUID(), true);
        }

        // 3. 放料（还没放料过且 output 空；每次一个，保证「一锅产量」固定，和配方树的 perCraft 对齐）
        if (millstone.getInput().isEmpty() && millstone.isOutputEmpty() && !FED.getOrDefault(maid.getUUID(), false)) {
            ItemStack ing = CookItemUtil.extract(maid, r.ingredient()::test);
            if (ing.isEmpty()) {
                return CookResult.INTERRUPTED;
            }
            if (!millstone.onPutItem(level, ing)) {
                CookItemUtil.insertToBackpack(maid, ing);
                return CookResult.INTERRUPTED;
            }
            FED.put(maid.getUUID(), true);
            maid.swing(InteractionHand.MAIN_HAND);
            return CookResult.PROGRESS;
        }

        // 3. 研磨完成（已放料且 input 空），取下成品：优先主动读 output 槽，产物被磨盘自动丢出时兜底捡起
        if (FED.getOrDefault(maid.getUUID(), false) && millstone.getInput().isEmpty()) {
            if (!millstone.isOutputEmpty()) {
                IItemHandler outputs = millstone.getOutputs();
                for (int i = 0; i < outputs.getSlots(); i++) {
                    ItemStack s = outputs.getStackInSlot(i);
                    if (!s.isEmpty()) {
                        CookItemUtil.insertToBackpack(maid, s.copy());
                    }
                }
            }
            collectDropped(level, millstone, maid);
            millstone.resetWhenTakeout();
            millstone.unbindEntity();
            BOUND.remove(maid.getUUID());
            FED.remove(maid.getUUID());
            leaveMillstone(level, maid, millstone.getBlockPos());
            return CookResult.DONE;
        }

        return CookResult.PROGRESS; // 还在研磨
    }

    /** 捡起磨盘周围掉落的产物（自动丢出可能被碰撞箱弹到 facing 旁任意位置），直接塞进女仆背包，绕过拾取 AI。返回捡到的数量。 */
    private static int collectDropped(ServerLevel level, MillstoneBlockEntity millstone, EntityMaid maid) {
        int count = 0;
        List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, new AABB(millstone.getBlockPos()).inflate(3.0), e -> !e.isRemoved());
        for (ItemEntity item : items) {
            ItemStack stack = item.getItem().copy();
            item.discard();
            CookItemUtil.insertToBackpack(maid, stack);
            count += stack.getCount();
        }
        return count;
    }

    /** 任务结束（正常或异常）时解绑：把还在磨盘上绕圈的女仆放下来，移到磨盘外。 */
    @Override
    public void release(EntityMaid maid) {
        MillstoneBlockEntity millstone = BOUND.remove(maid.getUUID());
        FED.remove(maid.getUUID());
        if (millstone == null || millstone.isRemoved()) {
            return;
        }
        millstone.unbindEntity();
        if (maid.level() instanceof ServerLevel level) {
            leaveMillstone(level, maid, millstone.getBlockPos());
        }
    }

    /**
     * 解绑后把女仆移到磨盘 3×3 范围外，避免她离开时踩回磨盘触发 {@code MillstoneBlock.stepOn}
     * 被重新绑定、又被拽回去绕圈。
     */
    private static void leaveMillstone(ServerLevel level, EntityMaid maid, BlockPos center) {
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos target = center.relative(dir, 2);
            if (level.getBlockState(target).isAir()
                    && level.getBlockState(target.above()).isAir()
                    && !level.getBlockState(target.below()).isAir()) {
                maid.moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, maid.getYRot(), maid.getXRot());
                maid.getNavigation().stop();
                maid.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                maid.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
                maid.getBrain().eraseMemory(MemoryModuleType.PATH);
                return;
            }
        }
    }

    /** 石磨是 3×3 多方块，BlockEntity 只在 CENTER。给任意 part 坐标都定位到 CENTER 的 BlockEntity。 */
    @Nullable
    private static MillstoneBlockEntity millstoneAt(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof MillstoneBlock) {
            NinePart part = state.getValue(MillstoneBlock.PART);
            BlockPos center = pos.subtract(new Vec3i(part.getPosX(), 0, part.getPosY()));
            return level.getBlockEntity(center) instanceof MillstoneBlockEntity m ? m : null;
        }
        return level.getBlockEntity(pos) instanceof MillstoneBlockEntity m ? m : null;
    }

    private static MillstoneRecipe recipe(ServerLevel level, RecipeStep step) {
        var holder = level.getRecipeManager().byKey(step.recipeId()).orElse(null);
        return holder != null && holder.value() instanceof MillstoneRecipe r ? r : null;
    }
}
