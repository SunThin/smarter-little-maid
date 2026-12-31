package sunthin.smarter_little_maid.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import sunthin.smarter_little_maid.config.AiConfigManager;

import java.util.function.Supplier;

/**
 * 服务端 → 客户端：把一行运行日志发给女仆的主人，由客户端写进自己本地的 AI 配置文件夹。
 */
public final class RunLogPayload {

    public final String configName;
    public final String line;

    public RunLogPayload(String configName, String line) {
        this.configName = configName;
        this.line = line;
    }

    public static void encode(RunLogPayload p, FriendlyByteBuf buf) {
        buf.writeUtf(p.configName);
        buf.writeUtf(p.line);
    }

    public static RunLogPayload decode(FriendlyByteBuf buf) {
        return new RunLogPayload(buf.readUtf(), buf.readUtf());
    }

    public static void handle(RunLogPayload p, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> AiConfigManager.appendLog(p.configName, p.line));
        context.setPacketHandled(true);
    }
}
