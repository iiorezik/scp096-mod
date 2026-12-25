package com.scp096mod;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.command.CommandManager;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

public class Scp096Mod implements ModInitializer {
    public static final String ID = "scp096";

    public static final RegistryKey<EntityType<?>> KEY = RegistryKey.of(RegistryKeys.ENTITY_TYPE, id("scp096"));
    public static final EntityType<Scp096Entity> SCP096 = Registry.register(Registries.ENTITY_TYPE, KEY,
            EntityType.Builder.<Scp096Entity>create(Scp096Entity::new, SpawnGroup.MONSTER)
                    .dimensions(0.8f, 2.6f)
                    .maxTrackingRange(8)
                    .trackingTickInterval(1)
                    .disableSaving()
                    .build(KEY));

    public static final SoundEvent CRY = sound("cry");
    public static final SoundEvent SCREAM = sound("scream");
    public static final SoundEvent RUN = sound("run");

    public static Identifier id(String path) {
        return Identifier.of(ID, path);
    }

    private static SoundEvent sound(String name) {
        return Registry.register(Registries.SOUND_EVENT, id(name), SoundEvent.of(id(name)));
    }

    @Override
    public void onInitialize() {
        FabricDefaultAttributeRegistry.register(SCP096, MobEntity.createMobAttributes());
        ServerTickEvents.END_SERVER_TICK.register(Scp096Manager::tick);
        ServerLifecycleEvents.SERVER_STARTING.register(server -> Scp096Manager.reset());
        // /scp096 - появление рядом сразу (для проверки, нужны читы)
        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) ->
                dispatcher.register(CommandManager.literal("scp096")
                        .requires(source -> source.hasPermissionLevel(2))
                        .executes(ctx -> {
                            Scp096Manager.force(ctx.getSource().getPlayerOrThrow());
                            return 1;
                        })));
    }
}
