package com.example.registryexporter;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.registry.Registries;
import net.minecraft.state.StateManager;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.EmptyBlockView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Exports detailed block properties for each block state.
 *
 * This includes:
 * - hasCollision: whether the block has a collision shape
 * - isSolid: whether the block is considered solid (full cube)
 * - isAir: whether the block is air or air-like
 * - blocksMotion: whether the block blocks entity movement
 * - blocksLight: how much light the block blocks (0-15)
 * - collisionShapeBounds: bounding box of collision shape (if present)
 * - fluidState: information about fluid contained in the block
 *
 * These properties are essential for client-side movement validation,
 * raycasting, and environmental awareness without X-ray behavior.
 */
public class BlockPropertiesExporter {

  private static final Logger LOGGER = LoggerFactory.getLogger(
    BlockPropertiesExporter.class
  );

  // Shared empty block view instance for property queries
  private static final EmptyBlockView EMPTY_BLOCK_VIEW =
    EmptyBlockView.INSTANCE;
  private static final BlockPos ORIGIN = BlockPos.ORIGIN;

  /**
   * Exports block properties for all registered blocks.
   *
   * @return JsonArray containing block property data
   */
  public static JsonArray exportBlockProperties() {
    JsonArray propertiesArray = new JsonArray();

    for (Block block : Registries.BLOCK) {
      Identifier id = Registries.BLOCK.getId(block);
      if (id == null) continue;

      BlockState defaultState = block.getDefaultState();
      StateManager<Block, BlockState> stateManager = block.getStateManager();
      List<BlockState> allStates = stateManager.getStates();

      // Build array of state properties
      JsonArray statesArray = new JsonArray();
      for (BlockState state : allStates) {
        int stateId = Block.STATE_IDS.getRawId(state);
        JsonObject stateObj = buildStateProperties(block, state, stateId);
        statesArray.add(stateObj);
      }

      // Build block entry
      JsonObject blockObj = new JsonObject();
      blockObj.addProperty("id", id.toString());
      blockObj.addProperty(
        "default_state_id",
        Block.STATE_IDS.getRawId(defaultState)
      );
      blockObj.add("states", statesArray);

      propertiesArray.add(blockObj);
    }

    LOGGER.info(
      "[BlockPropertiesExporter] Exported properties for {} blocks",
      propertiesArray.size()
    );
    return propertiesArray;
  }

  /**
   * Builds property data for a single block state.
   *
   * @param block The block instance
   * @param state The specific block state
   * @param stateId The global state ID
   * @return JsonObject containing all property data
   */
  private static JsonObject buildStateProperties(
    Block block,
    BlockState state,
    int stateId
  ) {
    JsonObject obj = new JsonObject();
    obj.addProperty("state_id", stateId);

    // ── Collision Shape ───────────────────────────────────────
    // getCollisionShape returns the voxel shape used for entity collision
    VoxelShape collisionShape = state.getCollisionShape(
      EMPTY_BLOCK_VIEW,
      ORIGIN
    );

    boolean hasCollision = !collisionShape.isEmpty();
    obj.addProperty("has_collision", hasCollision);

    // Collision shape bounds (for raycasting and precise collision)
    if (hasCollision) {
      JsonObject bounds = new JsonObject();
      // Use getMin/getMax with Direction.Axis for each axis
      bounds.addProperty("min_x", collisionShape.getMin(Direction.Axis.X));
      bounds.addProperty("min_y", collisionShape.getMin(Direction.Axis.Y));
      bounds.addProperty("min_z", collisionShape.getMin(Direction.Axis.Z));
      bounds.addProperty("max_x", collisionShape.getMax(Direction.Axis.X));
      bounds.addProperty("max_y", collisionShape.getMax(Direction.Axis.Y));
      bounds.addProperty("max_z", collisionShape.getMax(Direction.Axis.Z));
      obj.add("collision_shape_bounds", bounds);
    }

    // ── Solidity ──────────────────────────────────────────────
    // isSolidBlock checks if the block is a full opaque cube
    // Requires BlockView and BlockPos parameters
    boolean isSolid = state.isSolidBlock(EMPTY_BLOCK_VIEW, ORIGIN);
    obj.addProperty("is_solid", isSolid);

    // ── Air State ─────────────────────────────────────────────
    // isAir() checks if the block is air or air-like (e.g., tall grass)
    boolean isAir = state.isAir();
    obj.addProperty("is_air", isAir);

    // ── Motion Blocking ───────────────────────────────────────
    // canPathfindThrough determines if entities can pass through
    // In MC 1.21.11, this method only takes NavigationType
    boolean blocksMotion = !state.canPathfindThrough(
      net.minecraft.entity.ai.pathing.NavigationType.LAND
    );
    obj.addProperty("blocks_motion", blocksMotion);

    // ── Light Blocking ────────────────────────────────────────
    // getOpacity() returns how much light the block blocks (0-15)
    // In MC 1.21.11, this method takes no arguments
    int lightOpacity = state.getOpacity();
    obj.addProperty("blocks_light", lightOpacity > 0);
    obj.addProperty("light_opacity", lightOpacity);

    // ── Fluid State ───────────────────────────────────────────
    // Some blocks contain fluids (e.g., waterlogged blocks)
    var fluidState = state.getFluidState();
    if (!fluidState.isEmpty()) {
      JsonObject fluidObj = new JsonObject();
      Identifier fluidId = net.minecraft.registry.Registries.FLUID.getId(
        fluidState.getFluid()
      );
      if (fluidId != null) {
        fluidObj.addProperty("id", fluidId.toString());
      }
      fluidObj.addProperty("height", fluidState.getHeight());
      fluidObj.addProperty("is_empty", fluidState.isEmpty());
      obj.add("fluid_state", fluidObj);
    }

    // ── Additional Properties ─────────────────────────────────
    // Transparency for raycasting
    boolean isTransparent = state.isTransparent();
    obj.addProperty("is_transparent", isTransparent);

    // Full cube check (for precise collision detection)
    VoxelShape outlineShape = state.getOutlineShape(EMPTY_BLOCK_VIEW, ORIGIN);
    // Check if shape is exactly 0,0,0 to 1,1,1 (full cube)
    boolean isFullCube =
      outlineShape.getMin(Direction.Axis.X) == 0.0 &&
      outlineShape.getMin(Direction.Axis.Y) == 0.0 &&
      outlineShape.getMin(Direction.Axis.Z) == 0.0 &&
      outlineShape.getMax(Direction.Axis.X) == 1.0 &&
      outlineShape.getMax(Direction.Axis.Y) == 1.0 &&
      outlineShape.getMax(Direction.Axis.Z) == 1.0;
    obj.addProperty("is_full_cube", isFullCube);

    // Sides are solid (for climbing, leaning, etc.)
    // Use isSideSolidFullSquare which checks if a side is a full square
    boolean hasSolidSides =
      state.isSideSolidFullSquare(EMPTY_BLOCK_VIEW, ORIGIN, Direction.UP) ||
      state.isSideSolidFullSquare(EMPTY_BLOCK_VIEW, ORIGIN, Direction.NORTH) ||
      state.isSideSolidFullSquare(EMPTY_BLOCK_VIEW, ORIGIN, Direction.SOUTH) ||
      state.isSideSolidFullSquare(EMPTY_BLOCK_VIEW, ORIGIN, Direction.EAST) ||
      state.isSideSolidFullSquare(EMPTY_BLOCK_VIEW, ORIGIN, Direction.WEST);
    obj.addProperty("has_solid_sides", hasSolidSides);

    return obj;
  }
}
