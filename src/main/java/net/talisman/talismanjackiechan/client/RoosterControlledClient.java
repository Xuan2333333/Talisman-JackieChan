package net.talisman.talismanjackiechan.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;

@OnlyIn(Dist.CLIENT)
public class RoosterControlledClient {

    private static boolean controlled = false;

    public static void init() {
        MinecraftForge.EVENT_BUS.register(RoosterControlledClient.class);
    }

    public static void handleSync(boolean active) {
        controlled = active;
    }

    public static boolean isControlled() {
        return controlled;
    }

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!controlled) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;

        Input input = event.getInput();
        input.leftImpulse = 0.0F;
        input.forwardImpulse = 0.0F;
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    @SubscribeEvent
    public static void onInteraction(net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered event) {
        if (!controlled) return;
        if (event.isAttack() || event.isUseItem()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        controlled = false;
    }

    @SubscribeEvent
    public static void onClone(net.minecraftforge.client.event.ClientPlayerNetworkEvent.Clone event) {
        controlled = false;
    }
}
