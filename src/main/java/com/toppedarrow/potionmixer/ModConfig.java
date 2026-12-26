package com.toppedarrow.potionmixer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ModConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger(PotionMixer.MOD_ID);
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = PotionMixer.MOD_ID + ".json";

    public int maxPotionsPerCauldron = 3;
    public int baseCrashSeconds = 20;
    public int rottenFleshBonusSeconds = 10;
    public int maxRottenFlesh = 4;
    public int maxStackedCrashSeconds = 120;
    public int arrowsPerCauldronLevel = 4;
    public int goldenApplesForElixir = 8;
    public int elixirDurationTicks = 1200;
    public int nauseaDurationTicks = 600;
    public int extendedNauseaDurationTicks = 1600;
    public boolean requireAlchemistRole = true;
    public double alchemistSaveIngredientChance = 0.5;
    public boolean allowReMixingPlainPotions = false;
    public boolean allowBrewingNauseaExtension = true;
    public boolean spawnAlchemistHintsInLoot = true;
    public boolean cauldronLiquidDisplay = true;
    public boolean cauldronParticles = true;

    public static ModConfig defaults() {
        ModConfig config = new ModConfig();
        config.sanitize();
        return config;
    }

    public static ModConfig load() {
        return load(FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME));
    }

    public static ModConfig load(Path path) {
        ModConfig config = new ModConfig();
        if (Files.exists(path)) {
            try {
                String json = Files.readString(path);
                ModConfig loaded = GSON.fromJson(json, ModConfig.class);
                if (loaded != null) {
                    config = loaded;
                }
            } catch (Exception e) {
                LOGGER.warn("Failed to read config {}, using defaults", path, e);
            }
        }
        config.sanitize();
        config.save(path);
        return config;
    }

    public void save(Path path) {
        sanitize();
        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(path, GSON.toJson(this));
        } catch (IOException e) {
            LOGGER.warn("Failed to save config {}", path, e);
        }
    }

    public void sanitize() {
        maxPotionsPerCauldron = clamp(maxPotionsPerCauldron, 1, 9);
        baseCrashSeconds = clamp(baseCrashSeconds, 1, 300);
        rottenFleshBonusSeconds = clamp(rottenFleshBonusSeconds, 0, 120);
        maxRottenFlesh = clamp(maxRottenFlesh, 0, 20);
        int singleMax = baseCrashSeconds + rottenFleshBonusSeconds * maxRottenFlesh;
        maxStackedCrashSeconds = clamp(maxStackedCrashSeconds, singleMax, 600);
        arrowsPerCauldronLevel = clamp(arrowsPerCauldronLevel, 1, 16);
        goldenApplesForElixir = clamp(goldenApplesForElixir, 1, 64);
        elixirDurationTicks = clamp(elixirDurationTicks, 200, 12000);
        nauseaDurationTicks = clamp(nauseaDurationTicks, 100, 6000);
        extendedNauseaDurationTicks = clamp(extendedNauseaDurationTicks, nauseaDurationTicks, 12000);
        if (Double.isNaN(alchemistSaveIngredientChance) || Double.isInfinite(alchemistSaveIngredientChance)) {
            alchemistSaveIngredientChance = 0.5;
        }
        alchemistSaveIngredientChance = Math.max(0.0, Math.min(1.0, alchemistSaveIngredientChance));
    }

    public int crashSecondsForFlesh(int flesh) {
        return baseCrashSeconds + rottenFleshBonusSeconds * Math.max(0, flesh);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
