package com.mrsashyp.irondominiongeologicalveins.worldgen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.placement.HeightRangePlacement;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.RarityFilter;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockStateMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.RuleTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.TagMatchTest;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.ModifiableBiomeInfo;
import net.neoforged.neoforge.common.world.BiomeGenerationSettingsBuilder;
import com.mrsashyp.irondominiongeologicalveins.registry.ModFeatures;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Replaces compatible overworld ore features after all biome modifiers have run.
 * Unknown or mixed-material feature configurations are deliberately left intact.
 */
public final class OreInterceptionBiomeModifier implements BiomeModifier {
    public static final MapCodec<OreInterceptionBiomeModifier> CODEC = MapCodec.unit(OreInterceptionBiomeModifier::new);
    private static final int INTERCEPTION_RARITY_MULTIPLIER = 10;
    private static final int MAX_TARGET_STATES = 512;
    private static final int MAX_CONFIG_DEPTH = 10;
    private static final float BASE_INTERCEPTED_CORE_DENSITY = 0.08F;
    private static final float BASE_INTERCEPTED_RIM_DENSITY = 0.04F;
    private static final int DEFAULT_MARKER_DEPTH = 14;

    @Override
    public void modify(Holder<Biome> biome, Phase phase, ModifiableBiomeInfo.BiomeInfo.Builder builder) {
        if (phase != Phase.AFTER_EVERYTHING || !biome.is(BiomeTags.IS_OVERWORLD)) {
            return;
        }

        BiomeGenerationSettingsBuilder generation = builder.getGenerationSettings();
        Set<Holder<PlacedFeature>> interceptedSources = new HashSet<>();
        for (GenerationStep.Decoration step : GenerationStep.Decoration.values()) {
            List<Holder<PlacedFeature>> features = generation.getFeatures(step);
            for (int index = 0; index < features.size();) {
                Holder<PlacedFeature> sourceHolder = features.get(index);
                if (interceptedSources.contains(sourceHolder)) {
                    features.remove(index);
                    continue;
                }

                Optional<Holder<PlacedFeature>> replacement = intercept(sourceHolder);
                if (replacement.isEmpty()) {
                    index++;
                    continue;
                }

                Holder<PlacedFeature> converted = replacement.get();
                interceptedSources.add(sourceHolder);
                features.set(index, converted);
                index++;
            }
        }
    }

    private static Optional<Holder<PlacedFeature>> intercept(Holder<PlacedFeature> sourceHolder) {
        PlacedFeature source = sourceHolder.value();
        ConfiguredFeature<?, ?> configured = source.feature().value();
        FeatureConfiguration sourceConfig = configured.config();
        if (discardChance(sourceConfig) > 0.0F) {
            return Optional.empty();
        }

        List<OreConfiguration.TargetBlockState> targets = new ArrayList<>();
        if (!collectTargets(sourceConfig, targets, new IdentityHashMap<>(), 0) || targets.isEmpty()) {
            return Optional.empty();
        }

        EnumMap<HostFamily, BlockState> statesByHost = new EnumMap<>(HostFamily.class);
        String oreFamily = null;
        for (OreConfiguration.TargetBlockState target : targets) {
            BlockState state = target.state;
            if (isNaturalHostState(state)) {
                continue;
            }
            if (!state.is(Tags.Blocks.ORES)) {
                return Optional.empty();
            }

            String thisFamily = oreFamily(state);
            if (thisFamily == null || (oreFamily != null && !oreFamily.equals(thisFamily))) {
                return Optional.empty();
            }
            oreFamily = thisFamily;

            HostFamily host = classifyHostRule(target.target);
            if (host == null) {
                return Optional.empty();
            }
            BlockState previous = statesByHost.putIfAbsent(host, state);
            if (previous != null && !previous.equals(state)) {
                return Optional.empty();
            }
        }
        if (oreFamily == null
                || !statesByHost.containsKey(HostFamily.STONE)
                || !statesByHost.containsKey(HostFamily.DEEPSLATE)) {
            return Optional.empty();
        }

        HeightBounds heightBounds;
        try {
            heightBounds = heightBounds(source.placement());
        } catch (RuntimeException ignored) {
            return Optional.empty();
        }
        if (heightBounds == null) {
            return Optional.empty();
        }

        int sourceSize = sourceSize(sourceConfig);
        int size = clamp(sourceSize, 4, 96);
        int minLength = clamp(size, 4, 96);
        int maxLength = clamp(Math.max(size + 1, size * 2), minLength, 96);
        int radius = clamp((int) Math.ceil(Math.sqrt(size) / 2.0D), 1, 7);
        int branches = clamp(size / 12, 1, 8);
        DensityProfile density = densityForSourceSize(sourceSize, minLength, maxLength, radius, branches);

        BlockState normal = statesByHost.getOrDefault(HostFamily.STONE,
                statesByHost.get(HostFamily.DEEPSLATE));
        BlockState deep = statesByHost.getOrDefault(HostFamily.DEEPSLATE, normal);
        float discardChance = discardChance(sourceConfig);
        GeologicalVeinConfiguration veinConfig = new GeologicalVeinConfiguration(
                VeinProfile.DENDRITIC, normal, normal, deep, deep,
                heightBounds.minY(), heightBounds.maxY(),
                minLength, maxLength, radius, radius,
                branches, Math.min(8, branches + 1),
                0.42F, density.core(), density.rim(),
                DEFAULT_MARKER_DEPTH
        );

        List<PlacementModifier> placement = new ArrayList<>(source.placement().size() + 1);
        placement.add(RarityFilter.onAverageOnceEvery(INTERCEPTION_RARITY_MULTIPLIER));
        placement.addAll(source.placement());
        ConfiguredFeature<GeologicalVeinConfiguration, ?> convertedFeature =
                new ConfiguredFeature<>(ModFeatures.GEOLOGICAL_VEIN.get(), veinConfig);
        PlacedFeature convertedPlaced = new PlacedFeature(Holder.direct(convertedFeature), placement);
        return Optional.of(Holder.direct(convertedPlaced));
    }

