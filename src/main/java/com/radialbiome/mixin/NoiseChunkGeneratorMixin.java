package com.radialbiome.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.radialbiome.worldgen.RadialBiomeSource;
import com.radialbiome.worldgen.RadialCenterConfig;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.biome.source.BiomeSource;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.chunk.NoiseChunkGenerator;
import net.minecraft.world.gen.noise.NoiseConfig;

@Mixin(NoiseChunkGenerator.class)
public abstract class NoiseChunkGeneratorMixin extends ChunkGenerator {

    private static final BlockState WATER = Blocks.WATER.getDefaultState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.getDefaultState();
    private static final BlockState SAND = Blocks.SAND.getDefaultState();
    private static final BlockState DIRT = Blocks.DIRT.getDefaultState();
    private static final BlockState COARSE_DIRT = Blocks.COARSE_DIRT.getDefaultState();
    private static final BlockState CLAY = Blocks.CLAY.getDefaultState();
    private static final BlockState RED_SAND = Blocks.RED_SAND.getDefaultState();
    private static final BlockState TERRACOTTA = Blocks.TERRACOTTA.getDefaultState();
    private static final BlockState GRASS_BLOCK = Blocks.GRASS_BLOCK.getDefaultState();
    private static final BlockState PODZOL = Blocks.PODZOL.getDefaultState();
    private static final BlockState MUD = Blocks.MUD.getDefaultState();
    private static final BlockState AIR = Blocks.AIR.getDefaultState();
    private static final int SEA_LEVEL = 63;
    private static final int MAX_RIVER_DEPTH = 5;

    protected NoiseChunkGeneratorMixin(BiomeSource biomeSource) {
        super(biomeSource);
    }

    @Inject(method = "buildSurface(Lnet/minecraft/world/ChunkRegion;Lnet/minecraft/world/gen/StructureAccessor;Lnet/minecraft/world/gen/noise/NoiseConfig;Lnet/minecraft/world/chunk/Chunk;)V", at = @At("TAIL"))
    private void radialbiome$carveRiverRing(ChunkRegion region, StructureAccessor structures, 
            NoiseConfig noiseConfig, Chunk chunk, CallbackInfo ci) {
        
        BiomeSource biomeSource = this.getBiomeSource();
        
        if (!(biomeSource instanceof RadialBiomeSource radialSource)) {
            return;
        }
        
        if (!radialSource.hasRiverRing()) {
            return;
        }
        
        RadialCenterConfig center = radialSource.getCenter();
        if (center == null) {
            return;
        }
        
        int chunkStartX = chunk.getPos().getStartX();
        int chunkStartZ = chunk.getPos().getStartZ();
        
        int riverInnerRadius = center.radius();
        int riverOuterRadius = center.radius() + center.riverWidth();
        int centerX = center.centerX();
        int centerZ = center.centerZ();
        
        // Terrain blending distances - these don't affect river width, just how far terrain slopes
        int terrainBlendDistance = 24; // How far out terrain starts sloping toward river
        int nearWaterBlendDistance = 6; // Immediate area next to water with beach-like materials
        
        BlockPos.Mutable pos = new BlockPos.Mutable();
        
        for (int localX = 0; localX < 16; localX++) {
            for (int localZ = 0; localZ < 16; localZ++) {
                int blockX = chunkStartX + localX;
                int blockZ = chunkStartZ + localZ;
                
                double dx = blockX - centerX;
                double dz = blockZ - centerZ;
                double distance = Math.sqrt(dx * dx + dz * dz);
                
                // Generate natural-looking noise for irregular river shape
                double angle = Math.atan2(dz, dx);
                double shapeNoise = generateShapeNoise(blockX, blockZ, angle, center.radius());
                double edgeNoise = generateEdgeNoise(blockX, blockZ, angle);
                double depthNoise = generateDepthNoise(blockX, blockZ, angle);
                
                // Additional noise for material variation
                double materialNoise = generateMaterialNoise(blockX, blockZ);
                
                // Apply large-scale shape distortion for non-circular river
                double radiusDistortion = shapeNoise * center.riverWidth() * 1.5;
                double adjustedInnerRadius = riverInnerRadius + radiusDistortion;
                double adjustedOuterRadius = riverOuterRadius + radiusDistortion;
                
                // Small-scale edge noise for natural-looking banks
                double smallNoiseOffset = center.riverWidth() * 0.15 * edgeNoise;
                
                double adjustedInner = adjustedInnerRadius - smallNoiseOffset;
                double adjustedOuter = adjustedOuterRadius + smallNoiseOffset;
                
                // Find the current surface
                int surfaceY = findSurface(chunk, localX, localZ);
                
                // Get biome for this position
                pos.set(blockX, surfaceY, blockZ);
                RegistryEntry<Biome> biome = region.getBiome(pos);
                
                // Calculate distance from the water edge
                double distanceFromInnerWater = adjustedInner - distance; // Positive = inside inner edge
                double distanceFromOuterWater = distance - adjustedOuter; // Positive = outside outer edge
                
                // Check if inside water
                boolean isInWater = distance >= adjustedInner && distance <= adjustedOuter;
                
                if (isInWater) {
                    // Carve the river channel (same size as before)
                    double riverWidth = adjustedOuter - adjustedInner;
                    double riverProgress = (distance - adjustedInner) / riverWidth;
                    carveRiverChannel(chunk, pos, localX, localZ, surfaceY, riverProgress, depthNoise, biome);
                } else {
                    // Calculate distance from nearest water edge
                    double distanceFromWater;
                    boolean isInnerSide;
                    
                    if (distance < adjustedInner) {
                        distanceFromWater = distanceFromInnerWater;
                        isInnerSide = true;
                    } else {
                        distanceFromWater = distanceFromOuterWater;
                        isInnerSide = false;
                    }
                    
                    // Only blend terrain within the blend distance
                    if (distanceFromWater <= terrainBlendDistance) {
                        blendTerrain(chunk, pos, localX, localZ, surfaceY, distanceFromWater, 
                                     terrainBlendDistance, nearWaterBlendDistance, depthNoise, materialNoise, biome);
                    }
                }
            }
        }
        
        // Second pass: flood fill water into connected low areas
        floodFillWater(chunk, chunkStartX, chunkStartZ, center, terrainBlendDistance);
    }
    
