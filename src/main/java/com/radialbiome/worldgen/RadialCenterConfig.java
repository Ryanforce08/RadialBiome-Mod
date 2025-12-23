package com.radialbiome.worldgen;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.world.biome.Biome;

public record RadialCenterConfig(
        RegistryEntry<Biome> biome,
        int radius,
        Optional<RegistryEntry<Biome>> riverBiome,
        int riverWidth,
        int centerX,
        int centerZ
) {
    public static final Codec<RadialCenterConfig> CODEC =
            RecordCodecBuilder.create(instance -> instance.group(
                    Biome.REGISTRY_CODEC.fieldOf("biome").forGetter(RadialCenterConfig::biome),
                    Codec.INT.fieldOf("radius").forGetter(RadialCenterConfig::radius),
                    Biome.REGISTRY_CODEC.optionalFieldOf("river_biome").forGetter(RadialCenterConfig::riverBiome),
                    Codec.INT.optionalFieldOf("river_width", 0).forGetter(RadialCenterConfig::riverWidth),
                    Codec.INT.optionalFieldOf("center_x", 0).forGetter(RadialCenterConfig::centerX),
                    Codec.INT.optionalFieldOf("center_z", 0).forGetter(RadialCenterConfig::centerZ)
            ).apply(instance, (biome, radius, riverBiome, riverWidth, centerX, centerZ) ->
                    new RadialCenterConfig(biome, radius, riverBiome, riverWidth, centerX, centerZ)));
    
    // Helper method to check if river exists
    public boolean hasRiver() {
        return riverBiome.isPresent() && riverWidth > 0;
    }
    
    // Helper to get river biome safely
    public RegistryEntry<Biome> getRiverBiome() {
        return riverBiome.orElse(null);
    }
    
    // Calculate distance from this center
    public double distanceFrom(int blockX, int blockZ) {
        double dx = blockX - centerX;
        double dz = blockZ - centerZ;
        return Math.sqrt(dx * dx + dz * dz);
    }
    
    // Calculate angle from this center (in degrees, 0-360)
    public double angleFrom(int blockX, int blockZ) {
        double angle = Math.toDegrees(Math.atan2(blockZ - centerZ, blockX - centerX));
        if (angle < 0) {
            angle += 360.0;
        }
        return angle;
    }
}