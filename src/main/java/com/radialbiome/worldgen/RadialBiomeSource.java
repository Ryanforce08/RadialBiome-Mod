package com.radialbiome.worldgen;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeSource;
import net.minecraft.world.biome.source.MultiNoiseBiomeSource;
import net.minecraft.world.biome.source.util.MultiNoiseUtil;

public class RadialBiomeSource extends BiomeSource {

    public static final MapCodec<RadialBiomeSource> MAP_CODEC =
            RecordCodecBuilder.mapCodec(instance -> instance.group(
                    RadialCenterConfig.CODEC.optionalFieldOf("center")
                            .forGetter(src -> Optional.ofNullable(src.center)),
                    RadialSlice.CODEC.listOf()
                            .fieldOf("slices")
                            .forGetter(src -> src.slices),
                    com.mojang.serialization.Codec.FLOAT.optionalFieldOf("blend_strength", 0.15f)
                            .forGetter(src -> src.blendStrength),
                    com.mojang.serialization.Codec.BOOL.optionalFieldOf("preserve_oceans", true)
                            .forGetter(src -> src.preserveOceans),
                    com.mojang.serialization.Codec.BOOL.optionalFieldOf("preserve_rivers", true)
                            .forGetter(src -> src.preserveRivers),
                    MultiNoiseBiomeSource.CODEC.codec().optionalFieldOf("fallback_source")
                            .forGetter(src -> Optional.ofNullable(src.fallbackSource))
            ).apply(instance, (center, slices, blend, preserveOceans, preserveRivers, fallback) -> 
                    new RadialBiomeSource(center.orElse(null), slices, blend, 
                            preserveOceans, preserveRivers, fallback.orElse(null))));

    private final RadialCenterConfig center;
    private final List<RadialSlice> slices;
    private final float blendStrength;
    private final float totalAngle;
    private final boolean preserveOceans;
    private final boolean preserveRivers;
    private final MultiNoiseBiomeSource fallbackSource;

    // Vanilla noise thresholds
    private static final float OCEAN_CONTINENTALNESS_THRESHOLD = -0.19f;
    private static final float RIVER_EROSION_MIN = 0.45f;
    private static final float RIVER_CONTINENTALNESS_MAX = 0.03f;

    public RadialBiomeSource(
            RadialCenterConfig center,
            List<RadialSlice> slices,
            float blendStrength
    ) {
        this(center, slices, blendStrength, true, true, null);
    }

    public RadialBiomeSource(
            RadialCenterConfig center,
            List<RadialSlice> slices,
            float blendStrength,
            boolean preserveOceans,
            boolean preserveRivers,
            MultiNoiseBiomeSource fallbackSource
    ) {
        this.center = center;
        this.slices = slices;
        this.blendStrength = blendStrength;
        this.totalAngle = slices.stream().map(RadialSlice::angle).reduce(0f, (a, b) -> a + b);
        this.preserveOceans = preserveOceans;
        this.preserveRivers = preserveRivers;
        this.fallbackSource = fallbackSource;
    }

    // Getters for mixin access
    public RadialCenterConfig getCenter() {
        return center;
    }

    public int getCenterRadius() {
        return center != null ? center.radius() : 0;
    }

    public int getRiverOuterRadius() {
        return center != null ? center.radius() + center.riverWidth() : 0;
    }

    public boolean hasRiverRing() {
        return center != null && center.hasRiver();
    }

    @Override
    protected MapCodec<? extends BiomeSource> getCodec() {
        return MAP_CODEC;
    }

    @Override
    protected Stream<RegistryEntry<Biome>> biomeStream() {
        Stream<RegistryEntry<Biome>> sliceBiomes = slices.stream().map(RadialSlice::biome);

        if (center != null) {
            Stream<RegistryEntry<Biome>> centerStream = Stream.of(center.biome());
            if (center.hasRiver()) {
                centerStream = Stream.concat(centerStream, Stream.of(center.getRiverBiome()));
            }
            sliceBiomes = Stream.concat(centerStream, sliceBiomes);
        }
        
        // Add fallback source biomes to the stream
        if (fallbackSource != null) {
            sliceBiomes = Stream.concat(sliceBiomes, fallbackSource.getBiomes().stream());
        }
        
        return sliceBiomes;
    }

