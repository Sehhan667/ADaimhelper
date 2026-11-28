package dev.aimhelper;

import com.mojang.blaze3d.platform.InputConstants;
import dev.aimhelper.aim.AimEngine;
import dev.aimhelper.aim.AimHelperLog;
import dev.aimhelper.config.AimConfig;
import dev.aimhelper.config.AimConfigScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public class AimHelperClient implements ClientModInitializer {

    /** 26.3 里按键 API 换过名字：KeyBindingHelper → KeyMappingHelper，模块也在 fabric-key-mapping-api-v1 */
    public static KeyMapping toggleKey;
    /** 打开设置界面。没装 ModMenu 的人靠这个键，手机上一句话就能映射成屏幕按钮 */
    public static KeyMapping configKey;

    @Override
    public void onInitializeClient() {
        AimConfig config = AimConfig.load(AimHelperLog.LOGGER);
        AimEngine.setConfig(config);

        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.aimhelper.toggle",
                InputConstants.KEY_K,
                KeyMapping.Category.MISC));

        configKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.aimhelper.config",
                InputConstants.KEY_J,
                KeyMapping.Category.MISC));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            // 按键处理要放在引擎之前：引擎在关闭状态下会提前返回，但按键必须还能收到
            while (toggleKey.consumeClick()) {
                toggle(client);
            }
            while (configKey.consumeClick()) {
                client.setScreenAndShow(new AimConfigScreen(client.gui.screen()));
            }
            AimEngine.onClientTick(client);
        });

        AimHelperLog.LOGGER.info("[aimhelper] 已加载，enabled={} trigger={}", config.enabled, config.trigger);
    }

    private static void toggle(Minecraft client) {
        AimConfig cfg = AimEngine.config();
        if (cfg == null) {
            return;
        }
        cfg.enabled = !cfg.enabled;
        cfg.save(AimHelperLog.LOGGER);
        if (client.player != null) {
            client.player.sendSystemMessage(Component.literal(
                    cfg.enabled ? "§a[AimHelper] 辅助瞄准：开" : "§c[AimHelper] 辅助瞄准：关"));
        }
        AimHelperLog.LOGGER.info("[aimhelper] 手动切换 enabled={}", cfg.enabled);
    }
}
