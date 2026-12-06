package com.dsp2.genshinerc.common.core.combat.zhenmie;

import com.dsp2.genshinerc.common.core.combat.shield.ShieldManager;
import com.dsp2.genshinerc.common.core.element.FrozenControl;
import com.dsp2.genshinerc.common.core.reaction.ReactionDamage;
import com.dsp2.genshinerc.common.network.packet.combat.SyncZhenMiePacket;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import yesman.epicfight.world.effect.EpicFightMobEffects;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Mod.EventBusSubscriber(modid = "genshinerc")
public final class ZhenMieMotionTrace {
    private static final int MAX_LINES = 2400;
    private static final long DURATION = TimeUnit.MINUTES.toNanos(3L);
    private static final long SAMPLE_WINDOW = TimeUnit.SECONDS.toNanos(2L);

    private static volatile Capture server;
    private static volatile Capture client;

    private ZhenMieMotionTrace() {}

    private static final class Capture {
        private final UUID uuid;
        private final int id;
        private final boolean clientSide;
        private final String banner;
        private final long startedNanos = System.nanoTime();
        private final ArrayDeque<String> lines = new ArrayDeque<>();

        private volatile long sampleUntil = startedNanos + SAMPLE_WINDOW;
        private volatile boolean stopped;
        private int dropped;

        Capture(LivingEntity target, boolean clientSide) {
            this.uuid = target.getUUID();
            this.id = target.getId();
            this.clientSide = clientSide;
            this.banner = "ZM-MOTION side=" + (clientSide ? "client" : "server") + " entity=" + id
                    + " uuid=" + uuid + " type=" + BuiltInRegistries.ENTITY_TYPE.getKey(target.getType())
                    + " started=" + Instant.now();
        }

        boolean active() {
            return !stopped && System.nanoTime() - startedNanos < DURATION;
        }

        void sampleSoon() {
            sampleUntil = System.nanoTime() + SAMPLE_WINDOW;
        }

        synchronized void add(String location, String stage, String detail) {
            if (!active()) return;

            if (lines.size() == MAX_LINES) {
                lines.removeFirst();
                dropped++;
            }

            long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos);
            lines.addLast("+" + elapsed + "ms " + location + " " + stage + " " + detail);
        }

