package com.mrsashyp.irondominiongeologicalveins.registry;

import com.mrsashyp.irondominiongeologicalveins.IronDominionGeologicalVeins;
import com.mrsashyp.irondominiongeologicalveins.worldgen.GeologicalVeinConfiguration;
import com.mrsashyp.irondominiongeologicalveins.worldgen.GeologicalVeinFeature;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public final class ModFeatures {
    public static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, IronDominionGeologicalVeins.MOD_ID);

    public static final Supplier<Feature<GeologicalVeinConfiguration>> GEOLOGICAL_VEIN = FEATURES.register(
            "geological_vein",
            GeologicalVeinFeature::new
    );

    private ModFeatures() {
    }
}
