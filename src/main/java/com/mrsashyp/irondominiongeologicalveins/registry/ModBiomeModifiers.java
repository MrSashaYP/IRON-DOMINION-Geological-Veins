package com.mrsashyp.irondominiongeologicalveins.registry;

import com.mojang.serialization.MapCodec;
import com.mrsashyp.irondominiongeologicalveins.IronDominionGeologicalVeins;
import com.mrsashyp.irondominiongeologicalveins.worldgen.OreInterceptionBiomeModifier;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

public final class ModBiomeModifiers {
    public static final DeferredRegister<MapCodec<? extends BiomeModifier>> SERIALIZERS = DeferredRegister.create(
            NeoForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS,
            IronDominionGeologicalVeins.MOD_ID
    );

    public static final Supplier<MapCodec<? extends BiomeModifier>> ORE_INTERCEPTION = SERIALIZERS.register(
            "intercept_ore_features",
            () -> OreInterceptionBiomeModifier.CODEC
    );

    private ModBiomeModifiers() {
    }
}

