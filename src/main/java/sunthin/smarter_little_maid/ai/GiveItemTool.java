package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.agent.tool.ITool;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.LLMCallback;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.IntegerParameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.ObjectParameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.Parameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.StringParameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.LLMClient;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.IItemHandler;

import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * 给物品：从女仆背包里取指定物品，走向接收者（主人 / 其他女仆 / 玩家）并把物品丢出来。
 */
public class GiveItemTool implements ITool<GiveItemTool.Result> {

    public static final String TOOL_ID = "give_item";

    private static final String TOOL_DESC = """
            Give an item from the maid's inventory to the master, another maid, or a player.
            item: the English item id, e.g. "iron_ingot", "diamond", "bread".
            count: how many to give.
            target: (optional) who to give to — "owner" (the master), or a player/maid name. Leave empty for the master.
            """.trim();

    private static final Codec<Result> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                            Codec.STRING.fieldOf("item").forGetter(Result::item),
                            Codec.INT.fieldOf("count").forGetter(Result::count),
                            Codec.STRING.optionalFieldOf("target").forGetter(r -> Optional.ofNullable(r.target()))
                    )
                    .apply(instance, (item, count, target) -> new Result(item, count, target.orElse(null))));

    @Override
    public String id() {
        return TOOL_ID;
    }

    @Override
    public String summary(EntityMaid maid) {
        return TOOL_DESC;
    }

    @Override
    public Parameter parameters(ObjectParameter root, EntityMaid maid) {
        StringParameter item = StringParameter.create();
        item.setDescription("English item id");
        root.addProperties("item", item);

        IntegerParameter count = IntegerParameter.create();
        count.setDescription("How many to give");
        root.addProperties("count", count);

        StringParameter target = StringParameter.create();
        target.setDescription("\"owner\" to give to the master, or a player/maid name. Leave empty for the master.");
        root.addProperties("target", target, false);
        return root;
    }

    @Override
    public Codec<Result> codec() {
        return CODEC;
    }

    @Override
    public LLMCallback onCall(String toolId, Result result, LLMCallback callback) {
        EntityMaid maid = callback.getMaid();
        LivingEntity recipient = resolveRecipient(maid, result.target());
        if (recipient == null) {
            return callback.addToolResult("Recipient not available: " + result.target(), toolId);
        }
        ItemStack extracted = findItem(maid, result.item(), result.count());
        if (extracted.isEmpty()) {
            return callback.addToolResult("Item not found in maid's inventory: " + result.item(), toolId);
        }
        // 同步回退：走向接收者并立即丢出
        maid.getNavigation().moveTo(recipient.getX(), recipient.getY(), recipient.getZ(), MaidToolHelper.MOVE_SPEED);
        dropToward(maid, recipient, extracted);
        return callback.addToolResult("Dropped " + extracted.getCount() + " " + extracted.getDisplayName().getString(), toolId);
    }

    @Override
    public CompletableFuture<LLMCallback> onCallAsync(String toolId, Result result, LLMCallback callback, LLMClient client) {
        EntityMaid maid = callback.getMaid();
        LivingEntity recipient = resolveRecipient(maid, result.target());
        if (recipient == null) {
            return CompletableFuture.completedFuture(callback.addToolResult("Recipient not available: " + result.target(), toolId));
        }
        ItemStack extracted = findItem(maid, result.item(), result.count());
        if (extracted.isEmpty()) {
            return CompletableFuture.completedFuture(callback.addToolResult("Item not found in maid's inventory: " + result.item(), toolId));
        }
        // 走向接收者，靠近后再丢
        maid.getNavigation().moveTo(recipient.getX(), recipient.getY(), recipient.getZ(), MaidToolHelper.MOVE_SPEED);
        CompletableFuture<LLMCallback> future = new CompletableFuture<>();
        GiveItemPendingDrops.add(maid, recipient, extracted, callback, toolId, future);
        return future;
    }

    /** 解析接收者：空或 owner/主人 → 主人；否则按名称找附近的玩家或女仆。 */
    private static LivingEntity resolveRecipient(EntityMaid maid, String target) {
        if (target == null || target.isBlank() || MaidToolHelper.isOwnerKeyword(target)) {
            return maid.getOwner();
        }
        return MaidToolHelper.findNearestPlayerOrMaid(maid, target, MaidToolHelper.FIND_RADIUS);
    }

    private static ItemStack findItem(EntityMaid maid, String item, int count) {
        String itemName = item == null ? "" : item.toLowerCase(Locale.ROOT);
        int target = Math.max(1, count);
        IItemHandler inv = maid.getAvailableInv(true);
        for (int slot = 0; slot < inv.getSlots(); slot++) {
            ItemStack stack = inv.getStackInSlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            String registryName = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().toLowerCase(Locale.ROOT);
            String displayName = stack.getDisplayName().getString().toLowerCase(Locale.ROOT);
            if (!registryName.contains(itemName) && !displayName.contains(itemName)) {
                continue;
            }
            int toGive = Math.min(target, stack.getCount());
            ItemStack extracted = inv.extractItem(slot, toGive, false);
            if (!extracted.isEmpty()) {
                return extracted;
            }
        }
        return ItemStack.EMPTY;
    }

    /** 在女仆位置把物品丢成掉落物，并朝接收者方向抛掷。 */
    public static void dropToward(EntityMaid maid, LivingEntity recipient, ItemStack stack) {
        ItemEntity item = new ItemEntity(maid.level(), maid.getX(), maid.getEyeY() - 0.2, maid.getZ(), stack);
        item.setDefaultPickUpDelay();
        Vec3 dir = new Vec3(recipient.getX() - maid.getX(), recipient.getEyeY() - maid.getEyeY(), recipient.getZ() - maid.getZ());
        if (dir.lengthSqr() > 1.0E-4) {
            dir = dir.normalize().scale(0.4);
            item.setDeltaMovement(dir.x, dir.y + 0.15, dir.z);
        }
        maid.level().addFreshEntity(item);
        MaidNoPickup.mark(maid); // 丢完后 5 秒不拾物，避免和主人抢
    }

    @Override
    public String invocationSummary(Result result) {
        if (result.target() != null && !result.target().isBlank()) {
            return "give " + result.item() + " to " + result.target();
        }
        return "give " + result.item();
    }

    public record Result(String item, int count, String target) {
    }
}
