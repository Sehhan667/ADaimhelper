package dev.aimhelper.aim;

import dev.aimhelper.config.AimConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * 辅助瞄准核心。
 *
 * 参考的公开资料（思路层面，不含任何外部代码）：
 *  - Vicencio-Moreira 等，"The Effectiveness of Dynamic Balancing in a Competitive Game" /
 *    "Target assistance for subtly balancing competitive play"（吸附/magnetism 的公平性设计）
 *  - Kostic 等，2026，"Aim Assistance in Video Games: A Review of Techniques"（bullet magnetism、
 *    sticky target、target gravity 的分类，以及 Fitts 定律下的目标有效宽度）
 *  - 《"追求平滑！"——针对射击游戏中吸附类/阻尼类辅助瞄准的平滑性优化探索》（GameRes，Minke）
 *    本文的"吸附 = 生效锥角 + 吸附点 + 分段速度 + 过渡时间 + 逃逸阈值"，"阻尼 = 判定框内
 *    灵敏度缩放 + 与滑屏速度挂钩"，都是直接照这套工程经验设计的。
 *
 * 实现要点：
 *  1) 吸附按"角误差"而不是屏幕距离计算，天然和 FOV / 分辨率 / 手机屏幕比例无关。
 *  2) 每帧只走一小步（指数平滑 + 最大角速度钳制），任何一次转向都不会跳变。
 *  3) 玩家主动拉枪时（滑屏角速度超过阈值）吸附按区间线性渐弱到 0，避免"拔瓶塞"手感。
 *  4) 阻尼只在准心已经压在目标上、且玩家正在快速滑屏时生效，低速微调完全不干预。
 */
public final class AimEngine {

    private AimEngine() {
    }

    private static AimConfig cfg;
    private static Entity target;
    private static Entity lastTarget;
    private static double assistTime;
    private static double lastFrameNanos;
    private static float lastYaw;
    private static float lastPitch;
    private static int tickCounter;

    /** 上一帧耗时（秒），供输入阶段复用 */
    private static double lastDt = 0.016;
    /** 玩家原始输入角速度（度/秒），已做平滑 */
    private static double rawAngularSpeed;
    /** 逃逸权重：1 = 完全吸附，0 = 完全让位给玩家 */
    private static double escapeWeight = 1.0;
    /** 当前准心到吸附点的角误差（度） */
    private static double currentErrDeg = 180.0;

    public static double outDX;
    public static double outDY;

    public static void setConfig(AimConfig config) {
        cfg = config;
    }

    public static AimConfig config() {
        return cfg;
    }

    public static Entity target() {
        return target;
    }

    public static double errorDeg() {
        return currentErrDeg;
    }

    // ------------------------------------------------------------------
    // 每个客户端 tick：选目标、热重载配置
    // ------------------------------------------------------------------
    public static void onClientTick(Minecraft mc) {
        if (cfg == null) {
            return;
        }
        if (++tickCounter % 40 == 0 && AimConfig.hasExternalChange()) {
            setConfig(AimConfig.load(AimHelperLog.LOGGER));
            AimHelperLog.LOGGER.info("[suger100mod] 配置已热重载");
        }

        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (!cfg.enabled || player == null || level == null) {
            target = null;
            return;
        }
        // 挖方块时准心已经"许给"那个方块了，这时候再吸会很难受
        if (cfg.skipWhileMining && mc.gameMode != null && mc.gameMode.isDestroying()) {
            target = null;
            return;
        }
        if (!isTriggerActive(mc, player)) {
            target = null;
            return;
        }
        // 手持物品不符合规则就直接不介入
        if (!itemAllows(player)) {
            target = null;
            return;
        }
        target = selectTarget(player, level);
        if (cfg.debugLog && target != null) {
            AimHelperLog.LOGGER.info("[suger100mod] target={} err={}",
                    target.getName().getString(), String.format("%.2f", currentErrDeg));
        }
    }

    private static boolean isTriggerActive(Minecraft mc, LocalPlayer player) {
        return switch (cfg.trigger) {
            case ALWAYS -> true;
            case ON_ATTACK -> mc.options.keyAttack.isDown();
            case ON_ATTACK_OR_USE -> mc.options.keyAttack.isDown() || mc.options.keyUse.isDown()
                    || player.isUsingItem();
        };
    }