    /**
     * Generate additional noise specifically for material variation
     */
    private double generateMaterialNoise(int blockX, int blockZ) {
        // Use different frequencies to create patchy, irregular patterns
        double noise1 = Math.sin(blockX * 0.08 + blockZ * 0.06) * 0.5;
        double noise2 = Math.cos(blockX * 0.12 - blockZ * 0.09) * 0.3;
        double noise3 = Math.sin((blockX + blockZ) * 0.15) * 0.2;
        double noise4 = Math.cos((blockX - blockZ) * 0.07) * 0.4;
        double noise5 = Math.sin(blockX * 0.23) * Math.cos(blockZ * 0.19) * 0.3;
        
        return (noise1 + noise2 + noise3 + noise4 + noise5) / 1.7 * 0.5 + 0.5;
    }
    
    /**
     * Blend terrain down to meet the river level
     */
    private void blendTerrain(Chunk chunk, BlockPos.Mutable pos, int localX, int localZ,
            int surfaceY, double distanceFromWater, int terrainBlendDistance, 
            int nearWaterBlendDistance, double depthNoise, double materialNoise, RegistryEntry<Biome> biome) {
        
        // Water surface is at SEA_LEVEL - 1, so terrain should meet there
        int waterSurface = SEA_LEVEL - 1;
        
        // How much the terrain needs to come down to meet water level
        int heightAboveWater = surfaceY - waterSurface;
        
        // Don't modify terrain that's already at or below water level
        if (heightAboveWater <= 0) {
            return;
        }
        
        // Calculate blend factor: 0 = at water edge, 1 = at outer blend edge
        double blendProgress = distanceFromWater / terrainBlendDistance;
        blendProgress = MathHelper.clamp(blendProgress, 0.0, 1.0);
        
        // Use ultra smooth curve so terrain gradually rises
        double keepHeightFactor = ultraSmoothstep(blendProgress);
        
        // Add some noise variation to prevent uniformity
        double noiseVariation = 0.85 + 0.15 * depthNoise;
        keepHeightFactor *= noiseVariation;
        
        // Calculate target surface height
        // At water edge (blendProgress=0): target = waterSurface (SEA_LEVEL - 1)
        // At blend edge (blendProgress=1): target = original surfaceY
        int targetSurface = waterSurface + (int)(heightAboveWater * keepHeightFactor);
        targetSurface = Math.max(targetSurface, waterSurface);
        
        // Only carve if we need to lower terrain
        if (surfaceY > targetSurface) {
            // Get original surface block
            pos.set(localX, surfaceY, localZ);
            BlockState originalSurface = chunk.getBlockState(pos);
            
            // Remove blocks above target
            for (int y = targetSurface + 1; y <= surfaceY; y++) {
                pos.set(localX, y, localZ);
                chunk.setBlockState(pos, AIR, 0);
            }
            
            // Set surface block based on distance from water
            pos.set(localX, targetSurface, localZ);
            BlockState surfaceMaterial;
            
            if (distanceFromWater <= nearWaterBlendDistance) {
                // Beach/shore area - use appropriate shoreline materials
                double shoreProgress = distanceFromWater / nearWaterBlendDistance;
                surfaceMaterial = getShoreMaterial(shoreProgress, depthNoise, materialNoise, biome, originalSurface);
            } else {
                // Further from water - blend toward original surface
                double outerProgress = (distanceFromWater - nearWaterBlendDistance) / 
                                       (terrainBlendDistance - nearWaterBlendDistance);
                surfaceMaterial = getBlendedSurfaceMaterial(outerProgress, depthNoise, materialNoise, biome, originalSurface);
            }
            
            chunk.setBlockState(pos, surfaceMaterial, 0);
            
            // Set subsurface
            if (targetSurface > chunk.getBottomY() + 1) {
                pos.set(localX, targetSurface - 1, localZ);
                chunk.setBlockState(pos, getSubsurfaceBlock(biome), 0);
            }
        }
    }
    
