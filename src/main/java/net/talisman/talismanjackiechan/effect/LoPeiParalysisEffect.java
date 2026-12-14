package net.talisman.talismanjackiechan.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

public class LoPeiParalysisEffect extends MobEffect {

    public LoPeiParalysisEffect() {
        super(MobEffectCategory.HARMFUL, 0x8800AA);
    }

    @Override
    public boolean isDurationEffectTick(int duration, int amplifier) {
        return true;
    }

    @Override
    public void applyEffectTick(LivingEntity entity, int amplifier) {
        if (entity.level().isClientSide) return;

        if (entity instanceof Player) return;

        entity.setDeltaMovement(0, entity.getDeltaMovement().y, 0);
        entity.hurtMarked = true;
        if (entity instanceof Mob mob) {
            mob.getNavigation().stop();
        }
    }
}