package sunthin.smarter_little_maid.ai.cook;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.StackedContents;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 合成台能力：把原版「合成」（crafting_shaped / crafting_shapeless）配方纳入配方树。
 * 女仆走到工作台旁，先快照匹配（全部原料都满足才扣料，避免缺料时白扣），再用 {@code assemble()} 合成成品，并返还容器。
 * Forge 1.20.1 没有 CraftingInput，这里用自建的 CraftingContainer 承载输入格。
 */
public final class CraftingCapability implements ICookCapability {

    private static final ResourceLocation ID =
            new ResourceLocation("minecraft", "crafting");

    @Override
    public ResourceLocation getId() {
        return ID;
    }

    @Override
    public ItemStack getIcon() {
        return new ItemStack(Blocks.CRAFTING_TABLE);
    }

    @Override
    public List<RecipeType<?>> getRecipeTypes() {
        return List.of(RecipeType.CRAFTING);
    }

    @Override
    public int getTickInterval() {
        return 1;
    }

    @Override
    public boolean consumesWaterBucket() {
        return true; // 合成面团等会消耗水桶（返还空桶）
    }

    @Override
    public ItemStack getResult(ServerLevel level, RecipeStep step) {
        CraftingRecipe recipe = recipe(level, step);
        if (recipe == null) {
            return ItemStack.EMPTY;
        }
        ItemStack result = recipe.getResultItem(level.registryAccess());
        return result == null ? ItemStack.EMPTY : result.copy();
    }

    @Override
    public List<Ingredient> getRequiredIngredients(ServerLevel level, RecipeStep step) {
        CraftingRecipe recipe = recipe(level, step);
        if (recipe == null) {
            return List.of();
        }
        List<Ingredient> out = new ArrayList<>();
        for (Ingredient ing : recipe.getIngredients()) {
            if (!ing.isEmpty()) {
                out.add(ing);
            }
        }
        return out;
    }

