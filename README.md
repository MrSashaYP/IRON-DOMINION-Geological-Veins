# IRON DOMINION Geological Veins

Version 1.0.5 of this Minecraft 1.21.1 mod for NeoForge 21.1.266 and Java 21 replaces the normal Overworld placements for coal, iron, copper, gold, redstone, lapis lazuli, and diamond with irregular geological deposits.

## What it adds

- Large curved 3D veins with a denser core, a thinner lower-density rim, and multiple side branches. The centerline step, vein length, radius, and branch length all use a 5x geometric scale; each configured vein validates that all of its ore states belong to one ore family, and every placed ore block is clipped to its configured Y range.
- Veins are sampled once per 2x2x2 block cell rather than scanning every block in the expanded volume. Core and rim densities compensate for this sampling and the expanded geometry to keep ore output near the previous world-wide rate after the rarity change.
- Ore-specific lengths, radii, vertical ranges, placement rates, and block densities in datapack JSON. Gold's standard range is -64..32, with its 32..256 extra range limited to badlands.
- Three ore-specific geometry profiles: dendritic networks for copper and iron, flatter stratiform bodies for coal/lapis/redstone, and tapered vertical pipes for gold/diamond. Profiles alter vertical distance, path steering, branch direction/length, and pipe taper while keeping each deposit to one ore family.
- Correct stone and deepslate ore variants. Only natural stone blocks from Minecraft's ore-replaceable tags are changed.
- A single small, rough surface outcrop is attempted for each vein that has actual shallow ore beneath an allowed surface. It uses stone, andesite, tuff, gravel, and dirt, scales within a 2–5 block radius and 2–3 block height based on the local vein size, and exposes ore only in columns where that same vein placed shallow underground ore.
- Outcrops may generate on dry, suitable land and beach terrain, or on the ocean floor in ocean biomes. River and other wet non-coastal terrain is excluded. Underwater mounds replace water only, never carve terrain, and remain inside the chunk that owns the vein.
- A per-vein set of inspected block positions avoids re-reading and reprocessing overlaps between adjoining segments. The maximum base length/radius accepted by the feature codec is 96/7, giving a 480-block centerline and 35-block radius after scaling.
- Native vein rarity values are all multiplied by ten (for example, coal 6 to 60 per-chunk average chance). Compatible third-party ore placements receive one additional 1-in-10 rarity filter, preserving their original placement filters.
- A final-phase NeoForge biome modifier inspects all Overworld decoration steps. It replaces `OreConfiguration` and other public configurations that expose only one ore family, common ore-tag output blocks, and exact stone/deepslate ore-replaceable rules. Create zinc uses a standard ore configuration with tagged stone and deepslate zinc states, so it meets these checks. Other layered features are eligible only when their exposed targets resolve to a single ore family.
- Unrecognized configurations, mixed ore families, non-ore output blocks, unsupported host rules, and non-Overworld biome features are left unchanged. This safe fallback avoids changing structures, non-ore terrain features, Nether ores, and opaque custom feature algorithms. Compatible vanilla emerald features are converted while retaining their mountain-biome placement filters; the listed seven vanilla ore features use the mod's native placements.
- NeoForge biome modifiers remove the listed vanilla Overworld ore features and add the mod's geological veins at the `underground_ores` generation step. Ore blocks, items, drops, and recipes remain unchanged.

Previously generated chunks keep their existing ores. The new settings apply to chunks generated after the mod is enabled. Vanilla emerald keeps its original mountain-only placement filters when converted; Nether ores and non-ore stone, tuff, and gravel features are left untouched.

## Build

```powershell
./gradlew.bat build
```

The project uses the NeoForge ModDevGradle plugin and Java 21 toolchains. The distributable mod jar is written to `build/libs/`.
The `check` task validates JSON syntax, single-ore configuration, all 10x rarity values, placed-feature height ranges, the interception modifier, and biome modifier links before the build passes.

## Tuning

Each native vein has a configured feature under `src/main/resources/data/irondominion_geological_veins/worldgen/configured_feature/` and a placed feature beside it under `worldgen/placed_feature/`. Adjust the geology profile (`dendritic`, `stratiform`, or `pipe`), height, unscaled length, radius, branch count, densities, and placement rarity there. The feature codec enforces safe value ranges and ordered minimum/maximum pairs. Every ore write stays within the configured Y bounds, even when a branch reaches beyond them.

Minecraft limits feature writes during chunk generation. To respect that boundary, each vein instance writes only within the owning chunk and its immediate eight neighbors (a 48x48 horizontal window). Vein geometry is not silently shrunk; geometry beyond that safe window is clipped by worldgen's write bounds. The fivefold scale and this explicit worldgen window are the technical limit for very long deposits.

## World-generation research

The profile design uses the documented geological variation of multiple deposit forms rather than applying one isotropic body to every ore. NeoForge 21.1.1's biome-modifier documentation confirms that modifiers edit biome feature lists by phase and that ores belong in `underground_ores`; it also warns about feature-cycle violations when features are duplicated or added in inconsistent order. Mojang's 1.18 notes describe copper veins with granite and iron veins with tuff, reinforcing the use of distinct host-region behavior and depth ranges. TerraFirmaCraft documents separate cluster, disc, and pipe vein families, with per-vein rarity, density, Y range, optional surface projection, and indicators; IRON DOMINION adapts the shape-family idea while retaining its own single-ore blocks and direct underground-to-outcrop link. GeoVein's public configuration documents per-ore shape, dimensions, density, Y range, region size, and regional spawn chance; its data-driven parameter separation informed the explicit JSON profile field here.

These are design references only: no TFC or GeoVein implementation code is included. NeoForge exposes biome modifiers for safely adding/removing `PlacedFeature`s, but it does not provide a universal API that can understand every third-party mod's private custom ore algorithm. The existing interception modifier therefore remains best-effort and conservative: it changes only feature configurations whose public targets prove they produce one ore family in supported natural stone hosts, and leaves opaque configurations alone.

Research links: [NeoForge 21.1.1 Biome Modifiers](https://docs.neoforged.net/docs/1.21.1/worldgen/biomemodifier/), [Mojang Minecraft Java 1.18 release notes](https://feedback.minecraft.net/hc/en-us/articles/4415128577293-Minecraft-Java-Edition-1-18), [TerraFirmaCraft 1.21.x Ore Veins](https://terrafirmacraft.github.io/Documentation/1.21.x/worldgen/features/veins/), [TerraFirmaCraft pipe-vein source](https://github.com/TerraFirmaCraft/TerraFirmaCraft/blob/1.21.x/src/main/java/net/dries007/tfc/world/feature/vein/PipeVeinFeature.java), and [GeoVein configuration documentation](https://github.com/GreenL-MSD/GeoVein).

