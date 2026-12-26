package com.toppedarrow.potionmixer;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.WrittenBookContent;

public class AlchemistProgression {
    // Preserved original secret sequence digest.
    private static final String SECRET_HASH =
            "d360135f468b853807e5ff1112838bf952c812322b67f03885d4b123a1f9f33a";
    private static final String UNLOCK_MESSAGE_B64 =
            "WW91IGFyZSBub3cgYW4gQWxjaGVtaXN0";

    private final Map<UUID, List<String>> recent = new HashMap<>();

    public boolean hasAlchemist(Player player, ModConfig config) {
        if (!config.requireAlchemistRole) {
            return true;
        }
        return Boolean.TRUE.equals(player.getAttached(ModAttachments.ALCHEMIST));
    }

    public boolean hasUnlockedAttachment(Player player) {
        return Boolean.TRUE.equals(player.getAttached(ModAttachments.ALCHEMIST));
    }

    public void clearAll() {
        recent.clear();
    }

    public void clearPlayer(UUID uuid) {
        recent.remove(uuid);
    }

    public void trackConsumption(ServerPlayer player, ItemStack stack) {
        List<String> list = recent.computeIfAbsent(player.getUUID(), u -> new ArrayList<>());
        if (player.getActiveEffects().isEmpty()) {
            list.clear();
        }
        StringBuilder token = new StringBuilder(
                BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath()).append('|');
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents != null) {
            for (MobEffectInstance effect : contents.getAllEffects()) {
                token.append(effect.getEffect().getRegisteredName()).append(effect.getAmplifier());
            }
        }
        list.add(token.toString());
        if (list.size() > 4) {
            list.remove(0);
        }
        if (!SECRET_HASH.equals(digest(String.join(";", list)))) {
            return;
        }

        list.clear();
        giveNotesBook(player);
        awardAdvancement(player, "become_alchemist");
        if (hasUnlockedAttachment(player)) {
            return;
        }
        player.setAttached(ModAttachments.ALCHEMIST, true);
        ServerLevel level = player.level();
        level.playSound(null, player.blockPosition(),
                SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1.0f, 0.6f);
        level.sendParticles(ParticleTypes.ENCHANT, player.getX(),
                player.getY() + 1.5, player.getZ(), 80, 0.6, 0.8, 0.6, 0.5);
        level.sendParticles(ParticleTypes.WITCH, player.getX(),
                player.getY() + 1.0, player.getZ(), 40, 0.4, 0.8, 0.4, 0.1);
        ModText.chat(player, ModText.tr("message.potion-mixer.alchemist_unlocked",
                new String(Base64.getDecoder().decode(UNLOCK_MESSAGE_B64), StandardCharsets.UTF_8)));
    }

    public static void giveNotesBook(ServerPlayer player) {
        ItemStack book = createOldNotesBook();
        if (!player.addItem(book)) {
            player.drop(book, false, Prediction.SERVER_ONLY);
        }
    }

    public static ItemStack createOldNotesBook() {
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, createOldNotesContent());
        return book;
    }

    public static WrittenBookContent createOldNotesContent() {
        List<Filterable<Component>> pages = List.of(
                Filterable.passThrough(ModText.tr("book.potion-mixer.old_notes.page1",
                        "BREWING\n\nAwkward Potion + Poisonous Potato = Nausea\n\n"
                                + "Potato + Spider Eye = Poisonous Potato\n\n"
                                + "Redstone extends Nausea.")),
                Filterable.passThrough(ModText.tr("book.potion-mixer.old_notes.page2",
                        "CAULDRON\n\nPour up to 3 potions into an empty cauldron. "
                                + "Nausea is free.\n\nUse a glass bottle to collect, or dip arrows.")),
                Filterable.passThrough(ModText.tr("book.potion-mixer.old_notes.page3",
                        "EXTRAS\n\nGlowstone dust: level I becomes II.\n\n"
                                + "Nausea + good effects: boost, then a crash.\n\n"
                                + "Rotten flesh: +10s crash, max 60s.")),
                Filterable.passThrough(ModText.tr("book.potion-mixer.old_notes.page4",
                        "MORE\n\nSneak and tap a cauldron with an empty hand to read it.\n\n"
                                + "Hold a potion in your other hand and tap an empty one.\n\n"
                                + "Ink sac: hide a potion. Sneak + bucket: dump it.")),
                Filterable.passThrough(ModText.tr("book.potion-mixer.old_notes.page5",
                        "GOLDEN ELIXIR\n\nFill a cauldron with water.\n\n"
                                + "Add 8 golden apples, then bottle it.\n\n"
                                + "Nausea boosts it, but the crash blinds you.")),
                Filterable.passThrough(ModText.tr("book.potion-mixer.old_notes.page6",
                        "CRASH CURE\n\nEmpty cauldron: fermented spider eye + honey bottle.\n\n"
                                + "Drink, splash, or linger it during a crash."))
        );
        return new WrittenBookContent(
                Filterable.passThrough("Old Notes"), "Unknown", 0, pages, true);
    }

    public static WrittenBookContent createTornHintContent() {
        List<Filterable<Component>> pages = List.of(
                Filterable.passThrough(ModText.tr("book.potion-mixer.torn_note.page1",
                        "TORN ALCHEMIST PAGE\n\n"
                                + "Empty cauldrons can blend up to three potions into one.\n\n"
                                + "A potato fouled with a spider eye brews Nausea from an awkward base.")),
                Filterable.passThrough(ModText.tr("book.potion-mixer.torn_note.page2",
                        "Mixing Nausea with beneficial brews amplifies them - at the price of a painful crash.\n\n"
                                + "Glowstone strengthens level I effects. Rotten flesh lengthens the crash. "
                                + "Dip arrows to coat them.")),
                Filterable.passThrough(ModText.tr("book.potion-mixer.torn_note.page3",
                        "The deeper arts - golden elixirs, ink-cloaked brews, cauldron reading, and the cure - "
                                + "yield only to true Alchemists.\n\n"
                                + "Rumor speaks of drinking four brews in sequence before the first fades..."))
        );
        return new WrittenBookContent(
                Filterable.passThrough("Torn Alchemist Page"), "Unknown", 1, pages, true);
    }

    public static void awardAdvancement(ServerPlayer player, String path) {
        MinecraftServer server = player.level().getServer();
        if (server == null) return;
        Identifier id = Identifier.fromNamespaceAndPath(PotionMixer.MOD_ID, path);
        AdvancementHolder holder = server.getAdvancements().get(id);
        if (holder == null) return;
        var progress = player.getAdvancements().getOrStartProgress(holder);
        if (!progress.isDone()) {
            for (String criterion : progress.getRemainingCriteria()) {
                player.getAdvancements().award(holder, criterion);
            }
        }
    }

    static String digest(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest
                    .getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            return "";
        }
    }
}
