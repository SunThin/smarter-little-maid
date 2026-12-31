package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.agent.tool.ITool;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.LLMCallback;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.ObjectParameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.Parameter;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.mojang.serialization.Codec;

/**
 * 让女仆从坐垫上站起来（主动下坐垫）。
 */
public class StandUpTool implements ITool<StandUpTool.Result> {

    public static final String TOOL_ID = "stand_up";

    private static final String TOOL_DESC = """
            Make the maid stand up from the chair / sit pad. Use this when the maid is sitting on a chair and needs to get off.
            """.trim();

    private static final Codec<Result> CODEC = Codec.unit(new Result());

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
        return root;
    }

    @Override
    public Codec<Result> codec() {
        return CODEC;
    }

    @Override
    public LLMCallback onCall(String toolId, Result result, LLMCallback callback) {
        EntityMaid maid = callback.getMaid();
        if (maid.getVehicle() == null) {
            return callback.addToolResult("The maid is not sitting on a chair.", toolId);
        }
        MaidSitControl.standUp(maid);
        return callback.addToolResult("The maid got off the chair and is now standing.", toolId);
    }

    @Override
    public String invocationSummary(Result result) {
        return "stand up";
    }

    public record Result() {
    }
}