    @Override
    public boolean isValidWorkBlock(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).is(Blocks.CRAFTING_TABLE);
    }

    @Override
    public CookResult cookTick(ServerLevel level, EntityMaid maid, BlockPos pos, RecipeStep step) {
        CraftingRecipe recipe = recipe(level, step);
        if (recipe == null) {
            return CookResult.INTERRUPTED;
        }
        IItemHandler maidInv = CookItemUtil.carried(maid);

        // 快照匹配 + 全部满足才扣料；失败返回 null，不扣任何东西
        GridContainer input = buildInput(maidInv, recipe);
        if (input == null) {
            return CookResult.INTERRUPTED;
        }

        // 容器返还（如奶桶 → 空桶）。1.20.1 没有数据组件，走 Item#getCraftingRemainingItem
        List<ItemStack> remaining = new ArrayList<>();
        for (int i = 0; i < input.getContainerSize(); i++) {
            ItemStack s = input.getItem(i);
            if (!s.isEmpty() && s.getItem().hasCraftingRemainingItem()) {
                Item remainderItem = s.getItem().getCraftingRemainingItem();
                if (remainderItem != null) {
                    remaining.add(new ItemStack(remainderItem));
                }
            }
        }

        ItemStack result = recipe.assemble(input, level.registryAccess());
        if (result.isEmpty()) {
            return CookResult.INTERRUPTED;
        }
        giveToMaid(maid, result);
        for (ItemStack rem : remaining) {
            giveToMaid(maid, rem);
        }
        maid.swing(InteractionHand.MAIN_HAND);
        return CookResult.DONE;
    }

    /** 塞进女仆背包，塞不下的掉在地上（女仆会捡）。 */
    private static void giveToMaid(EntityMaid maid, ItemStack stack) {
        ItemStack leftover = CookItemUtil.insertToBackpack(maid, stack);
        if (!leftover.isEmpty()) {
            ItemEntity drop = maid.spawnAtLocation(leftover);
            if (drop != null) {
                drop.setPickUpDelay(0);
            }
        }
    }

    /** 从 handler 匹配并扣取配方原料，构建可直接 assemble 的 CraftingContainer；任一原料不满足则返回 null 且不扣任何料。 */
    @Nullable
    private static GridContainer buildInput(IItemHandler handler, CraftingRecipe recipe) {
        List<Ingredient> ingredients = recipe.getIngredients();

        int width;
        int height;
        if (recipe instanceof ShapedRecipe shaped) {
            width = shaped.getWidth();
            height = shaped.getHeight();
        } else {
            int size = 0;
            for (Ingredient ing : ingredients) {
                if (!ing.isEmpty()) {
                    size++;
                }
            }
            width = Math.max(1, Math.min(3, size)); // 1.20.1 编译用 Java 17，没有 Math.clamp
            height = Math.max(1, (size + width - 1) / width);
        }

        // 快照每个槽位的可用量
        int slots = handler.getSlots();
        ItemStack[] slotStacks = new ItemStack[slots];
        int[] available = new int[slots];
        for (int i = 0; i < slots; i++) {
            ItemStack s = handler.getStackInSlot(i);
            slotStacks[i] = s;
            available[i] = s.isEmpty() ? 0 : s.getCount();
        }

        // 为每个 ingredient 分配一个槽位（CraftingRecipe 每个槽位只扣 1 个）
        int[] slotForIngredient = new int[ingredients.size()];
        Arrays.fill(slotForIngredient, -1);
        for (int idx = 0; idx < ingredients.size(); idx++) {
            Ingredient ing = ingredients.get(idx);
            if (ing.isEmpty()) {
                continue;
            }
            for (int i = 0; i < slots; i++) {
                if (available[i] <= 0 || !ing.test(slotStacks[i])) {
                    continue;
                }
                slotForIngredient[idx] = i;
                available[i]--;
                break;
            }
            if (slotForIngredient[idx] == -1) {
                return null; // 这个原料不满足，整体放弃（未扣任何料）
            }
        }

        // 全部满足，才真正扣取并填入输入
        List<ItemStack> items = new ArrayList<>(width * height);
        for (int i = 0; i < width * height; i++) {
            items.add(ItemStack.EMPTY);
        }
        for (int idx = 0; idx < ingredients.size(); idx++) {
            if (slotForIngredient[idx] < 0) {
                continue;
            }
            ItemStack extracted = handler.extractItem(slotForIngredient[idx], 1, false);
            if (extracted.isEmpty()) {
                return null;
            }
            if (idx < items.size()) {
                items.set(idx, extracted);
            }
        }
        return new GridContainer(width, height, items);
    }

    private static CraftingRecipe recipe(ServerLevel level, RecipeStep step) {
        var holder = level.getRecipeManager().byKey(step.recipeId()).orElse(null);
        return holder instanceof CraftingRecipe r ? r : null;
    }

    /** 1.20.1 轻量 CraftingContainer：只承载 3×3 输入格，供 recipe.assemble 读取。 */
    private static final class GridContainer implements CraftingContainer {
        private final int width;
        private final int height;
        private final List<ItemStack> items;

        GridContainer(int width, int height, List<ItemStack> items) {
            this.width = width;
            this.height = height;
            this.items = items;
        }

        @Override
        public int getWidth() {
            return width;
        }

        @Override
        public int getHeight() {
            return height;
        }

        @Override
        public List<ItemStack> getItems() {
            return items;
        }

        @Override
        public int getContainerSize() {
            return items.size();
        }

        @Override
        public boolean isEmpty() {
            for (ItemStack stack : items) {
                if (!stack.isEmpty()) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public ItemStack getItem(int slot) {
            return slot >= 0 && slot < items.size() ? items.get(slot) : ItemStack.EMPTY;
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            return ItemStack.EMPTY;
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            return ItemStack.EMPTY;
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            if (slot >= 0 && slot < items.size()) {
                items.set(slot, stack);
            }
        }

        @Override
        public void setChanged() {
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }

        @Override
        public void clearContent() {
            items.replaceAll(s -> ItemStack.EMPTY);
        }

        @Override
        public void fillStackedContents(StackedContents contents) {
            for (ItemStack stack : items) {
                contents.accountSimpleStack(stack);
            }
        }
    }
}