    /**
     * Get surface material for the immediate shore area - much more varied now
     */
    private BlockState getShoreMaterial(double shoreProgress, double noise, double materialNoise,
            RegistryEntry<Biome> biome, BlockState originalSurface) {
        
        String biomeName = getBiomeName(biome);
        
        // Combined noise for more variation
        double combinedNoise = (noise + materialNoise) / 2.0;
        
        // Desert/beach biomes - keep sandy but add some variation
        if (biomeName.contains("desert") || biomeName.contains("beach")) {
            if (materialNoise > 0.85) {
                return GRAVEL; // Occasional gravel patches
            }
            return SAND;
        }
        
        // Badlands
        if (biomeName.contains("badlands")) {
            if (shoreProgress < 0.3) {
                return materialNoise > 0.6 ? RED_SAND : TERRACOTTA;
            }
            return materialNoise > 0.4 ? TERRACOTTA : (originalSurface.isAir() ? TERRACOTTA : originalSurface);
        }
        
        // Swamp/mangrove - mostly mud with variation
        if (biomeName.contains("swamp") || biomeName.contains("mangrove")) {
            if (shoreProgress < 0.4) {
                return combinedNoise > 0.7 ? CLAY : MUD;
            }
            return materialNoise > 0.6 ? MUD : DIRT;
        }
        
        // Jungle - dirt and coarse dirt
        if (biomeName.contains("jungle")) {
            if (shoreProgress < 0.3) {
                return combinedNoise > 0.6 ? COARSE_DIRT : GRASS_BLOCK;
            }
            return materialNoise > 0.5 ? GRASS_BLOCK : (originalSurface.isOf(Blocks.GRASS_BLOCK) ? GRASS_BLOCK : DIRT);
        }
        
        // Taiga/cold - more gravel and coarse dirt
        if (biomeName.contains("taiga") || biomeName.contains("snowy") || biomeName.contains("frozen")) {
            if (shoreProgress < 0.3) {
                return combinedNoise > 0.5 ? GRAVEL : COARSE_DIRT;
            }
            if (shoreProgress < 0.6) {
                return materialNoise > 0.6 ? COARSE_DIRT : (originalSurface.isOf(Blocks.PODZOL) ? PODZOL : DIRT);
            }
            return originalSurface.isAir() ? GRASS_BLOCK : originalSurface;
        }
        
        // Default biomes (plains, forest, etc) - much more varied
        if (shoreProgress < 0.2) {
            // Very close to water - occasional sand/gravel but mostly dirt
            if (combinedNoise > 0.8) {
                return GRAVEL;
            } else if (combinedNoise > 0.65) {
                return SAND;
            } else if (combinedNoise > 0.4) {
                return COARSE_DIRT;
            }
            return GRASS_BLOCK;
        }
        
        if (shoreProgress < 0.5) {
            // Mid shore - mostly natural with some dirt patches
            if (materialNoise > 0.75) {
                return SAND;
            } else if (materialNoise > 0.5) {
                return DIRT;
            } else if (originalSurface.isOf(Blocks.GRASS_BLOCK)) {
                return combinedNoise > 0.6 ? DIRT : GRASS_BLOCK;
            }
            return originalSurface.isAir() ? DIRT : originalSurface;
        }
        
        // Outer shore - mostly preserve original with occasional variation
        if (originalSurface.isOf(Blocks.GRASS_BLOCK)) {
            if (materialNoise > 0.8) {
                return DIRT;
            }
            return GRASS_BLOCK;
        }
        return originalSurface.isAir() ? DIRT : originalSurface;
    }
    
