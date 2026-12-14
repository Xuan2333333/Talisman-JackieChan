package net.talisman.talismanjackiechan.entity;

import net.talisman.talismanjackiechan.entity.ScrollProjectileEntity.ScrollType;
import net.talisman.talismanjackiechan.procedures.LpcjProcedure;
import net.talisman.talismanjackiechan.procedures.LoPei2Procedure;
import net.talisman.talismanjackiechan.init.TalismanJackiechanModItems;
import net.talisman.talismanjackiechan.init.TalismanJackiechanModEntities;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.network.PlayMessages;
import net.minecraftforge.network.NetworkHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class LoPeiEntity extends Monster implements GeoEntity {
	public enum ActiveAction {
		NONE, ENERGY, PARALYSIS, LEVITATE;
		public static ActiveAction fromOrdinal(int o) {
			ActiveAction[] v = values();
			return v[Math.max(0, Math.min(v.length - 1, o))];
		}
	}

	public enum ActionPhase {
		NONE, START, HOLD, END;
		public static ActionPhase fromOrdinal(int o) {
			ActionPhase[] v = values();
			return v[Math.max(0, Math.min(v.length - 1, o))];
		}
	}

	public static final class RampUpTimer {
		private final int protectionTicks;
		private final int rampupTicks;
		private final float maxProbability;
		private int elapsed = 0;

		public RampUpTimer(int protectionTicks, int rampupTicks, float maxProbability) {
			this.protectionTicks = protectionTicks;
			this.rampupTicks = Math.max(1, rampupTicks);
			this.maxProbability = maxProbability;
		}

		public void tick() { if (elapsed < Integer.MAX_VALUE - 1) elapsed++; }
		public void reset() { elapsed = 0; }
		public float probability() {
			if (elapsed < protectionTicks) return 0f;
			float t = Math.min(1f, (elapsed - protectionTicks) / (float) rampupTicks);
			return maxProbability * t;
		}
		public boolean roll(RandomSource random) {
			float p = probability();
			return p > 0f && random.nextFloat() < p;
		}
	}

	private static final int LEN_ANIM_ONCE     = 37;
	private static final int LEN_HOLD_SCROLL   = 10;
	private static final double LEVITATE_SPEED = 0.08;
	private static final double IDEAL_HORIZ_DIST = 8.0;

	private static final int    HOVER_DECIDE_INTERVAL = 20;
	private static final int    HOVER_BURST_TICKS     = 8;
	private static final int    HOVER_CHASE_BURST     = HOVER_BURST_TICKS * 3;
	private static final double HOVER_BURST_SPEED     = 0.3;
	private static final double HOVER_DEADBAND        = 2.0;
	private static final double HOVER_VERTICAL_SPEED  = 0.3;

	private static final int   ENERGY_PROT   = 30;    private static final int   ENERGY_RAMP   = 30;    private static final float ENERGY_PMAX   = 0.05f;
	private static final int   PARA_PROT     = 100;   private static final int   PARA_RAMP     = 80;    private static final float PARA_PMAX     = 0.02f;
	private static final int   TAKEOFF_PROT  = 80;    private static final int   TAKEOFF_RAMP  = 200;   private static final float TAKEOFF_PMAX  = 0.01f;
	private static final int   LANDING_PROT  = 120;   private static final int   LANDING_RAMP  = 120;   private static final float LANDING_PMAX  = 0.012f;

	private static final int    PARALYSIS_MAX_TOTAL           = 5;
	private static final int    PARALYSIS_MAX_PER_PLAYER      = 3;
	private static final int    PARALYSIS_RECOVER_TICKS       = 2 * 60 * 20;
	private static final int    PARALYSIS_OUT_OF_COMBAT_TICKS = 10 * 20;
	private static final double PARALYSIS_COMBAT_RANGE        = 40.0;

	private static final EntityDataAccessor<Byte> DATA_ACTION =
			SynchedEntityData.defineId(LoPeiEntity.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Byte> DATA_PHASE =
			SynchedEntityData.defineId(LoPeiEntity.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Boolean> DATA_FLYING_CAST =
			SynchedEntityData.defineId(LoPeiEntity.class, EntityDataSerializers.BOOLEAN);

	private int actionTick = 0;
	private double levitateStartX  = 0;
	private double levitateStartY  = 0;
	private double levitateStartZ  = 0;
	private double levitateTargetY = 0;
	private double levitateGroundY = 0;

	private final RampUpTimer energyTimer    = new RampUpTimer(ENERGY_PROT,  ENERGY_RAMP,  ENERGY_PMAX);
	private final RampUpTimer paralysisTimer = new RampUpTimer(PARA_PROT,    PARA_RAMP,    PARA_PMAX);
	private final RampUpTimer takeoffTimer   = new RampUpTimer(TAKEOFF_PROT, TAKEOFF_RAMP, TAKEOFF_PMAX);
	private final RampUpTimer landingTimer   = new RampUpTimer(LANDING_PROT, LANDING_RAMP, LANDING_PMAX);

	private int paralysisTotal = 0;
	private final Map<UUID, Integer> paralysisPerPlayer = new HashMap<>();
	private int paralysisRecoverTimer = 0;
	private int paralysisOutOfCombatTicks = 0;

	private int retreatCooldown = 0;

	private int hoverDecideTimer = 0;
	private int hoverBurstTicks = 0;
	private Vec3 hoverDir = Vec3.ZERO;

	private final ServerBossEvent bossInfo;
	private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);

	public LoPeiEntity(PlayMessages.SpawnEntity packet, Level world) {
		this(TalismanJackiechanModEntities.LO_PEI.get(), world);
	}

	public LoPeiEntity(EntityType<LoPeiEntity> type, Level world) {
		super(type, world);
		this.bossInfo = new ServerBossEvent(getDisplayName(),
				ServerBossEvent.BossBarColor.RED, ServerBossEvent.BossBarOverlay.PROGRESS);
		setMaxUpStep(0.6f);
		xpReward = 1314;
		setNoAi(false);
		setPersistenceRequired();
	}

	@Override
	protected void defineSynchedData() {
		super.defineSynchedData();
		this.entityData.define(DATA_ACTION, (byte) ActiveAction.NONE.ordinal());
		this.entityData.define(DATA_PHASE,  (byte) ActionPhase.NONE.ordinal());
		this.entityData.define(DATA_FLYING_CAST, false);
	}

	public ActiveAction getCombatAction() { return ActiveAction.fromOrdinal(this.entityData.get(DATA_ACTION)); }
	public ActionPhase getCombatPhase() { return ActionPhase.fromOrdinal(this.entityData.get(DATA_PHASE)); }
	private void setCombatAction(ActiveAction a) { this.entityData.set(DATA_ACTION, (byte) a.ordinal()); }
	private void setCombatPhase(ActionPhase p) { this.entityData.set(DATA_PHASE,  (byte) p.ordinal()); }
	public boolean isLevitating() { return getCombatAction() == ActiveAction.LEVITATE; }
	public boolean isInAnyAction() { return getCombatAction() != ActiveAction.NONE; }
	public boolean isFlyingCast() { return this.entityData.get(DATA_FLYING_CAST); }
	private void setFlyingCast(boolean b) { this.entityData.set(DATA_FLYING_CAST, b); }

	private static final RawAnimation MISC_IDLE = RawAnimation.begin().thenLoop("misc.idle");
	private static final RawAnimation MOVE_WALK = RawAnimation.begin().thenLoop("move.walk");

	private static final RawAnimation USE_START = RawAnimation.begin().thenPlay("use.scroll");
	private static final RawAnimation USE_HOLD  = RawAnimation.begin().thenLoop("use.idle");
	private static final RawAnimation USE_END   = RawAnimation.begin().thenPlay("fold.scroll");

	private static final RawAnimation FLY_USE_START = RawAnimation.begin().thenPlay("flyinguse.scroll");
	private static final RawAnimation FLY_USE_HOLD  = RawAnimation.begin().thenLoop("flyinguse.idle");
	private static final RawAnimation FLY_USE_END   = RawAnimation.begin().thenPlay("flyingfold.scroll");

	private static final RawAnimation LEV_START = RawAnimation.begin().thenPlay("levitation.scroll");
	private static final RawAnimation LEV_HOLD  = RawAnimation.begin().thenLoop("levitation.idle");
	private static final RawAnimation LEV_END   = RawAnimation.begin().thenPlay("unlevitation.scroll");

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() { return this.geoCache; }

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<>(this, "base", 5, state -> {
			if (isInAnyAction()) return PlayState.STOP;
			return state.setAndContinue(state.isMoving() ? MOVE_WALK : MISC_IDLE);
		}));

		controllers.add(new AnimationController<>(this, "levitate_layer", 5, state -> {
			if (getCombatAction() == ActiveAction.LEVITATE) {
				return switch (getCombatPhase()) {
					case START -> state.setAndContinue(LEV_START);
					case HOLD  -> state.setAndContinue(LEV_HOLD);
					case END   -> state.setAndContinue(LEV_END);
					default -> PlayState.STOP;
				};
			} else if (isFlyingCast()) {
				return state.setAndContinue(LEV_HOLD);
			}
			return PlayState.STOP;
		}));

		controllers.add(new AnimationController<>(this, "action_layer", 3, state -> {
			ActiveAction action = getCombatAction();
			ActionPhase phase = getCombatPhase();
			if (action == ActiveAction.ENERGY || action == ActiveAction.PARALYSIS) {
				if (isFlyingCast()) {
					return switch (phase) {
						case START -> state.setAndContinue(FLY_USE_START);
						case HOLD  -> state.setAndContinue(FLY_USE_HOLD);
						case END   -> state.setAndContinue(FLY_USE_END);
						default -> PlayState.STOP;
					};
				} else {
					return switch (phase) {
						case START -> state.setAndContinue(USE_START);
						case HOLD  -> state.setAndContinue(USE_HOLD);
						case END   -> state.setAndContinue(USE_END);
						default -> PlayState.STOP;
					};
				}
			}
			return PlayState.STOP;
		}));
	}

	@Override
	protected void registerGoals() {
		super.registerGoals();
		this.goalSelector.addGoal(0, new FloatGoal(this));

		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true) {
			@Override
			public boolean canUse() {
				return this.mob.level().getDifficulty() != Difficulty.PEACEFUL && super.canUse();
			}
			@Override
			public boolean canContinueToUse() {
				return this.mob.level().getDifficulty() != Difficulty.PEACEFUL && super.canContinueToUse();
			}
		});

		this.goalSelector.addGoal(3, new LoPeiRetreatGoal(this));

		this.goalSelector.addGoal(9, new RandomStrollGoal(this, 1) {
			@Override
			public boolean canUse() {
				return !LoPeiEntity.this.isInAnyAction() && super.canUse();
			}
			@Override
			public boolean canContinueToUse() {
				return !LoPeiEntity.this.isInAnyAction() && super.canContinueToUse();
			}
		});
		this.goalSelector.addGoal(10, new RandomLookAroundGoal(this) {
			@Override
			public boolean canUse() {
				return !LoPeiEntity.this.isInAnyAction() && super.canUse();
			}
			@Override
			public boolean canContinueToUse() {
				return !LoPeiEntity.this.isInAnyAction() && super.canContinueToUse();
			}
		});
	}

	public static class LoPeiRetreatGoal extends Goal {
		private final LoPeiEntity mob;
		private int retreatTime = 0;

		public LoPeiRetreatGoal(LoPeiEntity mob) {
			this.mob = mob;
			this.setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			if (mob.isInAnyAction() || mob.retreatCooldown > 0) return false;
			LivingEntity target = mob.getTarget();
			return target != null && mob.distanceTo(target) < 3.5;
		}

		@Override
		public void start() {
			this.retreatTime = 20;
			mob.retreatCooldown = 80;
		}

		@Override
		public boolean canContinueToUse() {
			LivingEntity target = mob.getTarget();
			if (target == null) return false;
			return retreatTime > 0 && !mob.isInAnyAction() && mob.distanceTo(target) < 7.0;
		}

		@Override
		public void tick() {
			this.retreatTime--;
			LivingEntity target = mob.getTarget();
			if (target == null) return;

			mob.getLookControl().setLookAt(target, 30f, 30f);

			Vec3 toMob = mob.position().subtract(target.position());
			double dx = toMob.x;
			double dz = toMob.z;
			double dist = Math.sqrt(dx * dx + dz * dz);
			if (dist > 0.01) {
				mob.setDeltaMovement((dx / dist) * 0.45, mob.getDeltaMovement().y, (dz / dist) * 0.45);
				mob.hurtMarked = true;
			}
		}

		@Override
		public void stop() {
			mob.setDeltaMovement(0, mob.getDeltaMovement().y, 0);
		}
	}

	@Override
	protected void customServerAiStep() {
		super.customServerAiStep();
		this.bossInfo.setProgress(this.getHealth() / this.getMaxHealth());

		if (retreatCooldown > 0) retreatCooldown--;

		tickTimers();
		tickParalysisRecovery();

		if (level().getDifficulty() == Difficulty.PEACEFUL && getTarget() != null) {
			setTarget(null);
		}

		if (!isInAnyAction() || (getCombatAction() == ActiveAction.LEVITATE && getCombatPhase() == ActionPhase.HOLD)) {
			decideNewAction();
		}

		tickAction();
	}

	private void tickTimers() {
		if (!isInAnyAction()) {
			energyTimer.tick();
			paralysisTimer.tick();
			takeoffTimer.tick();
		}
		if (getCombatAction() == ActiveAction.LEVITATE && getCombatPhase() == ActionPhase.HOLD) {
			landingTimer.tick();
		}
	}

	private void tickParalysisRecovery() {
		LivingEntity target = getTarget();
		boolean engaged = target != null && target.isAlive()
				&& distanceTo(target) <= PARALYSIS_COMBAT_RANGE;

		if (!engaged) {
			if (++paralysisOutOfCombatTicks >= PARALYSIS_OUT_OF_COMBAT_TICKS) {
				paralysisOutOfCombatTicks = 0;
				refillParalysisUses();
			}
			return;
		}

		paralysisOutOfCombatTicks = 0;

		if (paralysisTotal <= 0 && paralysisPerPlayer.isEmpty()) {
			paralysisRecoverTimer = 0;
			return;
		}

		if (++paralysisRecoverTimer >= PARALYSIS_RECOVER_TICKS) {
			paralysisRecoverTimer = 0;
			recoverOneParalysisUse();
		}
	}

	private void recoverOneParalysisUse() {
		if (paralysisTotal > 0) paralysisTotal--;

		paralysisPerPlayer.replaceAll((uuid, used) -> Math.max(0, used - 1));
		paralysisPerPlayer.entrySet().removeIf(e -> e.getValue() <= 0);
	}

	private void refillParalysisUses() {
		if (paralysisTotal == 0 && paralysisPerPlayer.isEmpty()) return;
		paralysisTotal = 0;
		paralysisPerPlayer.clear();
		paralysisRecoverTimer = 0;

	}

	public void beginAction(ActiveAction type) {
		if (type == ActiveAction.NONE) return;

		if (isInAnyAction()) {
			boolean isHovering = (getCombatAction() == ActiveAction.LEVITATE && getCombatPhase() == ActionPhase.HOLD);
			if (isHovering && (type == ActiveAction.ENERGY || type == ActiveAction.PARALYSIS)) {
			} else {
				return;
			}
		}

		if (type == ActiveAction.ENERGY || type == ActiveAction.PARALYSIS) {
			setFlyingCast(isLevitating());
		}

		setCombatAction(type);
		setCombatPhase(ActionPhase.START);
		actionTick = 0;
		getNavigation().stop();
		setDeltaMovement(0, getDeltaMovement().y, 0);

		if (type == ActiveAction.LEVITATE) {
			resetHoverMovement();
			setNoGravity(true);
			setDeltaMovement(Vec3.ZERO);
			levitateStartX = getX();
			levitateStartY = getY();
			levitateStartZ = getZ();
			BlockPos groundPos = level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, blockPosition());
			levitateGroundY = groundPos.getY();

			LivingEntity target = getTarget();
			double baseY = (target != null) ? target.getY() : getY();
			levitateTargetY = baseY + 3.0;
			if (levitateTargetY < getY() + 1.0) levitateTargetY = getY() + 1.0;
		}
	}

	private void tickAction() {
		ActiveAction action = getCombatAction();
		if (action == ActiveAction.NONE) return;
		ActionPhase phase = getCombatPhase();
		actionTick++;
		switch (phase) {
			case START -> tickStart(action);
			case HOLD  -> tickHold(action);
			case END   -> tickEnd(action);
			case NONE  -> { }
		}
	}

	private void tickStart(ActiveAction action) {
		if (action == ActiveAction.LEVITATE) {
			tickStartLevitating();
		} else {
			tickStartScroll(action);
		}
	}

	private void tickStartLevitating() {
		LivingEntity target = getTarget();
		if (target != null && target.isAlive()) {
			faceTarget(target);
		}

		double diff = levitateTargetY - getY();
		double step = Math.signum(diff) * LEVITATE_SPEED;
		if (Math.abs(diff) < LEVITATE_SPEED) step = diff;
		double nextY = getY() + step;

		if (canOccupy(levitateStartX, nextY, levitateStartZ)) {
			setPos(levitateStartX, nextY, levitateStartZ);
		} else {
			levitateTargetY = getY();
		}

		hurtMarked = true;
		setDeltaMovement(Vec3.ZERO);

		if (Math.abs(getY() - levitateTargetY) < 0.01 && actionTick >= LEN_ANIM_ONCE) {
			setPos(levitateStartX, levitateTargetY, levitateStartZ);
			setCombatPhase(ActionPhase.HOLD);
			actionTick = 0;
			landingTimer.reset();
		}
	}

	private void tickStartScroll(ActiveAction action) {
		LivingEntity target = getTarget();
		if (target != null && target.isAlive()) {
			faceTarget(target);
			setDeltaMovement(0, getDeltaMovement().y, 0);
		}

		if (actionTick < LEN_ANIM_ONCE) return;

		if (target != null && target.isAlive()) {
			ScrollType type = (action == ActiveAction.ENERGY) ? ScrollType.ENERGY : ScrollType.PARALYSIS;
			fireProjectile(type, target);
			setCombatPhase(ActionPhase.HOLD);
			actionTick = 0;
		} else {
			setCombatPhase(ActionPhase.END);
			actionTick = 0;
		}
	}

	private void tickHold(ActiveAction action) {
		if (action == ActiveAction.LEVITATE) {
			tickHoldLevitating();
		} else {
			tickHoldScroll();
		}
	}

	private void tickHoldLevitating() {
		LivingEntity target = getTarget();
		if (target != null && target.isAlive()) {
			faceTarget(target);

			double dx = target.getX() - getX();
			double dz = target.getZ() - getZ();
			double distH = Math.sqrt(dx * dx + dz * dz);

			Vec3 hoverStep = updateHoverStep(distH, dx, dz);
			double nextX = getX() + hoverStep.x;
			double nextZ = getZ() + hoverStep.z;

			double nextY = getY();
			double dyDiff = levitateTargetY - getY();
			if (Math.abs(dyDiff) > 0.1) {
				nextY += Math.signum(dyDiff) * HOVER_VERTICAL_SPEED;
			}

			if (canOccupy(nextX, nextY, nextZ)) {
				setPos(nextX, nextY, nextZ);
			} else if (canOccupy(nextX, getY(), nextZ)) {
				setPos(nextX, getY(), nextZ);
			} else if (canOccupy(getX(), nextY, getZ())) {
				setPos(getX(), nextY, getZ());
			}
		}
		hurtMarked = true;
		setDeltaMovement(Vec3.ZERO);

		if (landingTimer.roll(this.random)) {
			landingTimer.reset();
			levitateStartX = getX();
			levitateStartY = getY();
			levitateStartZ = getZ();
			BlockPos groundPos = level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, blockPosition());
			levitateGroundY = groundPos.getY();
			setCombatPhase(ActionPhase.END);
			actionTick = 0;
		}
	}

	private Vec3 updateHoverStep(double distH, double dx, double dz) {
		if (this.hoverBurstTicks > 0) {
			this.hoverBurstTicks--;
		} else if (--this.hoverDecideTimer <= 0) {
			this.hoverDecideTimer = HOVER_DECIDE_INTERVAL;
			int burst = 0;

			if (distH > IDEAL_HORIZ_DIST + HOVER_DEADBAND) {
				this.hoverDir = new Vec3(dx / distH, 0, dz / distH);
				burst = distH > IDEAL_HORIZ_DIST + 6.0 ? HOVER_CHASE_BURST : HOVER_BURST_TICKS;
			} else if (distH < IDEAL_HORIZ_DIST - HOVER_DEADBAND) {
				if (distH > 0.1) {
					this.hoverDir = new Vec3(-dx / distH, 0, -dz / distH);
				} else {
					double angle = this.random.nextDouble() * Math.PI * 2;
					this.hoverDir = new Vec3(Math.cos(angle), 0, Math.sin(angle));
				}
				burst = HOVER_BURST_TICKS;
			} else {
				this.hoverDir = Vec3.ZERO;
			}

			this.hoverBurstTicks = burst;
		}

		if (this.hoverBurstTicks > 0 && this.hoverDir.lengthSqr() > 0.0) {
			return this.hoverDir.scale(HOVER_BURST_SPEED);
		}
		return Vec3.ZERO;
	}

	private void resetHoverMovement() {
		this.hoverDecideTimer = 0;
		this.hoverBurstTicks = 0;
		this.hoverDir = Vec3.ZERO;
	}

	private void tickHoldScroll() {
		LivingEntity target = getTarget();
		if (target != null && target.isAlive()) {
			faceTarget(target);
		}
		setDeltaMovement(0, getDeltaMovement().y, 0);

		if (actionTick >= LEN_HOLD_SCROLL) {
			setCombatPhase(ActionPhase.END);
			actionTick = 0;
		}
	}

	private void tickEnd(ActiveAction action) {
		if (action == ActiveAction.LEVITATE) {
			tickEndLevitating();
		} else {
			tickEndScroll();
		}
	}

	private void tickEndLevitating() {
		double diff = levitateGroundY - getY();
		double step = Math.signum(diff) * LEVITATE_SPEED;
		if (Math.abs(diff) < LEVITATE_SPEED) step = diff;
		double nextY = getY() + step;

		if (canOccupy(levitateStartX, nextY, levitateStartZ)) {
			setPos(levitateStartX, nextY, levitateStartZ);
		} else {
			levitateGroundY = getY();
		}

		hurtMarked = true;
		setDeltaMovement(Vec3.ZERO);

		if (Math.abs(getY() - levitateGroundY) < 0.01 && actionTick >= LEN_ANIM_ONCE) {
			setPos(levitateStartX, levitateGroundY, levitateStartZ);
			setNoGravity(false);
			setCombatAction(ActiveAction.NONE);
			setCombatPhase(ActionPhase.NONE);
			setFlyingCast(false);
			actionTick = 0;
			takeoffTimer.reset();
		}
	}

	private void tickEndScroll() {
		if (actionTick >= LEN_ANIM_ONCE) {
			actionTick = 0;
			if (isFlyingCast()) {
				setFlyingCast(false);
				setCombatAction(ActiveAction.LEVITATE);
				setCombatPhase(ActionPhase.HOLD);
				landingTimer.reset();
			} else {
				setCombatAction(ActiveAction.NONE);
				setCombatPhase(ActionPhase.NONE);
			}
		}
	}

	private void decideNewAction() {
		LivingEntity target = getTarget();
		if (target == null || !target.isAlive()) return;

		double dist = distanceTo(target);

		if (!isLevitating() && getCombatAction() != ActiveAction.LEVITATE) {
			if (takeoffTimer.roll(this.random)) {
				takeoffTimer.reset();
				beginAction(ActiveAction.LEVITATE);
				return;
			}
		}

		if (dist < 3.0 || dist > 20.0) return;

		if (energyTimer.roll(this.random)) {
			energyTimer.reset();
			beginAction(ActiveAction.ENERGY);
			return;
		}

		if (paralysisTimer.roll(this.random) && canUseParalysis(target)) {
			paralysisTimer.reset();
			beginAction(ActiveAction.PARALYSIS);
		}
	}

	private void faceTarget(LivingEntity target) {
		Vec3 eye = getEyePosition();
		Vec3 center = new Vec3(target.getX(),
				target.getY() + target.getBbHeight() * 0.5,
				target.getZ());
		Vec3 d = center.subtract(eye);
		double distH = Math.sqrt(d.x * d.x + d.z * d.z);

		float yaw = (float) (Math.atan2(d.z, d.x) * (180D / Math.PI)) - 90.0F;
		float pitch = (float) -(Math.atan2(d.y, distH) * (180D / Math.PI));

		setYRot(yaw);
		setYHeadRot(yaw);
		this.yBodyRot = yaw;
		setXRot(pitch);

		this.getLookControl().setLookAt(target, 360f, 360f);
	}

	private void fireProjectile(ScrollType type, LivingEntity target) {
		if (!(level() instanceof ServerLevel sl)) return;

		if (type == ScrollType.PARALYSIS && !canUseParalysis(target)) {

			type = ScrollType.ENERGY;
			setCombatAction(ActiveAction.ENERGY);
		}

		Vec3 eye = getEyePosition();
		Vec3 center = new Vec3(target.getX(),
				target.getY() + target.getBbHeight() * 0.5,
				target.getZ());
		Vec3 dir = center.subtract(eye).normalize();
		Vec3 startPos = eye.add(dir.scale(0.5)).subtract(0, 0.2, 0);

		float fYaw = (float) (Math.atan2(dir.z, dir.x) * (180D / Math.PI)) - 90.0F;
		float fPitch = (float) -(Math.atan2(dir.y, Math.sqrt(dir.x * dir.x + dir.z * dir.z)) * (180D / Math.PI));

		ScrollProjectileEntity proj = new ScrollProjectileEntity(sl, this, type);
		proj.setPos(startPos.x, startPos.y, startPos.z);
		proj.setYRot(fYaw);
		proj.setXRot(fPitch);

		if (type == ScrollType.ENERGY) {
			proj.setDeltaMovement(Vec3.ZERO);
			proj.setNoGravity(true);
		} else {
			proj.shoot(dir.x, dir.y, dir.z, 1.2f, 0.0f);
		}

		sl.addFreshEntity(proj);

		if (type == ScrollType.PARALYSIS) {
			incrementParalysisTotal();
			if (target instanceof Player p) incrementParalysisCount(p.getUUID());
		}

		sl.playSound(null, getX(), getY(), getZ(), SoundEvents.EVOKER_CAST_SPELL, SoundSource.HOSTILE, 1.5f, 1.2f);
	}

	private boolean canOccupy(double x, double y, double z) {
		AABB box = this.getBoundingBox().move(x - getX(), y - getY(), z - getZ());
		return this.level().noCollision(this, box);
	}

	public int getParalysisTotal() { return paralysisTotal; }
	public void incrementParalysisTotal() { paralysisTotal++; }
	public int getParalysisCount(UUID uuid) { return paralysisPerPlayer.getOrDefault(uuid, 0); }
	public void incrementParalysisCount(UUID uuid) { paralysisPerPlayer.merge(uuid, 1, Integer::sum); }

	public boolean canUseParalysis(LivingEntity target) {
		if (paralysisTotal >= PARALYSIS_MAX_TOTAL) return false;
		if (target instanceof Player p && getParalysisCount(p.getUUID()) >= PARALYSIS_MAX_PER_PLAYER) return false;
		return true;
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }

	@Override
	public MobType getMobType() { return MobType.UNDEFINED; }

	@Override
	public boolean shouldDespawnInPeaceful() {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distanceToClosestPlayer) { return false; }

	@Override
	protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHitIn) {
		super.dropCustomDeathLoot(source, looting, recentlyHitIn);
		this.spawnAtLocation(new ItemStack(TalismanJackiechanModItems.RAT_TALISMAN.get()));
		this.spawnAtLocation(new ItemStack(TalismanJackiechanModItems.SLING_CHESTPLATE.get()));
	}

	@Override
	public SoundEvent getHurtSound(DamageSource ds) { return ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("entity.generic.hurt")); }

	@Override
	public SoundEvent getDeathSound() { return ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("entity.ender_dragon.death")); }

	@Override
	public boolean hurt(DamageSource damagesource, float amount) {
		if (damagesource.is(DamageTypes.CACTUS)) return false;
		if (damagesource.is(DamageTypes.LIGHTNING_BOLT)) return false;
		return super.hurt(damagesource, amount);
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		LpcjProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), source.getEntity());
	}

	@Override
	public InteractionResult mobInteract(Player sourceentity, InteractionHand hand) {
		LoPei2Procedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this, sourceentity);
		return super.mobInteract(sourceentity, hand);
	}

	@Override
	public boolean canChangeDimensions() { return false; }

	@Override
	public void startSeenByPlayer(ServerPlayer player) {
		super.startSeenByPlayer(player);
		this.bossInfo.addPlayer(player);
	}

	@Override
	public void stopSeenByPlayer(ServerPlayer player) {
		super.stopSeenByPlayer(player);
		this.bossInfo.removePlayer(player);
	}

	@Override
	public void addAdditionalSaveData(CompoundTag tag) {
		super.addAdditionalSaveData(tag);
		tag.putInt("ParalysisTotal", paralysisTotal);
		CompoundTag perPlayer = new CompoundTag();
		for (Map.Entry<UUID, Integer> e : paralysisPerPlayer.entrySet()) {
			perPlayer.putInt(e.getKey().toString(), e.getValue());
		}
		tag.put("ParalysisPerPlayer", perPlayer);
		tag.putInt("ParalysisRecoverTimer", paralysisRecoverTimer);
		tag.putInt("ParalysisOutOfCombatTicks", paralysisOutOfCombatTicks);

		tag.putByte("LoPeiAction", (byte) getCombatAction().ordinal());
		tag.putByte("LoPeiPhase", (byte) getCombatPhase().ordinal());
		tag.putInt("LoPeiActionTick", actionTick);
		tag.putBoolean("LoPeiFlyingCast", isFlyingCast());
		tag.putDouble("LoPeiStartX", levitateStartX);
		tag.putDouble("LoPeiStartY", levitateStartY);
		tag.putDouble("LoPeiStartZ", levitateStartZ);
		tag.putDouble("LoPeiTargetY", levitateTargetY);
		tag.putDouble("LoPeiGroundY", levitateGroundY);
	}

	@Override
	public void readAdditionalSaveData(CompoundTag tag) {
		super.readAdditionalSaveData(tag);
		this.paralysisTotal = Math.max(0, Math.min(PARALYSIS_MAX_TOTAL, tag.getInt("ParalysisTotal")));
		this.paralysisPerPlayer.clear();
		CompoundTag perPlayer = tag.getCompound("ParalysisPerPlayer");
		for (String key : perPlayer.getAllKeys()) {
			try {
				int used = Math.max(0, Math.min(PARALYSIS_MAX_PER_PLAYER, perPlayer.getInt(key)));
				if (used > 0) this.paralysisPerPlayer.put(UUID.fromString(key), used);
			} catch (Exception ignored) {}
		}

		this.paralysisRecoverTimer = Math.max(0, tag.getInt("ParalysisRecoverTimer"));
		this.paralysisOutOfCombatTicks = Math.max(0, tag.getInt("ParalysisOutOfCombatTicks"));

		setCombatAction(ActiveAction.fromOrdinal(tag.getByte("LoPeiAction")));
		setCombatPhase(ActionPhase.fromOrdinal(tag.getByte("LoPeiPhase")));
		actionTick = tag.getInt("LoPeiActionTick");
		setFlyingCast(tag.getBoolean("LoPeiFlyingCast"));
		levitateStartX = tag.getDouble("LoPeiStartX");
		levitateStartY = tag.getDouble("LoPeiStartY");
		levitateStartZ = tag.getDouble("LoPeiStartZ");
		levitateTargetY = tag.getDouble("LoPeiTargetY");
		levitateGroundY = tag.getDouble("LoPeiGroundY");

		if (getCombatAction() == ActiveAction.LEVITATE) {
			setNoGravity(true);
			if (getCombatPhase() == ActionPhase.END) {
				BlockPos groundPos = level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, blockPosition());
				levitateGroundY = Math.min(levitateGroundY, groundPos.getY());
			}
		}
	}

	public static void init() {}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes()
				.add(Attributes.MOVEMENT_SPEED, 0.3)
				.add(Attributes.MAX_HEALTH, 250)
				.add(Attributes.ARMOR, 40)
				.add(Attributes.ATTACK_DAMAGE, 15)
				.add(Attributes.FOLLOW_RANGE, 64)
				.add(Attributes.KNOCKBACK_RESISTANCE, 0.999)
				.add(Attributes.ATTACK_KNOCKBACK, 1);
	}
}