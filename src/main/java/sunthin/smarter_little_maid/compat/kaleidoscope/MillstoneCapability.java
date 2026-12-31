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
import net.minecraftforge.items.IItemHandler;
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
 * 鐭崇（锛氱（闈?纾ㄦ煋鏂欑瓑銆傜煶纾ㄦ槸 3脳3 澶氭柟鍧楋紝蹇呴』鏈変竴涓敓鐗╃粫鐫€瀹冦€屾帹纾ㄣ€嶆墠浼氱爺纾ㄣ€?
 * 杩欓噷璁╁コ浠嗗厖褰撴帹纾ㄧ殑鐢熺墿锛氳蛋鍒扮（鐩樻梺 鈫?缁戝埌纾ㄧ洏涓婄粫鍦?鈫?鏀炬枡 鈫?绛夋垚鍝佷骇鍑?鈫?鍙栦笅鎴愬搧骞惰В缁戙€?
 */
public final class MillstoneCapability implements ICookCapability {

    private static final ResourceLocation ID =
            new ResourceLocation("kaleidoscope_cookery", "millstone");

    /** 濂充粏 UUID 鈫?褰撳墠缁戝畾鐫€鐨勭（鐩橈紙浠诲姟姝ｅ父/寮傚父缁撴潫鏃舵嵁姝よВ缁戯級銆?*/
    private static final Map<UUID, MillstoneBlockEntity> BOUND = new ConcurrentHashMap<>();
    /** 濂充粏 UUID 鈫?鏄惁宸叉斁鏂欙紙鏀炬枡鍚庛€佺爺纾ㄥ畬鎴愬墠涓?true锛岀敤浜庡垽鏂€岃鍙栨垚鍝?浜х墿琚嚜鍔ㄤ涪鍑恒€嶏級銆?*/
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
        // 姣?tick 鏌ヤ竴娆★紝鎶㈠湪纾ㄧ洏銆屾瘡 3 绉掕嚜鍔ㄤ涪鍑烘垚鍝併€嶄箣鍓嶆妸 output 妲界殑鎴愬搧鍙栬蛋
        return 1;
    }

    @Override
    public ItemStack getResult(ServerLevel level, RecipeStep step) {
        MillstoneRecipe r = recipe(level, step);
        return r == null ? ItemStack.EMPTY : r.results().get(0).stack();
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

        // 1. 缁戝埌纾ㄧ洏涓婃帹纾紙纾ㄧ洏浼氬己鍒跺コ浠嗙粫鍦堬紝鐩村埌瑙ｇ粦锛?
        if (!millstone.isBoundTo(maid)) {
            millstone.bindEntity(maid);
            BOUND.put(maid.getUUID(), millstone);
            return CookResult.PROGRESS;
        }

        // 2. 纾ㄧ洏閲屽凡鏈夋枡锛堝惈纾ㄧ洏鑷姩鎶曟枡锛屽畠涔熶細寰€ input 閲屾斁鏂欙級鈫?鏍囪銆屾斁鏂欒繃銆嶏紝閬垮厤鍚庨潰璇垽缂烘枡
        if (!millstone.getInput().isEmpty()) {
            FED.put(maid.getUUID(), true);
        }

        // 3. 鏀炬枡锛堣繕娌℃斁鏂欒繃涓?output 绌猴紱姣忔涓€涓紝淇濊瘉銆屼竴閿呬骇閲忋€嶅浐瀹氾紝鍜岄厤鏂规爲鐨?perCraft 瀵归綈锛?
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

        // 3. 鐮旂（瀹屾垚锛堝凡鏀炬枡涓?input 绌猴級锛屽彇涓嬫垚鍝侊細浼樺厛涓诲姩璇?output 妲斤紝浜х墿琚（鐩樿嚜鍔ㄤ涪鍑烘椂鍏滃簳鎹¤捣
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

        return CookResult.PROGRESS; // 杩樺湪鐮旂（
    }

    /** 鎹¤捣纾ㄧ洏鍛ㄥ洿鎺夎惤鐨勪骇鐗╋紙鑷姩涓㈠嚭鍙兘琚鎾炵寮瑰埌 facing 鏃佷换鎰忎綅缃級锛岀洿鎺ュ杩涘コ浠嗚儗鍖咃紝缁曡繃鎷惧彇 AI銆傝繑鍥炴崱鍒扮殑鏁伴噺銆?*/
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

    /** 浠诲姟缁撴潫锛堟甯告垨寮傚父锛夋椂瑙ｇ粦锛氭妸杩樺湪纾ㄧ洏涓婄粫鍦堢殑濂充粏鏀句笅鏉ワ紝绉诲埌纾ㄧ洏澶栥€?*/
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
     * 瑙ｇ粦鍚庢妸濂充粏绉诲埌纾ㄧ洏 3脳3 鑼冨洿澶栵紝閬垮厤濂圭寮€鏃惰俯鍥炵（鐩樿Е鍙?{@code MillstoneBlock.stepOn}
     * 琚噸鏂扮粦瀹氥€佸張琚嫿鍥炲幓缁曞湀銆?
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

    /** 鐭崇（鏄?3脳3 澶氭柟鍧楋紝BlockEntity 鍙湪 CENTER銆傜粰浠绘剰 part 鍧愭爣閮藉畾浣嶅埌 CENTER 鐨?BlockEntity銆?*/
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
        return holder != null && holder instanceof MillstoneRecipe r ? r : null;
    }
}
