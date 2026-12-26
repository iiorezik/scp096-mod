package com.scp173;

import net.minecraft.entity.Entity;
import net.minecraft.block.BlockState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

public class Scp173Entity extends PathAwareEntity {
    private boolean frozen;
    private boolean claimed;
    private float frozenYaw;
    private int puddleTimer = 20 * 30;

    public Scp173Entity(EntityType<? extends PathAwareEntity> type, World world) {
        super(type, world);
        setPersistent();
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.MAX_HEALTH, 100)
                .add(EntityAttributes.MOVEMENT_SPEED, 0.6)
                .add(EntityAttributes.FOLLOW_RANGE, 64)
                .add(EntityAttributes.STEP_HEIGHT, 1.0)
                .add(EntityAttributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    @Override
    protected void mobTick(ServerWorld world) {
        super.mobTick(world);

        // В мире только один SCP-173: новый занимает место старого
        Scp173State state = Scp173State.get(world.getServer());
        if (!claimed) {
            state.claim(getUuid());
            claimed = true;
        } else if (!getUuid().equals(state.current())) {
            discard();
            return;
        }

        boolean seen = Vision.anyoneSees(world, getPos(), this);
        if (seen && !frozen) frozenYaw = getYaw();
        frozen = seen;

        if (--puddleTimer <= 0) {
            // раз в 30-60 секунд оставляет под собой лужу
            puddleTimer = random.nextBetween(20 * 30, 20 * 60);
            leavePuddle(world);
        }

        // Житель в том же чанке важнее игрока
        LivingEntity target = villagerInChunk(world);
        if (target == null) target = Scp173Manager.nearestTarget(world, getPos());
        if (frozen || target == null) {
            getNavigation().stop();
            return;
        }

        if (squaredDistanceTo(target) < 1.8 * 1.8 && canSee(target)) {
            snapNeck(world, target);
            return;
        }
        getNavigation().startMovingTo(target, 1.0);
        getLookControl().lookAt(target, 90, 90);
        if (age % 8 == 0 && getVelocity().horizontalLengthSquared() > 0.001) {
            playSound(SoundEvents.BLOCK_GRINDSTONE_USE, 0.6f, 0.5f);
        }
    }

    private LivingEntity villagerInChunk(ServerWorld world) {
        LivingEntity best = null;
        for (VillagerEntity villager : world.getEntitiesByClass(VillagerEntity.class,
                getBoundingBox().expand(16, 24, 16),
                v -> v.isAlive() && v.getChunkPos().equals(getChunkPos()))) {
            if (best == null || squaredDistanceTo(villager) < squaredDistanceTo(best)) best = villager;
        }
        return best;
    }

    private void leavePuddle(ServerWorld world) {
        BlockPos pos = getBlockPos();
        BlockState puddle = Scp173Mod.PUDDLE.getDefaultState();
        if (world.getBlockState(pos).isAir() && puddle.canPlaceAt(world, pos)) {
            world.setBlockState(pos, puddle);
            world.playSound(null, pos, SoundEvents.BLOCK_SLIME_BLOCK_PLACE, SoundCategory.HOSTILE, 0.7f, 0.6f);
        }
    }

    private void snapNeck(ServerWorld world, LivingEntity target) {
        DamageSource source = new DamageSource(world.getRegistryManager()
                .getOrThrow(net.minecraft.registry.RegistryKeys.DAMAGE_TYPE)
                .getOrThrow(Scp173Mod.NECK_SNAP), this);
        if (target.damage(world, source, 1000f)) {
            world.playSound(null, target.getBlockPos(), SoundEvents.ENTITY_TURTLE_EGG_CRACK,
                    SoundCategory.HOSTILE, 2.0f, 0.6f);
        }
    }

    /** Пока на статую смотрят, она не двигается и не поворачивается (но может упасть). */
    @Override
    public void travel(Vec3d input) {
        if (!getWorld().isClient && frozen) {
            setVelocity(0, Math.min(getVelocity().y, 0), 0);
            setYaw(frozenYaw);
            setBodyYaw(frozenYaw);
            setHeadYaw(frozenYaw);
            super.travel(Vec3d.ZERO);
            return;
        }
        super.travel(input);
    }

    // --- неуязвимость: действует только /kill и падение в бездну ---
    @Override
    public boolean damage(ServerWorld world, DamageSource source, float amount) {
        if (source.isOf(DamageTypes.GENERIC_KILL) || source.isOf(DamageTypes.OUT_OF_WORLD)) {
            return super.damage(world, source, amount);
        }
        return false;
    }

    @Override
    public boolean canHaveStatusEffect(StatusEffectInstance effect) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void pushAwayFrom(Entity entity) {
    }

    @Override
    protected boolean canStartRiding(Entity entity) {
        return false;
    }

    @Override
    public boolean canBeLeashed() {
        return false;
    }

    @Override
    public boolean canImmediatelyDespawn(double distanceSquared) {
        return false;
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putBoolean("Claimed", claimed);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        claimed = nbt.getBoolean("Claimed");
    }
}