    /**
     * Get surface material for the outer blending area - preserve original more often
     */
    private BlockState getBlendedSurfaceMaterial(double outerProgress, double noise, double materialNoise,
            RegistryEntry<Biome> biome, BlockState originalSurface) {
        
        // Mostly preserve original surface, with rare dirt patches very close to shore
        if (outerProgress < 0.15 && materialNoise > 0.85) {
            if (originalSurface.isOf(Blocks.GRASS_BLOCK)) {
                return DIRT;
            }
        }
        
        // Return original surface type
        if (originalSurface.isOf(Blocks.GRASS_BLOCK)) {
            return GRASS_BLOCK;
        } else if (originalSurface.isOf(Blocks.SAND)) {
            return SAND;
        } else if (originalSurface.isOf(Blocks.RED_SAND)) {
            return RED_SAND;
        } else if (originalSurface.isOf(Blocks.PODZOL)) {
            return PODZOL;
        } else if (originalSurface.isOf(Blocks.MYCELIUM)) {
            return originalSurface;
        } else if (originalSurface.isOf(Blocks.MUD)) {
            return MUD;
        }
        
        return originalSurface.isAir() ? DIRT : originalSurface;
    }
    
    /**
     * Generates large-scale noise to make the river non-circular
     */
    private double generateShapeNoise(int blockX, int blockZ, double angle, int baseRadius) {
        double freq1 = Math.sin(angle * 3) * 0.4;
        double freq2 = Math.sin(angle * 5 + 1.3) * 0.25;
        double freq3 = Math.sin(angle * 8 + 2.7) * 0.15;
        double freq4 = Math.sin(angle * 13 + 0.5) * 0.1;
        
        double posNoise = Math.sin(blockX * 0.003 + blockZ * 0.004) * 0.15;
        double posNoise2 = Math.cos(blockX * 0.007 - blockZ * 0.005) * 0.1;
        
        return freq1 + freq2 + freq3 + freq4 + posNoise + posNoise2;
    }
    
    private int findSurface(Chunk chunk, int localX, int localZ) {
        BlockPos.Mutable pos = new BlockPos.Mutable();
        pos.set(localX, chunk.getTopYInclusive(), localZ);
        
        while (pos.getY() > chunk.getBottomY()) {
            BlockState state = chunk.getBlockState(pos);
            if (!state.isAir() && !state.isOf(Blocks.WATER) && !isPlant(state)) {
                return pos.getY();
            }
            pos.setY(pos.getY() - 1);
        }
        return SEA_LEVEL;
    }
    
    private boolean isPlant(BlockState state) {
        return state.isOf(Blocks.SHORT_GRASS) || state.isOf(Blocks.TALL_GRASS) ||
               state.isOf(Blocks.FERN) || state.isOf(Blocks.LARGE_FERN) ||
               state.isOf(Blocks.DEAD_BUSH) || state.isOf(Blocks.SEAGRASS) ||
               state.isOf(Blocks.KELP) || state.isOf(Blocks.KELP_PLANT);
    }
    
