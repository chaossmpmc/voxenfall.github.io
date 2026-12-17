package com.game.voxenfall.entities;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.TextureAttribute;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.utils.AnimationController;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Disposable;
import com.game.voxenfall.world.BlockType;
import com.game.voxenfall.world.World;
import net.mgsx.gltf.loaders.gltf.GLTFLoader;
import net.mgsx.gltf.scene3d.attributes.PBRTextureAttribute;
import net.mgsx.gltf.scene3d.scene.SceneAsset;

public class AnimalEntity implements Disposable {
    public enum Species {
        SHEEP("sheep.gltf", 0.34f, 1.25f, true),
        COW("cow.gltf", 0.40f, 1.35f, false),
        PIG("pig.gltf", 0.34f, 0.90f, false),
        CHICKEN("chicken.gltf", 0.22f, 0.68f, false);

        public final String fileName;
        public final float radius;
        public final float height;
        public final boolean shearable;

        Species(String fileName, float radius, float height, boolean shearable) {
            this.fileName = fileName;
            this.radius = radius;
            this.height = height;
            this.shearable = shearable;
        }
    }

    private static final String[] WOOL_NODE_NAMES = {
        "wool_body", "wool_head",
        "wool_right_front_leg", "wool_left_front_leg",
        "wool_right_back_leg", "wool_left_back_leg"
    };

    public final Species species;
    public final Vector3 position;
    private final Vector3 visualPosition;
    private final Vector3 velocity = new Vector3();

    private final SceneAsset sceneAsset;
    public final ModelInstance modelInstance;
    private final AnimationController animController;
    private final boolean renderableGeometry;

    private float yaw = MathUtils.random(0f, 360f);
    private float visualYaw;
    private boolean onGround = false;
    private boolean sheared = false;
    private boolean isWalking = false;
    private float stateTimer = MathUtils.random(2f, 4f);

    private float panicTimer = 0f;
    private float sprintBoostTimer = 0f;
    private float panicTurnTimer = 0f;
    private float turnCooldown = 0f;
    private float hitCooldown = 0f;
    private float hurtFlashTimer = 0f;
    private String currentAnim = "";

    public AnimalEntity(Species species, float x, float y, float z) {
        this.species = species;
        position = new Vector3(x, y, z);
        visualPosition = new Vector3(x, y, z);
        visualYaw = yaw;

        sceneAsset = loadSceneSafely(species);
        if (sceneAsset == null || sceneAsset.scene == null || sceneAsset.scene.model == null ||
            sceneAsset.scene.model.meshes == null || sceneAsset.scene.model.meshes.size == 0) {
            if (sceneAsset != null) sceneAsset.dispose();
            throw new IllegalStateException("The animal asset has no valid glTF scene: " + species.fileName);
        }
        modelInstance = new ModelInstance(sceneAsset.scene.model);
        renderableGeometry = true;

        setupStandardMaterials(modelInstance);
        setTintColor(Color.WHITE);
        animController = new AnimationController(modelInstance);
        playAnimation("idle", 1.0f);
    }

    private static SceneAsset loadSceneSafely(Species species) {
        try {
            if (!Gdx.files.internal(species.fileName).exists()) {
                Gdx.app.error("VOXENFALL", "Animal asset not found: " + species.fileName);
                return null;
            }
            return new GLTFLoader().load(Gdx.files.internal(species.fileName));
        } catch (RuntimeException | LinkageError error) {
            Gdx.app.error("VOXENFALL", "Unable to load animal asset: " + species.fileName, error);
            return null;
        }
    }

    public boolean hasRenderableGeometry() {
        return renderableGeometry;
    }

    private void setupStandardMaterials(ModelInstance instance) {
        for (Material mat : instance.materials) {
            Texture texture = null;
            PBRTextureAttribute pbrTexture = mat.get(PBRTextureAttribute.class, PBRTextureAttribute.BaseColorTexture);
            if (pbrTexture != null && pbrTexture.textureDescription.texture != null) {
                texture = pbrTexture.textureDescription.texture;
            }
            TextureAttribute diffuseTexture = mat.get(TextureAttribute.class, TextureAttribute.Diffuse);
            if (texture == null && diffuseTexture != null && diffuseTexture.textureDescription.texture != null) {
                texture = diffuseTexture.textureDescription.texture;
            }

            mat.clear();
            if (texture != null) {
                texture.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
                mat.set(TextureAttribute.createDiffuse(texture));
            }
            mat.set(ColorAttribute.createDiffuse(Color.WHITE));
        }
    }

    private void playAnimation(String animationName, float speed) {
        if (modelInstance.animations.size == 0) return;
        if (!animationName.equals(currentAnim)) {
            if (modelInstance.getAnimation(animationName) != null) {
                animController.setAnimation(animationName, -1, speed, null);
                currentAnim = animationName;
            }
        } else if (animController.current != null) {
            animController.current.speed = speed;
        }
    }

    public boolean onHit(Vector3 knockbackDirection) {
        if (hitCooldown > 0f) return false;
        hitCooldown = 0.5f;

        Vector3 escapeDirection = new Vector3(knockbackDirection.x, 0f, knockbackDirection.z);
        if (escapeDirection.len2() < 0.0001f) {
            escapeDirection.set(-MathUtils.sin(yaw * MathUtils.degreesToRadians), 0f,
                -MathUtils.cos(yaw * MathUtils.degreesToRadians));
        }
        escapeDirection.nor();

        // The impact pushes sideways. It deliberately adds no upward launch impulse.
        velocity.x = escapeDirection.x * 7.5f;
        velocity.z = escapeDirection.z * 7.5f;
        // Cancel any upward step-jump already in progress; the hit itself never
        // launches the animal vertically, and gravity can resume on the next tick.
        if (velocity.y > 0f) velocity.y = 0f;
        onGround = false;

        hurtFlashTimer = 0.25f;
        setTintColor(new Color(1f, 0.25f, 0.25f, 1f));

        panicTimer = 5.5f;
        sprintBoostTimer = 1.4f;
        panicTurnTimer = 0.8f;
        yaw = MathUtils.atan2(-escapeDirection.x, -escapeDirection.z) * MathUtils.radiansToDegrees;
        playAnimation("run", 1.8f);
        return true;
    }

    public boolean shear() {
        if (!species.shearable || sheared) return false;
        sheared = true;

        for (String nodeName : WOOL_NODE_NAMES) {
            Node node = modelInstance.getNode(nodeName, true);
            if (node != null) node.parts.clear();
        }
        return true;
    }

    private void setTintColor(Color color) {
        for (Material material : modelInstance.materials) {
            material.set(ColorAttribute.createDiffuse(color));
        }
    }

    private boolean isWater(World world, int x, int y, int z) {
        return world.getBlock(x, y, z) == BlockType.WATER;
    }

