package com.scp096mod.client;

import com.scp096mod.Scp096Entity;
import com.scp096mod.Scp096Mod;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;

public class Scp096Client implements ClientModInitializer {
    private final Map<Entity, Scp096Sound> sounds = new HashMap<>();

    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(Scp096Mod.SCP096, Scp096Renderer::new);
        ClientTickEvents.END_CLIENT_TICK.register(this::tickSounds);
    }

    private void tickSounds(MinecraftClient client) {
        if (client.world == null) {
            sounds.clear();
            return;
        }
        sounds.entrySet().removeIf(e -> {
            if (!e.getKey().isRemoved() && e.getKey().getWorld() == client.world) return false;
            e.getValue().stop();
            return true;
        });
        for (Entity entity : client.world.getEntities()) {
            if (!(entity instanceof Scp096Entity scp)) continue;
            int kind = Scp096Sound.kindFor(scp.getScpState());
            Scp096Sound current = sounds.get(scp);
            if (current != null && current.kind == kind) continue;
            if (current != null) current.stop();
            if (kind < 0) {
                sounds.remove(scp);
                continue;
            }
            Scp096Sound next = new Scp096Sound(scp, kind);
            sounds.put(scp, next);
            client.getSoundManager().play(next);
        }
    }
}