        synchronized Path save() throws IOException {
            var report = new ArrayList<String>(lines.size() + 2);
            report.add(banner);
            report.add("records=" + lines.size() + " dropped=" + dropped);
            report.addAll(lines);

            Path directory = FMLPaths.GAMEDIR.get().resolve("logs");
            Files.createDirectories(directory);
            Path path = directory.resolve(clientSide ? "zmtrace-client.txt" : "zmtrace-server.txt");
            Files.write(path, report, StandardCharsets.UTF_8);
            stopped = true;
            return path.toAbsolutePath();
        }
    }

    public static void start(LivingEntity entity) {
        boolean clientSide = entity.level().isClientSide();
        Capture capture = new Capture(entity, clientSide);
        if (clientSide) client = capture;
        else server = capture;

        note(entity, "START", "%s", state(entity));
        if (!clientSide) note(entity, "START_RULES", "%s", rules(entity));
    }

    public static Path stop(boolean clientSide) throws IOException {
        Capture capture = clientSide ? client : server;
        return capture == null ? null : capture.save();
    }

    private static Capture activeCapture(boolean clientSide, int entityId) {
        Capture capture = clientSide ? client : server;
        if (capture == null || capture.id != entityId || !capture.active()) return null;
        return capture;
    }

    private static Capture target(LivingEntity entity) {
        if (entity == null) return null;
        Capture capture = activeCapture(entity.level().isClientSide(), entity.getId());
        return capture != null && capture.uuid.equals(entity.getUUID()) ? capture : null;
    }

    public static boolean enabled(LivingEntity entity) {
        return target(entity) != null;
    }

    public static boolean sampling(LivingEntity entity) {
        Capture capture = target(entity);
        return capture != null && (System.nanoTime() < capture.sampleUntil
                || ZhenMieHitMotion.controlled(entity) || entity.tickCount % 20 == 0);
    }

    public static void note(LivingEntity entity, String stage, String format, Object... arguments) {
        Capture capture = target(entity);
        if (capture == null) return;
        capture.add("game=" + entity.level().getGameTime() + " tick=" + entity.tickCount,
                stage, String.format(Locale.ROOT, format, arguments));
    }

    public static void sample(LivingEntity entity, String stage) {
        if (sampling(entity)) note(entity, stage, "%s", state(entity));
    }

    public static void controlPacket(boolean clientSide, SyncZhenMiePacket packet) {
        Capture capture = activeCapture(clientSide, packet.entityId());
        if (capture == null) return;

        if (packet.staggerTicks() != 0) capture.sampleSoon();
        capture.add("id=" + packet.entityId(), clientSide ? "ZM_PACKET_IN" : "ZM_PACKET_ENCODE",
                "point=" + packet.clashPoint() + " clash=" + packet.clash() + " remaining="
                        + packet.staggerTicks() + " start=" + packet.paralysisStart()
                        + " end=" + packet.paralysisEnd() + " yaw=" + packet.modelYaw());
    }

    public static void clientMotion(ClientboundSetEntityMotionPacket packet) {
        Capture capture = activeCapture(true, packet.getId());
        if (capture == null) return;

        capture.sampleSoon();
        Vec3 velocity = new Vec3(packet.getXa() / 8000.0, packet.getYa() / 8000.0, packet.getZa() / 8000.0);
        capture.add("id=" + packet.getId(), "VELOCITY_PACKET_IN", vector(velocity));
    }

    public static void clientPositionEvent(int entityId, String stage, Vec3 position, boolean grounded) {
        Capture capture = activeCapture(true, entityId);
        if (capture == null) return;

        if ("POSITION_CORRECTION_IN".equals(stage)) capture.sampleSoon();
        if (System.nanoTime() < capture.sampleUntil) {
            capture.add("id=" + entityId, stage, vector(position) + " ground=" + grounded);
        }
    }

    public static String vector(Vec3 vector) {
        return String.format(Locale.ROOT, "(%.5f,%.5f,%.5f)", vector.x, vector.y, vector.z);
    }

    public static String state(LivingEntity entity) {
        String motion = "pos=" + vector(entity.position()) + " vel=" + vector(entity.getDeltaMovement())
                + " ground=" + entity.onGround() + " hCollision=" + entity.horizontalCollision
                + " vCollision=" + entity.verticalCollision + " gravityOff=" + entity.isNoGravity()
                + " impulse=" + entity.hasImpulse + " hurtMarked=" + entity.hurtMarked
                + " controlled=" + ZhenMieHitMotion.controlled(entity) + " down=" + ZhenMieHitMotion.downed(entity);

        if (entity.level().isClientSide()) return motion;
        return motion + " remaining=" + ZhenMieManager.paralysisTicksRemaining(entity)
                + " sequence=" + ZhenMieManager.hasParalysisSequence(entity);
    }

    public static String rules(LivingEntity entity) {
        return String.format(Locale.ROOT,
                "shield=%s frozen=%s immune=%s noImpactTag=%s kbRes=%.4f verticalScale=%.4f efStunImmune=%s"
                        + " canPush=%s canLift=%s passenger=%s water=%s lava=%s",
                ShieldManager.protectsFromImpact(entity), FrozenControl.active(entity),
                ZhenMieImpactAPI.isImmune(entity), entity.getType().is(ZhenMieImpactAPI.NO_IMPACT),
                ZhenMieImpactAPI.knockbackResistance(entity), ZhenMieAttributeAPI.impactResistanceMultiplier(entity),
                entity.hasEffect(EpicFightMobEffects.STUN_IMMUNITY.get()),
                ZhenMieHitMotion.canPush(entity), ZhenMieHitMotion.canLift(entity),
                entity.isPassenger(), entity.isInWater(), entity.isInLava());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void attack(LivingAttackEvent event) {
        traceDamage(event.getEntity(), "ATTACK", event.getSource(), event.getAmount(), event.isCanceled());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void hurt(LivingHurtEvent event) {
        traceDamage(event.getEntity(), "HURT", event.getSource(), event.getAmount(), event.isCanceled());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void damage(LivingDamageEvent event) {
        traceDamage(event.getEntity(), "DAMAGE", event.getSource(), event.getAmount(), event.isCanceled());
    }

    private static void traceDamage(LivingEntity entity, String stage, DamageSource source,
                                    float amount, boolean canceled) {
        if (entity.level().isClientSide()) return;
        Capture capture = target(entity);
        if (capture == null) return;

        capture.sampleSoon();
        note(entity, stage, "source=%s attacker=%d direct=%d amount=%.3f canceled=%s reaction=%s efStun=%s %s",
                source.getMsgId(), entityId(source.getEntity()), entityId(source.getDirectEntity()), amount, canceled,
                ReactionDamage.reactionOf(source), source instanceof EpicFightDamageSource epic
                        ? epic.getStunType() : "-", state(entity));
    }

    private static int entityId(Entity entity) {
        return entity == null ? -1 : entity.getId();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void knockback(LivingKnockBackEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide() || !enabled(entity)) return;

        note(entity, "FORGE_KNOCKBACK", "strength=%.4f x=%.4f z=%.4f canceled=%s %s",
                event.getStrength(), event.getRatioX(), event.getRatioZ(), event.isCanceled(), rules(entity));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void living(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (sampling(entity)) {
            note(entity, "LIVING_EVENT_LAST", "canceled=%s %s", event.isCanceled(), state(entity));
        }
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("zmtrace")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("start")
                        .executes(context -> arm(context.getSource(), context.getSource().getPlayerOrException()))
                        .then(Commands.argument("target", EntityArgument.entity())
                                .executes(context -> arm(context.getSource(), EntityArgument.getEntity(context, "target")))))
                .then(Commands.literal("stop").executes(context -> finish(context.getSource())))
                .then(Commands.literal("clash").executes(context -> clash(context.getSource())))
                .then(Commands.literal("packet").executes(context -> packet(context.getSource()))));
    }

    private static int arm(CommandSourceStack source, Entity target) {
        if (!(target instanceof LivingEntity entity) || !entity.isAlive()) {
            source.sendFailure(Component.literal("ZM 追踪需要一个存活的目标。"));
            return 0;
        }

        start(entity);
        source.sendSuccess(() -> Component.literal("已开始 ZM 服务端追踪，目标 ID " + entity.getId()), false);
        return 1;
    }

    private static int finish(CommandSourceStack source) {
        try {
            Path path = stop(false);
            if (path == null) {
                source.sendFailure(Component.literal("请先执行 /zmtrace start。"));
                return 0;
            }

            source.sendSuccess(() -> Component.literal("已保存 ZM 追踪 " + path), false);
            return 1;
        } catch (IOException exception) {
            source.sendFailure(Component.literal("保存 ZM 追踪失败 " + exception.getMessage()));
            return 0;
        }
    }

    private static int clash(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Capture capture = target(player);
        if (capture == null || ZhenMieManager.hasParalysisSequence(player) || ZhenMieManager.zhen(player) != 0f) {
            source.sendFailure(Component.literal("请先追踪自己，等瘫痪结束且镇条归零。"));
            return 0;
        }

        capture.sampleSoon();
        note(player, "PROBE_CLASH_0", "zhen=%.4f mie=%.4f %s",
                ZhenMieManager.zhen(player), ZhenMieManager.mie(player), rules(player));
        ZhenMieManager.fillMie(player);
        note(player, "PROBE_CLASH_RESULT", "%s", state(player));
        return 1;
    }

    private static int packet(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Capture capture = target(player);
        boolean awaitingLanding = ZhenMieManager.hasParalysisSequence(player) && !ZhenMieManager.paralyzed(player);
        if (capture == null || !player.isAlive() || player.isPassenger() || player.isSpectator()
                || player.getAbilities().flying || FrozenControl.active(player)
                || awaitingLanding || player.connection == null) {
            source.sendFailure(Component.literal("请先追踪自己，并在空地执行速度包探针。"));
            return 0;
        }

        capture.sampleSoon();
        double yaw = Math.toRadians(player.getYRot());
        Vec3 velocity = new Vec3(-Math.sin(yaw) * 0.55, 0.65, Math.cos(yaw) * 0.55);
        note(player, "PROBE_PACKET", "requested=%s before=%s", vector(velocity), state(player));
        player.setDeltaMovement(velocity);
        player.hasImpulse = true;
        player.connection.send(new ClientboundSetEntityMotionPacket(player));
        return 1;
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        server = null;
    }
}
