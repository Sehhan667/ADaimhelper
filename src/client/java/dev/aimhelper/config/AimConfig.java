package dev.aimhelper.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 配置文件。字段全部 public，直接序列化成 json，方便手机上改。
 * 文件位置： .minecraft/config/suger100mod.json（首次会自动把旧的 aimhelper.json 迁过来）
 */
public class AimConfig {

    public enum Trigger {
        /** 常驻：只要准心贴近目标就帮（Minecraft 是先瞄后点，这个才是对的默认值） */
        ALWAYS,
        /** 只在按住攻击键时生效（原版思路的 FPS 用法，MC 里基本没用，留作可选） */
        ON_ATTACK,
        /** 按住攻击键或使用键时生效 */
        ON_ATTACK_OR_USE
    }

    // ---------- 总开关 ----------
    public boolean enabled = true;
    public Trigger trigger = Trigger.ALWAYS;
    /** 正在挖方块时完全不介入，免得矿物挖到一半被旁边的怪拽走 */
    public boolean skipWhileMining = true;

    // ---------- 目标筛选 ----------
    /** 最大锁定距离（格） */
    public double maxRange = 18.0;
    /** 是否要求视线无遮挡 */
    public boolean requireLineOfSight = true;
    /** 是否把其他玩家当作目标 */
    public boolean targetPlayers = true;
    /** 是否把敌对生物当作目标 */
    public boolean targetMonsters = true;
    /** 是否把动物/村民等非敌对生物当作目标 */
    public boolean targetPassive = false;
    /** 同队的人不算目标（服务器没分计分板队伍时这条不起作用） */
    public boolean ignoreTeamMates = true;

    // ---------- 手持物品 ----------
    /** true = 只在这些物品上手时才生效；false = 任何物品都生效 */
    public boolean itemFilterEnabled = true;
    public boolean allowEmptyHand = true;
    public boolean allowSword = true;
    public boolean allowAxe = true;
    public boolean allowPickaxe = true;
    public boolean allowShovel = true;
    public boolean allowHoe = true;
    public boolean allowTrident = true;
    public boolean allowSpear = true;
    public boolean allowBow = true;
    public boolean allowCrossbow = true;
    public boolean allowMace = true;
    public boolean allowFishingRod = true;
    public boolean allowThrowable = true;
    /** 手动指派的物品 id，例如 "minecraft:carrot_on_a_stick"，界面里点「设手上为生效」自动加 */
    public List<String> customItems = new ArrayList<>();

    // ---------- 吸附（磁力）----------
    /** 生效锥角：准心到目标碰撞盒边缘的角距离小于该值才吸附（度） */
    public double coneDeg = 5.0;
    /** 吸附最大角速度（度/秒），越大越"抓" */
    public double pullStrengthDegPerSec = 100.0;
    /** 贴上速度：越大越快贴上去、越小越"奶油"（想更软是往小调） */
    public double pullLambda = 10.0;
    /** 吸附起步的加速过渡时间（秒），避免一触发就跳 */
    public double rampTime = 0.16;
    /** 吸附落点高度：0=脚, 1=头，0.78 大约是上胸 */
    public double aimHeightRatio = 0.78;

    // ---------- 阻尼（减速）----------
    /** 阻尼生效锥角（度） */
    public double dampingZoneDeg = 3.5;
    /** 阻尼强度：手柄灵敏度保留比例，0.45 表示滑屏速度只剩 45% */
    public double dampingStrength = 0.55;
    /** 只有玩家自己的转向角速度超过该值时才上阻尼（度/秒），低速微调不受影响 */
    public double dampingSpeedGate = 420.0;

    // ---------- 逃逸（玩家主动拉枪）----------
    /** 玩家自身转向角速度超过该值，吸附开始减弱（度/秒） */
    public double escapeDegPerSec = 420.0;
    /** 渐弱区间宽度：超过阈值后，再快多少就完全关闭（度/秒） */
    public double escapeBandDegPerSec = 500.0;

    // ---------- 预判 ----------
    /** 对弓/弩/三叉戟等投掷物做提前量 */
    public boolean leadProjectiles = true;
    /** 提前量系数，1.0 = 完全补偿目标移动 */
    public double leadFactor = 1.0;
    /** 提前量最多位移多少格，防止离谱拉偏 */
    public double leadMaxBlocks = 6.0;

    // ---------- 手感润色 ----------
    /** 额外抖动幅度（度），0 = 完全平滑。留一点点更像人手 */
    public double humanizeDeg = 0.15;

    /** 调试：把锁定目标打到日志里 */
    public boolean debugLog = false;

    public static String presetName(int i) {
        return switch (i) {
            case 0 -> "轻";
            case 1 -> "中";
            default -> "强";
        };
    }

