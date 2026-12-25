package com.scp096mod;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.block.BlockState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

public class Scp096Entity extends PathAwareEntity {
    public static final int SIT = 0, RISE = 1, SCREAM = 2, CHASE = 3, ATTACK = 4;

    private static final int RISE_TICKS = 40;
    private static final int SCREAM_TICKS = 718 - RISE_TICKS; // вместе с подъёмом = длина аудио (35.9 с)

    private static final TrackedData<Integer> STATE =
            DataTracker.registerData(Scp096Entity.class, TrackedDataHandlerRegistry.INTEGER);

    private final Set<UUID> targets = new LinkedHashSet<>();
    private int stateTicks;
    /** На клиенте: возраст, в котором началось текущее состояние (для анимации). */
    public int stateStartAge;

    public Scp096Entity(EntityType<? extends Scp096Entity> type, World world) {
        super(type, world);
        setNoGravity(false);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(STATE, SIT);
    }

    @Override
    public void onTrackedDataSet(TrackedData<?> data) {
        super.onTrackedDataSet(data);
        if (STATE.equals(data)) stateStartAge = age;
    }

    public int getScpState() {
        return dataTracker.get(STATE);
    }

    private void setScpState(int state) {
        dataTracker.set(STATE, state);
        stateTicks = 0;
    }

    public boolean isSitting() {
        return getScpState() == SIT;
    }

    public boolean isChasing() {
        return getScpState() == CHASE;
    }

    public boolean hunts(UUID uuid) {
        return targets.contains(uuid);
    }

    public void startChase(UUID uuid) {
        targets.add(uuid);
        setScpState(CHASE);
    }

    public void faceYaw(float yaw) {
        setYaw(yaw);
        setBodyYaw(yaw);
        setHeadYaw(yaw);
    }

    @Override
    public void tick() {
        float yaw = getYaw();
        super.tick();
        if (!(getWorld() instanceof ServerWorld world)) return;

        faceYaw(yaw);
        stateTicks++;
        int state = getScpState();

        if (state != ATTACK) checkWatchers(world);

        switch (state) {
            case RISE -> {
                if (stateTicks >= RISE_TICKS) setScpState(SCREAM);
            }
            case SCREAM -> {
                faceYaw(getYaw() + 4); // кружится, держась за лицо
                if (stateTicks >= SCREAM_TICKS) setScpState(CHASE);
            }
            case CHASE -> chase(world);
            case ATTACK -> {
                if (stateTicks >= 25) {
                    if (targets.isEmpty()) discard();
                    else setScpState(CHASE);
                }
            }
            default -> { }
        }

        // все жертвы погибли по другой причине или вышли
        if (getScpState() == RISE || getScpState() == SCREAM) {
            if (nearestTarget(world) == null) discard();
        }
    }

    /** Кто посмотрел в лицо. */
    private void checkWatchers(ServerWorld world) {
        float rad = (float) Math.toRadians(getYaw());
        Vec3d forward = new Vec3d(-Math.sin(rad), 0, Math.cos(rad));
        boolean sitting = isSitting();
        Vec3d face = getPos()
                .add(forward.multiply(sitting ? 0.55 : 0.15))
                .add(0, sitting ? 1.32 : 2.4, 0);

        for (ServerPlayerEntity player : world.getPlayers()) {
            if (!player.isAlive() || player.isSpectator() || targets.contains(player.getUuid())) continue;
            Vec3d eye = player.getEyePos();
            Vec3d toFace = face.subtract(eye);
            double dist = toFace.length();
            if (dist > 48 || dist < 0.1) continue;
            // игрок должен быть спереди, иначе лица не видно
            if (forward.dotProduct(eye.subtract(face).normalize()) < 0.25) continue;
            double angle = Math.acos(Math.min(1, player.getRotationVec(1f).dotProduct(toFace.normalize())));
            if (angle > Math.atan(0.3 / dist) + 0.02) continue;
            HitResult hit = world.raycast(new RaycastContext(eye, face,
                    RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.NONE, player));
            if (hit.getType() != HitResult.Type.MISS) continue;

            targets.add(player.getUuid());
            player.addCommandTag(Scp096Manager.HUNTED);
            if (sitting) {
                setScpState(RISE);
                return;
            }
        }
    }

    private ServerPlayerEntity nearestTarget(ServerWorld world) {
        ServerPlayerEntity best = null;
        for (UUID uuid : targets) {
            ServerPlayerEntity p = world.getServer().getPlayerManager().getPlayer(uuid);
            if (p == null || !p.isAlive() || p.getWorld() != world) continue;
            if (best == null || squaredDistanceTo(p) < squaredDistanceTo(best)) best = p;
        }
        return best;
    }

    private void chase(ServerWorld world) {
        ServerPlayerEntity target = nearestTarget(world);
        if (target == null) {
            discard();
            return;
        }
        noClip = true;
        setNoGravity(true);

        Vec3d delta = target.getPos().subtract(getPos());
        double dist = delta.length();
        // быстрее любого бега, а издалека ещё быстрее (элитры не спасут)
        double speed = Math.min(3.5, Math.max(0.6, dist * 0.08));
        Vec3d next = dist <= speed ? target.getPos() : getPos().add(delta.multiply(speed / dist));

        if (world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)) {
            smash(world, getPos(), next);
        }

        setVelocity(Vec3d.ZERO);
        setPosition(next);
        if (delta.x != 0 || delta.z != 0) {
            faceYaw((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
        }

        if (squaredDistanceTo(target) < 2.2 * 2.2) {
            kill(world, target);
        }
    }

    private void kill(ServerWorld world, ServerPlayerEntity target) {
        targets.remove(target.getUuid());
        target.removeCommandTag(Scp096Manager.HUNTED);
        // genericKill пробивает броню, творческий режим и тотем бессмертия
        target.damage(world, world.getDamageSources().genericKill(), Float.MAX_VALUE);
        setScpState(ATTACK);
    }

    private void smash(ServerWorld world, Vec3d from, Vec3d to) {
        Vec3d step = to.subtract(from);
        int steps = Math.max(1, (int) Math.ceil(step.length()));
        for (int i = 1; i <= steps; i++) {
            Vec3d p = from.add(step.multiply((double) i / steps));
            Box box = new Box(p.x - 0.8, p.y + 0.1, p.z - 0.8, p.x + 0.8, p.y + 2.8, p.z + 0.8);
            for (BlockPos pos : BlockPos.iterate(
                    BlockPos.ofFloored(box.minX, box.minY, box.minZ),
                    BlockPos.ofFloored(box.maxX, box.maxY, box.maxZ))) {
                BlockState state = world.getBlockState(pos);
                // бедрок и порталы не ломаем, сквозь них он просто проходит
                if (state.isAir() || state.getHardness(world, pos) < 0) continue;
                world.breakBlock(pos, false, this);
            }
        }
    }

    @Override
    public boolean damage(ServerWorld world, DamageSource source, float amount) {
        // неуязвим, кроме команды /kill
        return source.isOf(DamageTypes.GENERIC_KILL) && super.damage(world, source, amount);
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean cannotDespawn() {
        return true;
    }

    @Override
    public boolean canImmediatelyDespawn(double distanceSquared) {
        return false;
    }
}
