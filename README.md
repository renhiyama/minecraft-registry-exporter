# Registry Exporter — Fabric Client Mod

A client-side Fabric mod for Minecraft **1.21.1** that exports the full client-side registry
(blocks with all block states, items, entity types, and biomes) to a JSON file.  The resulting
file is consumed by the companion Azalea Rust bot so that the bot can join modded Fabric servers
without crashing on unknown block-state IDs.

---

## How it works

1. When Minecraft starts with this mod installed, the mod hooks into the
   `ClientLifecycleEvents.CLIENT_STARTED` event.
2. It iterates over every entry in `Registries.BLOCK`, `Registries.ITEM`,
   `Registries.ENTITY_TYPE`, and the biome registry.
3. For each block it records **every concrete block state** together with its global palette ID
   (`Block.STATE_IDS.getRawId(state)`) — the exact integer that is sent over the wire in chunk
   data packets.
4. The collected data is serialised as pretty-printed JSON and written to
   `<minecraft_dir>/azalea_mod_registry.json`.

> The file is re-written every time the client starts, so it always reflects the currently
> installed set of mods.

---

## Building

Prerequisites: **JDK 21**, internet access (Gradle downloads Minecraft + Fabric artefacts).

```sh
# from this directory (minecraft/mod/)
./gradlew build
```

The compiled mod JAR will be at `build/libs/registry-exporter-1.0.0.jar`.

Install it like any other Fabric mod: drop the JAR into your Minecraft `mods/` folder alongside
Fabric Loader and Fabric API.

---

## Output format

`azalea_mod_registry.json` (inside your Minecraft game directory):

```jsonc
{
  "minecraft_version": "1.21.1",
  "export_time_ms": 1700000000000,

  "blocks": [
    {
      "id": "minecraft:stone",
      "registry_index": 1,
      "default_state_id": 1,
      "states": [
        { "id": 1, "is_default": true, "properties": {} }
      ],
      "properties": {}
    },
    {
      "id": "mymod:custom_ore",
      "registry_index": 1234,
      "default_state_id": 26500,
      "states": [
        { "id": 26500, "is_default": true,  "properties": { "lit": "false" } },
        { "id": 26501, "is_default": false, "properties": { "lit": "true"  } }
      ],
      "properties": { "lit": ["false", "true"] }
    }
  ],

  "items": [
    { "id": "minecraft:diamond",    "protocol_id": 649 },
    { "id": "mymod:custom_item",    "protocol_id": 3000 }
  ],

  "entity_types": [
    { "id": "minecraft:creeper",    "protocol_id": 17, "summonable": true,  "serializable": true },
    { "id": "mymod:custom_mob",     "protocol_id": 200, "summonable": true, "serializable": true }
  ],

  "biomes": [
    { "id": "minecraft:plains",     "registry_index": 0 },
    { "id": "mymod:custom_biome",   "registry_index": 50 }
  ]
}
```

---

## Companion Rust bot

See [`../client/`](../client/) for the Azalea-based Rust bot that reads this file and registers
all mod block states so the bot can join your modded server.
```

Now let me write the client README as well: