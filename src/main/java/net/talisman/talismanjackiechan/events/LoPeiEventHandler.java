package net.talisman.talismanjackiechan.events;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.ArrowLooseEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.talisman.talismanjackiechan.init.TalismanEffects;

@Mod.EventBusSubscriber
public class LoPeiEventHandler {

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        Player player = event.player;

        if (player.level().isClientSide) {
            tickClientParalysis(player);
        } else {
            tickServerParalysis(player);
        }
    }

    private static void tickClientParalysis(Player player) {
        CompoundTag data = player.getPersistentData();
        if (!player.hasEffect(TalismanEffects.LO_PEI_PARALYSIS.get())) {
            data.remove("LoPeiClientLockYaw");
            data.remove("LoPeiClientLockPitch");
            return;
        }
        if (!data.contains("LoPeiClientLockYaw")) {
            data.putFloat("LoPeiClientLockYaw", player.getYRot());
            data.putFloat("LoPeiClientLockPitch", player.getXRot());
        }
        float yaw = data.getFloat("LoPeiClientLockYaw");
        float pitch = data.getFloat("LoPeiClientLockPitch");
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yHeadRot = yaw;
        player.yBodyRot = yaw;
        player.setDeltaMovement(0, Math.min(player.getDeltaMovement().y, 0), 0);
    }

    private static void tickServerParalysis(Player player) {
        if (!(player instanceof ServerPlayer sp)) return;
        CompoundTag data = player.getPersistentData();

        if (!player.hasEffect(TalismanEffects.LO_PEI_PARALYSIS.get())) {
            data.remove("LoPeiLockX");
            data.remove("LoPeiLockY");
            data.remove("LoPeiLockZ");
            data.remove("LoPeiLockYaw");
            data.remove("LoPeiLockPitch");
            return;
        }

        if (!data.contains("LoPeiLockX")) {
            data.putDouble("LoPeiLockX", player.getX());
            data.putDouble("LoPeiLockY", player.getY());
            data.putDouble("LoPeiLockZ", player.getZ());
            data.putFloat("LoPeiLockYaw", player.getYRot());
            data.putFloat("LoPeiLockPitch", player.getXRot());
        }

        double lx = data.getDouble("LoPeiLockX");
        double ly = data.getDouble("LoPeiLockY");
        double lz = data.getDouble("LoPeiLockZ");
        float lyaw = data.getFloat("LoPeiLockYaw");
        float lpitch = data.getFloat("LoPeiLockPitch");

        sp.connection.teleport(lx, ly, lz, lyaw, lpitch);
        sp.setDeltaMovement(0, 0, 0);
        sp.hurtMarked = true;
        sp.setSprinting(false);
        sp.setShiftKeyDown(false);
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        if (event.getEntity().hasEffect(TalismanEffects.LO_PEI_PARALYSIS.get())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getEntity().hasEffect(TalismanEffects.LO_PEI_PARALYSIS.get())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity().hasEffect(TalismanEffects.LO_PEI_PARALYSIS.get())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRightClickEntity(PlayerInteractEvent.EntityInteract event) {
        if (event.getEntity().hasEffect(TalismanEffects.LO_PEI_PARALYSIS.get())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getEntity().hasEffect(TalismanEffects.LO_PEI_PARALYSIS.get())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getEntity().hasEffect(TalismanEffects.LO_PEI_PARALYSIS.get())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onArrowLoose(ArrowLooseEvent event) {
        if (event.getEntity().hasEffect(TalismanEffects.LO_PEI_PARALYSIS.get())) {
            event.setCanceled(true);
        }
    }
}