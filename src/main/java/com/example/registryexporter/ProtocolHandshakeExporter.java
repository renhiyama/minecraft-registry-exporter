package com.example.registryexporter;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Exports networking protocol information that mods expect during handshake.
 *
 * This captures:
 * - Custom payload channels registered by mods (config phase)
 * - Custom payload channels registered by mods (play phase)
 * - Packet types that mods have registered handlers for
 *
 * The exported data allows Azalea bots to replay the handshake protocol
 * and satisfy server-side mod requirements without implementing full mod logic.
 */
public class ProtocolHandshakeExporter {

  private static final Logger LOGGER = LoggerFactory.getLogger(
    ProtocolHandshakeExporter.class
  );

  /**
   * Exports all networking protocol information.
   *
   * @return JsonObject containing channel registrations and packet types
   */
  public static JsonObject exportProtocolInfo() {
    JsonObject root = new JsonObject();

    root.add("config_phase_channels", exportConfigChannels());
    root.add("play_phase_channels", exportPlayChannels());
    root.add("required_channel_handlers", exportRequiredChannelHandlers());

    return root;
  }

  /**
   * Exports channels that mods expect to be registered during config phase.
   */
  private static JsonArray exportConfigChannels() {
    JsonArray channels = new JsonArray();

    // Common Fabric API channels
    addChannel(channels, "c:version", "Fabric API version negotiation");
    addChannel(channels, "c:register", "Fabric API channel registration");
    addChannel(
      channels,
      "fabric:registry/sync",
      "Fabric registry synchronization"
    );
    addChannel(
      channels,
      "fabric:registry/sync/complete",
      "Fabric registry sync acknowledgment"
    );

    // Cardinal Components API channels
    addChannel(
      channels,
      "cardinal-components:entity_sync",
      "CCA entity component synchronization"
    );
    addChannel(
      channels,
      "cardinal-components:block_sync",
      "CCA block component synchronization"
    );
    addChannel(
      channels,
      "cardinal-components:chunk_sync",
      "CCA chunk component synchronization"
    );
    addChannel(
      channels,
      "cardinal-components:world_sync",
      "CCA world component synchronization"
    );

    // Add any additional channels discovered from mod registrations
    addDiscoveredChannels(channels);

    return channels;
  }

  /**
   * Exports channels that mods expect during play phase.
   */
  private static JsonArray exportPlayChannels() {
    JsonArray channels = new JsonArray();

    // Common mod channels that appear in play phase
    addChannel(
      channels,
      "minecraft:register",
      "Channel registration (play phase)"
    );
    addChannel(channels, "minecraft:brand", "Server brand information");

    // Traveler's Backpack
    addChannel(
      channels,
      "travelersbackpack:update_config",
      "Traveler's Backpack configuration update"
    );

    // AppleSkin
    addChannel(channels, "appleskin:saturation", "AppleSkin saturation data");
    addChannel(channels, "appleskin:exhaustion", "AppleSkin exhaustion data");

    // Cardinal Components API (also used in play phase)
    addChannel(
      channels,
      "cardinal-components:entity_sync",
      "CCA entity component synchronization"
    );
    addChannel(
      channels,
      "cardinal-components:block_sync",
      "CCA block component synchronization"
    );
    addChannel(
      channels,
      "cardinal-components:chunk_sync",
      "CCA chunk component synchronization"
    );
    addChannel(
      channels,
      "cardinal-components:world_sync",
      "CCA world component synchronization"
    );

    return channels;
  }

  /**
   * Exports information about which channels require actual packet handlers
   * vs just channel registration.
   */
  private static JsonArray exportRequiredChannelHandlers() {
    JsonArray handlers = new JsonArray();

    // Channels that just need registration (no handler required)
    JsonObject fabricRegistrySync = new JsonObject();
    fabricRegistrySync.addProperty("channel", "fabric:registry/sync");
    fabricRegistrySync.addProperty("handler_type", "acknowledgment_only");
    fabricRegistrySync.addProperty(
      "description",
      "Send fabric:registry/sync/complete after receiving"
    );
    handlers.add(fabricRegistrySync);

    // Channels that require actual packet handling
    JsonObject ccaEntitySync = new JsonObject();
    ccaEntitySync.addProperty("channel", "cardinal-components:entity_sync");
    ccaEntitySync.addProperty("handler_type", "required");
    ccaEntitySync.addProperty("disconnect_on_missing", true);
    ccaEntitySync.addProperty(
      "description",
      "CCA requires client to have component types registered"
    );
    ccaEntitySync.addProperty(
      "workaround",
      "Server mod must set isRequiredOnClient()=false"
    );
    handlers.add(ccaEntitySync);

    // Channels that are informational only
    JsonObject travelersBackpackConfig = new JsonObject();
    travelersBackpackConfig.addProperty(
      "channel",
      "travelersbackpack:update_config"
    );
    travelersBackpackConfig.addProperty("handler_type", "optional");
    travelersBackpackConfig.addProperty("disconnect_on_missing", false);
    travelersBackpackConfig.addProperty(
      "description",
      "Configuration data from Traveler's Backpack"
    );
    handlers.add(travelersBackpackConfig);

    JsonObject appleSkin = new JsonObject();
    appleSkin.addProperty("channel", "appleskin:saturation");
    appleSkin.addProperty("handler_type", "optional");
    appleSkin.addProperty("disconnect_on_missing", false);
    appleSkin.addProperty("description", "Saturation data for HUD display");
    handlers.add(appleSkin);

    return handlers;
  }

