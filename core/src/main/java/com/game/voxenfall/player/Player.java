package com.game.voxenfall.player;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import com.game.voxenfall.entities.EntityManager;
import com.game.voxenfall.ui.HandRenderer;
import com.game.voxenfall.ui.TouchControlsRenderer;
import com.game.voxenfall.world.BlockType;
import com.game.voxenfall.world.Chunk;
import com.game.voxenfall.world.World;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class Player {
    public static final int HOTBAR_SIZE = 9;

    private static final float HEIGHT = 1.75f;
    private static final float EYE_HEIGHT = 1.62f;
    private static final float RADIUS = 0.30f;
    private static final float WALK_SPEED = 5.4f;
    private static final float SWIM_SPEED = 2.8f;
    private static final float JUMP_FORCE = 8.4f;
    private static final float GRAVITY = 26.0f;
    private static final float MAX_FALL_SPEED = 42.0f;
    private static final float HORIZONTAL_ACCELERATION = 18.0f;
    private static final float MOUSE_SENSITIVITY = 0.15f;
    private static final float VOID_Y_LIMIT = -15.0f;
    private static final float REACH_DISTANCE = 4.5f;
    private static final float EPSILON = 0.001f;

    public final PerspectiveCamera camera;
    public final Vector3 position;
    private final Vector3 spawnPosition;
    private final Vector3 velocity = new Vector3();
    private final Vector3 movementInput = new Vector3();

    private float yaw = 0f;
    private float pitch = 0f;
    private boolean onGround = false;
    private final Map<Integer, TouchControlsRenderer.Control> touchPointers = new HashMap<>();
    private final Set<TouchControlsRenderer.Control> pressedTouchControls = new HashSet<>();
    private boolean touchBreakPending;
    private boolean touchPlacePending;
    private boolean touchShearPending;
    private int lookPointer = -1;
    private int lastLookX;
    private int lastLookY;

    public boolean isWalking = false;
    public boolean eyesUnderWater = false;
    /** Kept for compatibility with the current HUD/input state. */
    public boolean autoJump = false;

    public int health = 20;
    public int hunger = 20;
    public int armor = 0;
    public int xpLevel = 0;
    public float xpProgress = 0.0f;

    public final BlockType[] hotbarBlocks = new BlockType[HOTBAR_SIZE];
    public final int[] hotbarCounts = new int[HOTBAR_SIZE];
    public int selectedSlot = 0;
    public Raycast.HitResult currentTarget = null;

    public Player(float startX, float startY, float startZ, int viewportWidth, int viewportHeight) {
        spawnPosition = new Vector3(startX, startY, startZ);
        position = new Vector3(spawnPosition);

        camera = new PerspectiveCamera(70f, viewportWidth, viewportHeight);
        camera.near = 0.08f;
        camera.far = 250f;

        setSlot(0, BlockType.GRASS, 64);
        setSlot(1, BlockType.STONE, 64);
        setSlot(2, BlockType.COBBLESTONE, 64);
        setSlot(3, BlockType.OAK_LOG, 64);
        setSlot(4, BlockType.OAK_LEAVES, 64);
        setSlot(5, BlockType.SAND, 64);
        setSlot(6, BlockType.GRAVEL, 64);
        setSlot(7, BlockType.WOOL, 64);
        setSlot(8, BlockType.LAVA, 16);

        updateCameraPosition();

        final boolean touchDevice = Gdx.input.isPeripheralAvailable(Input.Peripheral.MultitouchScreen);
        Gdx.input.setInputProcessor(new InputAdapter() {
            @Override
            public boolean scrolled(float amountX, float amountY) {
                selectedSlot = (selectedSlot + (amountY > 0f ? 1 : -1) + HOTBAR_SIZE) % HOTBAR_SIZE;
                return true;
            }

            @Override
            public boolean touchDown(int screenX, int screenY, int pointer, int button) {
                if (!touchDevice) {
                    Gdx.input.setCursorCatched(true);
                    return false;
                }

                int screenHeight = Gdx.graphics.getHeight();
                int y = screenHeight - screenY;
                int slot = TouchControlsRenderer.getHotbarSlot(screenX, y);
                if (slot >= 0) {
                    selectedSlot = slot;
                    return true;
                }

                TouchControlsRenderer.Control control = TouchControlsRenderer.getControlAt(screenX, y);
                if (control != null) {
                    touchPointers.put(pointer, control);
                    pressedTouchControls.add(control);
                    if (control == TouchControlsRenderer.Control.BREAK) touchBreakPending = true;
                    if (control == TouchControlsRenderer.Control.PLACE) touchPlacePending = true;
                    if (control == TouchControlsRenderer.Control.SHEAR) touchShearPending = true;
                    return true;
                }

                if (screenX >= Gdx.graphics.getWidth() / 2) {
                    touchPointers.put(pointer, TouchControlsRenderer.Control.LOOK);
                    lookPointer = pointer;
                    lastLookX = screenX;
                    lastLookY = screenY;
                    return true;
                }
                return false;
            }

            @Override
            public boolean touchDragged(int screenX, int screenY, int pointer) {
                if (pointer != lookPointer) return touchPointers.containsKey(pointer);
                yaw -= (screenX - lastLookX) * MOUSE_SENSITIVITY;
                pitch -= (screenY - lastLookY) * MOUSE_SENSITIVITY;
                pitch = Math.max(-89.9f, Math.min(89.9f, pitch));
                lastLookX = screenX;
                lastLookY = screenY;
                return true;
            }

            @Override
            public boolean touchUp(int screenX, int screenY, int pointer, int button) {
                TouchControlsRenderer.Control control = touchPointers.remove(pointer);
                if (control == null) return false;
                if (control == TouchControlsRenderer.Control.LOOK) {
                    if (lookPointer == pointer) lookPointer = -1;
                } else {
                    pressedTouchControls.remove(control);
                }
                return true;
            }
        });
    }

    public void setSlot(int slot, BlockType type, int count) {
        if (slot < 0 || slot >= HOTBAR_SIZE) return;
        hotbarBlocks[slot] = type == null ? BlockType.AIR : type;
        hotbarCounts[slot] = Math.max(0, count);
    }

    public void addBlockToInventory(BlockType type) {
        if (type == null || type == BlockType.AIR || type == BlockType.WATER || type == BlockType.LAVA) return;
        BlockType drop = type == BlockType.STONE ? BlockType.COBBLESTONE : type;

        for (int i = 0; i < HOTBAR_SIZE; i++) {
            if (hotbarBlocks[i] == drop && hotbarCounts[i] < 64) {
                hotbarCounts[i]++;
                return;
            }
        }
        for (int i = 0; i < HOTBAR_SIZE; i++) {
            if (hotbarBlocks[i] == null || hotbarBlocks[i] == BlockType.AIR || hotbarCounts[i] <= 0) {
                hotbarBlocks[i] = drop;
                hotbarCounts[i] = 1;
                return;
            }
        }
    }

    public void respawn() {
        position.set(spawnPosition);
        velocity.setZero();
        movementInput.setZero();
        health = 20;
        hunger = 20;
        onGround = false;
        isWalking = false;
        updateCameraPosition();
    }

    public void update(float dt, World world, EntityManager entities, HandRenderer hand) {
        dt = Math.max(0f, Math.min(dt, 0.05f));
        handleLook();
        handleMovement(dt, world);

        if (position.y < VOID_Y_LIMIT) {
            respawn();
            return;
        }

        updateCameraPosition();
        eyesUnderWater = world.isLiquid(
            (int) Math.floor(camera.position.x),
            (int) Math.floor(camera.position.y),
            (int) Math.floor(camera.position.z)
        );

        handleInteraction(world, entities, hand);
        hand.update(dt, isWalking && onGround);
    }

    private void handleInteraction(World world, EntityManager entities, HandRenderer hand) {
        for (int i = 0; i < HOTBAR_SIZE; i++) {
            if (Gdx.input.isKeyJustPressed(Input.Keys.NUM_1 + i)) selectedSlot = i;
        }

        if (Gdx.input.isKeyJustPressed(Input.Keys.F) || touchShearPending) {
            hand.triggerSwing();
            if (entities.tryShearSheep(camera.position, camera.direction, REACH_DISTANCE)) {
                addBlockToInventory(BlockType.WOOL);
            }
            touchShearPending = false;
        }

        currentTarget = Raycast.cast(world, camera.position, camera.direction, REACH_DISTANCE);

        if (Gdx.input.isButtonJustPressed(Input.Buttons.LEFT) || touchBreakPending) {
            hand.triggerSwing();
            boolean hitAnimal = entities.tryHitAnimal(camera.position, camera.direction, REACH_DISTANCE);
            if (!hitAnimal && currentTarget != null) {
                BlockType broken = world.getBlock(currentTarget.blockX, currentTarget.blockY, currentTarget.blockZ);
                world.setBlock(currentTarget.blockX, currentTarget.blockY, currentTarget.blockZ, BlockType.AIR);
                addBlockToInventory(broken);
            }
            touchBreakPending = false;
        }

        if (touchPlacePending || (currentTarget != null &&
            Gdx.input.isButtonJustPressed(Input.Buttons.RIGHT))) {
            BlockType toPlace = hotbarBlocks[selectedSlot];
            int count = hotbarCounts[selectedSlot];
            if (currentTarget != null && toPlace != null && toPlace != BlockType.AIR && count > 0 &&
                !overlapsPlayer(currentTarget.placeX, currentTarget.placeY, currentTarget.placeZ)) {
                hand.triggerSwing();
                world.setBlock(currentTarget.placeX, currentTarget.placeY, currentTarget.placeZ, toPlace);
                hotbarCounts[selectedSlot]--;
                if (hotbarCounts[selectedSlot] <= 0) hotbarBlocks[selectedSlot] = BlockType.AIR;
            }
            touchPlacePending = false;
        }
    }

    private boolean overlapsPlayer(int bx, int by, int bz) {
        float margin = 0.05f;
        return position.x + RADIUS + margin > bx && position.x - RADIUS - margin < bx + 1f &&
            position.y + HEIGHT + margin > by && position.y - margin < by + 1f &&
            position.z + RADIUS + margin > bz && position.z - RADIUS - margin < bz + 1f;
    }

    private void handleLook() {
        if (Gdx.input.isCursorCatched()) {
            yaw -= Gdx.input.getDeltaX() * MOUSE_SENSITIVITY;
            pitch -= Gdx.input.getDeltaY() * MOUSE_SENSITIVITY;
        }
        pitch = Math.max(-89.9f, Math.min(89.9f, pitch));

        float radYaw = (float) Math.toRadians(yaw);
        float radPitch = (float) Math.toRadians(pitch);
        camera.direction.set(
            (float) (-Math.sin(radYaw) * Math.cos(radPitch)),
            (float) Math.sin(radPitch),
            (float) (-Math.cos(radYaw) * Math.cos(radPitch))
        ).nor();
    }

    private void handleMovement(float dt, World world) {
        boolean wasOnGround = onGround;
        onGround = false;

        int px = (int) Math.floor(position.x);
        int pz = (int) Math.floor(position.z);
        int feetWaterY = (int) Math.floor(position.y + 0.10f);
        int bodyWaterY = (int) Math.floor(position.y + 0.85f);
        boolean feetInWater = world.isLiquid(px, feetWaterY, pz);
        boolean bodyInWater = world.isLiquid(px, bodyWaterY, pz);
        boolean inWater = feetInWater || bodyInWater;
        boolean jumpHeld = Gdx.input.isKeyPressed(Input.Keys.SPACE) ||
            pressedTouchControls.contains(TouchControlsRenderer.Control.JUMP);
        boolean swimDown = Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT);

        float forward = 0f;
        float strafe = 0f;
        if (Gdx.input.isKeyPressed(Input.Keys.W) ||
            pressedTouchControls.contains(TouchControlsRenderer.Control.FORWARD)) forward += 1f;
        if (Gdx.input.isKeyPressed(Input.Keys.S) ||
            pressedTouchControls.contains(TouchControlsRenderer.Control.BACKWARD)) forward -= 1f;
        if (Gdx.input.isKeyPressed(Input.Keys.D) ||
            pressedTouchControls.contains(TouchControlsRenderer.Control.RIGHT)) strafe += 1f;
        if (Gdx.input.isKeyPressed(Input.Keys.A) ||
            pressedTouchControls.contains(TouchControlsRenderer.Control.LEFT)) strafe -= 1f;

        float radYaw = yaw * (float) Math.PI / 180f;
        float forwardX = -(float) Math.sin(radYaw);
        float forwardZ = -(float) Math.cos(radYaw);
        float rightX = (float) Math.cos(radYaw);
        float rightZ = -(float) Math.sin(radYaw);

        movementInput.set(
            forwardX * forward + rightX * strafe,
            0f,
            forwardZ * forward + rightZ * strafe
        );
        if (movementInput.len2() > 1f) movementInput.nor();

        float moveSpeed = inWater ? SWIM_SPEED : WALK_SPEED;
        float targetVx = movementInput.x * moveSpeed;
        float targetVz = movementInput.z * moveSpeed;
        float horizontalBlend = Math.min(1f, HORIZONTAL_ACCELERATION * dt);
        velocity.x += (targetVx - velocity.x) * horizontalBlend;
        velocity.z += (targetVz - velocity.z) * horizontalBlend;
        isWalking = movementInput.len2() > 0.01f;

        if (inWater) {
            // Find the top of the connected water column so buoyancy settles at the
            // rendered water surface instead of oscillating across the block boundary.
            int waterCellY = feetInWater ? feetWaterY : bodyWaterY;
            float waterSurfaceY = findWaterSurfaceY(world, px, pz, waterCellY);
            float depthToSurface = Math.max(0f, waterSurfaceY - position.y);
            float targetVerticalSpeed;
            if (swimDown) {
                targetVerticalSpeed = -1.8f;
            } else if (jumpHeld) {
                targetVerticalSpeed = SWIM_SPEED;
            } else {
                targetVerticalSpeed = Math.min(1.5f, depthToSurface * 2.8f);
            }
            float buoyancyBlend = Math.min(1f, (bodyInWater ? 4.5f : 6f) * dt);
            velocity.y += (targetVerticalSpeed - velocity.y) * buoyancyBlend;
        } else {
            // Holding SPACE repeats a jump only after the feet have touched the ground again.
            if (wasOnGround && jumpHeld) {
                velocity.y = JUMP_FORCE;
            } else {
                velocity.y = Math.max(-MAX_FALL_SPEED, velocity.y - GRAVITY * dt);
            }
        }

        // Resolve each axis separately so plants and liquids never become accidental colliders.
        moveAxis(world, 0f, velocity.y * dt, 0f);
        moveAxis(world, velocity.x * dt, 0f, 0f);
        moveAxis(world, 0f, 0f, velocity.z * dt);
    }

    private boolean moveAxis(World world, float dx, float dy, float dz) {
        if (dx == 0f && dy == 0f && dz == 0f) return false;

        float distance = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
        int steps = Math.max(1, (int) Math.ceil(distance / 0.25f));
        float stepX = dx / steps;
        float stepY = dy / steps;
        float stepZ = dz / steps;
        boolean collided = false;

        for (int step = 0; step < steps; step++) {
            position.add(stepX, stepY, stepZ);
            int minX = (int) Math.floor(position.x - RADIUS + EPSILON);
            int maxX = (int) Math.floor(position.x + RADIUS - EPSILON);
            int minY = (int) Math.floor(position.y + EPSILON);
            int maxY = (int) Math.floor(position.y + HEIGHT - EPSILON);
            int minZ = (int) Math.floor(position.z - RADIUS + EPSILON);
            int maxZ = (int) Math.floor(position.z + RADIUS - EPSILON);

            collisionCheck:
            for (int x = minX; x <= maxX; x++) {
                for (int y = minY; y <= maxY; y++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        if (!world.isSolid(x, y, z)) continue;

                        if (stepY < 0f) {
                            position.y = y + 1f;
                            velocity.y = 0f;
                            onGround = true;
                        } else if (stepY > 0f) {
                            position.y = y - HEIGHT;
                            velocity.y = 0f;
                        }

                        if (stepX > 0f) {
                            position.x = x - RADIUS - EPSILON;
                            velocity.x = 0f;
                        } else if (stepX < 0f) {
                            position.x = x + 1f + RADIUS + EPSILON;
                            velocity.x = 0f;
                        }

                        if (stepZ > 0f) {
                            position.z = z - RADIUS - EPSILON;
                            velocity.z = 0f;
                        } else if (stepZ < 0f) {
                            position.z = z + 1f + RADIUS + EPSILON;
                            velocity.z = 0f;
                        }
                        collided = true;
                        break collisionCheck;
                    }
                }
            }
            if (collided) break;
        }
        return collided;
    }

    private float findWaterSurfaceY(World world, int x, int z, int startY) {
        int waterY = Math.max(0, Math.min(Chunk.HEIGHT - 1, startY));
        if (!world.isLiquid(x, waterY, z) && waterY > 0 && world.isLiquid(x, waterY - 1, z)) {
            waterY--;
        }
        if (!world.isLiquid(x, waterY, z)) return position.y;

        while (waterY + 1 < Chunk.HEIGHT && world.isLiquid(x, waterY + 1, z)) waterY++;
        return waterY + 0.88f;
    }

    private void updateCameraPosition() {
        camera.position.set(position.x, position.y + EYE_HEIGHT, position.z);
        camera.update();
    }

    public void resize(int width, int height) {
        camera.viewportWidth = Math.max(1, width);
        camera.viewportHeight = Math.max(1, height);
        camera.update();
    }

    public boolean isTouchControlPressed(TouchControlsRenderer.Control control) {
        return pressedTouchControls.contains(control);
    }
}
