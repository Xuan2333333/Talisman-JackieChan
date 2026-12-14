package net.talisman.talismanjackiechan.procedures;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import net.talisman.talismanjackiechan.item.RoosterTalismanItem;
import net.talisman.talismanjackiechan.network.NetworkHandler;
import net.talisman.talismanjackiechan.network.RoosterControlSyncPacket;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class RoosterControlHandler {

    public static final float MIN_DISTANCE = 1.0F;
    public static final float MAX_DISTANCE = 72.0F;

    private static final Map<UUID, ControlData> ACTIVE = new ConcurrentHashMap<>();
    private static final Map<UUID, TicketRef> FORCE_TICKETS = new ConcurrentHashMap<>();

    private record TicketRef(ServerLevel level, ChunkPos pos) {}

    private static final int FORCE_RADIUS = 1;

    private static final double MAX_STEP_PER_TICK = 4.0;
    private static final double MAX_STEP_PER_TICK_PLAYER = 2.0;
    private static final double PLAYER_TELEPORT_MIN_DELTA_SQR = 0.04;

    public static void startOrUpdate(ServerPlayer player, UUID targetUUID, float distance) {
        startOrUpdate(player, targetUUID, distance, false);
    }

    public static void startOrUpdate(ServerPlayer player, UUID targetUUID, float distance, boolean fromHotkey) {
        if (player == null || targetUUID == null) {
            return;
        }
        if (isBeingControlled(player)) {
            return;
        }

        boolean allowed;
        if (fromHotkey) {
            allowed = RoosterTalismanItem.hasRoosterTalisman(player);
        } else {
            allowed = player.getMainHandItem().getItem() instanceof RoosterTalismanItem;
        }

        if (!allowed) {
            return;
        }

        distance = Mth.clamp(distance, MIN_DISTANCE, MAX_DISTANCE);

        Entity target = player.serverLevel().getEntity(targetUUID);
        if (target == null || !target.isAlive() || target.isRemoved() || target == player) {
            return;
        }
        if (!(target instanceof LivingEntity)) {
            return;
        }
        if (target.isPassenger() || !target.getPassengers().isEmpty()) {
            return;
        }

        ControlData existing = ACTIVE.get(player.getUUID());
        if (existing == null) {
            ACTIVE.put(player.getUUID(), new ControlData(targetUUID, player.serverLevel(), distance, fromHotkey));
            if (target instanceof Mob mob) {
                mob.setNoAi(true);
            }
            syncTargetClient(target, player.getUUID(), true);
            maintainForceLoad(player, target);
        } else if (existing.targetUUID.equals(targetUUID)) {
            existing.distance = distance;
            existing.fromHotkey = fromHotkey;
        }
    }

    public static void stop(ServerPlayer player) {
        if (player == null) {
            return;
        }
        ControlData data = ACTIVE.remove(player.getUUID());
        clearForceLoad(player);

        if (data == null) {
            return;
        }
        Entity target = resolveTarget(player, data);
        restoreAi(target);
        syncTargetClient(target, player.getUUID(), false);
    }

    public static void tickAll(MinecraftServer server) {
        if (server == null) {
            return;
        }

        Iterator<Map.Entry<UUID, ControlData>> it = ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ControlData> entry = it.next();
            UUID playerId = entry.getKey();
            ControlData data = entry.getValue();

            ServerPlayer player = server.getPlayerList().getPlayer(playerId);

            boolean stillAllowed = false;
            if (player != null) {
                if (data.fromHotkey) {
                    stillAllowed = RoosterTalismanItem.hasRoosterTalisman(player);
                } else {
                    stillAllowed = player.getMainHandItem().getItem() instanceof RoosterTalismanItem;
                }
            }

            if (player == null || !stillAllowed) {
                Entity stale = player != null ? resolveTarget(player, data) : resolveFromData(data);
                restoreAi(stale);
                syncTargetClient(stale, player == null ? null : player.getUUID(), false);
                if (player != null) {
                    clearForceLoad(player);
                }
                it.remove();
                continue;
            }

            Entity target = resolveTarget(player, data);

            if (target == null || !target.isAlive() || target.isRemoved()
                    || player.level() != target.level()) {
                restoreAi(target);
                syncTargetClient(target, player.getUUID(), false);
                clearForceLoad(player);
                it.remove();
                continue;
            }

            try {
                fixEntityPosition(player, target, data.distance);
                maintainForceLoad(player, target);
            } catch (Exception e) {
                restoreAi(target);
                syncTargetClient(target, player.getUUID(), false);
                clearForceLoad(player);
                it.remove();
            }
        }
    }

    private static void fixEntityPosition(ServerPlayer player, Entity target, float distance) {
        if (player == null || target == null || !target.isAlive() || target.isRemoved()) {
            return;
        }
        if (player.level() != target.level()) {
            return;
        }
        if (target.isPassenger() || !target.getPassengers().isEmpty()) {
            return;
        }

        distance = Mth.clamp(distance, MIN_DISTANCE, MAX_DISTANCE);

        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getLookAngle();
        Vec3 ideal = eye.add(look.scale(distance));

        ClipContext ctx = new ClipContext(
                eye, ideal,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                player
        );
        BlockHitResult hit = player.level().clip(ctx);
        Vec3 point = ideal;
        if (hit.getType() != HitResult.Type.MISS) {
            double margin = Math.max(0.3, target.getBbWidth() * 0.5 + 0.05);
            point = hit.getLocation().subtract(look.scale(margin));
        }

        double x = point.x;
        double y = point.y - target.getBbHeight() * 0.5;
        double z = point.z;

        for (int i = 0; i < 6; i++) {
            AABB box = target.getDimensions(target.getPose()).makeBoundingBox(x, y, z);
            if (!player.level().noCollision(target, box)) {
                distance = Math.max(MIN_DISTANCE, distance - 0.35F);
                point = eye.add(look.scale(distance));
                ClipContext ctx2 = new ClipContext(
                        eye, point,
                        ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE,
                        player
                );
                BlockHitResult hit2 = player.level().clip(ctx2);
                if (hit2.getType() != HitResult.Type.MISS) {
                    double margin = Math.max(0.3, target.getBbWidth() * 0.5 + 0.05);
                    point = hit2.getLocation().subtract(look.scale(margin));
                }
                x = point.x;
                y = point.y - target.getBbHeight() * 0.5;
                z = point.z;
            } else {
                break;
            }
        }

        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            return;
        }
        y = Mth.clamp(y, player.level().getMinBuildHeight() + 1.0, player.level().getMaxBuildHeight() - 2.0);

        double dx = x - target.getX();
        double dy = y - target.getY();
        double dz = z - target.getZ();
        double maxStep = target instanceof ServerPlayer ? MAX_STEP_PER_TICK_PLAYER : MAX_STEP_PER_TICK;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len > maxStep) {
            double scale = maxStep / len;
            x = target.getX() + dx * scale;
            y = target.getY() + dy * scale;
            z = target.getZ() + dz * scale;
        }

        if (target instanceof ServerPlayer controlled) {

            if (controlled.connection == null) {
                return;
            }
            if (controlled.position().distanceToSqr(x, y, z) > PLAYER_TELEPORT_MIN_DELTA_SQR) {
                controlled.connection.teleport(x, y, z, controlled.getYRot(), controlled.getXRot());
            }
            controlled.setDeltaMovement(Vec3.ZERO);
            controlled.fallDistance = 0.0F;
            return;
        }

        target.moveTo(x, y, z, target.getYRot(), target.getXRot());
        target.setDeltaMovement(Vec3.ZERO);
        target.fallDistance = 0.0F;
        target.hurtMarked = true;

        if (target instanceof Mob mob) {
            mob.setNoAi(true);
        }
    }

    private static void maintainForceLoad(ServerPlayer player, Entity target) {
        if (player == null || target == null) {
            return;
        }
        if (!(target.level() instanceof ServerLevel level)) {
            return;
        }

        ChunkPos newPos = new ChunkPos(target.blockPosition());
        TicketRef old = FORCE_TICKETS.get(player.getUUID());

        if (old != null && old.level() == level && old.pos.equals(newPos)) {
            return;
        }
        if (old != null) {
            old.level().getChunkSource().removeRegionTicket(TicketType.FORCED, old.pos(), FORCE_RADIUS, old.pos());
        }

        level.getChunkSource().addRegionTicket(TicketType.FORCED, newPos, FORCE_RADIUS, newPos);
        FORCE_TICKETS.put(player.getUUID(), new TicketRef(level, newPos));
    }

    private static void clearForceLoad(ServerPlayer player) {
        if (player == null) {
            return;
        }
        TicketRef ref = FORCE_TICKETS.remove(player.getUUID());
        if (ref == null) {
            return;
        }
        ref.level().getChunkSource().removeRegionTicket(TicketType.FORCED, ref.pos(), FORCE_RADIUS, ref.pos());
    }

    private static void restoreAi(Entity target) {
        if (target instanceof Mob mob) {
            mob.setNoAi(false);
        }
    }

    private static Entity resolveFromData(ControlData data) {
        if (data == null || data.level == null) {
            return null;
        }
        return data.level.getEntity(data.targetUUID);
    }

    private static boolean isBeingControlled(ServerPlayer player) {
        UUID id = player.getUUID();
        for (ControlData data : ACTIVE.values()) {
            if (data.targetUUID.equals(id)) {
                return true;
            }
        }
        return false;
    }

    private static void syncTargetClient(Entity target, UUID controllerId, boolean active) {
        if (!(target instanceof ServerPlayer controlled)) {
            return;
        }
        NetworkHandler.INSTANCE.send(
                PacketDistributor.PLAYER.with(() -> controlled),
                new RoosterControlSyncPacket(controllerId, active)
        );
    }

    private static class ControlData {
        final UUID targetUUID;
        final ServerLevel level;
        float distance;
        boolean fromHotkey;

        ControlData(UUID targetUUID, ServerLevel level, float distance, boolean fromHotkey) {
            this.targetUUID = targetUUID;
            this.level = level;
            this.distance = distance;
            this.fromHotkey = fromHotkey;
        }
    }

    private static Entity resolveTarget(ServerPlayer player, ControlData data) {
        if (data == null) {
            return null;
        }
        if (data.level != null) {
            Entity target = data.level.getEntity(data.targetUUID);
            if (target != null) {
                return target;
            }
        }
        return player == null ? null : player.serverLevel().getEntity(data.targetUUID);
    }

    public static void stopAll(MinecraftServer server) {
        if (server == null) {
            return;
        }
        for (Map.Entry<UUID, ControlData> entry : ACTIVE.entrySet()) {
            ControlData data = entry.getValue();
            Entity target = resolveFromData(data);
            restoreAi(target);
            syncTargetClient(target, entry.getKey(), false);
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
                clearForceLoad(player);
            }
        }
        ACTIVE.clear();
    }
}