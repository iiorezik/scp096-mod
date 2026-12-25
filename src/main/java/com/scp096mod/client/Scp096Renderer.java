package com.scp096mod.client;

import com.scp096mod.Scp096Entity;
import com.scp096mod.Scp096Mod;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

public class Scp096Renderer extends EntityRenderer<Scp096Entity, Scp096Renderer.State> {
    private static final Identifier TEXTURE = Scp096Mod.id("textures/entity/scp096.png");

    public static class State extends EntityRenderState {
        float yaw;
        float time;
        int scpState;
    }

    public Scp096Renderer(EntityRendererFactory.Context context) {
        super(context);
        this.shadowRadius = 0.5f;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void updateRenderState(Scp096Entity entity, State state, float tickDelta) {
        super.updateRenderState(entity, state, tickDelta);
        state.yaw = MathHelper.lerpAngleDegrees(tickDelta, entity.prevYaw, entity.getYaw());
        state.scpState = entity.getScpState();
        state.time = Math.max(0, entity.age - entity.stateStartAge + tickDelta);
    }

    @Override
    protected Box getBoundingBox(Scp096Entity entity) {
        return super.getBoundingBox(entity).expand(1.5, 0.8, 1.5);
    }

    @Override
    public void render(State state, MatrixStack matrices, VertexConsumerProvider consumers, int light) {
        matrices.push();
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-state.yaw));
        // анимации: 0 сидит, 1 встаёт, 2 кричит, 3 бежит, 4 удар (кадры = тики)
        Scp096Model.get().render(state.scpState, state.time,
                state.scpState != Scp096Entity.RISE && state.scpState != Scp096Entity.ATTACK,
                matrices.peek(), consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(TEXTURE)), light);
        matrices.pop();
        super.render(state, matrices, consumers, light);
    }
}