    private void carveRiverChannel(Chunk chunk, BlockPos.Mutable pos, int localX, int localZ, 
            int surfaceY, double riverProgress, double depthNoise, RegistryEntry<Biome> biome) {
        
        // Deeper in the middle, shallower at edges (U-shaped river bed)
        double centeredness = 1.0 - Math.abs(riverProgress - 0.5) * 2.0;
        double depthFactor = smoothstep(centeredness);
        
        int baseDepth = 2;
        int variableDepth = (int)((MAX_RIVER_DEPTH - baseDepth) * depthFactor * (0.7 + 0.3 * depthNoise));
        int totalDepth = baseDepth + variableDepth;
        
        int riverBottom = SEA_LEVEL - totalDepth;
        int waterSurface = SEA_LEVEL - 1;
        
        for (int y = riverBottom; y <= Math.max(surfaceY, waterSurface + 1); y++) {
            pos.set(localX, y, localZ);
            
            if (y <= waterSurface) {
                chunk.setBlockState(pos, WATER, 0);
            } else {
                chunk.setBlockState(pos, AIR, 0);
            }
        }
        
        // Set riverbed
        pos.set(localX, riverBottom - 1, localZ);
        chunk.setBlockState(pos, getRiverbedBlock(riverProgress, depthNoise, biome), 0);
        
        if (totalDepth > 3) {
            pos.set(localX, riverBottom - 2, localZ);
            chunk.setBlockState(pos, getSubsurfaceBlock(biome), 0);
        }
    }
    
    /**
     * Flood fill water into connected areas below sea level
     */
    private void floodFillWater(Chunk chunk, int chunkStartX, int chunkStartZ, 
            RadialCenterConfig center, int terrainBlendDistance) {
        
        BlockPos.Mutable pos = new BlockPos.Mutable();
        int waterLevel = SEA_LEVEL - 1;
        
        for (int localX = 0; localX < 16; localX++) {
            for (int localZ = 0; localZ < 16; localZ++) {
                int blockX = chunkStartX + localX;
                int blockZ = chunkStartZ + localZ;
                
                double dx = blockX - center.centerX();
                double dz = blockZ - center.centerZ();
                double distance = Math.sqrt(dx * dx + dz * dz);
                
                double angle = Math.atan2(dz, dx);
                double shapeNoise = generateShapeNoise(blockX, blockZ, angle, center.radius());
                double radiusDistortion = shapeNoise * center.riverWidth() * 1.5;
                
                double riverInner = center.radius() + radiusDistortion;
                double riverOuter = center.radius() + center.riverWidth() + radiusDistortion;
                double totalRange = terrainBlendDistance + 20;
                
                // Only process areas near the river
                if (distance < riverInner - totalRange || distance > riverOuter + totalRange) {
                    continue;
                }
                
                int surfaceY = findSurface(chunk, localX, localZ);
                
                // Fill low spots with water
                if (surfaceY < waterLevel) {
                    boolean connectedToRiver = isConnectedToRiver(chunk, localX, localZ, surfaceY, waterLevel);
                    
                    if (connectedToRiver || (distance >= riverInner && distance <= riverOuter)) {
                        for (int y = surfaceY + 1; y <= waterLevel; y++) {
                            pos.set(localX, y, localZ);
                            BlockState current = chunk.getBlockState(pos);
                            if (current.isAir() || isPlant(current)) {
                                chunk.setBlockState(pos, WATER, 0);
                            }
                        }
                    }
                }
                
                // Fill caves/ravines that intersect river
                for (int y = surfaceY; y >= Math.max(chunk.getBottomY(), waterLevel - 20); y--) {
                    pos.set(localX, y, localZ);
                    BlockState state = chunk.getBlockState(pos);
                    
                    if (state.isAir() && y <= waterLevel) {
                        if (distance >= riverInner && distance <= riverOuter) {
                            chunk.setBlockState(pos, WATER, 0);
                        } else if (isAdjacentToWater(chunk, localX, y, localZ)) {
                            chunk.setBlockState(pos, WATER, 0);
                        }
                    }
                }
            }
        }
    }
    
    private boolean isAdjacentToWater(Chunk chunk, int localX, int y, int localZ) {
        BlockPos.Mutable pos = new BlockPos.Mutable();
        int[][] neighbors = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
        
        for (int[] offset : neighbors) {
            int nx = localX + offset[0];
            int nz = localZ + offset[1];
            
            if (nx < 0 || nx >= 16 || nz < 0 || nz >= 16) {
                continue;
            }
            
            pos.set(nx, y, nz);
            if (chunk.getBlockState(pos).isOf(Blocks.WATER)) {
                return true;
            }
        }
        return false;
    }
    
