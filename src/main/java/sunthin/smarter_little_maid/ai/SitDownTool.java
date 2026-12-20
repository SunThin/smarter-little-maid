package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.agent.tool.ITool;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.LLMCallback;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.ObjectParameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.Parameter;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.mojang.serialization.Codec;

/**
 * 让女仆重新回坐垫坐下（配合 stand_up 使用）。
 */
public class SitDownTool implements ITool<SitDownTool.Result> {

    public static final String TOOL_ID = "sit_down";

    private static final String TOOL_DESC = """
            Make the maid go back to sit on the chair / sit pad. Use this after the maid has stood up and the master wants it to sit again.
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
        MaidSitControl.sitDown(maid);
        return callback.addToolResult("The maid will go sit on the chair.", toolId);
    }

    @Override
    public String invocationSummary(Result result) {
        return "sit down";
    }

    public record Result() {
    }
}
