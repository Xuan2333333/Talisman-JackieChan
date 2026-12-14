package net.talisman.talismanjackiechan.client.model;

import net.minecraft.resources.ResourceLocation;
import net.talisman.talismanjackiechan.entity.LoPeiEntity;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;

public class LoPeiGeoModel extends DefaultedEntityGeoModel<LoPeiEntity> {
    public LoPeiGeoModel() {
        super(new ResourceLocation("talisman_jackiechan", "lo_pei"));
    }
}