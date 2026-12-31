package sunthin.smarter_little_maid.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.item.KitchenBookItem;

import java.util.List;

/**
 * 拿着厨房簿时，把绑定的区域渲染成边框：绿色 = 烹饪方块，红色 = 存储方块，蓝色 = 坐垫。
 * 选中第一个角后，鼠标指向方块时动态预览「第一个角 → 指向方块」的区域。
 */
@Mod.EventBusSubscriber(modid = Smarter_little_maid.MODID, value = Dist.CLIENT)
public final class KitchenBookHighlight {

    private KitchenBookHighlight() {
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof KitchenBookItem)) {
            return;
        }
        ResourceKey<Level> dim = mc.level.dimension();
        List<BlockPos[]> work = KitchenBookItem.readRegions(held, KitchenBookItem.TAG_WORK, dim);
        List<BlockPos[]> store = KitchenBookItem.readRegions(held, KitchenBookItem.TAG_STORE, dim);
        BlockPos sit = KitchenBookItem.readSitPos(held, dim);
        BlockPos table = KitchenBookItem.readTablePos(held, dim);
        String mode = KitchenBookItem.readMode(held);

        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffer.getBuffer(RenderType.lines());

        for (BlockPos[] region : work) {
            drawOutline(poseStack, lines, region, cam, 0.0f, 1.0f, 0.0f);
        }
        for (BlockPos[] region : store) {
            drawOutline(poseStack, lines, region, cam, 1.0f, 0.0f, 0.0f);
        }
        if (sit != null) {
            LevelRenderer.renderVoxelShape(poseStack, lines, Shapes.block(),
                    sit.getX() - cam.x, sit.getY() - cam.y, sit.getZ() - cam.z,
                    0.0f, 0.0f, 1.0f, 1.0f, false);
        }
        if (table != null) {
            LevelRenderer.renderVoxelShape(poseStack, lines, Shapes.block(),
                    table.getX() - cam.x, table.getY() - cam.y, table.getZ() - cam.z,
                    0.0f, 0.0f, 1.0f, 1.0f, false);
        }

        // 动态预览：当前类型有未完成的区域（只选了第一个角）时，画第一个角到鼠标指向方块的区域
        if (!KitchenBookItem.MODE_SIT.equals(mode)) {
            String key = KitchenBookItem.MODE_STORE.equals(mode)
                    ? KitchenBookItem.TAG_STORE : KitchenBookItem.TAG_WORK;
            for (BlockPos[] cur : KitchenBookItem.readRegions(held, key, dim)) {
                if (cur[1] == null) {
                    BlockPos hovered = hoveredBlock(mc);
                    if (hovered != null && !hovered.equals(cur[0])) {
                        float r = KitchenBookItem.MODE_STORE.equals(mode) ? 1.0f : 0.0f;
                        float g = KitchenBookItem.MODE_STORE.equals(mode) ? 0.0f : 1.0f;
                        drawOutline(poseStack, lines, new BlockPos[]{cur[0], hovered}, cam, r, g, 0.0f);
                    }
                }
            }
        }
        buffer.endBatch(RenderType.lines());
    }

    private static void drawOutline(PoseStack poseStack, VertexConsumer lines, BlockPos[] region,
                                    Vec3 cam, float r, float g, float b) {
        if (region == null || region[1] == null) {
            return;
        }
        BlockPos c1 = region[0];
        BlockPos c2 = region[1];
        double minX = Math.min(c1.getX(), c2.getX());
        double minY = Math.min(c1.getY(), c2.getY());
        double minZ = Math.min(c1.getZ(), c2.getZ());
        double sizeX = Math.max(c1.getX(), c2.getX()) + 1 - minX;
        double sizeY = Math.max(c1.getY(), c2.getY()) + 1 - minY;
        double sizeZ = Math.max(c1.getZ(), c2.getZ()) + 1 - minZ;
        // AABB 用相对坐标（0..尺寸），渲染时再偏移到 minX - cam.x
        LevelRenderer.renderVoxelShape(poseStack, lines, Shapes.create(new AABB(0, 0, 0, sizeX, sizeY, sizeZ)),
                minX - cam.x, minY - cam.y, minZ - cam.z, r, g, b, 1.0f, false);
    }

    private static BlockPos hoveredBlock(Minecraft mc) {
        // 1.20.1 没有 blockInteractionRange()，用 Forge 的方块交互距离属性（默认 4.5）
        HitResult hit = mc.player.pick(mc.player.getAttributeValue(ForgeMod.BLOCK_REACH.get()), 0.0f, false);
        if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
            return ((BlockHitResult) hit).getBlockPos();
        }
        return null;
    }
}
