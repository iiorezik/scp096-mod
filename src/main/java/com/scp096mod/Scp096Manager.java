package com.scp096mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.block.BlockState;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.structure.StructureStart;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.gen.structure.Structure;

/** Решает, когда и где появляется SCP-096, и не даёт жертве сбежать. */
public final class Scp096Manager {
    /** Метка на игроке: сохраняется в мире, поэтому выход из игры не спасает. */
    public static final String HUNTED = "scp096_hunted";

    private static final class Data {
        int timer = firstDelay();
        Scp096Entity entity;
    }

    private static final Map<UUID, Data> PLAYERS = new HashMap<>();

    private static int firstDelay() {
        return 2400 + (int) (Math.random() * 1200); // 2-3 минуты
    }

    public static void reset() {
        PLAYERS.clear();
    }

    public static void tick(MinecraftServer server) {
        // вышедшие игроки: убрать их SCP и сбросить таймер
        PLAYERS.entrySet().removeIf(e -> {
            if (server.getPlayerManager().getPlayer(e.getKey()) != null) return false;
            Scp096Entity scp = e.getValue().entity;
            if (scp != null) scp.discard();
            return true;
        });

        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            Data data = PLAYERS.computeIfAbsent(player.getUuid(), k -> {
                Data d = new Data();
                if (player.getCommandTags().contains(HUNTED)) d.timer = 200;
                return d;
            });
            if (!player.isAlive()) {
                forget(player);
                player.removeCommandTag(HUNTED); // уже мёртв - охота окончена
                continue;
            }

            Scp096Entity scp = data.entity;
            if (scp != null && scp.isRemoved()) {
                data.entity = scp = null;
                data.timer = player.getCommandTags().contains(HUNTED) ? 100 : 2400;
            }

            if (player.getCommandTags().contains(HUNTED)) {
                Scp096Entity hunter = findHunter(player.getUuid());
                if (hunter == null) {
                    if (scp != null) {
                        data.timer = 200;
                        scp.discard();
                        data.entity = null;
                    }
                    if (--data.timer <= 0) spawnHunter(player, data);
                } else if (hunter.isChasing() && hunter.getWorld() != player.getWorld()) {
                    // жертва ушла в другое измерение: он идёт следом
                    forget(player);
                    hunter.discard();
                    PLAYERS.values().forEach(d -> { if (d.entity == hunter) d.entity = null; });
                    data.timer = 200;
                }
                continue;
            }

            if (player.isSpectator()) continue;

            if (server.getTicks() % 20 == 0 && enterLab(player, data)) continue;

            if (scp == null) {
                if (--data.timer <= 0) {
                    if (!spawnSitting(player, data)) data.timer = 100;
                }
            } else if (scp.isSitting()
                    && (scp.age > 2400 || scp.getWorld() != player.getWorld() || scp.squaredDistanceTo(player) > 48 * 48)) {
                // на него не посмотрели: исчезает и придёт снова через пару минут
                scp.discard();
                data.entity = null;
                data.timer = 2400;
            }
        }
    }

    private static Scp096Entity findHunter(UUID target) {
        for (Data d : PLAYERS.values()) {
            if (d.entity != null && !d.entity.isRemoved() && d.entity.hunts(target)) return d.entity;
        }
        return null;
    }

    public static void force(ServerPlayerEntity player) {
        Data data = PLAYERS.computeIfAbsent(player.getUuid(), k -> new Data());
        if (data.entity != null) data.entity.discard();
        data.entity = null;
        if (!spawnSitting(player, data)) data.timer = 20;
    }

    private static boolean spawnSitting(ServerPlayerEntity player, Data data) {
        ServerWorld world = player.getServerWorld();
        Random random = world.getRandom();
        for (int attempt = 0; attempt < 60; attempt++) {
            // сбоку или за спиной, чтобы встреча была случайной
            double angle = Math.toRadians(player.getYaw() + 70 + random.nextInt(220));
            double dist = 6 + random.nextDouble() * 8;
            int x = (int) Math.floor(player.getX() - Math.sin(angle) * dist);
            int z = (int) Math.floor(player.getZ() + Math.cos(angle) * dist);
            for (int y = player.getBlockY() + 5; y >= player.getBlockY() - 8; y--) {
                BlockPos pos = new BlockPos(x, y, z);
                if (!world.isChunkLoaded(pos) || !isFree(world, pos) || !isFree(world, pos.up())) continue;
                BlockState below = world.getBlockState(pos.down());
                if (below.getCollisionShape(world, pos.down()).isEmpty()) continue;
                Vec3d at = new Vec3d(x + 0.5, y, z + 0.5);
                float yaw = (float) Math.toDegrees(Math.atan2(-(player.getX() - at.x), player.getZ() - at.z));
                Scp096Entity scp = new Scp096Entity(Scp096Mod.SCP096, world);
                scp.refreshPositionAndAngles(at.x, at.y, at.z, yaw, 0);
                scp.faceYaw(yaw);
                world.spawnEntity(scp);
                data.entity = scp;
                return true;
            }
        }
        return false;
    }

    private static boolean isFree(ServerWorld world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        return state.getCollisionShape(world, pos).isEmpty() && !state.getFluidState().isIn(net.minecraft.registry.tag.FluidTags.LAVA);
    }

    private static final TagKey<Structure> LABS = TagKey.of(RegistryKeys.STRUCTURE, Scp096Mod.id("labs"));

    /** Игрок впервые зашёл в лабораторию: скромник появляется внутри. */
    private static boolean enterLab(ServerPlayerEntity player, Data data) {
        ServerWorld world = player.getServerWorld();
        StructureStart lab = world.getStructureAccessor().getStructureContaining(player.getBlockPos(), LABS);
        if (!lab.hasChildren()) return false;

        BlockBox box = lab.getBoundingBox();
        String visited = "scp096_lab;" + box.getMinX() + ";" + box.getMinZ();
        if (player.getCommandTags().contains(visited)) return false;

        // свободное место на полу, подальше от игрока
        BlockPos best = null;
        for (int x = box.getMinX() + 1; x < box.getMaxX(); x++) {
            for (int z = box.getMinZ() + 1; z < box.getMaxZ(); z++) {
                BlockPos pos = new BlockPos(x, box.getMinY() + 1, z);
                if (!isFree(world, pos) || !isFree(world, pos.up())) continue;
                if (world.getBlockState(pos.down()).getCollisionShape(world, pos.down()).isEmpty()) continue;
                if (best == null || pos.getSquaredDistance(player.getBlockPos()) > best.getSquaredDistance(player.getBlockPos())) {
                    best = pos;
                }
            }
        }
        if (best == null) return false;

        if (data.entity != null) data.entity.discard();
        double x = best.getX() + 0.5;
        double z = best.getZ() + 0.5;
        float yaw = (float) Math.toDegrees(Math.atan2(-(player.getX() - x), player.getZ() - z));
        Scp096Entity scp = new Scp096Entity(Scp096Mod.SCP096, world);
        scp.refreshPositionAndAngles(x, best.getY(), z, yaw, 0);
        scp.faceYaw(yaw);
        world.spawnEntity(scp);
        data.entity = scp;
        player.addCommandTag(visited);
        return true;
    }

    private static final String AT = "scp096_at;";

    private static void forget(ServerPlayerEntity player) {
        player.getCommandTags().removeIf(tag -> tag.startsWith(AT));
    }

    /** Запоминает, где бежит преследователь, чтобы после перезахода он продолжил оттуда. */
    public static void remember(ServerPlayerEntity player, Scp096Entity scp) {
        forget(player);
        player.addCommandTag(AT + scp.getWorld().getRegistryKey().getValue() + ";"
                + scp.getBlockX() + ";" + scp.getBlockY() + ";" + scp.getBlockZ());
    }

    private static void spawnHunter(ServerPlayerEntity player, Data data) {
        ServerWorld world = player.getServerWorld();
        double angle = world.getRandom().nextDouble() * Math.PI * 2;
        double x = player.getX() + Math.cos(angle) * 64;
        double y = player.getY();
        double z = player.getZ() + Math.sin(angle) * 64;
        String dimension = world.getRegistryKey().getValue().toString();
        for (String tag : player.getCommandTags()) {
            String[] p = tag.split(";");
            if (tag.startsWith(AT) && p[1].equals(dimension)) {
                x = Integer.parseInt(p[2]) + 0.5;
                y = Integer.parseInt(p[3]);
                z = Integer.parseInt(p[4]) + 0.5;
            }
        }
        world.getChunk(((int) Math.floor(x)) >> 4, ((int) Math.floor(z)) >> 4);
        Scp096Entity scp = new Scp096Entity(Scp096Mod.SCP096, world);
        scp.refreshPositionAndAngles(x, y, z, 0, 0);
        scp.startChase(player.getUuid());
        if (world.spawnEntity(scp)) data.entity = scp;
        else data.timer = 20;
    }
}