    private boolean isConnectedToRiver(Chunk chunk, int localX, int localZ, int surfaceY, int waterLevel) {
        BlockPos.Mutable pos = new BlockPos.Mutable();
        int[][] neighbors = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}, {-1, -1}, {-1, 1}, {1, -1}, {1, 1}};
        
        for (int[] offset : neighbors) {
            int nx = localX + offset[0];
            int nz = localZ + offset[1];
            
            if (nx < 0 || nx >= 16 || nz < 0 || nz >= 16) {
                continue;
            }
            
            for (int y = surfaceY; y <= waterLevel; y++) {
                pos.set(nx, y, nz);
                if (chunk.getBlockState(pos).isOf(Blocks.WATER)) {
                    return true;
                }
            }
        }
        
        return false;
    }
    
    private BlockState getRiverbedBlock(double riverProgress, double noise, RegistryEntry<Biome> biome) {
        String biomeName = getBiomeName(biome);
        double centeredness = 1.0 - Math.abs(riverProgress - 0.5) * 2.0;
        
        if (biomeName.contains("desert")) {
            return centeredness > 0.5 && noise > 0.6 ? CLAY : SAND;
        }
        
        if (biomeName.contains("badlands")) {
            if (centeredness > 0.6) {
                return noise > 0.5 ? CLAY : TERRACOTTA;
            }
            return noise > 0.7 ? RED_SAND : TERRACOTTA;
        }
        
        if (biomeName.contains("swamp") || biomeName.contains("mangrove")) {
            return noise > 0.4 ? MUD : CLAY;
        }
        
        if (biomeName.contains("jungle")) {
            return centeredness > 0.5 ? (noise > 0.5 ? CLAY : MUD) : (noise > 0.6 ? GRAVEL : COARSE_DIRT);
        }
        
        if (biomeName.contains("taiga") || biomeName.contains("snowy") || biomeName.contains("frozen")) {
            return centeredness > 0.5 ? GRAVEL : (noise > 0.5 ? GRAVEL : COARSE_DIRT);
        }
        
        // Default
        if (centeredness > 0.6 && noise > 0.5) {
            return CLAY;
        } else if (centeredness > 0.3) {
            return GRAVEL;
        }
        return noise > 0.7 ? GRAVEL : SAND;
    }
    
    private BlockState getSubsurfaceBlock(RegistryEntry<Biome> biome) {
        String biomeName = getBiomeName(biome);
        
        if (biomeName.contains("desert") || biomeName.contains("beach")) {
            return SAND;
        } else if (biomeName.contains("badlands")) {
            return TERRACOTTA;
        } else if (biomeName.contains("swamp") || biomeName.contains("mangrove")) {
            return MUD;
        }
        
        return DIRT;
    }
    
    private String getBiomeName(RegistryEntry<Biome> biome) {
        return biome.getKey()
                .map(key -> key.getValue().getPath().toLowerCase())
                .orElse("");
    }
    
    private double generateEdgeNoise(int blockX, int blockZ, double angle) {
        double noise1 = Math.sin(angle * 8 + blockX * 0.01);
        double noise2 = Math.sin(angle * 13 + blockZ * 0.01) * 0.5;
        double noise3 = Math.sin(angle * 21 + (blockX + blockZ) * 0.005) * 0.25;
        double noise4 = Math.sin(blockX * 0.05) * Math.cos(blockZ * 0.05) * 0.3;
        
        return (noise1 + noise2 + noise3 + noise4) / 2.05 * 0.3 + 0.5;
    }
    
    private double generateDepthNoise(int blockX, int blockZ, double angle) {
        double noise1 = Math.sin(angle * 5 + blockX * 0.02);
        double noise2 = Math.cos(angle * 7 + blockZ * 0.02) * 0.6;
        double noise3 = Math.sin((blockX - blockZ) * 0.03) * 0.4;
        
        return (noise1 + noise2 + noise3) / 2.0 * 0.5 + 0.5;
    }
    
    private double smoothstep(double x) {
        x = MathHelper.clamp(x, 0.0, 1.0);
        return x * x * (3 - 2 * x);
    }
    
    /**
     * Ultra smooth interpolation for very gradual terrain blending
     */
    private double ultraSmoothstep(double x) {
        x = MathHelper.clamp(x, 0.0, 1.0);
        // Attempt a more gradual falloff using double smootherstep
        double t = x * x * x * (x * (x * 6 - 15) + 10);
        return t * t * (3 - 2 * t);
    }
}