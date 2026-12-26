package com.scp173.client;

import com.scp173.BlinkPayload;
import com.scp173.Scp173Mod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.minecraft.client.render.RenderLayer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;

public class Scp173Client implements ClientModInitializer {
    private static int blinkTicks;

    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(Scp173Mod.SCP173, Scp173Renderer::new);
        BlockRenderLayerMap.INSTANCE.putBlock(Scp173Mod.PUDDLE, RenderLayer.getCutout());
        ClientPlayNetworking.registerGlobalReceiver(BlinkPayload.ID,
                (payload, context) -> blinkTicks = payload.ticks());
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (blinkTicks > 0 && !client.isPaused()) blinkTicks--;
        });
        HudRenderCallback.EVENT.register((context, tickCounter) -> {
            if (blinkTicks > 0) {
                context.fill(0, 0, context.getScaledWindowWidth(), context.getScaledWindowHeight(), 0xFF000000);
            }
        });
    }
}