    @Override
    public RegistryEntry<Biome> getBiome(int x, int y, int z, MultiNoiseUtil.MultiNoiseSampler sampler) {
        int blockX = x * 4;
        int blockZ = z * 4;

        // First check if we're in the radial river ring (takes priority)
        if (center != null && center.hasRiver()) {
            double distance = getDistanceFromCenter(blockX, blockZ);
            int riverInnerRadius = center.radius();
            int riverOuterRadius = center.radius() + center.riverWidth();
            
            // Add natural-looking wavy edges to the river
            double riverNoise = generateRiverNoise(blockX, blockZ);
            double noiseOffset = center.riverWidth() * 0.3 * riverNoise;
            
            double adjustedInner = riverInnerRadius - noiseOffset;
            double adjustedOuter = riverOuterRadius + noiseOffset;
            
            if (distance >= adjustedInner && distance <= adjustedOuter) {
                return center.getRiverBiome();
            }
        }

        // Check noise values to preserve ocean and river biomes
        if ((preserveOceans || preserveRivers) && fallbackSource != null) {
            MultiNoiseUtil.NoiseValuePoint noisePoint = sampler.sample(x, y, z);
            float continentalness = MultiNoiseUtil.toFloat(noisePoint.continentalnessNoise());
            float erosion = MultiNoiseUtil.toFloat(noisePoint.erosionNoise());
            
            // Check for ocean (low continentalness = ocean in vanilla)
            if (preserveOceans && continentalness < OCEAN_CONTINENTALNESS_THRESHOLD) {
                return fallbackSource.getBiome(x, y, z, sampler);
            }
            
            // Check for river (high erosion on coastal/near-coast land indicates river)
            if (preserveRivers && continentalness >= OCEAN_CONTINENTALNESS_THRESHOLD 
                    && continentalness < RIVER_CONTINENTALNESS_MAX && erosion > RIVER_EROSION_MIN) {
                RegistryEntry<Biome> fallbackBiome = fallbackSource.getBiome(x, y, z, sampler);
                String biomeId = fallbackBiome.getKey().map(key -> key.getValue().getPath()).orElse("");
                if (biomeId.contains("river")) {
                    return fallbackBiome;
                }
            }
        }

        return getRadialBiome(blockX, blockZ);
    }

    private double getDistanceFromCenter(int blockX, int blockZ) {
        if (center != null) {
            return center.distanceFrom(blockX, blockZ);
        }
        return Math.sqrt(blockX * blockX + blockZ * blockZ);
    }

    private double getAngleFromCenter(int blockX, int blockZ) {
        int centerX = center != null ? center.centerX() : 0;
        int centerZ = center != null ? center.centerZ() : 0;
        
        double angle = Math.toDegrees(Math.atan2(blockZ - centerZ, blockX - centerX));
        if (angle < 0) {
            angle += 360.0;
        }
        return angle;
    }

    /**
     * Generate noise for river edges to make them look more natural.
     * Uses angle-based sine waves for consistent wavy patterns around the ring.
     */
    private double generateRiverNoise(int blockX, int blockZ) {
        int centerX = center != null ? center.centerX() : 0;
        int centerZ = center != null ? center.centerZ() : 0;
        
        double angle = Math.atan2(blockZ - centerZ, blockX - centerX);
        
        // Combine multiple frequencies for more organic-looking edges
        // double noise1 = Math.sin(angle * 8);
        // double noise2 = Math.sin(angle * 13) * 0.5;
        // double noise3 = Math.sin(angle * 21) * 0.25;
        
        // // Normalize to 0-1 range
        // return (noise1 + noise2 + noise3) / 1.75 * 0.5 + 0.5;
        double freq1 = Math.sin(angle * 3) * 0.4;
        double freq2 = Math.sin(angle * 5 + 1.3) * 0.25;
        double freq3 = Math.sin(angle * 8 + 2.7) * 0.15;
        double freq4 = Math.sin(angle * 13 + 0.5) * 0.1;
        
        double posNoise = Math.sin(blockX * 0.003 + blockZ * 0.004) * 0.15;
        double posNoise2 = Math.cos(blockX * 0.007 - blockZ * 0.005) * 0.1;
        
        return freq1 + freq2 + freq3 + freq4 + posNoise + posNoise2;
    }

    private RegistryEntry<Biome> getRadialBiome(int blockX, int blockZ) {
        double distance = getDistanceFromCenter(blockX, blockZ);

        if (center != null) {
            // Inside the center biome (before the river ring)
            if (distance < center.radius()) {
                return center.biome();
            }

            // River ring is handled in getBiome() method above for priority
            // This is a fallback check
            if (center.hasRiver()) {
                if (distance < center.radius() + center.riverWidth()) {
                    return center.getRiverBiome();
                }
            }
        }

        // Handle pie slices
        double angle = getAngleFromCenter(blockX, blockZ);

        float accumulatedAngle = 0f;
        for (RadialSlice slice : slices) {
            accumulatedAngle += slice.angle();
            float normalizedAngle = (accumulatedAngle / totalAngle) * 360f;
            if (angle < normalizedAngle) {
                return slice.biome();
            }
        }

        return slices.isEmpty() ? center.biome() : slices.get(0).biome();
    }
}