    /**
     * 三档预设。数值顺序是经过手感的：轻档在鼠标上也几乎只是"轻微托一下"，
     * 强档接近最早那版默认（手机上手感合适，鼠标上会觉得被拽）。
     */
    public void applyPreset(int i) {
        switch (i) {
            case 0 -> {
                pullStrengthDegPerSec = 30;
                coneDeg = 3.0;
                pullLambda = 6;
                rampTime = 0.22;
                escapeDegPerSec = 200;
                escapeBandDegPerSec = 400;
                dampingStrength = 0.70;
                dampingZoneDeg = 3.0;
                maxRange = 12;
            }
            case 1 -> {
                pullStrengthDegPerSec = 100;
                coneDeg = 5.0;
                pullLambda = 10;
                rampTime = 0.16;
                escapeDegPerSec = 420;
                escapeBandDegPerSec = 500;
                dampingStrength = 0.55;
                dampingZoneDeg = 3.5;
                maxRange = 18;
            }
            default -> {
                pullStrengthDegPerSec = 170;
                coneDeg = 7.0;
                pullLambda = 14;
                rampTime = 0.12;
                escapeDegPerSec = 780;
                escapeBandDegPerSec = 620;
                dampingStrength = 0.45;
                dampingZoneDeg = 4.0;
                maxRange = 24;
            }
        }
    }

    /** 恢复默认值，但保留当前的开关状态（用户按开/关的意图不该被重置掉） */
    public void resetToDefaults() {
        AimConfig d = new AimConfig();
        this.trigger = d.trigger;
        this.skipWhileMining = d.skipWhileMining;
        this.maxRange = d.maxRange;
        this.requireLineOfSight = d.requireLineOfSight;
        this.targetPlayers = d.targetPlayers;
        this.targetMonsters = d.targetMonsters;
        this.targetPassive = d.targetPassive;
        this.ignoreTeamMates = d.ignoreTeamMates;
        this.itemFilterEnabled = d.itemFilterEnabled;
        this.allowEmptyHand = d.allowEmptyHand;
        this.allowSword = d.allowSword;
        this.allowAxe = d.allowAxe;
        this.allowPickaxe = d.allowPickaxe;
        this.allowShovel = d.allowShovel;
        this.allowHoe = d.allowHoe;
        this.allowTrident = d.allowTrident;
        this.allowSpear = d.allowSpear;
        this.allowBow = d.allowBow;
        this.allowCrossbow = d.allowCrossbow;
        this.allowMace = d.allowMace;
        this.allowFishingRod = d.allowFishingRod;
        this.allowThrowable = d.allowThrowable;
        this.customItems = new ArrayList<>(d.customItems);
        this.coneDeg = d.coneDeg;
        this.pullStrengthDegPerSec = d.pullStrengthDegPerSec;
        this.pullLambda = d.pullLambda;
        this.rampTime = d.rampTime;
        this.aimHeightRatio = d.aimHeightRatio;
        this.dampingZoneDeg = d.dampingZoneDeg;
        this.dampingStrength = d.dampingStrength;
        this.dampingSpeedGate = d.dampingSpeedGate;
        this.escapeDegPerSec = d.escapeDegPerSec;
        this.escapeBandDegPerSec = d.escapeBandDegPerSec;
        this.leadProjectiles = d.leadProjectiles;
        this.leadFactor = d.leadFactor;
        this.leadMaxBlocks = d.leadMaxBlocks;
        this.humanizeDeg = d.humanizeDeg;
    }

    // ---------- 持久化 ----------
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Path path;
    private static long lastModified = -1L;

    public static AimConfig load(Logger logger) {
        Path dir = FabricLoader.getInstance().getConfigDir();
        Path p = dir.resolve("suger100mod.json");
        Path legacy = dir.resolve("aimhelper.json");
        path = p;

        AimConfig cfg = new AimConfig();
        // 改名前的老配置：读出来再写进新文件，免得调好的参数白调
        Path readFrom = Files.exists(p) ? p : (Files.exists(legacy) ? legacy : null);
        if (readFrom != null) {
            try {
                String json = Files.readString(readFrom, StandardCharsets.UTF_8);
                AimConfig read = GSON.fromJson(json, AimConfig.class);
                if (read != null) {
                    cfg = read;
                }
                // 手工改过 json 时可能是 null，兜一下
                if (cfg.customItems == null) {
                    cfg.customItems = new ArrayList<>();
                }
                if (readFrom.equals(legacy)) {
                    logger.info("[suger100mod] 已从旧配置 aimhelper.json 迁移到 suger100mod.json");
                }
            } catch (IOException | JsonSyntaxException e) {
                logger.warn("[suger100mod] 配置读取失败，使用默认值", e);
            }
        }
        cfg.save(logger);
        return cfg;
    }

    public void save(Logger logger) {
        if (path == null) {
            return;
        }
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(this), StandardCharsets.UTF_8);
            lastModified = Files.getLastModifiedTime(path).toMillis();
        } catch (IOException e) {
            logger.warn("[suger100mod] 配置写入失败", e);
        }
    }

    /** 每 2 秒检查一次文件是否被改动，改了就直接热重载，方便手机上改参数 */
    public static boolean hasExternalChange() {
        if (path == null || !Files.exists(path)) {
            return false;
        }
        try {
            return Files.getLastModifiedTime(path).toMillis() != lastModified;
        } catch (IOException e) {
            return false;
        }
    }
}
