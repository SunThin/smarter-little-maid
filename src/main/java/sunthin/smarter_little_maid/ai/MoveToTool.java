package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.agent.tool.ITool;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.LLMCallback;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.IntegerParameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.ObjectParameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.Parameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.StringParameter;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.entity.LivingEntity;

import java.util.Optional;

/**
 * 寻路到指定位置：给了 x/y/z 坐标就走到坐标；否则 target 为 "owner" 走到主人，
 * 或走到附近名字/类型匹配的最近实体。
 */
public class MoveToTool implements ITool<MoveToTool.Result> {

    public static final String TOOL_ID = "move_to";

    private static final String TOOL_DESC = """
            Move the maid to a specific place.
            Use x/y/z to walk to exact coordinates, OR target to walk to an entity:
            target: "owner" to walk to the master, or the English name/mob type of an entity to walk to (e.g. a player's name).
            """.trim();

    private static final String PARAM_ID = "target";
    private static final Codec<Result> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                            Codec.STRING.optionalFieldOf(PARAM_ID).forGetter(r -> Optional.ofNullable(r.target())),
                            Codec.INT.optionalFieldOf("x").forGetter(r -> Optional.ofNullable(r.x())),
                            Codec.INT.optionalFieldOf("y").forGetter(r -> Optional.ofNullable(r.y())),
                            Codec.INT.optionalFieldOf("z").forGetter(r -> Optional.ofNullable(r.z()))
                    )
                    .apply(instance, (target, x, y, z) ->
                            new Result(target.orElse(null), x.orElse(null), y.orElse(null), z.orElse(null))));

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
        target.setDescription("\"owner\" to walk to the master, or an English entity name/mob type. Leave empty when using x/y/z.");
        root.addProperties(PARAM_ID, target, false);

        IntegerParameter x = IntegerParameter.create();
        x.setDescription("X coordinate (optional)");
        root.addProperties("x", x, false);
        IntegerParameter y = IntegerParameter.create();
        y.setDescription("Y coordinate (optional)");
        root.addProperties("y", y, false);
        IntegerParameter z = IntegerParameter.create();
        z.setDescription("Z coordinate (optional)");
        root.addProperties("z", z, false);
        return root;
    }

    @Override
    public Codec<Result> codec() {
        return CODEC;
    }

    @Override
    public LLMCallback onCall(String toolId, Result result, LLMCallback callback) {
        EntityMaid maid = callback.getMaid();
        // 优先使用坐标
        if (result.x() != null && result.y() != null && result.z() != null) {
            maid.getNavigation().moveTo(result.x(), result.y(), result.z(), MaidToolHelper.MOVE_SPEED);
            return callback.addToolResult("Moving to " + result.x() + " " + result.y() + " " + result.z(), toolId);
        }
        LivingEntity destination;
        if (MaidToolHelper.isOwnerKeyword(result.target())) {
            destination = maid.getOwner();
            if (destination == null) {
                return callback.addToolResult("Owner is not available", toolId);
            }
        } else {
            destination = MaidToolHelper.findNearestEntity(maid, result.target(), MaidToolHelper.FIND_RADIUS);
            if (destination == null) {
                return callback.addToolResult("No matching destination found: " + result.target(), toolId);
            }
        }
        maid.getNavigation().moveTo(destination.getX(), destination.getY(), destination.getZ(), MaidToolHelper.MOVE_SPEED);
        return callback.addToolResult("Moving to " + destination.getName().getString(), toolId);
    }

    @Override
    public String invocationSummary(Result result) {
        if (result.x() != null && result.y() != null && result.z() != null) {
            return "move to " + result.x() + " " + result.y() + " " + result.z();
        }
        return "move to " + result.target();
    }

    public record Result(String target, Integer x, Integer y, Integer z) {
    }
}
