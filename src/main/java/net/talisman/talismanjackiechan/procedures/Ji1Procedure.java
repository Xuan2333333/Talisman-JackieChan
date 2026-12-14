package net.talisman.talismanjackiechan.procedures;

import net.minecraft.world.entity.Entity;
import net.talisman.talismanjackiechan.item.RoosterTalismanItem;

public class Ji1Procedure {
	public static void execute(Entity entity) {

		if (entity == null) return;
		RoosterTalismanItem.updateFlight(entity, true);
	}
}