    private static Entity selectTarget(LocalPlayer player, ClientLevel level) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F).normalize();
        double range = cfg.maxRange;
        AABB search = new AABB(eye, eye).inflate(range);

        Entity best = null;
        double bestScore = Double.MAX_VALUE;

        List<Entity> candidates = level.getEntities(player, search, e -> isWanted(e, player));
        for (Entity e : candidates) {
            AABB box = e.getBoundingBox();
            Vec3 aim = aimPoint(box);
            Vec3 to = aim.subtract(eye);
            double dist = to.length();
            if (dist < 0.4 || dist > range) {
                continue;
            }
            if (cfg.requireLineOfSight && !player.hasLineOfSight(e)) {
                continue;
            }
            // 角误差 - 目标角半径 = 准心到碰撞盒边缘的角度余量
            double ang = angleDeg(look, to);
            double radius = 0.5 * Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize()));
            double margin = ang - Math.toDegrees(Math.atan2(radius, dist));
            if (margin > cfg.coneDeg) {
                continue;
            }
            // 粘性：已经锁定的目标给一点优惠，避免两个怪之间反复跳
            double score = margin - (e == target ? 1.2 : 0.0) + dist * 1.0e-3;
            if (score < bestScore) {
                bestScore = score;
                best = e;
            }
        }
        return best;
    }

    /**
     * 手持物品规则。26.3 把剑/斧/镐/锹/锄数据驱动化了，没有对应的 Item 子类，
     * 所以这几类走原版物品标签（#minecraft:swords 等），模组物品只要打了标签也能认出来。
     */
    private static boolean itemAllows(LocalPlayer player) {
        if (!cfg.itemFilterEnabled) {
            return true;
        }
        ItemStack stack = player.getMainHandItem();
        if (stack.isEmpty()) {
            return cfg.allowEmptyHand;
        }
        if (isCustomItem(stack.getItem())) {
            return true;
        }
        Item item = stack.getItem();
        if (item instanceof BowItem) {
            return cfg.allowBow;
        }
        if (item instanceof CrossbowItem) {
            return cfg.allowCrossbow;
        }
        if (item instanceof TridentItem) {
            return cfg.allowTrident;
        }
        if (item instanceof MaceItem) {
            return cfg.allowMace;
        }
        if (item instanceof FishingRodItem) {
            return cfg.allowFishingRod;
        }
        if (item instanceof SnowballItem || item instanceof EggItem
                || item instanceof EnderpearlItem || item instanceof ThrowablePotionItem) {
            return cfg.allowThrowable;
        }
        if (stack.is(ItemTags.SPEARS)) {
            return cfg.allowSpear;
        }
        if (stack.is(ItemTags.SWORDS)) {
            return cfg.allowSword;
        }
        if (stack.is(ItemTags.AXES)) {
            return cfg.allowAxe;
        }
        if (stack.is(ItemTags.PICKAXES)) {
            return cfg.allowPickaxe;
        }
        if (stack.is(ItemTags.SHOVELS)) {
            return cfg.allowShovel;
        }
        if (stack.is(ItemTags.HOES)) {
            return cfg.allowHoe;
        }
        return false;
    }

    /** 主手物品是否被手动加进白名单 */
    public static boolean isCustomItem(Item item) {
        if (cfg == null) {
            return false;
        }
        if (cfg.customItems == null) {
            return false;
        }
        Identifier id = BuiltInRegistries.ITEM.getKey(item);
        return id != null && cfg.customItems.contains(id.toString());
    }

    /** 把主手物品加进白名单；返回 false 表示手上没东西 */
    public static boolean addHeldItemToWhitelist(LocalPlayer player) {
        if (cfg == null) {
            return false;
        }
        ItemStack stack = player.getMainHandItem();
        if (stack.isEmpty()) {
            return false;
        }
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id == null) {
            return false;
        }
        String key = id.toString();
        if (cfg.customItems == null) {
            cfg.customItems = new java.util.ArrayList<>();
        }
        if (!cfg.customItems.contains(key)) {
            cfg.customItems.add(key);
        }
        return true;
    }

    private static boolean isWanted(Entity e, LocalPlayer player) {
        if (e == player || !e.isAlive() || e.isRemoved() || !e.isPickable()) {
            return false;
        }
        if (!(e instanceof LivingEntity living)) {
            return false;
        }
        if (living.isSpectator()) {
            return false;
        }
        if (e instanceof Player other) {
            if (!cfg.targetPlayers) {
                return false;
            }
            // 同队排除：isAlliedTo 看的是计分板队伍，服务器没分队伍时恒为 false，不会有副作用
            return !(cfg.ignoreTeamMates && player.isAlliedTo(other));
        }
        if (e instanceof Enemy) {
            return cfg.targetMonsters;
        }
        return cfg.targetPassive;
    }

    private static Vec3 aimPoint(AABB box) {
        double cx = (box.minX + box.maxX) * 0.5;
        double cz = (box.minZ + box.maxZ) * 0.5;
        double cy = box.minY + box.getYsize() * cfg.aimHeightRatio;
        return new Vec3(cx, cy, cz);
    }

    // ------------------------------------------------------------------
    // 每帧：应用吸附
    // ------------------------------------------------------------------
    public static void onFrame(Minecraft mc) {
        LocalPlayer player = mc.player;
        long now = System.nanoTime();
        double dt = lastFrameNanos == 0 ? 0.016 : (now - lastFrameNanos) / 1.0e9;
        lastFrameNanos = now;
        dt = Mth.clamp(dt, 0.001, 0.1);
        lastDt = dt;

        if (cfg == null || player == null || mc.level == null || mc.gui.screen() != null || !cfg.enabled) {
            target = null;
            lastYaw = player == null ? 0 : player.getYRot();
            lastPitch = player == null ? 0 : player.getXRot();
            escapeWeight = 1.0;
            currentErrDeg = 180.0;
            return;
        }

        Entity t = target;
        if (t == null || !t.isAlive() || t.isRemoved() || player.isSpectator() || player.isSleeping()) {
            lastYaw = player.getYRot();
            lastPitch = player.getXRot();
            currentErrDeg = 180.0;
            return;
        }

        Vec3 eye = player.getEyePosition();
        Vec3 aim = aimPoint(t.getBoundingBox());

        // 提前量：只有手里拿着投掷物才算，否则纯属帮倒忙
        if (cfg.leadProjectiles) {
            double speed = projectileSpeed(player);
            if (speed > 0) {
                double dist = aim.distanceTo(eye);
                double flightTicks = dist / speed;
                Vec3 lead = t.getDeltaMovement().scale(flightTicks * cfg.leadFactor);
                if (lead.length() > cfg.leadMaxBlocks) {
                    lead = lead.normalize().scale(cfg.leadMaxBlocks);
                }
                aim = aim.add(lead);
            }
        }

        double dx = aim.x - eye.x;
        double dy = aim.y - eye.y;
        double dz = aim.z - eye.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);

        float wantYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
        float wantPitch = (float) (-(Mth.atan2(dy, horiz) * (180.0 / Math.PI)));

        double errYaw = Mth.wrapDegrees(wantYaw - player.getYRot());
        double errPitch = wantPitch - player.getXRot();
        currentErrDeg = Math.sqrt(errYaw * errYaw + errPitch * errPitch);

        // 起步过渡：刚锁定的那一小段时间吸附从 0 线性拉到满，防止"啪"一下被拽过去
        if (t != lastTarget) {
            assistTime = 0;
            lastTarget = t;
        }
        assistTime += dt;
        double ramp = cfg.rampTime <= 0 ? 1.0 : Mth.clamp(assistTime / cfg.rampTime, 0.0, 1.0);

        double weight = escapeWeight * ramp;
        if (weight > 0.001 && currentErrDeg > 1.0e-3) {
            double gain = 1.0 - Math.exp(-cfg.pullLambda * dt);
            double desired = currentErrDeg * gain;
            double maxStep = cfg.pullStrengthDegPerSec * dt;
            double step = Math.min(desired, maxStep) * weight;
            double f = step / currentErrDeg;

            double sYaw = errYaw * f;
            double sPitch = errPitch * f;

            if (cfg.humanizeDeg > 0) {
                double n = Math.sin(now * 1.0e-9 * 11.7) * cfg.humanizeDeg * (step > 0.05 ? 1.0 : 0.0);
                sYaw += n * 0.6;
                sPitch += n * 0.4;
            }

            float newYaw = player.getYRot() + (float) sYaw;
            float newPitch = Mth.clamp(player.getXRot() + (float) sPitch, -90.0F, 90.0F);
            player.setYRot(newYaw);
            player.setXRot(newPitch);
            lastYaw = newYaw;
            lastPitch = newPitch;
        } else {
            lastYaw = player.getYRot();
            lastPitch = player.getXRot();
        }
    }

    // ------------------------------------------------------------------
    // 每帧鼠标/触摸输入进来时：算玩家真实滑屏速度 + 阻尼
    // ------------------------------------------------------------------
    public static void beforeInput(Minecraft mc, double dx, double dy) {
        outDX = dx;
        outDY = dy;
        LocalPlayer player = mc.player;
        if (cfg == null || !cfg.enabled || player == null || mc.gui.screen() != null) {
            return;
        }

        double dt = Math.max(0.001, Math.min(0.1, lastDt));
        double degPerPixel = degreesPerPixel(mc);
        double instant = Math.sqrt(dx * dx + dy * dy) * degPerPixel / dt;
        rawAngularSpeed += (instant - rawAngularSpeed) * 0.35;

        // 逃逸：玩家自己在拉枪，就把吸附让出来（区间内线性渐弱，不是一刀切）
        double t0 = cfg.escapeDegPerSec;
        double band = Math.max(1.0, cfg.escapeBandDegPerSec);
        double wantEscape = rawAngularSpeed <= t0 ? 1.0
                : (rawAngularSpeed >= t0 + band ? 0.0 : 1.0 - (rawAngularSpeed - t0) / band);
        escapeWeight += (wantEscape - escapeWeight) * 0.5;

        // 阻尼：准心压在目标上 + 正在快速滑屏，才把灵敏度压下来
        if (target != null && currentErrDeg < cfg.dampingZoneDeg) {
            double w = 1.0 - currentErrDeg / cfg.dampingZoneDeg;
            double gate = Mth.clamp(rawAngularSpeed / Math.max(1.0, cfg.dampingSpeedGate), 0.0, 1.0);
            double f = 1.0 - (1.0 - cfg.dampingStrength) * w * gate;
            outDX = dx * f;
            outDY = dy * f;
        }
    }

    /** 复刻原版 turnPlayer 的灵敏度换算，用来把像素位移还原成角度 */
    private static double degreesPerPixel(Minecraft mc) {
        double sens = mc.options.sensitivity().get();
        double f = sens * 0.6 + 0.2;
        double g = f * f * f * 8.0;
        return g * 0.15;
    }

    /** 手里投掷物的初速度（格/tick），返回 <=0 表示当前不是投掷状态 */
    private static double projectileSpeed(LocalPlayer player) {
        ItemStack stack = player.getMainHandItem();
        Item item = stack.getItem();
        if (item instanceof BowItem) {
            if (!player.isUsingItem()) {
                return -1;
            }
            double charge = Math.min(1.0, player.getTicksUsingItem() / 20.0);
            double v = charge * 3.0;
            return v < 0.6 ? -1 : v;
        }
        if (item instanceof CrossbowItem) {
            return 3.15;
        }
        if (item instanceof TridentItem) {
            return player.isUsingItem() ? 2.5 : -1;
        }
        return -1;
    }

    private static double angleDeg(Vec3 a, Vec3 b) {
        double la = a.length();
        double lb = b.length();
        if (la < 1.0e-6 || lb < 1.0e-6) {
            return 180.0;
        }
        double d = Mth.clamp(a.dot(b) / (la * lb), -1.0, 1.0);
        return Math.toDegrees(Math.acos(d));
    }
}
