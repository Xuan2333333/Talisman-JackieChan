package net.talisman.talismanjackiechan.client.renderer;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.talisman.talismanjackiechan.client.model.LoPeiGeoModel;
import net.talisman.talismanjackiechan.entity.LoPeiEntity;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public class LoPeiRenderer extends GeoEntityRenderer<LoPeiEntity> {
    public LoPeiRenderer(EntityRendererProvider.Context context) {
        super(context, new LoPeiGeoModel());
    }
}