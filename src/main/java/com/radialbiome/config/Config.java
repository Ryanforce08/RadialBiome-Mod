package com.radialbiome.config;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

public class Config {
    public String centerBiome = "minecraft:plains";
    public int centerRadius = 200;
    public String waterBiome = "minecraft:ocean";
    public int waterRadius = 260;
    public List<String> sliceBiomes = List.of("minecraft:desert", "minecraft:savanna", "minecraft:jungle", "minecraft:taiga", "minecraft:snowy_plains");
    public int blendWidth = 16;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static Config load(File configFile) {
        try {
            if (!configFile.exists()) {
                Config cfg = new Config();
                try (FileWriter writer = new FileWriter(configFile)) {
                    GSON.toJson(cfg, writer);
                }
                return cfg;
            }
            try (FileReader reader = new FileReader(configFile)) {
                return GSON.fromJson(reader, Config.class);
            }
        } catch (IOException e) {
            e.printStackTrace();
            return new Config();
        }
    }
}