    public void update(float dt, World world) {
        dt = Math.max(0f, Math.min(dt, 0.05f));
        if (turnCooldown > 0f) turnCooldown = Math.max(0f, turnCooldown - dt);
        if (hitCooldown > 0f) hitCooldown = Math.max(0f, hitCooldown - dt);

        if (hurtFlashTimer > 0f) {
            hurtFlashTimer -= dt;
            if (hurtFlashTimer <= 0f) setTintColor(Color.WHITE);
        }

        float moveSpeed;
        boolean panicking = panicTimer > 0f;
        if (panicking) {
            panicTimer = Math.max(0f, panicTimer - dt);
            if (sprintBoostTimer > 0f) {
                sprintBoostTimer = Math.max(0f, sprintBoostTimer - dt);
                moveSpeed = 10.5f;
                playAnimation("run", 1.8f);
            } else {
                moveSpeed = 8.0f;
                playAnimation("run", 1.45f);
            }

            panicTurnTimer -= dt;
            if (panicTurnTimer <= 0f) {
                yaw += MathUtils.random(-30f, 30f);
                panicTurnTimer = 1.0f;
            }
        } else {
            stateTimer -= dt;
            if (stateTimer <= 0f) {
                isWalking = !isWalking;
                if (isWalking) {
                    yaw += MathUtils.random(-90f, 90f);
                    stateTimer = MathUtils.random(2.5f, 4.5f);
                    playAnimation("walk", 1.0f);
                } else {
                    stateTimer = MathUtils.random(3.0f, 5.0f);
                    playAnimation("idle", 1.0f);
                }
            }
            moveSpeed = isWalking ? 1.8f : 0f;
        }

        float radians = yaw * MathUtils.degreesToRadians;
        float forwardX = -MathUtils.sin(radians);
        float forwardZ = -MathUtils.cos(radians);

        if (moveSpeed > 0f) {
            int checkX = (int) Math.floor(position.x + forwardX * 0.9f);
            int checkZ = (int) Math.floor(position.z + forwardZ * 0.9f);
            int footY = (int) Math.floor(position.y + 0.1f);
            boolean wallTooHigh = world.isSolid(checkX, footY, checkZ) &&
                world.isSolid(checkX, footY + 1, checkZ);
            boolean waterAhead = isWater(world, checkX, footY - 1, checkZ) ||
                isWater(world, checkX, footY, checkZ);

            if ((wallTooHigh || waterAhead) && turnCooldown <= 0f) {
                yaw += MathUtils.randomBoolean() ? 110f : -110f;
                turnCooldown = 0.5f;
                radians = yaw * MathUtils.degreesToRadians;
                forwardX = -MathUtils.sin(radians);
                forwardZ = -MathUtils.cos(radians);
            } else if (onGround && world.isSolid(checkX, footY, checkZ) &&
                !world.isSolid(checkX, footY + 1, checkZ)) {
                velocity.y = 4.6f;
                onGround = false;
            }
        }

        float desiredVx = forwardX * moveSpeed;
        float desiredVz = forwardZ * moveSpeed;
        float horizontalBlend = Math.min(1f, (panicking ? 7f : 4f) * dt);
        velocity.x += (desiredVx - velocity.x) * horizontalBlend;
        velocity.z += (desiredVz - velocity.z) * horizontalBlend;

        int blockX = (int) Math.floor(position.x);
        int blockZ = (int) Math.floor(position.z);
        boolean feetInWater = isWater(world, blockX, (int) Math.floor(position.y + 0.1f), blockZ);
        boolean bodyInWater = isWater(world, blockX, (int) Math.floor(position.y + 0.55f), blockZ);

        onGround = false;
        if (bodyInWater) {
            // Slow buoyancy in the water body; no repeated upward impulses.
            velocity.y += (0.45f - velocity.y) * Math.min(1f, 4f * dt);
            velocity.x *= 0.92f;
            velocity.z *= 0.92f;
        } else if (feetInWater) {
            // Settle at the surface with near-zero vertical speed.
            velocity.y += (0f - velocity.y) * Math.min(1f, 6f * dt);
            velocity.x *= 0.96f;
            velocity.z *= 0.96f;
        } else if (species == Species.CHICKEN && velocity.y < -3.2f) {
            velocity.y = -3.2f;
        } else {
            velocity.y = Math.max(-28f, velocity.y - 25f * dt);
        }

        boolean hitWall = false;
        moveAxis(world, 0f, velocity.y * dt, 0f);
        if (moveAxis(world, velocity.x * dt, 0f, 0f)) hitWall = true;
        if (moveAxis(world, 0f, 0f, velocity.z * dt)) hitWall = true;
        if (hitWall && turnCooldown <= 0f) {
            yaw += MathUtils.randomBoolean() ? 95f : -95f;
            turnCooldown = 0.55f;
        }

        if (position.y < -15f) {
            position.y = world.getSpawnY((int) position.x, (int) position.z);
            velocity.setZero();
        }

        float visualBlend = Math.min(1f, 18f * dt);
        visualPosition.lerp(position, visualBlend);
        float angleDifference = ((yaw - visualYaw + 540f) % 360f) - 180f;
        visualYaw += angleDifference * Math.min(1f, 12f * dt);
        modelInstance.transform.idt()
            .translate(visualPosition.x, visualPosition.y, visualPosition.z)
            .rotate(Vector3.Y, visualYaw);
        animController.update(dt);
    }

    private boolean moveAxis(World world, float dx, float dy, float dz) {
        if (dx == 0f && dy == 0f && dz == 0f) return false;

        float radius = species.radius;
        float height = species.height;
        float epsilon = 0.001f;
        boolean collided = false;
        position.add(dx, dy, dz);

        int minX = (int) Math.floor(position.x - radius + epsilon);
        int maxX = (int) Math.floor(position.x + radius - epsilon);
        int minY = (int) Math.floor(position.y + epsilon);
        int maxY = (int) Math.floor(position.y + height - epsilon);
        int minZ = (int) Math.floor(position.z - radius + epsilon);
        int maxZ = (int) Math.floor(position.z + radius - epsilon);

        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if (!world.isSolid(x, y, z)) continue;

                    if (dy < 0f) {
                        position.y = y + 1f;
                        velocity.y = 0f;
                        onGround = true;
                        collided = true;
                    } else if (dy > 0f) {
                        position.y = y - height;
                        velocity.y = 0f;
                        collided = true;
                    }

                    if (dx > 0f) {
                        position.x = x - radius - epsilon;
                        velocity.x = 0f;
                        collided = true;
                    } else if (dx < 0f) {
                        position.x = x + 1f + radius + epsilon;
                        velocity.x = 0f;
                        collided = true;
                    }

                    if (dz > 0f) {
                        position.z = z - radius - epsilon;
                        velocity.z = 0f;
                        collided = true;
                    } else if (dz < 0f) {
                        position.z = z + 1f + radius + epsilon;
                        velocity.z = 0f;
                        collided = true;
                    }
                }
            }
        }
        return collided;
    }

    @Override
    public void dispose() {
        sceneAsset.dispose();
    }
}
