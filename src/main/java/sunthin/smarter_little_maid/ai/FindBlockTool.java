package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.agent.tool.ITool;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.LLMCallback;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.ObjectParameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.Parameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.StringParameter;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 寻找方块：在女仆附近按名称/类型找方块（如箱子、木桶、熔炉等），返回最近的若干坐标。
 * 结果里的 x/y/z 可直接交给 move_to 移动过去。
 */
public class FindBlockTool implements ITool<FindBlockTool.Result> {

    public static final String TOOL_ID = "find_block";
    private static final int FIND_RADIUS = 32;
    private static final int MAX_RESULTS = 5;

    private static final String TOOL_DESC = """
            Find blocks near the maid.
            block: the English block id or name, e.g. "chest", "barrel", "furnace", "crafting_table".
            Returns the nearest matching blocks with their x/y/z coordinates.
            """.trim();

    private static final Codec<Result> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(Codec.STRING.fieldOf("block").forGetter(Result::block))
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
        StringParameter block = StringParameter.create();
        block.setDescription("English block id or name, e.g. \"chest\", \"barrel\", \"furnace\"");
        root.addProperties("block", block);
        return root;
    }

    @Override
    public Codec<Result> codec() {
        return CODEC;
    }

    @Override
    public LLMCallback onCall(String toolId, Result result, LLMCallback callback) {
        EntityMaid maid = callback.getMaid();
        List<BlockPos> found = findBlocks(maid, result.block(), FIND_RADIUS, MAX_RESULTS);
        if (found.isEmpty()) {
            return callback.addToolResult("No matching block found nearby: " + result.block(), toolId);
        }
        StringBuilder sb = new StringBuilder("Found: ");
        for (int i = 0; i < found.size(); i++) {
            BlockPos pos = found.get(i);
            BlockState state = maid.level().getBlockState(pos);
            double dist = Math.sqrt(maid.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(state.getBlock().getName().getString())
                    .append(" (").append(BuiltInRegistries.BLOCK.getKey(state.getBlock())).append(')')
                    .append(" at x=").append(pos.getX()).append(" y=").append(pos.getY()).append(" z=").append(pos.getZ())
                    .append(" (").append(String.format(Locale.ROOT, "%.1f", dist)).append(" blocks)");
        }
        return callback.addToolResult(sb.toString(), toolId);
    }

    @Override
    public String invocationSummary(Result result) {
        return "find block " + result.block();
    }

    private static List<BlockPos> findBlocks(EntityMaid maid, String block, int radius, int max) {
        String lower = block == null ? "" : block.toLowerCase(Locale.ROOT);
        BlockPos center = maid.blockPosition();
        List<BlockPos> found = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    BlockPos pos = center.offset(dx, dy, dz);
                    BlockState state = maid.level().getBlockState(pos);
                    if (state.isAir() || !matchesBlock(state, lower)) {
                        continue;
                    }
                    found.add(pos);
                }
            }
        }
        found.sort(Comparator.comparingDouble(p -> maid.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)));
        return found.subList(0, Math.min(max, found.size()));
    }

    private static boolean matchesBlock(BlockState state, String lower) {
        if (lower.isEmpty()) {
            return false;
        }
        String registryName = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().toLowerCase(Locale.ROOT);
        String displayName = state.getBlock().getName().getString().toLowerCase(Locale.ROOT);
        return registryName.contains(lower) || displayName.contains(lower);
    }

    public record Result(String block) {
    }
}
