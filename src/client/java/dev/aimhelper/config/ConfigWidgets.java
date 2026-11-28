package dev.aimhelper.config;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.time.Duration;

/** 两个设置界面共用的小工具：悬停提示 + 开关文案 */
final class ConfigWidgets {

    private ConfigWidgets() {
    }

    static <T extends AbstractWidget> T tip(T widget, String text) {
        widget.setTooltip(Tooltip.create(Component.literal(text)));
        widget.setTooltipDelay(Duration.ofMillis(200));
        return widget;
    }

    static Component toggleText(String label, boolean on) {
        return Component.literal(label + "：" + (on ? "§a开" : "§c关"));
    }
}
