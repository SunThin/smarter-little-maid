package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.agent.tool.ITool;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.LLMCallback;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.ObjectParameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.Parameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.StringParameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.LLMClient;
import com.github.tartaricacid.touhoulittlemaid.api.task.IMaidTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;

import java.util.concurrent.CompletableFuture;

/**
 * 攻击指定目标：自己扫描找目标，自己寻路 + 近战（不依赖前置 TaskAttack 的敌对过滤和传感器范围）。
 */
public class AttackTargetTool implements ITool<AttackTargetTool.Result> {

    public static final String TOOL_ID = "attack_target";

    private static final String TOOL_DESC = """
            Attack a specific mob or creature. Use this when the master tells the maid to attack something.
            target: the English name or mob type of the target, e.g. "zombie", "creeper", "villager", "sheep".
            Note: the maid cannot attack players or other maids (maids and players cannot hurt each other).
            The maid finds the nearest matching mob, attacks it, then switches back.
            """.trim();

    private static final String PARAM_ID = "target";
    private static final Codec<Result> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(Codec.STRING.fieldOf(PARAM_ID).forGetter(Result::target))
                    .apply(instance, Result::new));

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
        StringParameter target = StringParameter.create();
        target.setDescription("English name or mob type of the target");
        root.addProperties(PARAM_ID, target);
        return root;
    }

    @Override
    public Codec<Result> codec() {
        return CODEC;
    }

    @Override
    public LLMCallback onCall(String toolId, Result result, LLMCallback callback) {
        EntityMaid maid = callback.getMaid();
        LivingEntity target = MaidToolHelper.findNearestEntity(maid, result.target(), MaidToolHelper.FIND_RADIUS);
        if (target == null) {
            return callback.addToolResult("No matching entity found near the maid: " + result.target(), toolId);
        }
        if (target instanceof Player || target instanceof EntityMaid) {
            return callback.addToolResult("Cannot attack players or other maids (maids and players cannot hurt each other)", toolId);
        }
        maid.setTarget(target);
        return callback.addToolResult("Attacking " + target.getName().getString(), toolId);
    }

    @Override
    public CompletableFuture<LLMCallback> onCallAsync(String toolId, Result result, LLMCallback callback, LLMClient client) {
        EntityMaid maid = callback.getMaid();
        LivingEntity target = MaidToolHelper.findNearestEntity(maid, result.target(), MaidToolHelper.FIND_RADIUS);
        if (target == null) {
            return CompletableFuture.completedFuture(
                    callback.addToolResult("No matching entity found near the maid: " + result.target(), toolId));
        }
        if (target instanceof Player || target instanceof EntityMaid) {
            return CompletableFuture.completedFuture(
                    callback.addToolResult("Cannot attack players or other maids (maids and players cannot hurt each other)", toolId));
        }
        if (!hasWeapon(maid)) {
            return CompletableFuture.completedFuture(
                    callback.addToolResult("No weapon available to attack with", toolId));
        }
        IMaidTask originalTask = maid.getTask();
        // 切到攻击命令任务（禁用慌乱逃跑 + 随机走动），避免原任务 AI 干扰我们的攻击寻路
        maid.setTask(AttackCommandTask.INSTANCE);

        CompletableFuture<LLMCallback> future = new CompletableFuture<>();
        AttackTargetTasks.add(maid, originalTask, target, callback, toolId, future);
        return future;
    }

    /** 女仆背包/手里有没有武器（复用主动切换工具的工具判定）。 */
    private static boolean hasWeapon(EntityMaid maid) {
        IItemHandler inv = maid.getAvailableInv(true);
        for (int slot = 0; slot < inv.getSlots(); slot++) {
            ItemStack stack = inv.getStackInSlot(slot);
            if (!stack.isEmpty() && AutoSwitchTool.isTool(stack.getItem())) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String invocationSummary(Result result) {
        return "attack " + result.target();
    }

    public record Result(String target) {
    }
}
