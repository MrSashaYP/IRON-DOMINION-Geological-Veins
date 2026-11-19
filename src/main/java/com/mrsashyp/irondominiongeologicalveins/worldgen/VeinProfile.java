package com.mrsashyp.irondominiongeologicalveins.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

import java.util.Arrays;

/**
 * Shape controls for broad geological bodies. These are independent of ore
 * identity, so each configured deposit can select an appropriate formation.
 */
public enum VeinProfile {
    DENDRITIC("dendritic", 1.0D, 0.45D, 0.75D, 0.76D, 0.75D, 1.0D, 0.72D),
    STRATIFORM("stratiform", 2.4D, 0.18D, 0.24D, 0.86D, 0.16D, 0.62D, 0.60D),
    PIPE("pipe", 0.72D, 2.8D, 2.1D, 0.91D, 0.35D, 0.68D, 0.58D);

    public static final Codec<VeinProfile> CODEC = Codec.STRING.comapFlatMap(
            id -> Arrays.stream(values())
                    .filter(profile -> profile.id.equals(id))
                    .findFirst()
                    .<DataResult<VeinProfile>>map(DataResult::success)
                    .orElseGet(() -> DataResult.error(() -> "Unknown geological vein profile: " + id)),
            VeinProfile::id
    );

    private final String id;
    private final double verticalDistanceScale;
    private final double initialVerticalBias;
    private final double driftVerticalBias;
    private final double headingRetention;
    private final double branchVerticalLimit;
    private final double branchLengthScale;
    private final double branchRadiusScale;

    VeinProfile(
            String id,
            double verticalDistanceScale,
            double initialVerticalBias,
            double driftVerticalBias,
            double headingRetention,
            double branchVerticalLimit,
            double branchLengthScale,
            double branchRadiusScale
    ) {
        this.id = id;
        this.verticalDistanceScale = verticalDistanceScale;
        this.initialVerticalBias = initialVerticalBias;
        this.driftVerticalBias = driftVerticalBias;
        this.headingRetention = headingRetention;
        this.branchVerticalLimit = branchVerticalLimit;
        this.branchLengthScale = branchLengthScale;
        this.branchRadiusScale = branchRadiusScale;
    }

    public String id() {
        return id;
    }

    public double verticalDistanceScale() {
        return verticalDistanceScale;
    }

    public double initialVerticalBias() {
        return initialVerticalBias;
    }

    public double driftVerticalBias() {
        return driftVerticalBias;
    }

    public double headingRetention() {
        return headingRetention;
    }

    public double branchVerticalLimit() {
        return branchVerticalLimit;
    }

    public double branchLengthScale() {
        return branchLengthScale;
    }

    public double branchRadiusScale() {
        return branchRadiusScale;
    }
}

