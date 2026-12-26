# Changelog

All notable changes to **Potion Mixer** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [1.1.0] - 2026-12-26

### Added
- **Minecraft 26.3 & Java 25 support**: Migrated the mod and build toolchain to Minecraft 26.3 (`net.fabricmc.fabric-loom` 1.20.2, Fabric Loader 0.20.1, Fabric API `0.170.0+26.3`, Java 25).
- **Configuration (`config/potion-mixer.json`)**: Added a JSON config file with value sanitization for cauldron capacity, crash durations, arrow yield, golden apple count, Alchemist gating & conservation chance, re-mixing toggle, Nausea extension toggle, loot hints, and cauldron visuals.
- **Potion & Arrow Lore Tooltips**: Added lore lines displaying crash duration and Blindness warnings on non-hidden boosted potions/arrows, and clear effect descriptions on Crash Cure potions/arrows (hiding vanilla's `"No Effects"` line).
- **Data-Driven Brewing & Nausea Parity**: Added JSON brewing recipes for Awkward, Splash Awkward, and Lingering Awkward Potions + Poisonous Potato, plus Redstone extension for Potions of Nausea (30s → 80s).
- **Advancements & Recipe Book Unlock**: Added a recipe-unlock advancement for Poisonous Potato and 6 progression advancements under Brewing (`mix_potion`, `dip_arrows`, `boost_potion`, `become_alchemist`, `golden_elixir`, `cure_crash`).
- **In-Game Discovery**: Added a lootable *Torn Alchemist Page* to Igloo chests, Stronghold libraries, and Village temples.
- **Cauldron Dumping & Vanilla Parity**: Sneak + empty bucket or sponge empties an unwanted cauldron mix; cauldron actions now emit `GameEvent.FLUID_PLACE` / `GameEvent.FLUID_PICKUP` and increment `Stats.USE_CAULDRON`.
- **Full Localization**: Added `assets/potion-mixer/lang/en_us.json` using `Component.translatableWithFallback` for full translation support while remaining server-side compatible with vanilla clients.
- **Automated Tests**: Added JUnit 5 test suite covering config sanitization, potion mixing, crash merging, dynamic brewing, resource JSON validation, live `ImbueRecipeMixin` verification, and a full Mixin audit.

### Changed
- Refactored the monolithic `PotionMixer` class into modular components (`ModConfig`, `ModAttachments`, `PotionTags`, `ModText`, `CauldronMix`, `CauldronManager`, `PotionFactory`, `CrashManager`, `AlchemistProgression`).
- Replaced projectile/cloud polling maps with direct mixins (`ThrownSplashPotionMixin`, `ThrownLingeringPotionMixin`, `AreaEffectCloudMixin`, `ArrowMixin`) and persistent `AreaEffectCloud` attachments (`potion-mixer:cloud_data`).
- Removed unused Fabric example template files (`ExampleMixin`, `ExampleClientMixin`, empty `PotionMixerClient`) and updated `fabric.mod.json` and `README.md`.
- Upgraded cauldron persistence to dirty-tracked saves and migrated `TextDisplay` setup to public setters with `areEntitiesLoaded` checks.

### Fixed
- Removed duplicate `DrinkMixin` entry in `potion-mixer.mixins.json`.
- Fixed infinite effect-stacking exploit where plain mixed potions could be poured back into cauldrons to bypass `MAX_POTIONS`.
- Fixed anvil-rename bypass of `ImbueRecipeMixin` (formerly `TippedArrowMixin`) and brewing conversions by tracking mod potions via dedicated `CUSTOM_DATA` tags instead of `CUSTOM_NAME`.
- Fixed tipped-arrow duplication and accidental mix destruction via water bottles, water/lava/powder-snow buckets, dyed gear, banners, shulker boxes, rain, pointed dripstone, burning entities, and pistons (`LayeredCauldronMixin`, `PistonBaseBlockMixin`).
- Fixed `Items.SPLASH_POTION` bypassing Crash Cure and Golden Elixir cauldron guards.
- Fixed Lingering Crash Cure clouds never curing players (due to empty vanilla `PotionContents` skipping `AreaEffectCloud`'s victim loop).
- Fixed Boosted Instant Health potions/arrows/clouds failing to trigger crashes.
- Fixed active-crash pause exploit where drinking/receiving another boosted potion during an active crash reset the delay timer.
- Fixed splash potion bystander false positives, Crash Cure action-bar spam to non-crashing bystanders, and cloud-shrinkage edge cases.
- Fixed `bottle()` mutating `CauldronMix.effects` for Golden Elixir cauldrons.
- Fixed hidden cauldrons leaking Glowstone, Rotten Flesh, and Nausea particles.
- Fixed single-level effects (e.g., Night Vision, Fire Resistance) needlessly upgrading or wasting Glowstone Dust.
- Fixed 7-tick resurrection window when breaking and replacing a cauldron, and fixed `AlchemistProgression` tracking leaks across player disconnects and world switches.
- Fixed invalid cauldron clicks falling through to eat/drink/throw held items, preserved enchantment glint on dipped arrows, and added feedback when inspecting Crash Cure or clicking partially dipped cauldrons.

## [1.0.0] - 2026-12-26

### Added
- Initial Fabric release for Minecraft 1.21.5.
- Cauldron potion mixing (up to 3 potions, Nausea free), tipped arrow dipping, coloured cauldron liquid display, cauldron particles, and world persistence.
- Poisonous Potato crafting recipe (`Potato + Spider Eye`) and Potion of Nausea brewing (`Awkward Potion + Poisonous Potato`).
- Boosted Potions with post-effect Nausea crashes, Glowstone strengthening, and Rotten Flesh crash extension.
- Splash and Lingering potion brewing conversions for mixed potions.
- Secret Alchemist role with *Old Notes* guidebook, cauldron/offhand inspection, Ink Sac cloaking (*Mysterious Potion* / *Mysterious Arrow*), Golden Elixir (8 golden apples + full water cauldron), Crash Cure (fermented spider eye + honey bottle), and 50% ingredient conservation.
