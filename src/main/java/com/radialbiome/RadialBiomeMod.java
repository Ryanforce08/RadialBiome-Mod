package com.radialbiome;

import com.radialbiome.worldgen.RadialWorldGen;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RadialBiomeMod implements ModInitializer {
    public static final String MOD_ID = "radialbiome";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        LOGGER.info("Initializing Radial Biome Mod");
        
        // Register the custom biome source
        RadialWorldGen.setup();
        
        LOGGER.info("Radial Biome Mod initialized successfully!");
    }
}