package org.dishanhai.vmdiecore.monster.client;

import com.mojang.blaze3d.platform.InputConstants;
import org.dishanhai.vmdiecore.entity.GrudgeSpirit;
import org.dishanhai.vmdiecore.monster.MonsterPerspective;
import org.dishanhai.vmdiecore.monster.TechItem;
import org.dishanhai.vmdiecore.registry.VMDRegistries;
import org.dishanhai.vmdiecore.VMDieCore;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.SpawnEggItem;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.*;
import org.lwjgl.glfw.GLFW;

@Mod(value=VMDieCore.MOD_ID,dist=Dist.CLIENT)
public final class ClientEntrypoint {
    /** Unbound by default; players can assign a key in the vanilla Controls screen if they want the archive. */
    public static final KeyMapping ARCHIVE=new KeyMapping("key.monsterperspective.archive",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_UNKNOWN,"key.categories.monsterperspective");
    /** Placeholder art: the vanilla zombie model and texture until a dedicated model exists. */
    private static final ResourceLocation GRUDGE_SPIRIT_TEXTURE=ResourceLocation.withDefaultNamespace("textures/entity/zombie/zombie.png");

    public ClientEntrypoint(IEventBus bus){
        bus.addListener((RegisterKeyMappingsEvent e)->e.register(ARCHIVE));
        bus.addListener((FMLClientSetupEvent e)->e.enqueueWork(ClientEntrypoint::registerItemProperties));
        bus.addListener(this::registerEntityRenderers);
        bus.addListener((RegisterColorHandlersEvent.Item e)->e.register(
                (stack,tint)->((SpawnEggItem)stack.getItem()).getColor(tint),VMDRegistries.GRUDGE_SPIRIT_EGG.get()));
        NeoForge.EVENT_BUS.register(new ClientEvents());
    }

    private void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event){
        event.registerEntityRenderer(VMDRegistries.GRUDGE_SPIRIT.get(),
                context -> new MobRenderer<GrudgeSpirit,HumanoidModel<GrudgeSpirit>>(
                        context,new HumanoidModel<>(context.bakeLayer(ModelLayers.ZOMBIE)),0.5F){
                    @Override public ResourceLocation getTextureLocation(GrudgeSpirit entity){
                        return GRUDGE_SPIRIT_TEXTURE;
                    }
                });
    }

    /**
     * Model predicates behind the bound/unbound item textures: the pearl switches once it holds a
     * target UUID, the scroll once it has a stored destination.
     */
    private static void registerItemProperties(){
        ItemProperties.register(MonsterPerspective.BOUND.get(),ResourceLocation.fromNamespaceAndPath("vmd","bound"),
                (stack,level,entity,seed)->TechItem.data(stack).hasUUID("target")?1.0F:0.0F);
        ItemProperties.register(MonsterPerspective.SCROLL.get(),ResourceLocation.fromNamespaceAndPath("vmd","marked"),
                (stack,level,entity,seed)->TechItem.data(stack).contains("dimension")?1.0F:0.0F);
    }
}
