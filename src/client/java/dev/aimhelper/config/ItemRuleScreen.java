package dev.aimhelper.config;

import dev.aimhelper.aim.AimEngine;
import dev.aimhelper.aim.AimHelperLog;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * 物品规则页：决定「手里拿着什么时辅助才生效」。
 * 4 列 × 4 行，13 个类别开关。
 * 剑/斧/镐/锹/锄 在 26.3 是数据驱动的，没有独立类，所以走原版物品标签判断。
 */
public class ItemRuleScreen extends Screen {

    private static final int ROW_H = 20;

    private final Screen parent;
    private boolean dirty;

    private int totalW = 320;
    private int step = 22;
    private int top = 30;
    private int rowH = 20;

    public ItemRuleScreen(Screen parent) {
        super(Component.literal("Aim Helper · 物品规则"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        AimConfig cfg = AimEngine.config();
        if (cfg == null) {
            return;
        }

        int gap = 4;
        int colW = Math.max(64, Math.min(130, (this.width - 24 - gap * 3) / 4));
        this.totalW = colW * 4 + gap * 3;
        int x0 = (this.width - totalW) / 2;
        this.step = Math.max(19, Math.min(25, (this.height - 108) / 4));
        this.rowH = Math.min(20, Math.max(14, step - 1));
        int blockH = step * 4 + 8 + rowH + 16;
        this.top = Math.max(22, (this.height - blockH) / 2 + 4);

        int c0 = x0;
        int c1 = x0 + colW + gap;
        int c2 = c1 + colW + gap;
        int c3 = c2 + colW + gap;
        int r1 = top + step;
        int r2 = top + step * 2;
        int r3 = top + step * 3;

        addToggle(c0, top, colW, "空手", "手上什么都不拿时也生效",
                () -> cfg.allowEmptyHand, v -> cfg.allowEmptyHand = v);
        addToggle(c1, top, colW, "剑", "#minecraft:swords，木剑到下界合金剑都算",
                () -> cfg.allowSword, v -> cfg.allowSword = v);
        addToggle(c2, top, colW, "斧", "#minecraft:axes，斧子当武器用也算",
                () -> cfg.allowAxe, v -> cfg.allowAxe = v);
        addToggle(c3, top, colW, "镐", "#minecraft:pickaxes",
                () -> cfg.allowPickaxe, v -> cfg.allowPickaxe = v);

        addToggle(c0, r1, colW, "锹", "#minecraft:shovels",
                () -> cfg.allowShovel, v -> cfg.allowShovel = v);
        addToggle(c1, r1, colW, "锄", "#minecraft:hoes",
                () -> cfg.allowHoe, v -> cfg.allowHoe = v);
        addToggle(c2, r1, colW, "三叉戟", "投掷出去也生效，带提前量",
                () -> cfg.allowTrident, v -> cfg.allowTrident = v);
        addToggle(c3, r1, colW, "长矛", "26.3 新增的 #minecraft:spears",
                () -> cfg.allowSpear, v -> cfg.allowSpear = v);

        addToggle(c0, r2, colW, "弓", "按蓄力算箭速和提前量",
                () -> cfg.allowBow, v -> cfg.allowBow = v);
        addToggle(c1, r2, colW, "弩", "弩箭速度固定，按 3.15 格/tick 提前量",
                () -> cfg.allowCrossbow, v -> cfg.allowCrossbow = v);
        addToggle(c2, r2, colW, "重锤", "mace，下落攻击也算",
                () -> cfg.allowMace, v -> cfg.allowMace = v);
        addToggle(c3, r2, colW, "钓竿", "PvP 里钓竿也能拉扯，按需开",
                () -> cfg.allowFishingRod, v -> cfg.allowFishingRod = v);

        addToggle(c0, r3, colW, "投掷物", "雪球 / 鸡蛋 / 末影珍珠 / 喷溅药水",
                () -> cfg.allowThrowable, v -> cfg.allowThrowable = v);

        int by = top + step * 4 + 8;
        addRenderableWidget(ConfigWidgets.tip(
                Button.builder(Component.literal("返回"), b -> onClose())
                        .bounds(this.width / 2 - 60, by, 120, rowH).build(),
                "回到主设置页"));
    }

    private void addToggle(int x, int y, int w, String label, String tipText,
                           BooleanSupplier get, Consumer<Boolean> set) {
        Button button = Button.builder(ConfigWidgets.toggleText(label, get.getAsBoolean()), b -> {
            set.accept(!get.getAsBoolean());
            b.setMessage(ConfigWidgets.toggleText(label, get.getAsBoolean()));
            dirty = true;
        }).bounds(x, y, w, rowH).build();
        addRenderableWidget(ConfigWidgets.tip(button, tipText));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        g.centeredText(this.font, this.title, this.width / 2, Math.max(6, top - 26), 0xFFFFFFFF);
        int hintY = top + step * 4 + 8 + rowH + 8;
        if (hintY <= this.height - 10) {
            g.centeredText(this.font, Component.literal("§7这些只在「生效物品：规则」时起作用 · 手里拿别的就不吸"),
                    this.width / 2, hintY, 0xFFFFFFFF);
        }
    }

    @Override
    public void onClose() {
        AimConfig cfg = AimEngine.config();
        if (dirty && cfg != null) {
            cfg.save(AimHelperLog.LOGGER);
        }
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(this.parent);
        }
    }
}
