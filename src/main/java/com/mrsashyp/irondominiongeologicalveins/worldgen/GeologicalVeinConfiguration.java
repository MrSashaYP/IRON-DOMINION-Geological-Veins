package com.mrsashyp.irondominiongeologicalveins.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

public record GeologicalVeinConfiguration(
        VeinProfile profile,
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
        float coreDensity,
        float rimDensity,
        int maxMarkerDepth
) implements FeatureConfiguration {
    public static final Codec<GeologicalVeinConfiguration> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            VeinSettings.CODEC.fieldOf("geology").forGetter(config ->
                    new VeinSettings(config.profile(), config.coreDensity())),
            BlockState.CODEC.fieldOf("core_state").forGetter(GeologicalVeinConfiguration::coreState),
            BlockState.CODEC.fieldOf("rim_state").forGetter(GeologicalVeinConfiguration::rimState),
            BlockState.CODEC.fieldOf("deep_core_state").forGetter(GeologicalVeinConfiguration::deepCoreState),
            BlockState.CODEC.fieldOf("deep_rim_state").forGetter(GeologicalVeinConfiguration::deepRimState),
            Codec.intRange(-64, 319).fieldOf("min_height").forGetter(GeologicalVeinConfiguration::minHeight),
            Codec.intRange(-64, 319).fieldOf("max_height").forGetter(GeologicalVeinConfiguration::maxHeight),
            Codec.intRange(4, 96).fieldOf("min_length").forGetter(GeologicalVeinConfiguration::minLength),
            Codec.intRange(4, 96).fieldOf("max_length").forGetter(GeologicalVeinConfiguration::maxLength),
            Codec.intRange(1, 7).fieldOf("min_radius").forGetter(GeologicalVeinConfiguration::minRadius),
            Codec.intRange(1, 7).fieldOf("max_radius").forGetter(GeologicalVeinConfiguration::maxRadius),
            Codec.intRange(0, 8).fieldOf("min_branches").forGetter(GeologicalVeinConfiguration::minBranches),
            Codec.intRange(0, 8).fieldOf("max_branches").forGetter(GeologicalVeinConfiguration::maxBranches),
            Codec.floatRange(0.1F, 0.9F).fieldOf("core_ratio").forGetter(GeologicalVeinConfiguration::coreRatio),
            Codec.floatRange(0.0F, 0.125F).fieldOf("rim_density").forGetter(GeologicalVeinConfiguration::rimDensity),
            Codec.intRange(0, 32).fieldOf("max_marker_depth").forGetter(GeologicalVeinConfiguration::maxMarkerDepth)
    ).apply(instance, (settings, coreState, rimState, deepCoreState, deepRimState,
                       minHeight, maxHeight, minLength, maxLength, minRadius, maxRadius,
                       minBranches, maxBranches, coreRatio, rimDensity, maxMarkerDepth) ->
            new GeologicalVeinConfiguration(settings.profile(), coreState, rimState, deepCoreState, deepRimState,
                    minHeight, maxHeight, minLength, maxLength, minRadius, maxRadius, minBranches, maxBranches,
                    coreRatio, settings.coreDensity(), rimDensity, maxMarkerDepth)));

    public GeologicalVeinConfiguration {
        if (minHeight > maxHeight || minLength > maxLength || minRadius > maxRadius || minBranches > maxBranches) {
            throw new IllegalArgumentException("Geological vein ranges must be ordered from minimum to maximum");
        }
        String family = oreFamily(coreState);
        if (!family.equals(oreFamily(rimState))
                || !family.equals(oreFamily(deepCoreState))
                || !family.equals(oreFamily(deepRimState))) {
            throw new IllegalArgumentException("All blocks in one geological vein must belong to the same ore family");
        }
    }

    private record VeinSettings(VeinProfile profile, float coreDensity) {
        private static final Codec<VeinSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                VeinProfile.CODEC.fieldOf("profile").forGetter(VeinSettings::profile),
                Codec.floatRange(0.0F, 0.125F).optionalFieldOf("core_density", 0.08F)
                        .forGetter(VeinSettings::coreDensity)
        ).apply(instance, VeinSettings::new));
    }

    private static String oreFamily(BlockState state) {
        var key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String path = key.getPath();
        if (path.startsWith("deepslate_")) {
            path = path.substring("deepslate_".length());
        }
        return key.getNamespace() + ":" + path;
    }
}

