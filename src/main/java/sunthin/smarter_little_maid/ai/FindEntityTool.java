package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.agent.tool.ITool;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.LLMCallback;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.ObjectParameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.Parameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.StringParameter;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;
import java.util.Locale;

/**
 * 寻找实体：用前置女仆自带的实体感知（NEAREST_LIVING_ENTITIES 脑记忆）搜索附近的活实体。
 */
public class FindEntityTool implements ITool<FindEntityTool.Result> {

    public static final String TOOL_ID = "find_entity";

    private static final String TOOL_DESC = """
            Find living entities near the maid.
            target: the English name or mob type, e.g. "zombie", "skeleton", "creeper", or a player's name.
            Returns the matching entities and their distance.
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
        target.setDescription("English name or mob type");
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
        List<LivingEntity> found = MaidToolHelper.scanNearbyEntities(maid, result.target(), MaidToolHelper.FIND_RADIUS);
        if (found.isEmpty()) {
            return callback.addToolResult("No matching entity found near the maid: " + result.target(), toolId);
        }
        StringBuilder sb = new StringBuilder("Found: ");
        int max = Math.min(found.size(), 10);
        for (int i = 0; i < max; i++) {
            LivingEntity e = found.get(i);
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(e.getName().getString())
                    .append(" (").append(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType())).append(')')
                    .append(" at ").append(String.format(Locale.ROOT, "%.1f", e.distanceTo(maid))).append(" blocks");
        }
        return callback.addToolResult(sb.toString(), toolId);
    }

    @Override
    public String invocationSummary(Result result) {
        return "find " + result.target();
    }

    public record Result(String target) {
    }
}
