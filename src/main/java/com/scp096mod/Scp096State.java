package com.scp096mod;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;

/** Сохраняется вместе с миром: SCP-096 появляется только один раз. */
public class Scp096State extends PersistentState {
    public boolean spawned;
    public int generation;      // номер "настоящего" SCP-096, копии удаляются
    public boolean active;      // он в погоне и его чанк надо держать загруженным
    public String dimension = "minecraft:overworld";
    public int chunkX;
    public int chunkZ;

    private static final Type<Scp096State> TYPE = new Type<>(Scp096State::new, Scp096State::read, null);

    public static Scp096State get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(TYPE, "scp096");
    }

    private static Scp096State read(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        Scp096State state = new Scp096State();
        state.spawned = nbt.getBoolean("spawned");
        state.generation = nbt.getInt("generation");
        state.active = nbt.getBoolean("active");
        state.dimension = nbt.getString("dimension");
        state.chunkX = nbt.getInt("chunkX");
        state.chunkZ = nbt.getInt("chunkZ");
        return state;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        nbt.putBoolean("spawned", spawned);
        nbt.putInt("generation", generation);
        nbt.putBoolean("active", active);
        nbt.putString("dimension", dimension);
        nbt.putInt("chunkX", chunkX);
        nbt.putInt("chunkZ", chunkZ);
        return nbt;
    }
}