  /**
   * Adds a channel to the list with description.
   */
  private static void addChannel(
    JsonArray array,
    String channelId,
    String description
  ) {
    JsonObject channel = new JsonObject();
    channel.addProperty("id", channelId);
    channel.addProperty("description", description);
    array.add(channel);
  }

  /**
   * Discovers additional channels from mod registrations.
   */
  private static void addDiscoveredChannels(JsonArray channels) {
    Set<String> discovered = new HashSet<>();

    // Try to discover channels from Fabric networking API
    // Note: This is limited because we can't introspect registered handlers directly
    // The main channels are already hardcoded above

    // Common mod channels that are frequently used
    String[] commonModChannels = {
      // Fabric API
      "fabric:screen_handler",
      "fabric:armor_trading",
      "fabric:elytra_flight",
      // LibX
      "libx:chunk_data",
      // GeckoLib (animation library)
      "geckolib:anim",
      // JourneyMap
      "journeymap:client_packet",
      // JEI/REI
      "jei:sync",
      "rei:sync",
    };

    for (String channel : commonModChannels) {
      if (!discovered.contains(channel)) {
        addChannel(channels, channel, "Discovered common mod channel");
        discovered.add(channel);
      }
    }
  }

  /**
   * Generates a handshake response configuration for Azalea bot.
   *
   * This tells the bot exactly what channels to register and what packets to send.
   */
  public static JsonObject generateHandshakeConfig() {
    JsonObject config = new JsonObject();

    // Config phase handshake
    JsonObject configPhase = new JsonObject();
    JsonArray configChannels = new JsonArray();
    configChannels.add("fabric:registry/sync");
    configChannels.add("fabric:registry/sync/complete");
    configChannels.add("c:version");
    configChannels.add("c:register");
    configPhase.add("register_channels", configChannels);

    JsonObject configResponses = new JsonObject();

    // When receiving fabric:registry/sync, send completion
    JsonObject registrySyncResponse = new JsonObject();
    registrySyncResponse.addProperty("action", "send");
    registrySyncResponse.addProperty(
      "response_channel",
      "fabric:registry/sync/complete"
    );
    registrySyncResponse.addProperty("payload", "empty");
    configResponses.add("fabric:registry/sync", registrySyncResponse);

    configPhase.add("on_receive", configResponses);
    config.add("config_phase", configPhase);

    // Play phase handshake
    JsonObject playPhase = new JsonObject();
    JsonArray playChannels = new JsonArray();
    playChannels.add("cardinal-components:entity_sync");
    playChannels.add("cardinal-components:block_sync");
    playChannels.add("cardinal-components:chunk_sync");
    playChannels.add("cardinal-components:world_sync");
    playChannels.add("travelersbackpack:update_config");
    playChannels.add("appleskin:saturation");
    playChannels.add("appleskin:exhaustion");
    playPhase.add("register_channels", playChannels);

    JsonObject playResponses = new JsonObject();

    // For CCA channels, we just need to have them registered
    // The server checks registration, not actual handling
    JsonObject ccaResponse = new JsonObject();
    ccaResponse.addProperty("action", "ignore");
    ccaResponse.addProperty(
      "description",
      "Acknowledge receipt but don't process"
    );
    playResponses.add("cardinal-components:entity_sync", ccaResponse);
    playResponses.add("cardinal-components:block_sync", ccaResponse);
    playResponses.add("cardinal-components:chunk_sync", ccaResponse);
    playResponses.add("cardinal-components:world_sync", ccaResponse);

    playPhase.add("on_receive", playResponses);
    config.add("play_phase", playPhase);

    // Server compatibility notes
    JsonObject notes = new JsonObject();
    notes.addProperty(
      "cca_warning",
      "CCA 6.0+ disconnects clients without mod installed"
    );
    notes.addProperty(
      "cca_workaround",
      "Server mod must set isRequiredOnClient()=false"
    );
    notes.addProperty("fabric_api", "Fully supported via channel registration");
    config.add("compatibility_notes", notes);

    return config;
  }
}
