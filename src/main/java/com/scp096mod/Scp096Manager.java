package com.scp096mod;

import net.minecraft.block.BlockState;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.Random;

/** Один SCP-096 на весь мир. */
public final class Scp096Manager {
    private static int timer;

    public static void reset() {
        timer = 100; // через 5 секунд после входа в новый мир
    }

    public static void tick(MinecraftServer server) {
        Scp096State state = Scp096State.get(server);

        if (!state.spawned) {
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                if (!player.isAlive() || player.isSpectator()) continue;
                if (--timer <= 0 && !spawnNear(player)) timer = 40;
                break;
            }
            return;
        }

        // пока идёт погоня, его чанк не выгружается
        if (state.active && server.getTicks() % 20 == 0) {
            ServerWorld world = server.getWorld(RegistryKey.of(RegistryKeys.WORLD, Identifier.of(state.dimension)));
            if (world != null) {
                ChunkPos chunk = new ChunkPos(state.chunkX, state.chunkZ);
                world.getChunkManager().addTicket(Scp096Entity.TICKET, chunk, 3, chunk);
            }
        }
    }

    /** Сажает SCP-096 рядом с игроком, боком к нему, чтобы тот заметил его, но не увидел лицо сразу. */
    public static boolean spawnNear(ServerPlayerEntity player) {
        ServerWorld world = player.getServerWorld();
        Random random = world.getRandom();
        ChunkPos chunk = player.getChunkPos();
        for (int attempt = 0; attempt < 200; attempt++) {
            double angle = Math.toRadians(player.getYaw() - 50 + random.nextInt(100));
            double dist = 4 + random.nextDouble() * 8;
            int x = (int) Math.floor(player.getX() - Math.sin(angle) * dist);
            int z = (int) Math.floor(player.getZ() + Math.cos(angle) * dist);
            // сначала пробуем тот же чанк, что и у игрока
            if (attempt < 100 && ((x >> 4) != chunk.x || (z >> 4) != chunk.z)) continue;
            for (int y = player.getBlockY() + 5; y >= player.getBlockY() - 8; y--) {
                BlockPos pos = new BlockPos(x, y, z);
                if (!isFree(world, pos) || !isFree(world, pos.up())) continue;
                BlockState below = world.getBlockState(pos.down());
                if (below.getCollisionShape(world, pos.down()).isEmpty()) continue;

                float toPlayer = (float) Math.toDegrees(Math.atan2(-(player.getX() - x - 0.5), player.getZ() - z - 0.5));
                Scp096State state = Scp096State.get(player.server);
                Scp096Entity scp = new Scp096Entity(Scp096Mod.SCP096, world);
                scp.refreshPositionAndAngles(x + 0.5, y, z + 0.5, toPlayer + 90, 0);
                scp.faceYaw(toPlayer + 90);
                scp.generation = ++state.generation;
                state.active = false;
                if (!world.spawnEntity(scp)) return false;
                state.spawned = true;
                state.markDirty();
                return true;
            }
        }
        return false;
    }

    private static boolean isFree(ServerWorld world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        return state.getCollisionShape(world, pos).isEmpty() && !state.getFluidState().isIn(FluidTags.LAVA);
    }
}
