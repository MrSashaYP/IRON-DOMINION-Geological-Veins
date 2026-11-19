package com.mrsashyp.irondominiongeologicalveins;

import com.mrsashyp.irondominiongeologicalveins.registry.ModBlocks;
import com.mrsashyp.irondominiongeologicalveins.registry.ModBiomeModifiers;
import com.mrsashyp.irondominiongeologicalveins.registry.ModFeatures;
import com.mrsashyp.irondominiongeologicalveins.registry.ModItems;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod(IronDominionGeologicalVeins.MOD_ID)
public final class IronDominionGeologicalVeins {
    public static final String MOD_ID = "irondominion_geological_veins";

    public IronDominionGeologicalVeins(IEventBus modEventBus) {
        ModBlocks.BLOCKS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModFeatures.FEATURES.register(modEventBus);
        ModBiomeModifiers.SERIALIZERS.register(modEventBus);
    }
}

