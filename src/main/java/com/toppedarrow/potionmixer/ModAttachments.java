package com.toppedarrow.potionmixer;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;

public final class ModAttachments {
    private ModAttachments() {}

    // A crash a player still owes. Saved with the player, cleared by death.
    public record Crash(List<Holder<MobEffect>> boosted, int delay, int left, boolean blind) {
        public static final Codec<Crash> CODEC = RecordCodecBuilder.create(i -> i.group(
                BuiltInRegistries.MOB_EFFECT.holderByNameCodec().listOf()
                        .fieldOf("boosted").forGetter(Crash::boosted),
                Codec.INT.fieldOf("delay").forGetter(Crash::delay),
                Codec.INT.fieldOf("left").forGetter(Crash::left),
                Codec.BOOL.optionalFieldOf("blind", false).forGetter(Crash::blind)
        ).apply(i, Crash::new));
    }

    public record SavedCauldron(GlobalPos pos, int potions, int flesh, int apples,
            int flags, List<MobEffectInstance> effects) {
        public static final Codec<SavedCauldron> CODEC = RecordCodecBuilder.create(i -> i.group(
                GlobalPos.CODEC.fieldOf("pos").forGetter(SavedCauldron::pos),
                Codec.INT.fieldOf("potions").forGetter(SavedCauldron::potions),
                Codec.INT.fieldOf("flesh").forGetter(SavedCauldron::flesh),
                Codec.INT.fieldOf("apples").forGetter(SavedCauldron::apples),
                Codec.INT.fieldOf("flags").forGetter(SavedCauldron::flags),
                MobEffectInstance.CODEC.listOf().fieldOf("effects").forGetter(SavedCauldron::effects)
        ).apply(i, SavedCauldron::new));
    }

    public record CloudData(int crashSeconds, boolean blind, boolean cure) {
        public static final Codec<CloudData> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.optionalFieldOf("crash", 0).forGetter(CloudData::crashSeconds),
                Codec.BOOL.optionalFieldOf("blind", false).forGetter(CloudData::blind),
                Codec.BOOL.optionalFieldOf("cure", false).forGetter(CloudData::cure)
        ).apply(i, CloudData::new));

        public boolean isSpecial() {
            return crashSeconds > 0 || cure;
        }
    }

    public static final AttachmentType<Crash> CRASH = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath(PotionMixer.MOD_ID, "crash"),
            builder -> builder.persistent(Crash.CODEC));

    // Keeps original ID ("b") for backwards save compatibility
    public static final AttachmentType<Boolean> ALCHEMIST = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath(PotionMixer.MOD_ID, "b"),
            builder -> builder.persistent(Codec.BOOL).copyOnDeath());

    public static final AttachmentType<List<SavedCauldron>> CAULDRONS = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath(PotionMixer.MOD_ID, "cauldrons"),
            builder -> builder.persistent(SavedCauldron.CODEC.listOf()));

    public static final AttachmentType<CloudData> CLOUD_DATA = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath(PotionMixer.MOD_ID, "cloud_data"),
            builder -> builder.persistent(CloudData.CODEC));

    public static void init() {
        // Triggers static attachment registration during mod initialization.
    }
}
