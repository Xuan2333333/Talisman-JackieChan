package net.talisman.talismanjackiechan.entity;

import net.minecraftforge.network.PlayMessages;
import net.talisman.talismanjackiechan.init.TalismanJackiechanModEntities;
import net.talisman.talismanjackiechan.init.TalismanEffects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class ScrollProjectileEntity extends Projectile {

    public enum ScrollType { PARALYSIS, ENERGY }

    private static final EntityDataAccessor<Integer> DATA_TYPE =
            SynchedEntityData.defineId(ScrollProjectileEntity.class, EntityDataSerializers.INT);

    private int life = 0;
    private static final int MAX_LIFE = 100;

    private static final double PARALYSIS_SPEED = 0.9;
    private static final double MAX_SUBSTEP = 0.4;
    private static final double ENTITY_HIT_INFLATE = 0.35;

    public ScrollProjectileEntity(EntityType<? extends ScrollProjectileEntity> type, Level level) {
        super(type, level);
    }

    public ScrollProjectileEntity(Level level, LivingEntity owner, ScrollType type) {
        this(TalismanJackiechanModEntities.SCROLL_PROJECTILE.get(), level);
        this.setOwner(owner);
        this.setScrollType(type);
        this.setPos(owner.getX(), owner.getEyeY() - 0.2, owner.getZ());
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_TYPE, 0);
    }

    public ScrollType getScrollType() {
        int idx = Math.max(0, Math.min(ScrollType.values().length - 1, this.entityData.get(DATA_TYPE)));
        return ScrollType.values()[idx];
    }

    public void setScrollType(ScrollType type) {
        this.entityData.set(DATA_TYPE, type.ordinal());
    }

    @Override
    public void tick() {
        super.tick();

        switch (getScrollType()) {
            case ENERGY -> tickEnergyBeam();
            case PARALYSIS -> {

                if (!this.level().isClientSide) {
                    tickParalysis();
                }
            }
        }
    }

    private void tickEnergyBeam() {
        if (!(this.getOwner() instanceof LoPeiEntity owner) || !owner.isAlive()) {
            this.discard();
            return;
        }
        if (owner.getCombatAction() != LoPeiEntity.ActiveAction.ENERGY
                || owner.getCombatPhase() != LoPeiEntity.ActionPhase.HOLD) {
            this.discard();
            return;
        }

        Vec3 look = owner.getLookAngle();
        this.setPos(owner.getEyePosition().add(look.scale(0.5)));
        this.setYRot(owner.getYRot());
        this.setXRot(owner.getXRot());
        this.setDeltaMovement(Vec3.ZERO);

        if (!this.level().isClientSide && this.life % 2 == 0) {
            doBeamDamage(owner);
        }

        if (++this.life > MAX_LIFE) this.discard();
    }

    private void tickParalysis() {
        if (this.getOwner() instanceof Mob shooter) {
            LivingEntity tgt = shooter.getTarget();
            if (tgt != null && tgt.isAlive()) {
                Vec3 aim = tgt.position().add(0, tgt.getBbHeight() * 0.5, 0);
                Vec3 dir = aim.subtract(this.position()).normalize();
                this.setDeltaMovement(dir.scale(PARALYSIS_SPEED));
                float yaw = (float) (Math.atan2(dir.z, dir.x) * (180D / Math.PI)) - 90.0F;
                float pitch = (float) -(Math.atan2(dir.y,
                        Math.sqrt(dir.x * dir.x + dir.z * dir.z)) * (180D / Math.PI));
                this.setYRot(yaw);
                this.setXRot(pitch);
            }
        }

        if (++this.life > MAX_LIFE) {
            this.discard();
            return;
        }

        Vec3 delta = this.getDeltaMovement();
        int steps = Math.max(1, Mth.ceil(delta.length() / MAX_SUBSTEP));
        Vec3 step = delta.scale(1.0 / steps);
        for (int i = 0; i < steps; i++) {
            Vec3 from = this.position();
            Vec3 to = from.add(step);
            if (this.sweepStep(from, to)) return;
            this.setPos(to.x, to.y, to.z);
        }
    }

    private boolean sweepStep(Vec3 from, Vec3 to) {
        BlockHitResult blockHit = this.level().clip(new ClipContext(
                from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 end = blockHit.getType() == HitResult.Type.MISS ? to : blockHit.getLocation();

        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                this.level(), this, from, end,
                this.getBoundingBox().expandTowards(end.subtract(from)).inflate(ENTITY_HIT_INFLATE),
                this::canHitEntity);

        if (entityHit != null) {
            Vec3 loc = entityHit.getLocation();
            this.setPos(loc.x, loc.y, loc.z);
            this.onHitEntity(entityHit);
            return true;
        }

        if (blockHit.getType() != HitResult.Type.MISS) {
            this.setPos(end.x, end.y, end.z);
            this.onHitBlock(blockHit);
            return true;
        }

        return false;
    }

    private void doBeamDamage(LoPeiEntity owner) {
        Vec3 dir = owner.getLookAngle();
        Vec3 start = owner.getEyePosition().add(dir.scale(0.5));
        Vec3 end = start.add(dir.scale(30.0));

        BlockHitResult blockHit = this.level().clip(new ClipContext(
                start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 effectiveEnd = blockHit.getType() == HitResult.Type.MISS ? end : blockHit.getLocation();

        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                this.level(), this, start, effectiveEnd,
                this.getBoundingBox().expandTowards(effectiveEnd.subtract(start)).inflate(1.0),
                this::canHitEntity
        );

        if (entityHit != null) {
            onHitEntity(entityHit);
            return;
        }

        if (blockHit.getType() != HitResult.Type.MISS) {
            Vec3 loc = blockHit.getLocation();
            this.level().explode(this, loc.x, loc.y, loc.z,
                    1.5F, false, Level.ExplosionInteraction.NONE);
            this.discard();
        }
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        if (!super.canHitEntity(target)) return false;
        return target != this.getOwner();
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        if (this.level().isClientSide) return;

        Entity target = result.getEntity();
        Entity owner = this.getOwner();

        switch (getScrollType()) {
            case PARALYSIS -> {
                if (target instanceof LivingEntity living) {

                    living.addEffect(new MobEffectInstance(
                            TalismanEffects.LO_PEI_PARALYSIS.get(), 80, 0, false, false, true));
                    living.hurtMarked = true;
                    if (this.level() instanceof ServerLevel sl) {
                        sl.playSound(null, living.getX(), living.getY(), living.getZ(),
                                SoundEvents.EVOKER_CAST_SPELL, SoundSource.HOSTILE, 1.5f, 0.6f);
                    }
                }
                this.discard();
            }
            case ENERGY -> {
                if (target instanceof LivingEntity living) {
                    living.hurt(this.damageSources().indirectMagic(this, owner), 12.0F);
                }
                this.level().explode(this, target.getX(), target.getY() + target.getBbHeight() / 2, target.getZ(),
                        2.0F, false, Level.ExplosionInteraction.NONE);
                this.discard();
            }
        }
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        if (!this.level().isClientSide && getScrollType() != ScrollType.ENERGY) {
            this.discard();
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        int idx = tag.getInt("ScrollType");
        if (idx >= 0 && idx < ScrollType.values().length) {
            this.setScrollType(ScrollType.values()[idx]);
        }
        this.life = tag.getInt("Life");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("ScrollType", getScrollType().ordinal());
        tag.putInt("Life", this.life);
    }

    public ScrollProjectileEntity(PlayMessages.SpawnEntity packet, Level world) {
        this(TalismanJackiechanModEntities.SCROLL_PROJECTILE.get(), world);
    }
}