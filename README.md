# IRON DOMINION Geological Veins

Minecraft 1.21.1 mod for NeoForge 21.1.266 and Java 21. It replaces the normal Overworld placements for coal, iron, copper, gold, redstone, lapis lazuli, and diamond with irregular geological deposits.

## What it adds

- Curved 3D veins with a denser core, a thinner lower-density rim, and short side branches.
- Ore-specific lengths, radii, vertical ranges, placement rates, and block densities in datapack JSON.
- Correct stone and deepslate ore variants. Only natural stone blocks from Minecraft's ore-replaceable tags are changed.
- Occasional survey markers above shallow veins. A marker is considered only after ore was successfully placed, only when the shallowest placed ore is within its configured depth, and only on air above dirt, sand, gravel, snow, or natural stone.
- A per-vein set of inspected block positions avoids re-reading and reprocessing overlaps between adjoining segments.
- NeoForge biome modifiers remove the listed vanilla Overworld ore features and add the geological veins at the `underground_ores` generation step. Ore blocks, items, drops, and recipes remain vanilla.

Previously generated chunks keep their existing ores. The new settings apply to chunks generated after the mod is enabled. Emerald generation is left to Minecraft because it is intentionally limited to mountain biomes; Nether ores and stone, tuff, and gravel features are also left untouched.

## Build

```powershell
./gradlew.bat build
```

The project uses the NeoForge ModDevGradle plugin and Java 21 toolchains. The distributable mod jar is written to `build/libs/`.

## Tuning

Each vein has a configured feature under `src/main/resources/data/irondominion_geological_veins/worldgen/configured_feature/` and a placed feature beside it under `worldgen/placed_feature/`. Adjust the height, length, radius, branch count, densities, and placement rarity there. The feature codec enforces safe value ranges and ordered minimum/maximum pairs.
