package com.mrsashyp.irondominiongeologicalveins.worldgen;

import com.mrsashyp.irondominiongeologicalveins.registry.ModBlocks;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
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
import java.util.List;

public final class GeologicalVeinFeature extends Feature<GeologicalVeinConfiguration> {
    private static final int UPDATE_FLAGS = 2;
    private static final double SEGMENT_STEP = 2.25D;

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
        int minWriteX = originChunk.getMinBlockX() - 16;
        int maxWriteX = originChunk.getMinBlockX() + 31;
        int minWriteZ = originChunk.getMinBlockZ() - 16;
        int maxWriteZ = originChunk.getMinBlockZ() + 31;
        BlockPos highestPlacedOre = null;
        int placedOreCount = 0;

        for (Segment segment : segments) {
            int padding = (int) Math.ceil(Math.max(segment.startRadius(), segment.endRadius())) + 1;
            int minX = floor(Math.min(segment.start().x, segment.end().x)) - padding;
            int maxX = floor(Math.max(segment.start().x, segment.end().x)) + padding;
            int minY = floor(Math.min(segment.start().y, segment.end().y)) - padding;
            int maxY = floor(Math.max(segment.start().y, segment.end().y)) + padding;
            int minZ = floor(Math.min(segment.start().z, segment.end().z)) - padding;
            int maxZ = floor(Math.max(segment.start().z, segment.end().z)) + padding;

            for (int x = minX; x <= maxX; x++) {
                for (int y = minY; y <= maxY; y++) {
                    if (y < context.level().getMinBuildHeight() || y >= context.level().getMaxBuildHeight()) {
                        continue;
                    }
                    for (int z = minZ; z <= maxZ; z++) {
                        if (x < minWriteX || x > maxWriteX || z < minWriteZ || z > maxWriteZ) {
                            continue;
                        }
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
                        if (highestPlacedOre == null || y > highestPlacedOre.getY()) {
                            highestPlacedOre = mutablePos.immutable();
                        }
                    }
                }
            }
        }

        if (highestPlacedOre != null && random.nextInt(config.markerChance()) == 0) {
            placeSurfaceMarker(context.level(), highestPlacedOre, config.maxMarkerDepth());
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
            double nextRadius = Math.max(1.0D, baseRadius * (0.82D + random.nextDouble() * 0.36D));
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
            int branchLength = Math.max(3, length / 3 + random.nextInt(Math.max(1, length / 4)));
            double branchTravelled = 0.0D;
            double branchRadius = Math.max(1.0D, attachment.startRadius() * 0.72D);

            while (branchTravelled < branchLength) {
                double step = Math.min(1.8D, branchLength - branchTravelled);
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

    private static void placeSurfaceMarker(WorldGenLevel level, BlockPos highestOre, int maxDepth) {
        int surfaceY = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, highestOre.getX(), highestOre.getZ());
        int depth = surfaceY - highestOre.getY();
        if (depth < 1 || depth > maxDepth) {
            return;
        }

        BlockPos groundPos = new BlockPos(highestOre.getX(), surfaceY - 1, highestOre.getZ());
        BlockPos markerPos = new BlockPos(highestOre.getX(), surfaceY, highestOre.getZ());
        var ground = level.getBlockState(groundPos);
        if (!isAllowedSurface(ground) || !level.getBlockState(markerPos).isAir()
                || !level.getFluidState(markerPos).isEmpty()) {
            return;
        }

        level.setBlock(markerPos, ModBlocks.SURVEY_MARKER.get().defaultBlockState(), UPDATE_FLAGS);
    }

    private static boolean isAllowedSurface(net.minecraft.world.level.block.state.BlockState state) {
        return state.is(BlockTags.DIRT)
                || state.is(BlockTags.SAND)
                || state.is(BlockTags.BASE_STONE_OVERWORLD)
                || state.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)
                || state.is(Blocks.GRAVEL)
                || state.is(Blocks.SNOW_BLOCK);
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
}
