package com.radialbiome.worldgen;

import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public final class RadialBiomeSourceType {
    
    public static void register() {
        Registry.register(
                Registries.BIOME_SOURCE,
                Identifier.of("radialbiome", "radial"),
                RadialBiomeSource.MAP_CODEC
        );
    }
}