package com.example.registryexporter;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.EntityType;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.Property;
import net.minecraft.util.Identifier;
import net.minecraft.world.biome.Biome;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * RegistryExporterMod
 *
 * A client-side Fabric mod that iterates over all client-side registries
 * (blocks, items, entity types, biomes) and writes a comprehensive JSON
 * snapshot to {@code <minecraft_dir>/azalea_mod_registry.json}.
 *
 * The resulting file is consumed by the {@code mod_registry} Rust crate inside
 * the companion Azalea bot project so that the bot can join modded Fabric
 * servers without crashing on unknown block-state IDs.
 *
 * Export format (top-level keys):
 * <pre>
 * {
 *   "minecraft_version": "1.21.1",
 *   "export_time_ms": 1700000000000,
 *   "blocks": [ ... ],
 *   "items": [ ... ],
 *   "entity_types": [ ... ],
 *   "biomes": [ ... ]
 * }
 * </pre>
 *
 * Block entry:
 * <pre>
 * {
 *   "id": "mymod:custom_ore",
 *   "registry_index": 1234,
 *   "default_state_id": 26500,
 *   "states": [
 *     { "id": 26500, "is_default": true,  "properties": { "lit": "false" } },
 *     { "id": 26501, "is_default": false, "properties": { "lit": "true"  } }
 *   ],
 *   "properties": { "lit": ["false","true"] }
 * }
 * </pre>
 *
 * Item entry:
 * <pre>
 * { "id": "mymod:custom_item", "protocol_id": 3000 }
 * </pre>
 *
 * Entity-type entry:
 * <pre>
 * { "id": "mymod:custom_mob", "protocol_id": 200, "summonable": true, "serializable": true }
 * </pre>
 *
 * Biome entry:
 * <pre>
 * { "id": "mymod:custom_biome", "registry_index": 50 }
 * </pre>
 */
public class RegistryExporterMod implements ClientModInitializer {

  public static final String MOD_ID = "registry-exporter";
  public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

  /** File name written inside the Minecraft game directory. */
  public static final String OUTPUT_FILE_NAME = "azalea_mod_registry.json";

  private static final Gson GSON = new GsonBuilder()
    .setPrettyPrinting()
    .create();

  // -----------------------------------------------------------------------
  // ClientModInitializer
  // -----------------------------------------------------------------------

