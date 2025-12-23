package com.radialbiome.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.world.biome.Biome;

public record RadialSlice(
        RegistryEntry<Biome> biome,
        Float angle
) {
    public static final Codec<RadialSlice> CODEC =
            RecordCodecBuilder.create(instance -> instance.group(
                    Biome.REGISTRY_CODEC.fieldOf("biome").forGetter(RadialSlice::biome),
                    Codec.FLOAT.fieldOf("angle").forGetter(RadialSlice::angle)
            ).apply(instance, RadialSlice::new));
}