package com.scp096mod;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.block.BlockState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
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

    // билет сам пропадает через 2 секунды после того, как SCP ушёл из чанка
    static final ChunkTicketType<ChunkPos> TICKET =
            ChunkTicketType.create("scp096", Comparator.comparingLong(ChunkPos::toLong), 40);

    private final Set<UUID> targets = new LinkedHashSet<>();
    private int stateTicks;
    /** На клиенте: возраст, в котором началось текущее состояние (для анимации). */
    public int stateStartAge;
    int generation;
    private Vec3d home;          // место, где он сидит
    private float homeYaw;
    private String homeDimension;
    private int waitTicks;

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

        Scp096State saved = Scp096State.get(world.getServer());
        if (generation != saved.generation) { // старая копия
            discard();
            return;
        }
        if (!isLeashed()) faceYaw(yaw); // на поводке поворачивается сам
        stateTicks++;
        int state = getScpState();

        if (state != ATTACK) checkWatchers(world);

        switch (state) {
            case RISE -> {
                if (stateTicks >= RISE_TICKS) setScpState(SCREAM);
            }
            case SCREAM -> {
                if (stateTicks >= SCREAM_TICKS) setScpState(CHASE);
            }
            case CHASE -> chase(world);
            case ATTACK -> {
                if (stateTicks >= 25) {
                    if (targets.isEmpty()) goHome(world);
                    else setScpState(CHASE);
                }
            }
            default -> { }
        }

        if (isRemoved()) return;

        // жертва умерла по другой причине
        targets.removeIf(uuid -> {
            ServerPlayerEntity p = world.getServer().getPlayerManager().getPlayer(uuid);
            return p != null && !p.isAlive();
        });
        state = getScpState();
        if (state != SIT && state != ATTACK && targets.isEmpty()) {
            goHome(world);
            return;
        }

        if (state == SIT) {
            home = getPos();
            homeYaw = getYaw();
            homeDimension = world.getRegistryKey().getValue().toString();
        } else {
            keepLoaded(world);
        }
        remember(saved, world);
    }

    private void remember(Scp096State saved, ServerWorld world) {
        boolean active = getScpState() != SIT;
        String dimension = world.getRegistryKey().getValue().toString();
        ChunkPos chunk = getChunkPos();
        if (active != saved.active || !dimension.equals(saved.dimension)
                || chunk.x != saved.chunkX || chunk.z != saved.chunkZ) {
            saved.active = active;
            saved.dimension = dimension;
            saved.chunkX = chunk.x;
            saved.chunkZ = chunk.z;
            saved.markDirty();
        }
    }

    /** Садится обратно на своё место. */
    private void goHome(ServerWorld world) {
        targets.clear();
        setScpState(SIT);
        noClip = false;
        setNoGravity(false);
        setVelocity(Vec3d.ZERO);
        if (home == null) return;

        ServerWorld destination = world;
        for (ServerWorld other : world.getServer().getWorlds()) {
            if (other.getRegistryKey().getValue().toString().equals(homeDimension)) destination = other;
        }
        destination.getChunk(((int) Math.floor(home.x)) >> 4, ((int) Math.floor(home.z)) >> 4);
        if (destination == world) {
            refreshPositionAndAngles(home.x, home.y, home.z, homeYaw, 0);
            faceYaw(homeYaw);
            remember(Scp096State.get(world.getServer()), world);
        } else {
            relocate(destination, home.x, home.y, home.z, homeYaw);
        }
    }

    /** Переход в другое измерение: создаём копию там, а эту убираем. */
    private void relocate(ServerWorld destination, double x, double y, double z, float yaw) {
        destination.getChunk(((int) Math.floor(x)) >> 4, ((int) Math.floor(z)) >> 4);
        NbtCompound data = new NbtCompound();
        writeCustomDataToNbt(data);
        Scp096State saved = Scp096State.get(destination.getServer());
        Scp096Entity copy = new Scp096Entity(Scp096Mod.SCP096, destination);
        copy.readCustomDataFromNbt(data);
        copy.refreshPositionAndAngles(x, y, z, yaw, 0);
        copy.faceYaw(yaw);
        copy.generation = saved.generation + 1;
        if (!destination.spawnEntity(copy)) return;
        saved.generation = copy.generation;
        saved.markDirty();
        copy.remember(saved, destination);
        discard();
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("ScpState", getScpState());
        nbt.putInt("ScpStateTicks", stateTicks);
        nbt.putInt("ScpGeneration", generation);
        nbt.putString("ScpTargets", targets.stream().map(UUID::toString).collect(Collectors.joining(",")));
        if (home != null) {
            nbt.putDouble("HomeX", home.x);
            nbt.putDouble("HomeY", home.y);
            nbt.putDouble("HomeZ", home.z);
            nbt.putFloat("HomeYaw", homeYaw);
            nbt.putString("HomeDimension", homeDimension);
        }
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        setScpState(nbt.getInt("ScpState"));
        stateTicks = nbt.getInt("ScpStateTicks");
        generation = nbt.getInt("ScpGeneration");
        targets.clear();
        for (String id : nbt.getString("ScpTargets").split(",")) {
            if (!id.isEmpty()) targets.add(UUID.fromString(id));
        }
        if (nbt.contains("HomeX")) {
            home = new Vec3d(nbt.getDouble("HomeX"), nbt.getDouble("HomeY"), nbt.getDouble("HomeZ"));
            homeYaw = nbt.getFloat("HomeYaw");
            homeDimension = nbt.getString("HomeDimension");
        }
    }

    /** Поводок можно накинуть, только пока он спокойно сидит. */
    @Override
    public boolean canBeLeashed() {
        return isSitting();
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
            if (sitting) {
                if (isLeashed()) detachLeash();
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
            followToOtherDimension(world); // или ждёт, пока жертва вернётся в игру
            return;
        }
        waitTicks = 0;
        noClip = true;
        setNoGravity(true);

        Vec3d delta = target.getPos().subtract(getPos());
        Vec3d next = nextPosition(world, delta);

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

    private void followToOtherDimension(ServerWorld world) {
        for (UUID uuid : targets) {
            ServerPlayerEntity p = world.getServer().getPlayerManager().getPlayer(uuid);
            if (p == null || !p.isAlive() || p.getWorld() == world) continue;
            if (++waitTicks >= 200) {
                waitTicks = 0;
                double angle = random.nextDouble() * Math.PI * 2;
                relocate(p.getServerWorld(), p.getX() + Math.cos(angle) * 64, p.getY(),
                        p.getZ() + Math.sin(angle) * 64, 0);
            }
            return;
        }
    }

    /** Бежит по земле; вода его не держит, поэтому идёт по дну. */
    private Vec3d nextPosition(ServerWorld world, Vec3d delta) {
        double dist = delta.length();
        double speed = Math.min(1.5, Math.max(0.6, dist * 0.05));
        double flat = Math.sqrt(delta.x * delta.x + delta.z * delta.z);

        // вплотную: прыгает или всплывает прямо к жертве
        if (flat < 5) {
            return dist <= speed ? getPos().add(delta) : getPos().add(delta.multiply(speed / dist));
        }

        double x = getX() + delta.x / flat * speed;
        double z = getZ() + delta.z / flat * speed;
        double y = getY();
        boolean supported = floorBelow(world, getX(), y, getZ(), 1.2) != null;

        if (supported && delta.y > 1) {
            y += Math.min(speed, delta.y * speed / flat + 0.2); // поднимается вслед за жертвой
        } else {
            Double floor = floorBelow(world, x, y + 1.1, z, 2.0);
            if (floor != null) {
                y = floor; // ступеньки и неровности
            } else if (floorBelow(world, x, y, z, 64) != null) {
                y -= 0.8; // падает или тонет, пока не встанет на дно
            }
        }
        return new Vec3d(x, y, z);
    }

    /** Высота верха ближайшего твёрдого блока под точкой. Вода полом не считается. */
    private Double floorBelow(ServerWorld world, double x, double y, double z, double depth) {
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int by = (int) Math.floor(y - 0.01); by >= Math.floor(y - depth) && by >= world.getBottomY(); by--) {
            pos.set((int) Math.floor(x), by, (int) Math.floor(z));
            if (!world.getBlockState(pos).getCollisionShape(world, pos).isEmpty()) return by + 1.0;
        }
        return null;
    }

    /** Держит чанки вокруг себя загруженными, чтобы бежать издалека. */
    private void keepLoaded(ServerWorld world) {
        ChunkPos chunk = getChunkPos();
        world.getChunkManager().addTicket(TICKET, chunk, 3, chunk);
    }

    private void kill(ServerWorld world, ServerPlayerEntity target) {
        targets.remove(target.getUuid());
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
