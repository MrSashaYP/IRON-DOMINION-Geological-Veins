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
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class GeologicalVeinFeature extends Feature<GeologicalVeinConfiguration> {
    private static final int UPDATE_FLAGS = 2;
    private static final double SEGMENT_STEP = 3.25D;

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
        LongOpenHashSet inspected = new LongOpenHashSet();
        BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();
        ChunkPos originChunk = new ChunkPos(origin);
        int chunkMinX = originChunk.getMinBlockX();
        int chunkMinZ = originChunk.getMinBlockZ();
        int minWriteX = chunkMinX - 16;
        int maxWriteX = chunkMinX + 31;
        int minWriteZ = chunkMinZ - 16;
        int maxWriteZ = chunkMinZ + 31;
        BlockPos highestOreInOriginChunk = null;
        Map<Long, BlockPos> highestOreByColumn = new HashMap<>();
        int originChunkOreCount = 0;
        int placedOreCount = 0;

        for (Segment segment : segments) {
            double maxRadius = Math.max(segment.startRadius(), segment.endRadius());
            int minX = Math.max(ceil(Math.min(segment.start().x, segment.end().x) - maxRadius - 0.5D), minWriteX);
            int maxX = Math.min(floor(Math.max(segment.start().x, segment.end().x) + maxRadius - 0.5D), maxWriteX);
            int minY = Math.max(ceil(Math.min(segment.start().y, segment.end().y) - maxRadius - 0.5D), context.level().getMinBuildHeight());
            int maxY = Math.min(floor(Math.max(segment.start().y, segment.end().y) + maxRadius - 0.5D), context.level().getMaxBuildHeight() - 1);
            int minZ = Math.max(ceil(Math.min(segment.start().z, segment.end().z) - maxRadius - 0.5D), minWriteZ);
            int maxZ = Math.min(floor(Math.max(segment.start().z, segment.end().z) + maxRadius - 0.5D), maxWriteZ);

            for (int x = minX; x <= maxX; x++) {
                for (int y = minY; y <= maxY; y++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        double t = segment.projection(x + 0.5D, y + 0.5D, z + 0.5D);
                        double centerX = segment.start().x + segment.deltaX() * t;
                        double centerY = segment.start().y + segment.deltaY() * t;
                        double centerZ = segment.start().z + segment.deltaZ() * t;
                        double dx = x + 0.5D - centerX;
                        double dy = y + 0.5D - centerY;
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
                        float density = core ? 1.0F : config.rimDensity();
                        if (random.nextFloat() >= density) {
                            continue;
                        }

                        var oreState = selectOreState(currentState.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES), core, config);
                        context.level().setBlock(mutablePos, oreState, UPDATE_FLAGS);
                        placedOreCount++;
                        if (x >= chunkMinX && x < chunkMinX + 16 && z >= chunkMinZ && z < chunkMinZ + 16) {
                            originChunkOreCount++;
                            long columnKey = columnKey(x, z);
                            BlockPos oreInColumn = highestOreByColumn.get(columnKey);
                            if (oreInColumn == null || y > oreInColumn.getY()) {
                                highestOreByColumn.put(columnKey, mutablePos.immutable());
                            }
                            if (highestOreInOriginChunk == null || y > highestOreInOriginChunk.getY()) {
                                highestOreInOriginChunk = mutablePos.immutable();
                            }
                        }
                    }
                }
            }
        }

        if (highestOreInOriginChunk != null && originChunkOreCount > 0
                && random.nextInt(config.markerChance()) == 0) {
            placeSurfaceMound(context.level(), highestOreInOriginChunk, highestOreByColumn.values(),
                    originChunkOreCount, config, random, chunkMinX, chunkMinZ);
        }

        return placedOreCount > 0;
    }

    private static List<Segment> createVein(BlockPos origin, GeologicalVeinConfiguration config, RandomSource random) {
        List<Segment> segments = new ArrayList<>();
        int length = between(random, config.minLength(), config.maxLength());
        double baseRadius = between(random, config.minRadius(), config.maxRadius());
        Vec3 position = new Vec3(origin.getX() + 0.5D, origin.getY() + 0.5D, origin.getZ() + 0.5D);
        Vec3 heading = randomDirection(random, 0.45D);
        List<Segment> mainPath = new ArrayList<>();
        double travelled = 0.0D;

        while (travelled < length) {
            double step = Math.min(SEGMENT_STEP, length - travelled);
            Vec3 drift = randomDirection(random, 0.75D);
            heading = new Vec3(
                    heading.x * 0.76D + drift.x * 0.24D,
                    heading.y * 0.76D + drift.y * 0.24D,
                    heading.z * 0.76D + drift.z * 0.24D
            ).normalize();
            Vec3 next = position.add(heading.scale(step));
            double nextRadius = Math.max(config.minRadius(), Math.min(config.maxRadius(), baseRadius * (0.82D + random.nextDouble() * 0.36D)));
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
            Vec3 branchHeading = perpendicular.scale(0.92D).add(tangent.scale(tangentSign)).normalize();
            int branchLength = Math.max(4, Math.min(length / 3, length / 4 + random.nextInt(Math.max(1, length / 8))));
            double branchTravelled = 0.0D;
            double branchRadius = Math.max(1.0D, attachment.startRadius() * 0.72D);

            while (branchTravelled < branchLength) {
                double step = Math.min(2.5D, branchLength - branchTravelled);
                Vec3 drift = randomDirection(random, 0.85D);
                branchHeading = new Vec3(
                        branchHeading.x * 0.72D + drift.x * 0.28D,
                        branchHeading.y * 0.72D + drift.y * 0.28D,
                        branchHeading.z * 0.72D + drift.z * 0.28D
                ).normalize();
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

    private static void placeSurfaceMound(
            WorldGenLevel level,
            BlockPos oreAnchor,
            java.util.Collection<BlockPos> undergroundOreColumns,
            int oreCount,
            GeologicalVeinConfiguration config,
            RandomSource random,
            int chunkMinX,
            int chunkMinZ
    ) {
        int surfaceY = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, oreAnchor.getX(), oreAnchor.getZ());
        int depth = surfaceY - oreAnchor.getY();
        if (depth < 1 || depth > config.maxMarkerDepth()) {
            return;
        }

        BlockPos groundPos = new BlockPos(oreAnchor.getX(), surfaceY - 1, oreAnchor.getZ());
        var ground = level.getBlockState(groundPos);
        if (!isAllowedGround(ground) || !level.getFluidState(groundPos).isEmpty()) {
            return;
        }

        int radius = Math.min(5, 2 + (int) Math.sqrt(oreCount) / 5);
        int moundHeight = 2 + Math.min(1, oreCount / Math.max(12, radius * radius * 3));
        if (surfaceY + moundHeight > level.getMaxBuildHeight()) {
            return;
        }
        int localX = oreAnchor.getX() - chunkMinX;
        int localZ = oreAnchor.getZ() - chunkMinZ;
        if (localX < radius || localX >= 16 - radius || localZ < radius || localZ >= 16 - radius) {
            return;
        }
        if (!isSuitableMoundSite(level, oreAnchor, surfaceY, radius)) {
            return;
        }

        List<MoundColumn> columns = new ArrayList<>();
        Map<Long, MoundColumn> columnsByPosition = new HashMap<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int x = oreAnchor.getX() + dx;
                int z = oreAnchor.getZ() + dz;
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
                for (int layer = 0; layer < columnHeight; layer++) {
                    BlockPos target = new BlockPos(x, surfaceY + layer, z);
                    if (!level.getBlockState(target).isAir() || !level.getFluidState(target).isEmpty()) {
                        return;
                    }
                }
                MoundColumn column = new MoundColumn(x, z, columnHeight, normalizedDistance);
                columns.add(column);
                columnsByPosition.put(columnKey(x, z), column);
            }
        }

        if (columns.size() < 5) {
            return;
        }

        for (MoundColumn column : columns) {
            for (int layer = 0; layer < column.height(); layer++) {
                BlockPos target = new BlockPos(column.x(), surfaceY + layer, column.z());
                var state = moundRock(oreAnchor, target, layer, column.height(), column.normalizedDistance());
                level.setBlock(target, state, UPDATE_FLAGS);
            }
        }

        var surfaceOre = ground.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)
                ? config.deepCoreState()
                : config.coreState();
        List<MoundColumn> oreOutcrops = new ArrayList<>();
        for (BlockPos undergroundOre : undergroundOreColumns) {
            int oreSurfaceY = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG,
                    undergroundOre.getX(), undergroundOre.getZ());
            int oreDepth = oreSurfaceY - undergroundOre.getY();
            int dx = undergroundOre.getX() - oreAnchor.getX();
            int dz = undergroundOre.getZ() - oreAnchor.getZ();
            if (oreDepth >= 1 && oreDepth <= config.maxMarkerDepth()
                    && dx * dx + dz * dz <= radius * radius) {
                MoundColumn column = columnsByPosition.get(columnKey(undergroundOre.getX(), undergroundOre.getZ()));
                if (column != null) {
                    oreOutcrops.add(column);
                }
            }
        }
        oreOutcrops.sort(Comparator.comparingDouble(column -> roughness(
                oreAnchor,
                column.x(),
                surfaceY + column.height(),
                column.z()
        )));

        int desiredOutcrops = 1 + Math.min(2, oreCount / 48);
        List<BlockPos> placedOutcrops = new ArrayList<>();
        for (int attempt = 0; attempt < oreOutcrops.size() && placedOutcrops.size() < desiredOutcrops; attempt++) {
            int index = random.nextInt(oreOutcrops.size());
            MoundColumn column = oreOutcrops.remove(index);
            BlockPos top = new BlockPos(column.x(), surfaceY + column.height() - 1, column.z());
            boolean separated = placedOutcrops.stream().allMatch(existing ->
                    Math.abs(existing.getX() - top.getX()) >= 2 || Math.abs(existing.getZ() - top.getZ()) >= 2);
            if (!separated) {
                continue;
            }
            level.setBlock(top, surfaceOre, UPDATE_FLAGS);
            placedOutcrops.add(top);
        }

        if (placedOutcrops.isEmpty()) {
            MoundColumn fallback = columns.stream()
                    .min(Comparator.comparingDouble(MoundColumn::normalizedDistance))
                    .orElseThrow();
            BlockPos top = new BlockPos(fallback.x(), surfaceY + fallback.height() - 1, fallback.z());
            level.setBlock(top, surfaceOre, UPDATE_FLAGS);
        }
    }

    private static boolean isSuitableMoundSite(WorldGenLevel level, BlockPos center, int surfaceY, int radius) {
        var biome = level.getBiome(center);
        if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_RIVER) || biome.is(BiomeTags.IS_BEACH)) {
            return false;
        }

        int checkRadius = radius + 1;
        for (int dx = -checkRadius; dx <= checkRadius; dx++) {
            for (int dz = -checkRadius; dz <= checkRadius; dz++) {
                int x = center.getX() + dx;
                int z = center.getZ() + dz;
                int neighborSurfaceY = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
                if (Math.abs(neighborSurfaceY - surfaceY) > 3) {
                    return false;
                }

                BlockPos neighborGround = new BlockPos(x, neighborSurfaceY - 1, z);
                var state = level.getBlockState(neighborGround);
                if (!level.getFluidState(neighborGround).isEmpty()
                        || state.is(BlockTags.SAND)
                        || state.is(Blocks.GRAVEL)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isAllowedGround(net.minecraft.world.level.block.state.BlockState state) {
        return state.is(BlockTags.DIRT)
                || state.is(BlockTags.BASE_STONE_OVERWORLD)
                || state.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES);
    }

    private static net.minecraft.world.level.block.state.BlockState moundRock(
            BlockPos origin,
            BlockPos pos,
            int layer,
            int columnHeight,
            double normalizedDistance
    ) {
        if (layer == columnHeight - 1) {
            return roughness(origin, pos.getX(), pos.getY(), pos.getZ()) > 1.03D
                    ? Blocks.GRASS_BLOCK.defaultBlockState()
                    : Blocks.DIRT.defaultBlockState();
        }
        if (layer == 0 && normalizedDistance > 0.58D
                && roughness(origin, pos.getX(), pos.getY(), pos.getZ()) > 0.94D) {
            return Blocks.GRAVEL.defaultBlockState();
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
        long value = origin.asLong() * 0x9E3779B97F4A7C15L;
        value ^= (long) x * 0xC2B2AE3D27D4EB4FL;
        value ^= (long) y * 0x165667B19E3779F9L;
        value ^= (long) z * 0x85EBCA77C2B2AE63L;
        value ^= value >>> 30;
        value *= 0xBF58476D1CE4E5B9L;
        value ^= value >>> 27;
        value *= 0x94D049BB133111EBL;
        value ^= value >>> 31;
        double unit = (value & 0xFFFFL) / 65535.0D;
        return 0.84D + unit * 0.32D;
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

        private double projection(double x, double y, double z) {
            double dx = deltaX();
            double dy = deltaY();
            double dz = deltaZ();
            double lengthSquared = dx * dx + dy * dy + dz * dz;
            if (lengthSquared == 0.0D) {
                return 0.0D;
            }
            double projection = ((x - start.x) * dx + (y - start.y) * dy + (z - start.z) * dz) / lengthSquared;
            return Math.max(0.0D, Math.min(1.0D, projection));
        }
    }

    private record MoundColumn(int x, int z, int height, double normalizedDistance) {
    }
}
