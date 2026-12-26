package com.toppedarrow.potionmixer;

import java.util.*;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.AreaEffectCloud;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.component.WrittenBookContent;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.component.CustomData;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public class PotionMixer implements ModInitializer {
    public static final String MOD_ID = "potion-mixer";
    private static final int MAX_POTIONS = 3; // nausea is free

    private static class Mix {
        int potions;
        boolean glow; // glowstone added
        boolean dipped; // used for arrows, so it can't be bottled
        boolean eye, honey; // the two crash cure ingredients
        int apples; // golden apples sacrificed, 8 are needed
        boolean hidden;
        int flesh; // each adds 10s to the crash, max 4
        final Map<Holder<MobEffect>, MobEffectInstance> effects = new LinkedHashMap<>();
    }

    // Forgotten when the game or server restarts
    private final Map<GlobalPos, Mix> mixes = new HashMap<>();

    // A crash a player still owes. Saved with the player, cleared by death.
    public record Crash(List<Holder<MobEffect>> boosted, int delay, int left,
            boolean blind) {
        static final Codec<Crash> CODEC = RecordCodecBuilder.create(i -> i.group(
                BuiltInRegistries.MOB_EFFECT.holderByNameCodec().listOf()
                        .fieldOf("boosted").forGetter(Crash::boosted),
                Codec.INT.fieldOf("delay").forGetter(Crash::delay),
                Codec.INT.fieldOf("left").forGetter(Crash::left),
                Codec.BOOL.optionalFieldOf("blind", false).forGetter(Crash::blind)
        ).apply(i, Crash::new));
    }

    private static final AttachmentType<Crash> CRASH = AttachmentRegistry.createPersistent(
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "crash"), Crash.CODEC);

    private static final AttachmentType<Boolean> B =
            AttachmentRegistry.<Boolean>builder()
                    .persistent(Codec.BOOL)
                    .copyOnDeath()
                    .buildAndRegister(ResourceLocation.fromNamespaceAndPath(MOD_ID, "b"));

    public static boolean has(Player player) {
        return Boolean.TRUE.equals(player.getAttached(B));
    }

    private static final Map<UUID, List<String>> recent = new HashMap<>();
    private static final String K = "d360135f468b853807e5ff1112838bf952c812322b67f03885d4b123a1f9f33a";

    private static void track(ServerPlayer player, ItemStack stack) {
        List<String> list = recent.computeIfAbsent(player.getUUID(), u -> new ArrayList<>());
        if (player.getActiveEffects().isEmpty()) list.clear();
        StringBuilder t = new StringBuilder(
                BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath()).append('|');
        PotionContents c = stack.get(DataComponents.POTION_CONTENTS);
        if (c != null) {
            for (MobEffectInstance e : c.getAllEffects()) {
                t.append(e.getEffect().getRegisteredName()).append(e.getAmplifier());
            }
        }
        list.add(t.toString());
        if (list.size() > 4) list.remove(0);
        if (!K.equals(digest(String.join(";", list)))) return;

        list.clear();
        giveBook(player);
        if (has(player)) return;
        player.setAttached(B, true);
        player.level().playSound(null, player.blockPosition(),
                SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1, 0.6f);
        ServerLevel level = (ServerLevel) player.level();
        level.sendParticles(ParticleTypes.ENCHANT, player.getX(),
                player.getY() + 1.5, player.getZ(), 80, 0.6, 0.8, 0.6, 0.5);
        level.sendParticles(ParticleTypes.WITCH, player.getX(),
                player.getY() + 1, player.getZ(), 40, 0.4, 0.8, 0.4, 0.1);
        player.displayClientMessage(Component.literal(
                new String(Base64.getDecoder().decode("WW91IGFyZSBub3cgYW4gQWxjaGVtaXN0"))), false);
    }

    private static String digest(String text) {
        try {
            return HexFormat.of().formatHex(java.security.MessageDigest
                    .getInstance("SHA-256").digest(text.getBytes()));
        } catch (java.security.NoSuchAlgorithmException e) {
            return "";
        }
    }

    private static void giveBook(ServerPlayer player) {
        List<Filterable<Component>> pages = new ArrayList<>();
        for (String text : new String[] {
                "BREWING\n\nAwkward Potion + Poisonous Potato = Nausea\n\n"
                        + "Potato + Spider Eye = Poisonous Potato",
                "CAULDRON\n\nPour up to 3 potions into an empty cauldron. "
                        + "Nausea is free.\n\nUse a glass bottle to collect.",
                "EXTRAS\n\nGlowstone dust: level I becomes II.\n\n"
                        + "Nausea + good effects: boost, then a crash.\n\n"
                        + "Rotten flesh: +10s crash, max 60s.",
                "MORE\n\nSneak and tap a cauldron with an empty hand to read it.\n\n"
                        + "Hold a potion in your other hand and tap an empty one.\n\n"
                        + "Ink sac: hide a potion.",
                "GOLDEN ELIXIR\n\nFill a cauldron with water.\n\n"
                        + "Add 8 golden apples, then bottle it.\n\n"
                        + "Nausea boosts it, but the crash blinds you.",
                "CRASH CURE\n\nEmpty cauldron: fermented spider eye + honey bottle.\n\n"
                        + "Drink it during a crash." }) {
            pages.add(Filterable.passThrough(Component.literal(text)));
        }
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(
                Filterable.passThrough("Old Notes"), "Unknown", 0, pages, true));
        if (!player.addItem(book)) player.drop(book, false);
    }

    private static void tell(Player player, Component text) {
        player.displayClientMessage(text, false);
    }

    private static void inspect(Player player, Iterable<MobEffectInstance> effects) {
        for (MobEffectInstance e : effects) {
            tell(player, Component.translatable(e.getEffect().value().getDescriptionId())
                    .append(" level " + (e.getAmplifier() + 1)
                            + ", " + e.getDuration() / 20 + "s"));
        }
    }

    public static int crashSeconds(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? 0 : data.copyTag().getIntOr("pm_crash", 0);
    }

    // Called when a player finishes drinking a boosted potion
    public static void onDrink(ServerPlayer player, ItemStack stack) {
        track(player, stack);
        CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
        if (custom != null && custom.copyTag().getBooleanOr("pm_cure", false)) {
            cure(player);
            return;
        }
        int seconds = crashSeconds(stack);
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (seconds <= 0 || contents == null) return;
        Set<Holder<MobEffect>> boosted = new LinkedHashSet<>();
        int delay = 0;
        for (MobEffectInstance e : contents.getAllEffects()) {
            if (!e.getEffect().value().isBeneficial()) continue;
            boosted.add(e.getEffect());
            delay = Math.max(delay, e.getDuration());
        }
        owe(player, boosted, delay, stack);
    }

    private static void owe(ServerPlayer player, Set<Holder<MobEffect>> boosted,
            int delay, ItemStack stack) {
        int left = crashSeconds(stack) * 20;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        boolean blind = data != null && data.copyTag().getBooleanOr("pm_blind", false);
        Crash old = player.getAttached(CRASH);
        if (old != null) {
            boosted.addAll(old.boosted());
            delay = Math.max(delay, old.delay());
            left = Math.max(left, old.left());
            blind = blind || old.blind();
        }
        player.setAttached(CRASH, new Crash(List.copyOf(boosted), delay, left, blind));
    }

    // Only works once the crash has started, so it can't be taken early
    private static void cure(ServerPlayer player) {
        Crash c = player.getAttached(CRASH);
        if (c == null || c.delay() > 0) {
            player.displayClientMessage(
                    Component.literal("There's no crash to cure yet"), true);
            return;
        }
        player.removeAttached(CRASH);
        player.removeEffect(MobEffects.NAUSEA);
        if (c.blind()) player.removeEffect(MobEffects.BLINDNESS);
    }

    private static ItemStack curePotion() {
        ItemStack stack = makePotion("Crash Cure", List.of());
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(
                Optional.empty(), Optional.of(0xFFFFFF), List.of(), Optional.empty()));
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("pm_cure", true);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    private void tick(ServerPlayer player) {
        Crash c = player.getAttached(CRASH);
        if (c == null || !player.isAlive()) return;
        if (c.delay() > 0) {
            // Good effects gone early (milk) means the crash starts now
            boolean active = c.boosted().stream().anyMatch(player::hasEffect);
            player.setAttached(CRASH,
                    new Crash(c.boosted(), active ? c.delay() - 1 : 0,
                            c.left(), c.blind()));
            return;
        }
        MobEffectInstance now = player.getEffect(MobEffects.NAUSEA);
        if (now == null || now.getDuration() < c.left() - 5) {
            player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, c.left(), 0));
        }
        if (c.blind()) {
            MobEffectInstance dark = player.getEffect(MobEffects.BLINDNESS);
            if (dark == null || dark.getDuration() < c.left() - 5) {
                player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, c.left(), 0));
            }
        }
        if (c.left() <= 1) player.removeAttached(CRASH);
        else player.setAttached(CRASH, new Crash(c.boosted(), 0, c.left() - 1, c.blind()));
    }

    private static boolean isBoosted(Mix mix) {
        return mix.effects.containsKey(MobEffects.NAUSEA) && (mix.apples > 0
                || mix.effects.values().stream()
                        .anyMatch(e -> e.getEffect().value().isBeneficial()));
    }

    // e.g. "Boosted Potion of Speed II + Strength"
    private static Component describe(String start, List<MobEffectInstance> effects) {
        MutableComponent name = Component.literal(start + " of ");
        for (int i = 0; i < effects.size(); i++) {
            MobEffectInstance e = effects.get(i);
            if (i > 0) name.append(" + ");
            Component effect = Component.translatable(
                    e.getEffect().value().getDescriptionId());
            if (e.getAmplifier() > 0) {
                effect = Component.translatable("potion.withAmplifier", effect,
                        Component.translatable("potion.potency." + e.getAmplifier()));
            }
            name.append(effect);
        }
        return name.withStyle(style -> style.withItalic(false));
    }

    private static ItemStack bottle(Mix mix) {
        if (mix.apples > 0) {
            for (MobEffectInstance e : elixirEffects()) {
                mix.effects.put(e.getEffect(), e);
            }
        }
        boolean boosted = isBoosted(mix);
        List<MobEffectInstance> out = new ArrayList<>();
        for (MobEffectInstance e : mix.effects.values()) {
            // In a boosted potion the nausea is saved for the crash
            if (boosted && e.getEffect().equals(MobEffects.NAUSEA)) continue;
            int level = e.getAmplifier();
            if (mix.glow && level == 0) level = 1; // glowstone: up to II
            if (boosted && e.getEffect().value().isBeneficial()) level++;
            out.add(new MobEffectInstance(e.getEffect(), e.getDuration(), level));
        }
        String start = boosted ? "Boosted Potion" : "Potion";
        ItemStack stack = makePotion(start, out);
        stack.set(DataComponents.CUSTOM_NAME, describe(start, out));
        CompoundTag tag = new CompoundTag();
        if (mix.apples > 0) {
            String name = boosted ? "Boosted Golden Elixir" : "Golden Elixir";
            stack.set(DataComponents.CUSTOM_NAME, Component.literal(name)
                    .withStyle(style -> style.withItalic(false)));
            stack.set(DataComponents.POTION_CONTENTS, new PotionContents(
                    Optional.empty(), Optional.of(0xFFD700), out, Optional.empty()));
            tag.putBoolean("pm_elixir", true);
            if (boosted) tag.putBoolean("pm_blind", true);
        }
        if (boosted) tag.putInt("pm_crash", 20 + 10 * mix.flesh);
        if (mix.glow) tag.putBoolean("pm_glow", true);
        if (boosted && !mix.hidden) {
            stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }
        if (mix.hidden) {
            tag.putBoolean("pm_hidden", true);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal("Mysterious Potion")
                    .withStyle(style -> style.withItalic(false)));
            // Grey liquid, so the colour gives nothing away
            stack.set(DataComponents.POTION_CONTENTS, new PotionContents(
                    Optional.empty(), Optional.of(0x555555), out, Optional.empty()));
            stack.set(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT
                    .withHidden(DataComponents.POTION_CONTENTS, true));
        }
        if (!tag.isEmpty()) stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    private static List<MobEffectInstance> elixirEffects() {
        List<MobEffectInstance> good = new ArrayList<>();
        for (Holder<MobEffect> effect : List.of(
                MobEffects.SPEED, MobEffects.STRENGTH, MobEffects.HASTE,
                MobEffects.JUMP_BOOST, MobEffects.REGENERATION,
                MobEffects.RESISTANCE, MobEffects.FIRE_RESISTANCE,
                MobEffects.WATER_BREATHING, MobEffects.NIGHT_VISION)) {
            good.add(new MobEffectInstance(effect, 1200, 0)); // 60 seconds
        }
        return good;
    }

    private static boolean isNausea(ItemStack stack) {
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents == null) return false;
        List<MobEffectInstance> list = new ArrayList<>();
        contents.getAllEffects().forEach(list::add);
        return !list.isEmpty() && list.stream()
                .allMatch(e -> e.getEffect().equals(MobEffects.NAUSEA));
    }

    private static ItemStack dip(ItemStack potion, int count) {
        ItemStack arrows = new ItemStack(Items.TIPPED_ARROW, count);
        arrows.set(DataComponents.POTION_CONTENTS,
                potion.get(DataComponents.POTION_CONTENTS));
        arrows.set(DataComponents.CUSTOM_DATA, potion.get(DataComponents.CUSTOM_DATA));
        // Arrow crashes are a quarter as long: 5 to 15 seconds
        int crash = crashSeconds(potion);
        if (crash > 0) {
            CompoundTag tag = potion.get(DataComponents.CUSTOM_DATA).copyTag();
            tag.putInt("pm_crash", Math.max(5, crash / 4));
            arrows.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        }
        arrows.set(DataComponents.TOOLTIP_DISPLAY,
                potion.get(DataComponents.TOOLTIP_DISPLAY));
        Component name = potion.get(DataComponents.CUSTOM_NAME);
        boolean hidden = isHidden(potion);
        Component label = hidden ? Component.literal("Mysterious Arrow")
                : Component.literal("Arrow: ").append(name);
        arrows.set(DataComponents.CUSTOM_NAME,
                label.copy().withStyle(style -> style.withItalic(false)));
        return arrows;
    }

    private static boolean isElixir(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getBooleanOr("pm_elixir", false);
    }

    private static boolean isHidden(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getBooleanOr("pm_hidden", false);
    }

    private static boolean isStrengthened(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getBooleanOr("pm_glow", false);
    }

    // The mix colour is the average of its effect colours
    private static int colour(Mix mix) {
        if (mix.hidden) return 0x555555;
        if (mix.apples > 0) return 0xFFD700;
        if (mix.eye || mix.honey) return 0xFFFFFF;
        int r = 0, g = 0, b = 0, n = 0;
        for (Holder<MobEffect> effect : mix.effects.keySet()) {
            int c = effect.value().getColor();
            r += c >> 16 & 255;
            g += c >> 8 & 255;
            b += c & 255;
            n++;
        }
        return n == 0 ? 0x3F76E4 : (r / n) << 16 | (g / n) << 8 | b / n;
    }

    private static void puff(ServerLevel level, BlockPos pos,
            ParticleOptions particle, int count) {
        level.sendParticles(particle, pos.getX() + 0.5, pos.getY() + 1.05,
                pos.getZ() + 0.5, count, 0.2, 0.1, 0.2, 0.01);
    }

    private int ticks;

    private void cauldronParticles(MinecraftServer server) {
        if (++ticks % 8 != 0) return;
        mixes.entrySet().removeIf(entry -> {
            ServerLevel level = server.getLevel(entry.getKey().dimension());
            BlockPos pos = entry.getKey().pos();
            if (level == null) return true;
            if (!level.isLoaded(pos)) return false;
            // Broken or emptied: forget the mix
            if (!level.getBlockState(pos).is(Blocks.WATER_CAULDRON)) return true;

            Mix mix = entry.getValue();
            puff(level, pos, new DustParticleOptions(colour(mix), 1.0f), 3);
            if (mix.glow) puff(level, pos, ParticleTypes.WAX_ON, 2);
            if (mix.flesh > 0) puff(level, pos, ParticleTypes.BUBBLE_POP, mix.flesh * 2);
            if (!mix.hidden && mix.effects.containsKey(MobEffects.NAUSEA)) {
                puff(level, pos, ParticleTypes.SNEEZE, 1);
            }
            return false;
        });
    }

    // Coloured liquid: a flat text display just above the water
    private record Layer(UUID id, int look) {}
    private final Map<GlobalPos, Layer> layers = new HashMap<>();
    private final List<Entity> stale = new ArrayList<>();

    private static ListTag floats(float... values) {
        ListTag list = new ListTag();
        for (float v : values) list.add(FloatTag.valueOf(v));
        return list;
    }

    private UUID spawnLayer(ServerLevel level, GlobalPos key, int colour,
            int water, int look) {
        CompoundTag shape = new CompoundTag();
        // lie flat, sized to the inside of the cauldron
        shape.put("left_rotation", floats(-0.70710677f, 0, 0, 0.70710677f));
        shape.put("right_rotation", floats(0, 0, 0, 1));
        shape.put("scale", floats(6, 3, 1));
        shape.put("translation", floats(-0.075f, 0, 0.375f));
        CompoundTag tag = new CompoundTag();
        tag.put("transformation", shape);
        tag.putString("text", " ");
        tag.putInt("background", 0xE0000000 | colour);

        Display.TextDisplay display = new Display.TextDisplay(EntityType.TEXT_DISPLAY, level);
        display.load(tag);
        BlockPos pos = key.pos();
        display.setPos(pos.getX() + 0.5,
                pos.getY() + (6 + 3 * water) / 16.0 + 0.005, pos.getZ() + 0.5);
        display.addTag("pm_liquid");
        // Remember it first, so the load check knows it is ours
        layers.put(key, new Layer(display.getUUID(), look));
        level.addFreshEntity(display);
        return display.getUUID();
    }

    private void syncLayers(MinecraftServer server) {
        stale.forEach(Entity::discard);
        stale.clear();

        // Remove layers whose mix is gone
        layers.entrySet().removeIf(entry -> {
            ServerLevel level = server.getLevel(entry.getKey().dimension());
            if (level == null) return true;
            BlockPos pos = entry.getKey().pos();
            if (mixes.containsKey(entry.getKey()) && (!level.isLoaded(pos)
                    || level.getBlockState(pos).is(Blocks.WATER_CAULDRON))) return false;
            Entity old = level.getEntity(entry.getValue().id());
            if (old != null) old.discard();
            return true;
        });

        mixes.forEach((key, mix) -> {
            ServerLevel level = server.getLevel(key.dimension());
            if (level == null || !level.isLoaded(key.pos())) return;
            BlockState state = level.getBlockState(key.pos());
            if (!state.is(Blocks.WATER_CAULDRON)) return;
            int water = state.getValue(LayeredCauldronBlock.LEVEL);
            int colour = colour(mix);
            int look = colour * 4 + water;
            Layer layer = layers.get(key);
            Entity old = layer == null ? null : level.getEntity(layer.id());
            if (old != null && layer.look() == look) return;
            if (old != null) old.discard();
            spawnLayer(level, key, colour, water, look);
        });
    }

    // ---- Saving cauldrons with the world ----
    public record Saved(GlobalPos pos, int potions, int flesh, int apples,
            int flags, List<MobEffectInstance> effects) {
        static final Codec<Saved> CODEC = RecordCodecBuilder.create(i -> i.group(
                GlobalPos.CODEC.fieldOf("pos").forGetter(Saved::pos),
                Codec.INT.fieldOf("potions").forGetter(Saved::potions),
                Codec.INT.fieldOf("flesh").forGetter(Saved::flesh),
                Codec.INT.fieldOf("apples").forGetter(Saved::apples),
                Codec.INT.fieldOf("flags").forGetter(Saved::flags),
                MobEffectInstance.CODEC.listOf().fieldOf("effects").forGetter(Saved::effects)
        ).apply(i, Saved::new));
    }

    private static final AttachmentType<List<Saved>> CAULDRONS =
            AttachmentRegistry.createPersistent(ResourceLocation.fromNamespaceAndPath(
                    MOD_ID, "cauldrons"), Saved.CODEC.listOf());

    private void save(MinecraftServer server) {
        List<Saved> list = new ArrayList<>();
        mixes.forEach((pos, m) -> {
            int flags = (m.glow ? 1 : 0) | (m.hidden ? 2 : 0)
                    | (m.eye ? 4 : 0) | (m.honey ? 8 : 0)
                    | (m.dipped ? 16 : 0);
            list.add(new Saved(pos, m.potions, m.flesh, m.apples, flags,
                    new ArrayList<>(m.effects.values())));
        });
        server.overworld().setAttached(CAULDRONS, list);
    }

    private void load(MinecraftServer server) {
        mixes.clear();
        layers.clear();
        flying.clear();
        clouds.clear();
        hits.clear();
        List<Saved> list = server.overworld().getAttached(CAULDRONS);
        if (list == null) return;
        for (Saved saved : list) {
            Mix m = new Mix();
            m.potions = saved.potions();
            m.flesh = saved.flesh();
            m.apples = saved.apples();
            m.glow = (saved.flags() & 1) != 0;
            m.hidden = (saved.flags() & 2) != 0;
            m.eye = (saved.flags() & 4) != 0;
            m.honey = (saved.flags() & 8) != 0;
            m.dipped = (saved.flags() & 16) != 0;
            for (MobEffectInstance e : saved.effects()) m.effects.put(e.getEffect(), e);
            mixes.put(saved.pos(), m);
        }
    }

    // ---- Splash potions, lingering clouds and arrows ----
    private record Hit(ServerPlayer player, ItemStack stack) {}
    private final Map<ThrowableItemProjectile, ItemStack> flying = new HashMap<>();
    private final Map<AreaEffectCloud, ItemStack> clouds = new HashMap<>();
    private final List<Hit> hits = new ArrayList<>();

    private static boolean isSpecial(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return crashSeconds(stack) > 0
                || data != null && data.copyTag().getBooleanOr("pm_cure", false);
    }

    // Runs after the effects have landed on the player
    private static void land(ServerPlayer player, ItemStack stack) {
        if (crashSeconds(stack) <= 0) {
            cure(player);
            return;
        }
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents == null) return;
        Set<Holder<MobEffect>> boosted = new LinkedHashSet<>();
        int delay = 0;
        for (MobEffectInstance e : contents.getAllEffects()) {
            MobEffectInstance has = player.getEffect(e.getEffect());
            if (has == null || !e.getEffect().value().isBeneficial()) continue;
            boosted.add(e.getEffect());
            delay = Math.max(delay, has.getDuration());
        }
        if (!boosted.isEmpty()) owe(player, boosted, delay, stack);
    }

    private void thrown(MinecraftServer server) {
        hits.forEach(hit -> land(hit.player(), hit.stack()));
        hits.clear();

        flying.entrySet().removeIf(entry -> {
            ThrowableItemProjectile potion = entry.getKey();
            if (!potion.isRemoved()) return false;
            ItemStack stack = entry.getValue();
            ServerLevel level = (ServerLevel) potion.level();
            AABB area = potion.getBoundingBox().inflate(4, 2, 4);
            if (stack.is(Items.LINGERING_POTION)) {
                for (AreaEffectCloud cloud : level.getEntitiesOfClass(
                        AreaEffectCloud.class, potion.getBoundingBox().inflate(1.5))) {
                    clouds.put(cloud, stack);
                }
            } else {
                for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, area)) {
                    land(player, stack);
                }
            }
            return true;
        });

        clouds.entrySet().removeIf(entry -> {
            AreaEffectCloud cloud = entry.getKey();
            if (cloud.isRemoved()) return true;
            for (ServerPlayer player : ((ServerLevel) cloud.level()).getEntitiesOfClass(
                    ServerPlayer.class, cloud.getBoundingBox())) {
                if (crashSeconds(entry.getValue()) > 0) land(player, entry.getValue());
            }
            return false;
        });
    }

    @Override
    public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(this::load);
        ServerLifecycleEvents.SERVER_STOPPING.register(this::save);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            thrown(server);
            if (server.getTickCount() % 100 == 0) save(server);
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof ThrowableItemProjectile potion
                    && isSpecial(potion.getItem())) {
                flying.put(potion, potion.getItem().copy());
            }
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register(
                (entity, source, base, taken, blocked) -> {
            if (!blocked && entity instanceof ServerPlayer player
                    && source.getDirectEntity() instanceof AbstractArrow arrow
                    && isSpecial(arrow.getPickupItemStackOrigin())) {
                hits.add(new Hit(player, arrow.getPickupItemStackOrigin().copy()));
            }
        });
        // Delete leftover layers, for example after a restart
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity.getTags().contains("pm_liquid") && layers.values().stream()
                    .noneMatch(layer -> layer.id().equals(entity.getUUID()))) {
                stale.add(entity);
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(this::syncLayers);
        ServerTickEvents.END_SERVER_TICK.register(this::cauldronParticles);
        ServerTickEvents.END_SERVER_TICK.register(server ->
                server.getPlayerList().getPlayers().forEach(this::tick));
        UseBlockCallback.EVENT.register(this::useBlock);
    }

    public static ItemStack makePotion(String name, List<MobEffectInstance> effects) {
        ItemStack stack = new ItemStack(Items.POTION);
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(
                Optional.empty(), Optional.empty(), effects, Optional.empty()));
        stack.set(DataComponents.CUSTOM_NAME,
                Component.literal(name).withStyle(s -> s.withItalic(false)));
        return stack;
    }

    private InteractionResult useBlock(Player player, Level world,
            InteractionHand hand, BlockHitResult hit) {
        if (world.isClientSide || player.isSpectator()) return InteractionResult.PASS;

        BlockPos pos = hit.getBlockPos();
        BlockState state = world.getBlockState(pos);
        GlobalPos key = GlobalPos.of(world.dimension(), pos.immutable());
        boolean empty = state.is(Blocks.CAULDRON);

        // Cauldron was emptied or broken: forget the old mix
        if (!state.is(Blocks.WATER_CAULDRON)) mixes.remove(key);
        if (!empty && !state.is(Blocks.WATER_CAULDRON)) return InteractionResult.PASS;

        Mix mix = mixes.get(key);
        ItemStack held = player.getItemInHand(hand);

        if (hand == InteractionHand.MAIN_HAND && held.isEmpty()
                && player.isShiftKeyDown() && has(player)) {
            if (mix != null) {
                tell(player, Component.literal("Potions: " + mix.potions + "/3"));
                if (mix.apples > 0) tell(player, Component.literal(
                        "Golden apples: " + mix.apples + "/8"));
                inspect(player, mix.effects.values());
                if (mix.eye) tell(player, Component.literal("Fermented spider eye"));
                if (mix.honey) tell(player, Component.literal("Honey"));
                if (mix.glow) tell(player, Component.literal("Glowstone added"));
                if (isBoosted(mix)) tell(player, Component.literal(
                        "Crash: " + (20 + 10 * mix.flesh) + "s"));
                return InteractionResult.SUCCESS_SERVER;
            }
            ItemStack other = player.getOffhandItem();
            PotionContents inside = other.get(DataComponents.POTION_CONTENTS);
            if (empty && inside != null) {
                inspect(player, inside.getAllEffects());
                if (crashSeconds(other) > 0) tell(player, Component.literal(
                        "Crash: " + crashSeconds(other) + "s"));
                return InteractionResult.SUCCESS_SERVER;
            }
        }

        // Dip arrows: each water level coats 4
        if (held.is(Items.ARROW) && mix != null) {
            boolean unfinished = mix.apples > 0 && mix.apples < 8
                    || mix.eye != mix.honey;
            if (unfinished) {
                player.displayClientMessage(
                        Component.literal("The mixture isn't finished"), true);
                return InteractionResult.FAIL;
            }
            int water = state.getValue(LayeredCauldronBlock.LEVEL);
            int count = Math.min(held.getCount(), water * 4);
            ItemStack arrows = dip(mix.eye ? curePotion() : bottle(mix), count);
            held.consume(count, player);
            if (!player.getInventory().add(arrows)) player.drop(arrows, false);

            int left = water - (count + 3) / 4;
            if (left > 0) {
                mix.dipped = true;
                world.setBlockAndUpdate(pos, Blocks.WATER_CAULDRON.defaultBlockState()
                        .setValue(LayeredCauldronBlock.LEVEL, left));
            } else {
                mixes.remove(key);
                world.setBlockAndUpdate(pos, Blocks.CAULDRON.defaultBlockState());
            }
            world.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1, 1.3f);
            return InteractionResult.SUCCESS_SERVER;
        }
        // After dipping, only more arrows can use what's left
        if (mix != null && mix.dipped && !held.isEmpty()) return InteractionResult.FAIL;

        if (held.is(Items.GLASS_BOTTLE) && mix != null) {
            if (mix.apples > 0 && mix.apples < 8) {
                player.displayClientMessage(Component.literal(
                        "It needs " + (8 - mix.apples) + " more golden apples"), true);
                return InteractionResult.FAIL;
            }
            boolean curing = mix.eye || mix.honey;
            if (curing && !(mix.eye && mix.honey)) {
                player.displayClientMessage(Component.literal(mix.eye
                        ? "It needs a honey bottle"
                        : "It needs a fermented spider eye"), true);
                return InteractionResult.FAIL;
            }
            ItemStack result = curing ? curePotion() : bottle(mix);
            player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, result));
            mixes.remove(key);
            world.setBlockAndUpdate(pos, Blocks.CAULDRON.defaultBlockState());
            world.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1, 1);
            return InteractionResult.SUCCESS_SERVER;
        }

        // Stop buckets from scooping up a mix as plain water
        if (held.is(Items.BUCKET) && mix != null) return InteractionResult.FAIL;

        if (held.is(Items.ROTTEN_FLESH) && mix != null && isBoosted(mix)) {
            if (mix.flesh >= 4) {
                player.displayClientMessage(
                        Component.literal("It can't get any worse"), true);
                return InteractionResult.FAIL;
            }
            mix.flesh++;
            if (!has(player) || world.getRandom().nextBoolean()) {
                held.consume(1, player);
            }
            world.playSound(null, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1, 0.5f);
            return InteractionResult.SUCCESS_SERVER;
        }

        boolean isEye = held.is(Items.FERMENTED_SPIDER_EYE);
        boolean isHoney = held.is(Items.HONEY_BOTTLE);
        boolean curing = mix != null && (mix.eye || mix.honey);
        if ((isEye || isHoney) && has(player) && (empty || curing)) {
            if (mix == null) mix = new Mix();
            if (isEye ? mix.eye : mix.honey) return InteractionResult.FAIL;
            if (isEye) {
                mix.eye = true;
                held.consume(1, player);
            } else {
                mix.honey = true;
                player.setItemInHand(hand, ItemUtils.createFilledResult(
                        held, player, new ItemStack(Items.GLASS_BOTTLE)));
            }
            mixes.put(key, mix);
            world.setBlockAndUpdate(pos, Blocks.WATER_CAULDRON.defaultBlockState()
                    .setValue(LayeredCauldronBlock.LEVEL, 1));
            world.playSound(null, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1, 1);
            return InteractionResult.SUCCESS_SERVER;
        }
        if (curing && (held.is(Items.POTION) || held.is(Items.GLOWSTONE_DUST)
                || held.is(Items.INK_SAC))) {
            return InteractionResult.FAIL;
        }

        boolean fullWater = state.is(Blocks.WATER_CAULDRON)
                && state.getValue(LayeredCauldronBlock.LEVEL) == 3;
        if (held.is(Items.GOLDEN_APPLE) && has(player)
                && (mix == null ? fullWater : mix.apples > 0)) {
            if (mix == null) mix = new Mix();
            if (mix.apples >= 8) return InteractionResult.FAIL;
            mix.apples++;
            held.consume(1, player);
            mixes.put(key, mix);
            world.playSound(null, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1, 1.5f);
            player.displayClientMessage(
                    Component.literal("Golden apples: " + mix.apples + "/8"), true);
            return InteractionResult.SUCCESS_SERVER;
        }
        // Nothing else can be added to a golden apple brew
        if (mix != null && mix.apples > 0 && (held.is(Items.GLOWSTONE_DUST)
                || held.is(Items.POTION) && !isNausea(held))) {
            return InteractionResult.FAIL;
        }

        if (held.is(Items.GLOWSTONE_DUST) && mix != null) {
            if (mix.glow) {
                player.displayClientMessage(
                        Component.literal("Already strengthened"), true);
                return InteractionResult.FAIL;
            }
            mix.glow = true;
            if (!has(player) || world.getRandom().nextBoolean()) {
                held.consume(1, player);
            }
            world.playSound(null, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1, 1.5f);
            return InteractionResult.SUCCESS_SERVER;
        }

        if (held.is(Items.INK_SAC) && mix != null && has(player)) {
            if (mix.hidden) return InteractionResult.FAIL;
            mix.hidden = true;
            held.consume(1, player);
            world.playSound(null, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1, 0.8f);
            player.displayClientMessage(
                    Component.literal("The mixture turns murky"), true);
            return InteractionResult.SUCCESS_SERVER;
        }

        if (!held.is(Items.POTION) && !held.is(Items.SPLASH_POTION))
            return InteractionResult.PASS;
        // Don't pour into a cauldron that holds ordinary water
        if (!empty && mix == null) return InteractionResult.PASS;

        PotionContents contents = held.get(DataComponents.POTION_CONTENTS);
        if (contents == null) return InteractionResult.PASS;
        // Re-mixing would stack strength and wipe the crash
        if (crashSeconds(held) > 0 || isStrengthened(held)
                || isHidden(held) || isElixir(held)) return InteractionResult.FAIL;
        List<MobEffectInstance> added = new ArrayList<>();
        contents.getAllEffects().forEach(added::add);
        if (added.isEmpty()) return InteractionResult.PASS; // water, awkward, etc.

        if (mix == null) mix = new Mix();
        boolean onlyNausea = added.stream()
                .allMatch(e -> e.getEffect().equals(MobEffects.NAUSEA));
        boolean changes = false;
        for (MobEffectInstance e : added) {
            MobEffectInstance old = mix.effects.get(e.getEffect());
            if (old == null || e.getAmplifier() > old.getAmplifier()
                    || e.getDuration() > old.getDuration()) changes = true;
        }
        if (!changes || (!onlyNausea && mix.potions >= MAX_POTIONS)) {
            player.displayClientMessage(Component.literal(
                    changes ? "The cauldron is full" : "That adds nothing"), true);
            return InteractionResult.FAIL;
        }

        for (MobEffectInstance e : added) {
            mix.effects.merge(e.getEffect(), e, (a, b) -> new MobEffectInstance(
                    a.getEffect(),
                    Math.max(a.getDuration(), b.getDuration()),
                    Math.max(a.getAmplifier(), b.getAmplifier())));
        }
        if (!onlyNausea) mix.potions++;
        mixes.put(key, mix);

        world.setBlockAndUpdate(pos, Blocks.WATER_CAULDRON.defaultBlockState()
                .setValue(LayeredCauldronBlock.LEVEL,
                        mix.apples > 0 ? 3 : Math.max(1, mix.potions)));
        world.playSound(null, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1, 1);
        player.setItemInHand(hand, ItemUtils.createFilledResult(
                held, player, new ItemStack(Items.GLASS_BOTTLE)));
        return InteractionResult.SUCCESS_SERVER;
    }
}
