package dev.aimhelper.config;

import dev.aimhelper.aim.AimEngine;
import dev.aimhelper.aim.AimHelperLog;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/**
 * 26.3 的界面层重写过（渲染统一走 GuiGraphicsExtractor），所以这里刻意只用三样东西：
 * Screen、Button、AbstractSliderButton。不碰自定义渲染管线，换版本也不容易崩。
 * 三列 5 行 + 底部三个按钮，按「吸附 / 目标 / 其他」分栏；尺寸按屏幕实时算，小窗口也不会顶出去。
 */
public class AimConfigScreen extends Screen {

    private static final int ROW_H = 20;

    /** 预设档位，静态保存：切屏重建时不会丢 */
    private static int presetIndex = 1;

    private final Screen parent;
    private boolean dirty;

    private int colW = 110;
    private int step = 24;
    private int top = 40;
    private int bottomY = 170;
    private int hintY = 190;
    private int rowH = 20;
    private int totalW = 340;

    public AimConfigScreen(Screen parent) {
        super(Component.literal("Aim Helper · 辅助瞄准"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        AimConfig cfg = AimEngine.config();
        if (cfg == null) {
            return;
        }

        // 自适应：三列等宽，行距和顶端位置按屏幕高算，整体垂直居中
        int gap = 4;
        this.colW = Math.max(78, Math.min(150, (this.width - 24 - gap * 2) / 3));
        this.totalW = colW * 3 + gap * 2;
        int x0 = (this.width - totalW) / 2;
        this.step = Math.max(19, Math.min(25, (this.height - 128) / 5));
        // 行高跟着行距走，避免行距被压到 19 时 20px 高的按钮互相压住
        this.rowH = Math.min(20, Math.max(14, step - 1));
        int blockH = step * 5 + 8 + rowH * 2 + 4 + 16;
        this.top = Math.max(20, (this.height - blockH) / 2 + 2);
        this.bottomY = top + step * 5 + 8;

        int c0 = x0;
        int c1 = x0 + colW + gap;
        int c2 = c1 + colW + gap;

        // ---- 第 1 列：吸附手感 ----
        addSlider(c0, top, "吸附速度", "视角被拉向目标的最大角速度。\n嫌吸得狠就往下调，30 以下只是轻轻托一下",
                10, 300, cfg.pullStrengthDegPerSec,
                v -> cfg.pullStrengthDegPerSec = v, v -> String.format("%.0f", v));
        addSlider(c0, top + step, "生效锥角", "准心离目标多远开始吸（度）。\n调小＝要准心几乎压上去才帮",
                1.5, 12, cfg.coneDeg,
                v -> cfg.coneDeg = v, v -> String.format("%.1f", v));
        addSlider(c0, top + step * 2, "贴上速度", "贴上去的快慢。\n往小调更软更奶油，往大调会突然吸住",
                2, 20, cfg.pullLambda,
                v -> cfg.pullLambda = v, v -> String.format("%.0f", v));
        addSlider(c0, top + step * 3, "阻尼强度", "准心压在目标上时滑屏被压到多少。\n0.70＝只留七成速度，1.00＝不减速",
                0.30, 1.00, cfg.dampingStrength,
                v -> cfg.dampingStrength = v, v -> String.format("%.2f", v));
        addSlider(c0, top + step * 4, "锁定距离", "只有这个距离（格）内的实体才会被考虑",
                4, 40, cfg.maxRange,
                v -> cfg.maxRange = v, v -> String.format("%.0f", v));

        // ---- 第 2 列：目标筛选 ----
        addToggle(c1, top, "总开关", "关掉就是纯原版。也可以按 K 键切换",
                () -> cfg.enabled, v -> cfg.enabled = v);
        addToggle(c1, top + step, "玩家", "其他玩家算不算目标。\n单人/组队打怪可以关掉，PvP 才需要开",
                () -> cfg.targetPlayers, v -> cfg.targetPlayers = v);
        addToggle(c1, top + step * 2, "不吸队友", "同一计分板队伍的人直接跳过。\n服务器没分队伍时这条不起作用",
                () -> cfg.ignoreTeamMates, v -> cfg.ignoreTeamMates = v);
        addToggle(c1, top + step * 3, "敌对生物", "僵尸、骷髅、苦力怕这类（Enemy）",
                () -> cfg.targetMonsters, v -> cfg.targetMonsters = v);
        addToggle(c1, top + step * 4, "被动生物", "猪牛羊村民。默认不吸，免得走路被拽",
                () -> cfg.targetPassive, v -> cfg.targetPassive = v);

        // ---- 第 3 列：其他 ----
        addSlider(c2, top, "瞄准高度", "吸附点的高度比例。\n0＝脚 1＝头，0.78 约上胸",
                0.0, 1.0, cfg.aimHeightRatio,
                v -> cfg.aimHeightRatio = v, v -> String.format("%.2f", v));
        addSlider(c2, top + step, "逃逸阈值", "你自己转视角快过这个速度（度/秒），\n吸附就让路。调小更容易甩开",
                80, 1600, cfg.escapeDegPerSec,
                v -> cfg.escapeDegPerSec = v, v -> String.format("%.0f", v));
        addSlider(c2, top + step * 2, "提前量", "弓/弩/三叉戟按目标速度算提前量，\n1.0＝完全补偿",
                0.0, 2.0, cfg.leadFactor,
                v -> cfg.leadFactor = v, v -> String.format("%.2f", v));
        addToggle(c2, top + step * 3, "隔墙不吸", "关掉后隔着方块也会吸，一般别关",
                () -> cfg.requireLineOfSight, v -> cfg.requireLineOfSight = v);
        addToggle(c2, top + step * 4, "挖矿不吸", "正在破坏方块时完全不介入，\n免得挖到一半被旁边的怪拽走",
                () -> cfg.skipWhileMining, v -> cfg.skipWhileMining = v);

        // ---- 底部第一行：生效物品模式 / 设手上为生效 / 物品规则页 ----
        int bw = Math.max(52, (totalW - 8) / 3);
        int row2 = bottomY + rowH + 4;
        this.hintY = row2 + rowH + 8;

        addRenderableWidget(ConfigWidgets.tip(Button.builder(
                Component.literal("生效物品：" + (cfg.itemFilterEnabled ? "规则" : "全部")), b -> {
                    cfg.itemFilterEnabled = !cfg.itemFilterEnabled;
                    dirty = true;
                    if (this.minecraft != null) {
                        this.minecraft.setScreenAndShow(new AimConfigScreen(this.parent));
                    }
                }).bounds(x0, bottomY, bw, rowH).build(),
                "规则＝只在白名单物品上手时生效（见右边「物品规则」页）。\n全部＝手上拿什么都会吸"));

        addRenderableWidget(ConfigWidgets.tip(Button.builder(
                Component.literal(cfg.customItems.isEmpty()
                        ? "设手上为生效"
                        : "设手上为生效(" + cfg.customItems.size() + ")"), b -> {
                    var player = this.minecraft == null ? null : this.minecraft.player;
                    if (player == null) {
                        return;
                    }
                    if (!AimEngine.addHeldItemToWhitelist(player)) {
                        player.sendSystemMessage(Component.literal("§c[AimHelper] 主手没有物品"));
                        return;
                    }
                    dirty = true;
                    player.sendSystemMessage(Component.literal("§a[AimHelper] 已加入生效列表："
                            + player.getMainHandItem().getHoverName().getString()
                            + "（共 " + cfg.customItems.size() + " 个）"));
                    this.minecraft.setScreenAndShow(new AimConfigScreen(this.parent));
                }).bounds(x0 + bw + 4, bottomY, bw, rowH).build(),
                "把主手正拿着的物品加进白名单，任何物品都行（方块、食物、模组物品都可以）"));

        addRenderableWidget(ConfigWidgets.tip(Button.builder(
                Component.literal("物品规则 ▸"), b -> {
                    if (this.minecraft != null) {
                        if (dirty) {
                            cfg.save(AimHelperLog.LOGGER);
                            dirty = false;
                        }
                        this.minecraft.setScreenAndShow(new ItemRuleScreen(this));
                    }
                }).bounds(x0 + totalW - bw, bottomY, bw, rowH).build(),
                "13 个类别开关：空手 / 剑 / 斧 / 镐 / 锹 / 锄 / 三叉戟 / 长矛 / 弓 / 弩 / 重锤 / 钓竿 / 投掷物"));

        // ---- 底部第二行：预设 / 恢复默认 / 完成 ----
        addRenderableWidget(ConfigWidgets.tip(Button.builder(
                Component.literal("预设：" + AimConfig.presetName(presetIndex)), b -> {
                    presetIndex = (presetIndex + 1) % 3;
                    cfg.applyPreset(presetIndex);
                    dirty = true;
                    if (this.minecraft != null) {
                        this.minecraft.setScreenAndShow(new AimConfigScreen(this.parent));
                    }
                }).bounds(x0, row2, bw, rowH).build(),
                "一键切 轻/中/强 三档整体手感，切完再单独微调其中一项"));

        addRenderableWidget(ConfigWidgets.tip(Button.builder(Component.literal("恢复默认"), b -> {
            cfg.resetToDefaults();
            dirty = true;
            if (this.minecraft != null) {
                this.minecraft.setScreenAndShow(new AimConfigScreen(this.parent));
            }
        }).bounds(x0 + bw + 4, row2, bw, rowH).build(),
                "回到默认值（中档），开关状态保留；手动加的物品也会清空"));

        addRenderableWidget(ConfigWidgets.tip(Button.builder(Component.literal("完成"), b -> onClose())
                .bounds(x0 + totalW - bw, row2, bw, rowH).build(), "保存并关闭"));
    }

    private void addToggle(int x, int y, String label, String tipText,
                           BooleanSupplier get, Consumer<Boolean> set) {
        Button button = Button.builder(ConfigWidgets.toggleText(label, get.getAsBoolean()), b -> {
            set.accept(!get.getAsBoolean());
            b.setMessage(ConfigWidgets.toggleText(label, get.getAsBoolean()));
            dirty = true;
        }).bounds(x, y, colW, rowH).build();
        addRenderableWidget(ConfigWidgets.tip(button, tipText));
    }

    private void addSlider(int x, int y, String label, String tipText, double min, double max, double value,
                           DoubleConsumer setter, DoubleFunction<String> format) {
        Slider slider = new Slider(x, y, colW, rowH, label, min, max, value, v -> {
            setter.accept(v);
            dirty = true;
        }, format);
        addRenderableWidget(ConfigWidgets.tip(slider, tipText));
    }



    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        g.centeredText(this.font, this.title, this.width / 2, Math.max(6, top - 20), 0xFFFFFFFF);
        if (hintY <= this.height - 10) {
            g.centeredText(this.font, Component.literal("§7嫌吸得太狠：吸附速度↓ 锥角↓ 贴上速度↓（不是↑）"),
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

    /** 只做数值绑定的滑块；注意 super() 构造里会先回调一次 updateMessage，那时字段还没赋值 */
    private static final class Slider extends AbstractSliderButton {

        private final String label;
        private final double min;
        private final double max;
        private final DoubleConsumer setter;
        private final DoubleFunction<String> format;
        private boolean ready;

        Slider(int x, int y, int width, int height, String label, double min, double max,
               double value, DoubleConsumer setter, DoubleFunction<String> format) {
            super(x, y, width, height, Component.literal(""), clamp01((value - min) / (max - min)));
            this.label = label;
            this.min = min;
            this.max = max;
            this.setter = setter;
            this.format = format;
            this.ready = true;
            this.updateMessage();
        }

        private static double clamp01(double v) {
            return v < 0 ? 0 : (v > 1 ? 1 : v);
        }

        private double current() {
            return min + (max - min) * this.value;
        }

        @Override
        protected void updateMessage() {
            if (!ready) {
                return;
            }
            this.setMessage(Component.literal(label + "：" + format.apply(current())));
        }

        @Override
        protected void applyValue() {
            setter.accept(current());
        }
    }
}
