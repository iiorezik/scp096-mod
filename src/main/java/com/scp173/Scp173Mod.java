package com.scp173;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.damage.DamageType;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;

public class Scp173Mod implements ModInitializer {
    public static final String ID = "scp173";

    public static final RegistryKey<EntityType<?>> ENTITY_KEY =
            RegistryKey.of(RegistryKeys.ENTITY_TYPE, id("scp173"));
    public static final EntityType<Scp173Entity> SCP173 = Registry.register(Registries.ENTITY_TYPE, ENTITY_KEY,
            EntityType.Builder.create(Scp173Entity::new, SpawnGroup.MISC)
                    .dimensions(0.7f, 1.98f)
                    .eyeHeight(1.75f)
                    .makeFireImmune()
                    .maxTrackingRange(8)
                    .build(ENTITY_KEY));

    public static final RegistryKey<DamageType> NECK_SNAP =
            RegistryKey.of(RegistryKeys.DAMAGE_TYPE, id("neck_snap"));

    public static final RegistryKey<Block> PUDDLE_KEY = RegistryKey.of(RegistryKeys.BLOCK, id("puddle"));
    public static final Block PUDDLE = Registry.register(Registries.BLOCK, PUDDLE_KEY,
            new PuddleBlock(AbstractBlock.Settings.create()
                    .registryKey(PUDDLE_KEY)
                    .noCollision()
                    .nonOpaque()
                    .strength(-1.0f, 3600000.0f)
                    .dropsNothing()
                    .sounds(BlockSoundGroup.SLIME)));

    public static Identifier id(String path) {
        return Identifier.of(ID, path);
    }

    @Override
    public void onInitialize() {
        FabricDefaultAttributeRegistry.register(SCP173, Scp173Entity.createAttributes());

        RegistryKey<Item> eggKey = RegistryKey.of(RegistryKeys.ITEM, id("scp173_spawn_egg"));
        Item egg = Registry.register(Registries.ITEM, eggKey,
                new SpawnEggItem(SCP173, new Item.Settings().registryKey(eggKey)));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.SPAWN_EGGS).register(entries -> entries.add(egg));

        RegistryKey<Item> mopKey = RegistryKey.of(RegistryKeys.ITEM, id("mop"));
        Item mop = Registry.register(Registries.ITEM, mopKey,
                new Item(new Item.Settings().registryKey(mopKey).maxCount(1)));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(entries -> entries.add(mop));

        PayloadTypeRegistry.playS2C().register(BlinkPayload.ID, BlinkPayload.CODEC);
        ServerTickEvents.END_SERVER_TICK.register(Scp173Manager::tick);
    }
}
