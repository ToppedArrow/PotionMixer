# Potion Mixer

A server-side compatible Fabric mod for **Minecraft 26.3** (Java 25) that lets players mix potions in cauldrons, dip custom tipped arrows, brew Potions of Nausea to amplify beneficial effects at the cost of a post-effect crash, and uncover secret Alchemist brews.

## Features

- **Cauldron Potion Mixing**: Pour up to 3 potions into an empty cauldron (coloured liquid + particles), then bottle the combined potion or dip arrows (4 per cauldron level). Sneak with an empty bucket or sponge to dump an unwanted mix.
- **Potion of Nausea**: Craft Poisonous Potatoes (`Potato + Spider Eye`) and brew them with Awkward Potions (normal, splash, or lingering) in a Brewing Stand. Extend duration with Redstone Dust.
- **Boosted Potions & Crashes**: Adding Nausea (free slot) alongside scalable beneficial effects boosts their level by +1, followed by a Nausea crash once the buffs end (or immediately if cleared with milk). Add Glowstone Dust to raise level I effects to II, or Rotten Flesh (+10s crash per flesh, up to 60s).
- **Splash, Lingering & Arrows**: Convert mixed potions with Gunpowder and Dragon's Breath in a Brewing Stand, or dip arrows directly in the cauldron.
- **Alchemist Arts**: Unlock the hidden Alchemist role (in-world Torn Alchemist Pages can be found in Igloos, Stronghold Libraries, and Village Temples) to access:
  - **Cauldron & Offhand Inspection**: Sneak + empty main hand on a cauldron (or on an empty cauldron with a potion in your offhand).
  - **Ink Sac Cloaking**: Hide a potion's color, glint, name, and tooltip as a *Mysterious Potion* / *Mysterious Arrow*.
  - **Golden Elixir**: Add 8 Golden Apples to a full water cauldron for 9 beneficial effects (boostable with Nausea, causing a Nausea + Blindness crash).
  - **Crash Cure**: Combine Fermented Spider Eye + Honey Bottle in an empty cauldron to clear an active crash via drink, splash, lingering cloud, or arrow.
  - **Ingredient Conservation**: 50% chance not to consume Glowstone Dust or Rotten Flesh.
- **Advancements & Localization**: Custom progression advancements under Brewing, full `en_us.json` translations with vanilla-client fallbacks, and informative lore tooltips on custom potions and arrows.

## Configuration

On first launch, `config/potion-mixer.json` is generated with configurable limits and toggles:
- `maxPotionsPerCauldron`, `arrowsPerCauldronLevel`, `goldenApplesForElixir`
- `baseCrashSeconds`, `rottenFleshBonusSeconds`, `maxRottenFlesh`, `maxStackedCrashSeconds`
- `elixirDurationTicks`, `nauseaDurationTicks`, `extendedNauseaDurationTicks`
- `requireAlchemistRole`, `alchemistSaveIngredientChance`
- `allowReMixingPlainPotions`, `allowBrewingNauseaExtension`
- `spawnAlchemistHintsInLoot`, `cauldronLiquidDisplay`, `cauldronParticles`

## Building

Requires **Java 25+** and Gradle (wrapper included):

```bash
./gradlew build
```

## License

Available under the CC0-1.0 license. See [LICENSE](LICENSE).