    @Override
    public MapCodec<? extends BiomeModifier> codec() {
        return CODEC;
    }

    private static boolean collectTargets(
            Object value,
            List<OreConfiguration.TargetBlockState> targets,
            IdentityHashMap<Object, Boolean> visited,
            int depth
    ) {
        if (value == null || depth > MAX_CONFIG_DEPTH || targets.size() > MAX_TARGET_STATES) {
            return depth <= MAX_CONFIG_DEPTH && targets.size() <= MAX_TARGET_STATES;
        }
        if (value instanceof OreConfiguration.TargetBlockState target) {
            targets.add(target);
            return targets.size() <= MAX_TARGET_STATES;
        }
        if (isLeaf(value.getClass()) || visited.put(value, Boolean.TRUE) != null) {
            return true;
        }
        if (value instanceof Iterable<?> iterable) {
            for (Object element : iterable) {
                if (!collectTargets(element, targets, visited, depth + 1)) {
                    return false;
                }
            }
            return true;
        }
        if (value instanceof Map<?, ?> map) {
            for (Object element : map.values()) {
                if (!collectTargets(element, targets, visited, depth + 1)) {
                    return false;
                }
            }
            return true;
        }
        if (value.getClass().isArray()) {
            int length = Array.getLength(value);
            if (length > MAX_TARGET_STATES) {
                return false;
            }
            for (int index = 0; index < length; index++) {
                if (!collectTargets(Array.get(value, index), targets, visited, depth + 1)) {
                    return false;
                }
            }
            return true;
        }

        for (Field field : value.getClass().getFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                continue;
            }
            try {
                if (!collectTargets(field.get(value), targets, visited, depth + 1)) {
                    return false;
                }
            } catch (IllegalAccessException | RuntimeException exception) {
                return false;
            }
        }
        return true;
    }

    private static boolean isLeaf(Class<?> type) {
        return type.isPrimitive()
                || type.isEnum()
                || Number.class.isAssignableFrom(type)
                || CharSequence.class.isAssignableFrom(type)
                || Block.class.isAssignableFrom(type)
                || BlockState.class.isAssignableFrom(type)
                || RuleTest.class.isAssignableFrom(type)
                || type.getName().startsWith("java.")
                || type.getName().startsWith("com.mojang.serialization.");
    }

    private static boolean isNaturalHostState(BlockState state) {
        return state.is(BlockTags.STONE_ORE_REPLACEABLES)
                || state.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES);
    }

    private static String oreFamily(BlockState state) {
        var key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (key == null) {
            return null;
        }
        String path = key.getPath();
        if (path.startsWith("deepslate_")) {
            path = path.substring("deepslate_".length());
        }
        return key.getNamespace() + ":" + path;
    }

    private static HostFamily classifyHostRule(RuleTest rule) {
        if (!(rule instanceof TagMatchTest || rule instanceof BlockMatchTest || rule instanceof BlockStateMatchTest)) {
            return null;
        }
        boolean matchesStone = matchesWholeTag(rule, BlockTags.STONE_ORE_REPLACEABLES);
        boolean matchesDeepslate = matchesWholeTag(rule, BlockTags.DEEPSLATE_ORE_REPLACEABLES);
        if (matchesStone == matchesDeepslate) {
            return null;
        }
        return matchesStone ? HostFamily.STONE : HostFamily.DEEPSLATE;
    }

    private static boolean matchesWholeTag(RuleTest rule, net.minecraft.tags.TagKey<Block> tag) {
        Optional<HolderSet.Named<Block>> blocks = BuiltInRegistries.BLOCK.getTag(tag);
        if (blocks.isEmpty() || blocks.get().size() == 0) {
            return false;
        }
        return blocks.get().stream().allMatch(holder ->
                rule.test(holder.value().defaultBlockState(), RandomSource.create(0L)));
    }

    private static HeightBounds heightBounds(List<PlacementModifier> placements) {
        int minY = -64;
        int maxY = 319;
        for (PlacementModifier placement : placements) {
            if (!(placement instanceof HeightRangePlacement heightPlacement)) {
                continue;
            }
            JsonElement encoded = HeightRangePlacement.CODEC.codec()
                    .encodeStart(JsonOps.INSTANCE, heightPlacement).result().orElse(null);
            if (encoded == null || !encoded.isJsonObject()) {
                return null;
            }
            JsonObject provider = encoded.getAsJsonObject().getAsJsonObject("height");
            if (provider == null) {
                return null;
            }
            Integer rangeMin = verticalAnchor(provider.get("min_inclusive"));
            Integer rangeMax = verticalAnchor(provider.get("max_inclusive"));
            if (rangeMin == null || rangeMax == null) {
                return null;
            }
            minY = Math.max(minY, rangeMin);
            maxY = Math.min(maxY, rangeMax);
        }
        if (minY > maxY || minY < -64 || maxY > 319) {
            return null;
        }
        return new HeightBounds(minY, maxY);
    }

    private static Integer verticalAnchor(JsonElement encoded) {
        if (encoded == null || !encoded.isJsonObject()) {
            return null;
        }
        JsonObject anchor = encoded.getAsJsonObject();
        if (anchor.has("absolute")) {
            return anchor.get("absolute").getAsInt();
        }
        if (anchor.has("above_bottom")) {
            return -64 + anchor.get("above_bottom").getAsInt();
        }
        if (anchor.has("below_top")) {
            return 320 - anchor.get("below_top").getAsInt();
        }
        return null;
    }

    private static int sourceSize(FeatureConfiguration config) {
        if (config instanceof OreConfiguration ore) {
            return clamp(ore.size, 1, 96);
        }
        Integer size = publicIntField(config, "size");
        return clamp(size == null ? 16 : size, 1, 96);
    }

    private static DensityProfile densityForSourceSize(int sourceSize, int minLength, int maxLength, int radius, int branches) {
        double averageLength = (minLength + maxLength) * 0.5D;
        double branchVolumeFactor = 1.0D + branches * 0.150336D;
        double expandedCapsuleVolume = Math.PI * radius * radius * averageLength
                * Math.pow(INTERCEPTION_RARITY_MULTIPLIER / 2.0D, 3.0D) * branchVolumeFactor;
        double coreVolumeFraction = Math.pow(0.42D, 3.0D);
        double expectedBaseDensity = coreVolumeFraction * BASE_INTERCEPTED_CORE_DENSITY
                + (1.0D - coreVolumeFraction) * BASE_INTERCEPTED_RIM_DENSITY;
        double estimatedBlocksAtBaseDensity = expandedCapsuleVolume * expectedBaseDensity;
        double targetBlocksPerSuccessfulPlacement = sourceSize * (double) INTERCEPTION_RARITY_MULTIPLIER;
        double densityScale = targetBlocksPerSuccessfulPlacement / Math.max(1.0D, estimatedBlocksAtBaseDensity);
        return new DensityProfile(
                clamp((float) (BASE_INTERCEPTED_CORE_DENSITY * densityScale), 0.0F, 0.125F),
                clamp((float) (BASE_INTERCEPTED_RIM_DENSITY * densityScale), 0.0F, 0.125F)
        );
    }

    private static float discardChance(FeatureConfiguration config) {
        if (config instanceof OreConfiguration ore) {
            return clamp(ore.discardChanceOnAirExposure, 0.0F, 1.0F);
        }
        for (Field field : config.getClass().getFields()) {
            if (Modifier.isStatic(field.getModifiers()) || !field.getName().equalsIgnoreCase("discardChanceOnAirExposure")) {
                continue;
            }
            try {
                Object value = field.get(config);
                if (value instanceof Number number) {
                    return clamp(number.floatValue(), 0.0F, 1.0F);
                }
            } catch (IllegalAccessException | RuntimeException ignored) {
                return 0.0F;
            }
        }
        return 0.0F;
    }

    private static Integer publicIntField(Object config, String name) {
        for (Field field : config.getClass().getFields()) {
            if (Modifier.isStatic(field.getModifiers()) || !field.getName().equalsIgnoreCase(name)) {
                continue;
            }
            try {
                Object value = field.get(config);
                if (value instanceof Number number) {
                    return number.intValue();
                }
            } catch (IllegalAccessException | RuntimeException ignored) {
                return null;
            }
        }
        return null;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private enum HostFamily {
        STONE,
        DEEPSLATE
    }

    private record HeightBounds(int minY, int maxY) {
    }

    private record DensityProfile(float core, float rim) {
    }
}