  @Override
  public void onInitializeClient() {
    LOGGER.info(
      "[RegistryExporter] Mod initialised. Registry export will run once the client is ready."
    );

    // We wait for the client to be fully started (resources loaded, all
    // mods initialised) before exporting so that every mod's registrations
    // are visible.
    ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
      LOGGER.info(
        "[RegistryExporter] Client started – beginning registry export."
      );
      exportRegistries(client);
    });
  }

  // -----------------------------------------------------------------------
  // Export
  // -----------------------------------------------------------------------

  /**
   * Collect all registry data and write the JSON file.
   */
  private void exportRegistries(MinecraftClient client) {
    JsonObject root = new JsonObject();

    // Minecraft version string (e.g. "1.21.1")
    root.addProperty("minecraft_version", getMinecraftVersion());
    root.addProperty("export_time_ms", System.currentTimeMillis());

    root.add("blocks", exportBlocks());
    root.add("items", exportItems());
    root.add("entity_types", exportEntityTypes());
    root.add("biomes", exportBiomes());

    // Add block properties for client-side movement validation
    root.add(
      "block_properties",
      BlockPropertiesExporter.exportBlockProperties()
    );

    // Add protocol handshake information for Azalea bot
    root.add(
      "protocol_handshake",
      ProtocolHandshakeExporter.exportProtocolInfo()
    );
    root.add(
      "handshake_config",
      ProtocolHandshakeExporter.generateHandshakeConfig()
    );

    Path outputPath = client.runDirectory.toPath().resolve(OUTPUT_FILE_NAME);
    writeJson(root, outputPath);
  }

  // -----------------------------------------------------------------------
  // Blocks
  // -----------------------------------------------------------------------

  /**
   * Iterates {@code Registries.BLOCK} and builds a JSON array where each
   * element describes one block and all of its block states.
   *
   * Block-state IDs are retrieved via {@code Block.STATE_IDS} which is the
   * global palette used in chunk data – exactly the IDs the server sends on
   * the wire and therefore what azalea must accept.
   */
  private JsonArray exportBlocks() {
    JsonArray blocksArray = new JsonArray();

    for (Block block : Registries.BLOCK) {
      Identifier id = Registries.BLOCK.getId(block);
      if (id == null) continue;

      int registryIndex = Registries.BLOCK.getRawId(block);
      BlockState defaultState = block.getDefaultState();
      int defaultStateId = Block.STATE_IDS.getRawId(defaultState);

      // ── Gather all concrete states ──────────────────────────────
      StateManager<Block, BlockState> stateManager = block.getStateManager();
      List<BlockState> allStates = stateManager.getStates();

      JsonArray statesArray = new JsonArray();
      for (BlockState state : allStates) {
        int stateId = Block.STATE_IDS.getRawId(state);
        boolean isDefault = state == defaultState;

        JsonObject stateObj = new JsonObject();
        stateObj.addProperty("id", stateId);
        stateObj.addProperty("is_default", isDefault);

        // Current property values for this concrete state
        JsonObject stateProps = new JsonObject();
        for (Property<?> property : state.getProperties()) {
          stateProps.addProperty(
            property.getName(),
            getPropertyValueString(state, property)
          );
        }
        stateObj.add("properties", stateProps);

        statesArray.add(stateObj);
      }

      // ── Property definitions (name → possible values) ───────────
      JsonObject propertiesDef = new JsonObject();
      for (Property<?> property : stateManager.getProperties()) {
        JsonArray valuesArray = new JsonArray();
        for (String valueStr : getPropertyValues(property)) {
          valuesArray.add(valueStr);
        }
        propertiesDef.add(property.getName(), valuesArray);
      }

      // ── Assemble block entry ────────────────────────────────────
      JsonObject blockObj = new JsonObject();
      blockObj.addProperty("id", id.toString());
      blockObj.addProperty("registry_index", registryIndex);
      blockObj.addProperty("default_state_id", defaultStateId);
      blockObj.add("states", statesArray);
      blockObj.add("properties", propertiesDef);

      blocksArray.add(blockObj);
    }

    return blocksArray;
  }

  // -----------------------------------------------------------------------
  // Items
  // -----------------------------------------------------------------------

  /**
   * Iterates {@code Registries.ITEM} and records each item's namespaced ID
   * and protocol ID (raw registry index).
   */
  private JsonArray exportItems() {
    JsonArray itemsArray = new JsonArray();

    for (Item item : Registries.ITEM) {
      Identifier id = Registries.ITEM.getId(item);
      if (id == null) continue;

      int protocolId = Registries.ITEM.getRawId(item);

      JsonObject itemObj = new JsonObject();
      itemObj.addProperty("id", id.toString());
      itemObj.addProperty("protocol_id", protocolId);

      itemsArray.add(itemObj);
    }

    return itemsArray;
  }

  // -----------------------------------------------------------------------
  // Entity types
  // -----------------------------------------------------------------------

  /**
   * Iterates {@code Registries.ENTITY_TYPE} and records each entity type's
   * namespaced ID, protocol ID, and flags.
   */
  private JsonArray exportEntityTypes() {
    JsonArray entityTypesArray = new JsonArray();

    for (EntityType<?> entityType : Registries.ENTITY_TYPE) {
      Identifier id = Registries.ENTITY_TYPE.getId(entityType);
      if (id == null) continue;

      int protocolId = Registries.ENTITY_TYPE.getRawId(entityType);

      JsonObject entityObj = new JsonObject();
      entityObj.addProperty("id", id.toString());
      entityObj.addProperty("protocol_id", protocolId);
      entityObj.addProperty("summonable", entityType.isSummonable());
      entityObj.addProperty("serializable", entityType.isSaveable());

      entityTypesArray.add(entityObj);
    }

    return entityTypesArray;
  }

  // -----------------------------------------------------------------------
  // Biomes (dynamic/data-driven registry)
  // -----------------------------------------------------------------------

  /**
   * Biomes are a data-driven registry; their IDs are only available after
   * the server sends {@code ClientboundRegistryData} packets.  From the
   * pure client side we can still enumerate the built-in biomes using the
   * integrated server's registry or the client's built-in registry manager.
   *
   * We use the Fabric registry approach: {@code Registries} does not expose
   * biomes directly (they are data-driven), so we fall back to enumerating
   * the static codec entries and noting that a full list of biomes will only
   * be known after server connection.  We record what we can.
   */
  private JsonArray exportBiomes() {
    // Biomes are data-driven and their numeric IDs are assigned by the
    // server.  We record the known built-in biome identifiers here so the
    // Rust client can at least recognise them by name; the final numeric
    // mapping is resolved when the server sends its registry data.
    JsonArray biomesArray = new JsonArray();

    // The biome registry is dynamic; at client startup it may or may not
    // be populated depending on whether an integrated server has been
    // started.  We try to access it via MinecraftClient.
    MinecraftClient client = MinecraftClient.getInstance();
    if (client != null && client.getNetworkHandler() != null) {
      // Connected to a server – we have the server-side biome registry.
      var registryManager = client.getNetworkHandler().getRegistryManager();
      if (registryManager != null) {
        var biomeRegistry = registryManager.getOrThrow(
          net.minecraft.registry.RegistryKeys.BIOME
        );
        int index = 0;
        for (var entry : biomeRegistry.streamEntries().toList()) {
          Identifier id = entry.registryKey().getValue();
          JsonObject biomeObj = new JsonObject();
          biomeObj.addProperty("id", id.toString());
          biomeObj.addProperty(
            "registry_index",
            biomeRegistry.getRawId(entry.value())
          );
          biomesArray.add(biomeObj);
          index++;
        }
        return biomesArray;
      }
    }

    // Not connected – use the built-in codec registry as a fallback.
    // We can enumerate the known biome resource keys from
    // net.minecraft.world.biome.BiomeKeys.
    List<Identifier> knownBiomeIds = getKnownBiomeIds();
    for (int i = 0; i < knownBiomeIds.size(); i++) {
      JsonObject biomeObj = new JsonObject();
      biomeObj.addProperty("id", knownBiomeIds.get(i).toString());
      biomeObj.addProperty("registry_index", i);
      biomesArray.add(biomeObj);
    }

    return biomesArray;
  }

  /**
   * Returns a list of all well-known vanilla biome identifiers derived from
   * the {@code net.minecraft.world.biome.BiomeKeys} constants.  This is a
   * best-effort fallback when the game is not connected to a server.
   */
  private List<Identifier> getKnownBiomeIds() {
    // Rather than hard-coding every biome key here we reflect over
    // BiomeKeys' static fields to be forward-compatible.
    List<Identifier> ids = new ArrayList<>();
    try {
      Class<?> biomeKeysClass = Class.forName(
        "net.minecraft.world.biome.BiomeKeys"
      );
      for (var field : biomeKeysClass.getDeclaredFields()) {
        if (field.getType().equals(net.minecraft.registry.RegistryKey.class)) {
          field.setAccessible(true);
          @SuppressWarnings("unchecked")
          net.minecraft.registry.RegistryKey<Biome> key =
            (net.minecraft.registry.RegistryKey<Biome>) field.get(null);
          if (key != null) {
            ids.add(key.getValue());
          }
        }
      }
    } catch (Exception e) {
      LOGGER.warn(
        "[RegistryExporter] Could not enumerate BiomeKeys via reflection: {}",
        e.getMessage()
      );
    }
    return ids;
  }

  // -----------------------------------------------------------------------
  // Helpers
  // -----------------------------------------------------------------------

  /**
   * Returns the string representation of a property's current value on the
   * given block state, using the property's codec.
   */
  @SuppressWarnings({ "unchecked", "rawtypes" })
  private static <T extends Comparable<T>> String getPropertyValueString(
    BlockState state,
    Property<T> property
  ) {
    T value = state.get(property);
    return ((Property) property).name(value);
  }

  /**
   * Returns all possible string values for a property.
   */
  @SuppressWarnings({ "unchecked", "rawtypes" })
  private static <T extends Comparable<T>> List<String> getPropertyValues(
    Property<T> property
  ) {
    Collection<T> values = property.getValues();
    List<String> result = new ArrayList<>(values.size());
    for (T value : values) {
      result.add(((Property) property).name(value));
    }
    return result;
  }

  /**
   * Attempts to read the Minecraft version string using the shared constants
   * available in the obfuscated/mapped jar.  Falls back to a sensible
   * placeholder if anything goes wrong.
   */
  private static String getMinecraftVersion() {
    try {
      return net.minecraft.SharedConstants.getGameVersion().name();
    } catch (Exception e) {
      LOGGER.warn(
        "[RegistryExporter] Could not read Minecraft version: {}",
        e.getMessage()
      );
      return "unknown";
    }
  }

  /**
   * Serialises {@code json} to {@code path}, creating parent directories as
   * needed.
   */
  private void writeJson(JsonObject json, Path path) {
    try {
      java.nio.file.Files.createDirectories(path.getParent());
      try (FileWriter writer = new FileWriter(path.toFile())) {
        GSON.toJson(json, writer);
      }
      LOGGER.info(
        "[RegistryExporter] Registry exported to: {}",
        path.toAbsolutePath()
      );
    } catch (IOException e) {
      LOGGER.error(
        "[RegistryExporter] Failed to write registry file: {}",
        e.getMessage(),
        e
      );
    }
  }
}
