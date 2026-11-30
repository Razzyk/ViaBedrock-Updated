# ViaBedrock Updated — Bedrock 1.26.60 / Minecraft 26.3 parity port

This repository is an updated build of [ViaBedrock](https://github.com/ViaVersionAddons/ViaBedrock)
that extends the upstream Bedrock protocol translation towards gameplay parity with the
current Bedrock release (**1.26.60**, protocol **2225**) and the **Minecraft Java 26.3**
protocol used by ViaVersion.

It is based on upstream `main` (`e9c58d99`) plus the inventory parity work, and contains the
latest working state of the port that was verified against a local Bedrock Dedicated Server
and a Java 26.3 client.

## What was added

### Containers and inventory
- Full container translation for anvil, beacon, brewing stand, cartography table,
  crafter, crafting table, enchantment table, grindstone, hopper, lectern, loom,
  merchant/trading, smithing table and stonecutter.
- Chest, barrel, shulker box and horse inventories, plus bundle handling.
- Inventory placement, quick-move, cursor, stack-size and slot-sync fixes.
- Recipe book and crafting grid handling, including shaped recipe output viewing.

### Entities and players
- Entity property, animation and metadata translation updates.
- Player game mode, inherited game mode and local player refresh fixes.
- Boat, horse, llama/trader llama, armadillo and cat variant translation.
- Movement/prediction fixes, teleport handling, knockback and melee feedback fixes.
- Dropped item ownership and HUD slot handling.

### World and blocks
- Custom block state expansion in Bedrock's native auxiliary-bit order, backed by a
  runtime palette that preserves states with colliding serialization or hashes.
- Geyser custom-block fallback mapping (obsidian, mushroom blocks, test blocks).
- Block breaking parity: deferred/queued breaks and auth-input actions now line up with
  the Bedrock client, including survival destroy-target retention.
- Piston and moving-block rewriters, snowlogging and block state updates.
- Sign, bell and copper golem statue block entity rewriters.
- Map packets, map palette and trim data support.
- Position tracking, chunk radius negotiation and block prediction queueing.

### Resource packs
- Resource pack execution for animations, entity model bindings, custom sounds,
  subpacks and server block resources.
- TGA/PNG image decoding with size limits and zlib checksum validation.
- Converted resource pack caching.

### Networking
- NetherNet HTTP signaling and server status probing.
- Login ordering fixes so resource pack negotiation completes correctly.
- Support for self-signed NetherNet identities through ViaProxy.

### Tests and data
- Expanded parity regression test suite (`ParityRegressionTest`).
- Updated item mappings, entity data and protocol data files.

## Building

ViaBedrock is a standard Gradle project:

```bash
./gradlew build
```

The supporting client-side and proxy projects are included under [`support/`](support/):

- `support/viafabricplus-bedrock/` — the ViaFabricPlus Bedrock addon sources.
- `support/ViaProxy/` — the standalone proxy sources.
- `support/patches/` — diffs of both projects against their upstream `main`.

Both projects can be built against this local ViaBedrock checkout by passing
`-PviabedrockSource=<path-to-this-repo>`.

## Downloads

Pre-built JARs for the current state are attached to the
[latest release](https://github.com/Razzyk/ViaBedrock-Updated/releases/latest):

- `ViaBedrock-0.0.32-SNAPSHOT.jar`
- `viafabricplus-bedrock-1.2.1-SNAPSHOT.jar`
- `ViaProxy-3.5.0-SNAPSHOT.jar`

## Credits and license

Upstream projects:

- [ViaBedrock](https://github.com/ViaVersionAddons/ViaBedrock) by RaphiMC and contributors
- [viafabricplus-bedrock](https://github.com/ViaVersionAddons/viafabricplus-bedrock)
- [ViaProxy](https://github.com/ViaVersion/ViaProxy)
- [ViaVersion](https://github.com/ViaVersion/ViaVersion) and [ViaFabricPlus](https://github.com/ViaVersion/ViaFabricPlus)

All code is licensed under the **GNU General Public License v3.0**; see [LICENSE](LICENSE)
and the license files in each `support/` project.
