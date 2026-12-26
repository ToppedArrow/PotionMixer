package com.toppedarrow.potionmixer;

import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.SetComponentsFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders;

public class PotionMixer implements ModInitializer {
    public static final String MOD_ID = "potion-mixer";

    private static final Set<ResourceKey<LootTable>> HINT_LOOT_TABLES = Set.of(
            BuiltInLootTables.IGLOO_CHEST,
            BuiltInLootTables.STRONGHOLD_LIBRARY,
            BuiltInLootTables.VILLAGE_TEMPLE
    );

    private static ModConfig config = ModConfig.defaults();
    private static AlchemistProgression progression;
    private static CrashManager crashManager;
    private static CauldronManager cauldronManager;

    public static ModConfig config() {
        return config;
    }

    public static AlchemistProgression progression() {
        return progression;
    }

    public static CrashManager crashManager() {
        return crashManager;
    }

    public static CauldronManager cauldronManager() {
        return cauldronManager;
    }

    public static boolean hasMixedCauldron(Level level, BlockPos pos) {
        return cauldronManager != null && cauldronManager.hasMix(level, pos);
    }

    public static void onDrink(ServerPlayer player, ItemStack stack) {
        if (crashManager != null) {
            crashManager.onDrink(player, stack);
        }
    }

    @Override
    public void onInitialize() {
        config = ModConfig.load();
        ModAttachments.init();

        progression = new AlchemistProgression();
        crashManager = new CrashManager(config, progression);
        cauldronManager = new CauldronManager(config, progression);

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            progression.clearAll();
            cauldronManager.load(server);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            cauldronManager.save(server);
            progression.clearAll();
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                progression.clearPlayer(handler.player.getUUID()));
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) ->
                cauldronManager.onEntityLoad(entity));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            cauldronManager.tick(server);
            server.getPlayerList().getPlayers().forEach(crashManager::tick);
        });
        UseBlockCallback.EVENT.register(cauldronManager::useBlock);

        if (config.spawnAlchemistHintsInLoot) {
            LootTableEvents.MODIFY.register((key, tableBuilder, source, registries) -> {
                if (source.isBuiltin() && HINT_LOOT_TABLES.contains(key)) {
                    LootPool.Builder pool = LootPool.lootPool()
                            .setRolls(ContextIntProviders.exactly(1))
                            .when(LootItemRandomChanceCondition.randomChance(0.25f))
                            .add(LootItem.lootTableItem(Items.WRITTEN_BOOK)
                                    .apply(SetComponentsFunction.setComponent(
                                            DataComponents.WRITTEN_BOOK_CONTENT,
                                            AlchemistProgression.createTornHintContent())));
                    tableBuilder.withPool(pool);
                }
            });
        }
    }
}
