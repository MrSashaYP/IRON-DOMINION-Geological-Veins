package com.mrsashyp.irondominiongeologicalveins.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

public record GeologicalVeinConfiguration(
        BlockState coreState,
        BlockState rimState,
        BlockState deepCoreState,
        BlockState deepRimState,
        int minHeight,
        int maxHeight,
        int minLength,
        int maxLength,
        int minRadius,
        int maxRadius,
        int minBranches,
        int maxBranches,
        float coreRatio,
        float rimDensity,
        int markerChance,
        int maxMarkerDepth
) implements FeatureConfiguration {
    public static final Codec<GeologicalVeinConfiguration> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            BlockState.CODEC.fieldOf("core_state").forGetter(GeologicalVeinConfiguration::coreState),
            BlockState.CODEC.fieldOf("rim_state").forGetter(GeologicalVeinConfiguration::rimState),
            BlockState.CODEC.fieldOf("deep_core_state").forGetter(GeologicalVeinConfiguration::deepCoreState),
            BlockState.CODEC.fieldOf("deep_rim_state").forGetter(GeologicalVeinConfiguration::deepRimState),
            Codec.intRange(-64, 319).fieldOf("min_height").forGetter(GeologicalVeinConfiguration::minHeight),
            Codec.intRange(-64, 319).fieldOf("max_height").forGetter(GeologicalVeinConfiguration::maxHeight),
            Codec.intRange(4, 28).fieldOf("min_length").forGetter(GeologicalVeinConfiguration::minLength),
            Codec.intRange(4, 28).fieldOf("max_length").forGetter(GeologicalVeinConfiguration::maxLength),
            Codec.intRange(1, 4).fieldOf("min_radius").forGetter(GeologicalVeinConfiguration::minRadius),
            Codec.intRange(1, 4).fieldOf("max_radius").forGetter(GeologicalVeinConfiguration::maxRadius),
            Codec.intRange(0, 5).fieldOf("min_branches").forGetter(GeologicalVeinConfiguration::minBranches),
            Codec.intRange(0, 5).fieldOf("max_branches").forGetter(GeologicalVeinConfiguration::maxBranches),
            Codec.floatRange(0.1F, 0.9F).fieldOf("core_ratio").forGetter(GeologicalVeinConfiguration::coreRatio),
            Codec.floatRange(0.0F, 1.0F).fieldOf("rim_density").forGetter(GeologicalVeinConfiguration::rimDensity),
            Codec.intRange(1, 64).fieldOf("marker_chance").forGetter(GeologicalVeinConfiguration::markerChance),
            Codec.intRange(0, 32).fieldOf("max_marker_depth").forGetter(GeologicalVeinConfiguration::maxMarkerDepth)
    ).apply(instance, GeologicalVeinConfiguration::new));

    public GeologicalVeinConfiguration {
        if (minHeight > maxHeight || minLength > maxLength || minRadius > maxRadius || minBranches > maxBranches) {
            throw new IllegalArgumentException("Geological vein ranges must be ordered from minimum to maximum");
        }
    }
}
