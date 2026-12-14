package net.talisman.talismanjackiechan.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.talisman.talismanjackiechan.client.RoosterControlledClient;

import java.util.UUID;
import java.util.function.Supplier;

public class RoosterControlSyncPacket {

    private final UUID controllerId;
    private final boolean active;

    public RoosterControlSyncPacket(UUID controllerId, boolean active) {
        this.controllerId = controllerId;
        this.active = active;
    }

    public static void encode(RoosterControlSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.controllerId == null ? new UUID(0L, 0L) : msg.controllerId);
        buf.writeBoolean(msg.active);
    }

    public static RoosterControlSyncPacket decode(FriendlyByteBuf buf) {
        return new RoosterControlSyncPacket(buf.readUUID(), buf.readBoolean());
    }

    public static void handle(RoosterControlSyncPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                        RoosterControlledClient.handleSync(msg.active))
        );
        ctx.get().setPacketHandled(true);
    }
}
