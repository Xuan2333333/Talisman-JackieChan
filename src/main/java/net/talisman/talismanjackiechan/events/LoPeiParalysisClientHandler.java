package net.talisman.talismanjackiechan.events;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.talisman.talismanjackiechan.TalismanJackiechanMod;
import net.talisman.talismanjackiechan.init.TalismanEffects;

@Mod.EventBusSubscriber(modid = TalismanJackiechanMod.MODID, value = Dist.CLIENT)
public class LoPeiParalysisClientHandler {

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || !p.hasEffect(TalismanEffects.LO_PEI_PARALYSIS.get())) {
            return;
        }

        Input input = event.getInput();
        input.leftImpulse = 0;
        input.forwardImpulse = 0;
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    @SubscribeEvent
    public static void onInteraction(net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered event) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || !p.hasEffect(TalismanEffects.LO_PEI_PARALYSIS.get())) {
            return;
        }
        if (event.isAttack() || event.isUseItem()) {
            event.setCanceled(true);
        }
    }
}