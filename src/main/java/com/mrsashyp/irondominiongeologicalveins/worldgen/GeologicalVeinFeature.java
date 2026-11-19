package com.mrsashyp.irondominiongeologicalveins.worldgen;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class GeologicalVeinFeature extends Feature<GeologicalVeinConfiguration> {
    private static final int UPDATE_FLAGS = 2;
    private static final int GEOMETRY_SCALE = 5;
    private static final int SAMPLE_CELL_SIZE = 2;
    private static final int SAMPLE_CELL_VOLUME = SAMPLE_CELL_SIZE * SAMPLE_CELL_SIZE * SAMPLE_CELL_SIZE;
    private static final double SEGMENT_STEP = 3.25D * GEOMETRY_SCALE;
    private static final double BRANCH_STEP = 2.5D * GEOMETRY_SCALE;

    public GeologicalVeinFeature() {
        super(GeologicalVeinConfiguration.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<GeologicalVeinConfiguration> context) {
        GeologicalVeinConfiguration config = context.config();
        BlockPos origin = context.origin();
        if (origin.getY() < config.minHeight() || origin.getY() > config.maxHeight()) {
            return false;
        }

        RandomSource random = context.random();
        List<Segment> segments = createVein(origin, config, random);
        double verticalScale = config.profile().verticalDistanceScale();
        LongOpenHashSet inspected = new LongOpenHashSet();
        BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();
        ChunkPos originChunk = new ChunkPos(origin);
        int chunkMinX = originChunk.getMinBlockX();
        int chunkMinZ = originChunk.getMinBlockZ();
        int minWriteX = chunkMinX - 16;
        int maxWriteX = chunkMinX + 31;
        int minWriteZ = chunkMinZ - 16;
        int maxWriteZ = chunkMinZ + 31;
        Map<Long, BlockPos> highestOreByColumn = new HashMap<>();
        int originChunkOreCount = 0;
        int placedOreCount = 0;

        for (Segment segment : segments) {
            double maxRadius = Math.max(segment.startRadius(), segment.endRadius());
            int minX = Math.max(ceil(Math.min(segment.start().x, segment.end().x) - maxRadius - 0.5D), minWriteX);
            int maxX = Math.min(floor(Math.max(segment.start().x, segment.end().x) + maxRadius - 0.5D), maxWriteX);
            double verticalRadius = maxRadius / verticalScale;
            int minY = Math.max(ceil(Math.min(segment.start().y, segment.end().y) - verticalRadius - 0.5D),
                    Math.max(context.level().getMinBuildHeight(), config.minHeight()));
            int maxY = Math.min(floor(Math.max(segment.start().y, segment.end().y) + verticalRadius - 0.5D),
                    Math.min(context.level().getMaxBuildHeight() - 1, config.maxHeight()));
            int minZ = Math.max(ceil(Math.min(segment.start().z, segment.end().z) - maxRadius - 0.5D), minWriteZ);
            int maxZ = Math.min(floor(Math.max(segment.start().z, segment.end().z) + maxRadius - 0.5D), maxWriteZ);

            int minCellX = Math.floorDiv(minX, SAMPLE_CELL_SIZE);
            int maxCellX = Math.floorDiv(maxX, SAMPLE_CELL_SIZE);
            int minCellY = Math.floorDiv(minY, SAMPLE_CELL_SIZE);
            int maxCellY = Math.floorDiv(maxY, SAMPLE_CELL_SIZE);
            int minCellZ = Math.floorDiv(minZ, SAMPLE_CELL_SIZE);
            int maxCellZ = Math.floorDiv(maxZ, SAMPLE_CELL_SIZE);

            for (int cellX = minCellX; cellX <= maxCellX; cellX++) {
                for (int cellY = minCellY; cellY <= maxCellY; cellY++) {
                    for (int cellZ = minCellZ; cellZ <= maxCellZ; cellZ++) {
                        long sampleHash = sampleHash(origin, cellX, cellY, cellZ);
                        int x = cellX * SAMPLE_CELL_SIZE + (int) (sampleHash & 1L);
                        int y = cellY * SAMPLE_CELL_SIZE + (int) ((sampleHash >>> 1) & 1L);
                        int z = cellZ * SAMPLE_CELL_SIZE + (int) ((sampleHash >>> 2) & 1L);
                        if (x < minX || x > maxX || y < minY || y > maxY || z < minZ || z > maxZ) {
                            continue;
                        }

                        double t = segment.projection(x + 0.5D, y + 0.5D, z + 0.5D, verticalScale);
                        double centerX = segment.start().x + segment.deltaX() * t;
                        double centerY = segment.start().y + segment.deltaY() * t;
                        double centerZ = segment.start().z + segment.deltaZ() * t;
                        double dx = x + 0.5D - centerX;
                        double dy = (y + 0.5D - centerY) * verticalScale;
                        double dz = z + 0.5D - centerZ;
                        double distanceSquared = dx * dx + dy * dy + dz * dz;
                        double radius = segment.startRadius() + (segment.endRadius() - segment.startRadius()) * t;
                        double irregularRadius = radius * roughness(origin, x, y, z);
                        if (distanceSquared > irregularRadius * irregularRadius) {
                            continue;
                        }

                        mutablePos.set(x, y, z);
                        if (!inspected.add(mutablePos.asLong())) {
                            continue;
                        }

                        var currentState = context.level().getBlockState(mutablePos);
                        if (!isReplaceableNaturalStone(currentState)) {
                            continue;
                        }

                        boolean core = distanceSquared <= radius * radius * config.coreRatio() * config.coreRatio();
                        float density = core ? config.coreDensity() : config.rimDensity();
                        double sampleChance = Math.min(1.0D, density * SAMPLE_CELL_VOLUME);
                        double sampleRoll = ((sampleHash >>> 3) & 0xFFFFFFL) / 16777216.0D;
                        if (sampleRoll >= sampleChance) {
                            continue;
                        }

                        boolean deepslate = currentState.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES);
                        var oreState = selectOreState(deepslate, core, config);
                        context.level().setBlock(mutablePos, oreState, UPDATE_FLAGS);
                        placedOreCount++;
                        if (x >= chunkMinX && x < chunkMinX + 16 && z >= chunkMinZ && z < chunkMinZ + 16) {
                            originChunkOreCount++;
                            long columnKey = columnKey(x, z);
                            BlockPos oreInColumn = highestOreByColumn.get(columnKey);
                            if (oreInColumn == null || y > oreInColumn.getY()) {
                                highestOreByColumn.put(columnKey, mutablePos.immutable());
                            }
                        }
                    }
                }
            }
        }

        if (originChunkOreCount > 0) {
            placeSurfaceMound(context.level(), highestOreByColumn.values(), originChunkOreCount,
                    config, random, chunkMinX, chunkMinZ);
        }

        return placedOreCount > 0;
    }

    private static List<Segment> createVein(BlockPos origin, GeologicalVeinConfiguration config, RandomSource random) {
        List<Segment> segments = new ArrayList<>();
        int length = between(random, config.minLength(), config.maxLength()) * GEOMETRY_SCALE;
        double minRadius = config.minRadius() * (double) GEOMETRY_SCALE;
        double maxRadius = config.maxRadius() * (double) GEOMETRY_SCALE;
        double baseRadius = between(random, config.minRadius(), config.maxRadius()) * (double) GEOMETRY_SCALE;
        Vec3 position = new Vec3(origin.getX() + 0.5D, origin.getY() + 0.5D, origin.getZ() + 0.5D);
        VeinProfile profile = config.profile();
        Vec3 heading = randomDirection(random, profile.initialVerticalBias());
        List<Segment> mainPath = new ArrayList<>();
        double travelled = 0.0D;

        while (travelled < length) {
            double step = Math.min(SEGMENT_STEP, length - travelled);
            Vec3 drift = randomDirection(random, profile.driftVerticalBias());
            heading = blendDirection(heading, drift, profile.headingRetention());
            Vec3 next = position.add(heading.scale(step));
            double progress = Math.min(1.0D, travelled / Math.max(1.0D, length));
            double radiusVariation = profile == VeinProfile.STRATIFORM
                    ? 0.91D + random.nextDouble() * 0.18D
                    : 0.82D + random.nextDouble() * 0.36D;
            double pipeTaper = profile == VeinProfile.PIPE
                    ? 0.78D + 0.22D * Math.sin(Math.PI * progress)
                    : 1.0D;
            double nextRadius = Math.max(minRadius * 0.72D,
                    Math.min(maxRadius, baseRadius * radiusVariation * pipeTaper));
            Segment segment = new Segment(position, next, baseRadius, nextRadius);
            mainPath.add(segment);
            segments.add(segment);
            position = next;
            baseRadius = nextRadius;
            travelled += step;
        }

        int branchCount = between(random, config.minBranches(), config.maxBranches());
        for (int branch = 0; branch < branchCount && !mainPath.isEmpty(); branch++) {
            Segment attachment = mainPath.get(random.nextInt(mainPath.size()));
            double attachT = random.nextDouble();
            Vec3 branchStart = new Vec3(
                    attachment.start().x + attachment.deltaX() * attachT,
                    attachment.start().y + attachment.deltaY() * attachT,
                    attachment.start().z + attachment.deltaZ() * attachT
            );
            Vec3 tangent = new Vec3(attachment.deltaX(), attachment.deltaY(), attachment.deltaZ()).normalize();
            Vec3 randomAxis = randomDirection(random, 0.9D);
            Vec3 perpendicular = randomAxis.add(tangent.scale(-randomAxis.dot(tangent))).normalize();
            if (perpendicular.lengthSqr() < 0.01D) {
                perpendicular = new Vec3(-tangent.z, 0.2D, tangent.x).normalize();
            }
            double tangentSign = random.nextBoolean() ? 0.38D : -0.38D;
            Vec3 branchHeading = constrainBranch(
                    perpendicular.scale(0.92D).add(tangent.scale(tangentSign)).normalize(), profile);
            int unscaledBranchLength = Math.min(length / 3,
                    length / 4 + random.nextInt(Math.max(1, length / 8)));
            int branchLength = Math.max(4, (int) Math.round(unscaledBranchLength * profile.branchLengthScale()));
            double branchTravelled = 0.0D;
            double branchRadius = Math.max(1.0D, attachment.startRadius() * profile.branchRadiusScale());

            while (branchTravelled < branchLength) {
                double step = Math.min(BRANCH_STEP, branchLength - branchTravelled);
                Vec3 drift = randomDirection(random, profile.driftVerticalBias());
                branchHeading = constrainBranch(blendDirection(branchHeading, drift, 0.72D), profile);
                Vec3 next = branchStart.add(branchHeading.scale(step));
                double nextRadius = Math.max(1.0D, branchRadius * (0.84D + random.nextDouble() * 0.2D));
                segments.add(new Segment(branchStart, next, branchRadius, nextRadius));
                branchStart = next;
                branchRadius = nextRadius;
                branchTravelled += step;
            }
        }

        return segments;
    }

    private static boolean isReplaceableNaturalStone(net.minecraft.world.level.block.state.BlockState state) {
        return state.is(BlockTags.STONE_ORE_REPLACEABLES)
                || state.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES);
    }

    private static net.minecraft.world.level.block.state.BlockState selectOreState(
            boolean deepslate,
            boolean core,
            GeologicalVeinConfiguration config
    ) {
        if (deepslate) {
            return core ? config.deepCoreState() : config.deepRimState();
        }
        return core ? config.coreState() : config.rimState();
    }

    private static boolean placeSurfaceMound(
            WorldGenLevel level,
            java.util.Collection<BlockPos> undergroundOreColumns,
            int oreCount,
            GeologicalVeinConfiguration config,
            RandomSource random,
            int chunkMinX,
            int chunkMinZ
    ) {
        int radius = Math.min(5, 2 + (int) Math.sqrt(oreCount) / 5);
        int moundHeight = 2 + Math.min(1, oreCount / Math.max(12, radius * radius * 3));
        List<BlockPos> anchors = new ArrayList<>(undergroundOreColumns);
        anchors.sort(Comparator.comparingInt((BlockPos pos) -> pos.getY()).reversed()
                .thenComparingInt(pos -> pos.getX())
                .thenComparingInt(pos -> pos.getZ()));
        Map<Long, SurfaceColumn> surfaceCache = new HashMap<>();

        // Highest actual ore columns are tested first. Random marker chance no longer
        // discards a marker after the vein has already been placed.
        for (BlockPos oreAnchor : anchors) {
            int localX = oreAnchor.getX() - chunkMinX;
            int localZ = oreAnchor.getZ() - chunkMinZ;
            if (localX < radius || localX >= 16 - radius || localZ < radius || localZ >= 16 - radius) {
                continue;
            }

            SurfaceColumn anchorSurface = getSurfaceColumn(level, oreAnchor.getX(), oreAnchor.getZ(), surfaceCache);
            if (anchorSurface == null) {
                continue;
            }
            int surfaceY = anchorSurface.surfaceY();
            int depth = surfaceY - oreAnchor.getY();
            if (depth < 1 || depth > config.maxMarkerDepth()
                    || surfaceY + moundHeight > level.getMaxBuildHeight()) {
                continue;
            }

            BlockPos groundPos = new BlockPos(oreAnchor.getX(), surfaceY - 1, oreAnchor.getZ());
            var ground = level.getBlockState(groundPos);
            if (!isAllowedGround(ground, anchorSurface.coastalBiome())
                    || !level.getFluidState(groundPos).isEmpty()) {
                continue;
            }

            if (placeSurfaceMoundAt(level, oreAnchor, undergroundOreColumns, oreCount, radius, moundHeight,
                    anchorSurface, config, random, surfaceCache)) {
                return true;
            }
        }
        return false;
    }

    private static boolean placeSurfaceMoundAt(
            WorldGenLevel level,
            BlockPos oreAnchor,
            java.util.Collection<BlockPos> undergroundOreColumns,
            int oreCount,
            int radius,
            int moundHeight,
            SurfaceColumn anchorSurface,
            GeologicalVeinConfiguration config,
            RandomSource random,
            Map<Long, SurfaceColumn> surfaceCache
    ) {
        int surfaceY = anchorSurface.surfaceY();
        List<MoundColumn> columns = new ArrayList<>();
        Map<Long, MoundColumn> columnsByPosition = new HashMap<>();
        Map<Long, SurfaceColumn> surfaceByPosition = new HashMap<>();

        for (int dx = -radius - 1; dx <= radius + 1; dx++) {
            for (int dz = -radius - 1; dz <= radius + 1; dz++) {
                int x = oreAnchor.getX() + dx;
                int z = oreAnchor.getZ() + dz;
                SurfaceColumn terrain = getSurfaceColumn(level, x, z, surfaceCache);
                if (terrain == null || terrain.submerged() != anchorSurface.submerged()
                        || Math.abs(terrain.surfaceY() - surfaceY) > 3) {
                    continue;
                }

                BlockPos groundPos = new BlockPos(x, terrain.surfaceY() - 1, z);
                var ground = level.getBlockState(groundPos);
                if (!isAllowedGround(ground, terrain.coastalBiome()) || !level.getFluidState(groundPos).isEmpty()) {
                    continue;
                }
                if (Math.abs(dx) > radius || Math.abs(dz) > radius) {
                    continue;
                }

                double edgeRadius = radius * roughness(oreAnchor, x, surfaceY, z);
                double distance = Math.sqrt(dx * dx + dz * dz);
                double normalizedDistance = distance / edgeRadius;
                if (normalizedDistance > 1.0D) {
                    continue;
                }

                double profile = 1.0D - normalizedDistance * normalizedDistance;
                int columnHeight = 1 + (int) Math.floor(profile * (moundHeight - 1)
                        + (roughness(oreAnchor, x, surfaceY, z) - 1.0D) * 1.5D);
                columnHeight = Math.max(1, Math.min(moundHeight, columnHeight));
                if (terrain.surfaceY() + columnHeight > level.getMaxBuildHeight()) {
                    continue;
                }
                boolean clear = true;
                for (int layer = 0; layer < columnHeight; layer++) {
                    BlockPos target = new BlockPos(x, terrain.surfaceY() + layer, z);
                    var targetState = level.getBlockState(target);
                    var targetFluid = level.getFluidState(target);
                    boolean water = terrain.submerged() && targetFluid.is(Fluids.WATER);
                    boolean replaceablePlant = targetFluid.isEmpty() && targetState.canBeReplaced();
                    if (!targetState.isAir() && !water && !replaceablePlant) {
                        clear = false;
                        break;
                    }
                }
                if (!clear) {
                    continue;
                }

                MoundColumn column = new MoundColumn(x, z, columnHeight, normalizedDistance,
                        terrain.surfaceY(), terrain.coastalBiome());
                columns.add(column);
                columnsByPosition.put(columnKey(x, z), column);
                surfaceByPosition.put(columnKey(x, z), terrain);
            }
        }

        if (columns.size() < 5) {
            return false;
        }

        List<MoundColumn> oreOutcrops = new ArrayList<>();
        for (BlockPos undergroundOre : undergroundOreColumns) {
            int dx = undergroundOre.getX() - oreAnchor.getX();
            int dz = undergroundOre.getZ() - oreAnchor.getZ();
            long key = columnKey(undergroundOre.getX(), undergroundOre.getZ());
            MoundColumn column = columnsByPosition.get(key);
            SurfaceColumn terrain = surfaceByPosition.get(key);
            if (column == null || terrain == null || dx * dx + dz * dz > radius * radius) {
                continue;
            }
            int oreDepth = terrain.surfaceY() - undergroundOre.getY();
            if (oreDepth >= 1 && oreDepth <= config.maxMarkerDepth()) {
                oreOutcrops.add(column);
            }
        }
        if (oreOutcrops.isEmpty()) {
            return false;
        }

        for (MoundColumn column : columns) {
            for (int layer = 0; layer < column.height(); layer++) {
                BlockPos target = new BlockPos(column.x(), column.surfaceY() + layer, column.z());
                var state = moundRock(oreAnchor, target, layer, column.height(),
                        column.normalizedDistance(), column.coastalBiome());
                level.setBlock(target, state, UPDATE_FLAGS);
            }
        }

        oreOutcrops.sort(Comparator.comparingDouble(column -> roughness(
                oreAnchor,
                column.x(),
                column.surfaceY() + column.height(),
                column.z()
        )));
        int desiredOutcrops = 1 + Math.min(2, oreCount / 48);
        List<BlockPos> placedOutcrops = new ArrayList<>();
        while (!oreOutcrops.isEmpty() && placedOutcrops.size() < desiredOutcrops) {
            MoundColumn column = oreOutcrops.remove(random.nextInt(oreOutcrops.size()));
            BlockPos top = new BlockPos(column.x(), column.surfaceY() + column.height() - 1, column.z());
            boolean separated = placedOutcrops.stream().allMatch(existing ->
                    Math.abs(existing.getX() - top.getX()) >= 2 || Math.abs(existing.getZ() - top.getZ()) >= 2);
            if (!separated) {
                continue;
            }
            level.setBlock(top, config.coreState(), UPDATE_FLAGS);
            placedOutcrops.add(top);
        }
        return !placedOutcrops.isEmpty();
    }

    private static SurfaceColumn findSurfaceColumn(WorldGenLevel level, int x, int z) {
        int worldSurfaceY = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        BlockPos worldSurface = new BlockPos(x, Math.max(level.getMinBuildHeight(), worldSurfaceY - 1), z);
        var biome = level.getBiome(worldSurface);
        if (biome.is(BiomeTags.IS_RIVER)) {
            return null;
        }

        boolean ocean = biome.is(BiomeTags.IS_OCEAN);
        boolean beach = biome.is(BiomeTags.IS_BEACH);
        boolean coastalBiome = ocean || beach;
        boolean waterAtSurface = level.getFluidState(worldSurface).is(Fluids.WATER);
        if (waterAtSurface && !coastalBiome) {
            return null;
        }

        boolean submerged = waterAtSurface && coastalBiome;
        int surfaceY = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
        return new SurfaceColumn(surfaceY, submerged, coastalBiome);
    }

    private static SurfaceColumn getSurfaceColumn(
            WorldGenLevel level,
            int x,
            int z,
            Map<Long, SurfaceColumn> cache
    ) {
        long key = columnKey(x, z);
        if (cache.containsKey(key)) {
            return cache.get(key);
        }
        SurfaceColumn surface = findSurfaceColumn(level, x, z);
        cache.put(key, surface);
        return surface;
    }

    private static boolean isAllowedGround(
            net.minecraft.world.level.block.state.BlockState state,
            boolean coastalBiome
    ) {
        return state.is(BlockTags.DIRT)
                || state.is(BlockTags.BASE_STONE_OVERWORLD)
                || state.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)
                || (coastalBiome && (state.is(BlockTags.SAND)
                || state.is(Blocks.GRAVEL)
                || state.is(Blocks.CLAY)));
    }

    private static net.minecraft.world.level.block.state.BlockState moundRock(
            BlockPos origin,
            BlockPos pos,
            int layer,
            int columnHeight,
            double normalizedDistance,
            boolean coastalBiome
    ) {
        double variation = roughness(origin, pos.getX(), pos.getY(), pos.getZ());
        if (layer == columnHeight - 1) {
            if (coastalBiome) {
                return Blocks.GRAVEL.defaultBlockState();
            }
            return variation > 1.03D
                    ? Blocks.GRASS_BLOCK.defaultBlockState()
                    : Blocks.DIRT.defaultBlockState();
        }
        if (layer == 0 && normalizedDistance > 0.58D
                && variation > 0.94D) {
            return Blocks.GRAVEL.defaultBlockState();
        }
        if (variation < 0.87D) {
            return Blocks.TUFF.defaultBlockState();
        }
        if (variation > 1.08D) {
            return Blocks.ANDESITE.defaultBlockState();
        }
        return Blocks.STONE.defaultBlockState();
    }

    private static Vec3 randomDirection(RandomSource random, double verticalLimit) {
        return new Vec3(
                random.nextDouble() * 2.0D - 1.0D,
                (random.nextDouble() * 2.0D - 1.0D) * verticalLimit,
                random.nextDouble() * 2.0D - 1.0D
        ).normalize();
    }

    private static Vec3 blendDirection(Vec3 current, Vec3 target, double retention) {
        double driftWeight = 1.0D - retention;
        return new Vec3(
                current.x * retention + target.x * driftWeight,
                current.y * retention + target.y * driftWeight,
                current.z * retention + target.z * driftWeight
        ).normalize();
    }

    private static Vec3 constrainBranch(Vec3 direction, VeinProfile profile) {
        double verticalLimit = profile.branchVerticalLimit();
        if (Math.abs(direction.y) <= verticalLimit) {
            return direction;
        }
        double horizontalLength = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        if (horizontalLength < 1.0E-6D) {
            return new Vec3(1.0D, Math.copySign(verticalLimit, direction.y), 0.0D).normalize();
        }
        double constrainedHorizontalLength = Math.sqrt(1.0D - verticalLimit * verticalLimit);
        double horizontalScale = constrainedHorizontalLength / horizontalLength;
        return new Vec3(direction.x * horizontalScale, Math.copySign(verticalLimit, direction.y),
                direction.z * horizontalScale).normalize();
    }

    private static int between(RandomSource random, int min, int max) {
        return min == max ? min : min + random.nextInt(max - min + 1);
    }

    private static int floor(double value) {
        int integer = (int) value;
        return value < integer ? integer - 1 : integer;
    }

    private static int ceil(double value) {
        return -floor(-value);
    }

    private static long columnKey(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    private static double roughness(BlockPos origin, int x, int y, int z) {
        long value = mixedPositionHash(origin, x, y, z);
        double unit = (value & 0xFFFFL) / 65535.0D;
        return 0.84D + unit * 0.32D;
    }

    private static long sampleHash(BlockPos origin, int cellX, int cellY, int cellZ) {
        return mixedPositionHash(origin, cellX, cellY, cellZ);
    }

    private static long mixedPositionHash(BlockPos origin, int x, int y, int z) {
        long value = origin.asLong() * 0x9E3779B97F4A7C15L;
        value ^= (long) x * 0xC2B2AE3D27D4EB4FL;
        value ^= (long) y * 0x165667B19E3779F9L;
        value ^= (long) z * 0x85EBCA77C2B2AE63L;
        value ^= value >>> 30;
        value *= 0xBF58476D1CE4E5B9L;
        value ^= value >>> 27;
        value *= 0x94D049BB133111EBL;
        return value ^ (value >>> 31);
    }

    private record Segment(Vec3 start, Vec3 end, double startRadius, double endRadius) {
        private double deltaX() {
            return end.x - start.x;
        }

        private double deltaY() {
            return end.y - start.y;
        }

        private double deltaZ() {
            return end.z - start.z;
        }

        private double projection(double x, double y, double z, double verticalScale) {
            double dx = deltaX();
            double dy = deltaY() * verticalScale;
            double dz = deltaZ();
            double lengthSquared = dx * dx + dy * dy + dz * dz;
            if (lengthSquared == 0.0D) {
                return 0.0D;
            }
            double projection = ((x - start.x) * dx
                    + (y - start.y) * verticalScale * dy
                    + (z - start.z) * dz) / lengthSquared;
            return Math.max(0.0D, Math.min(1.0D, projection));
        }
    }

    private record SurfaceColumn(int surfaceY, boolean submerged, boolean coastalBiome) {
    }

    private record MoundColumn(
            int x,
            int z,
            int height,
            double normalizedDistance,
            int surfaceY,
            boolean coastalBiome
    ) {
    }
}

