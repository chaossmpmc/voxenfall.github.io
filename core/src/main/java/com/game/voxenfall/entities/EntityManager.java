package com.game.voxenfall.entities;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute;
import com.badlogic.gdx.graphics.g3d.environment.DirectionalLight;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.game.voxenfall.player.Player;
import com.game.voxenfall.world.World;

public class EntityManager implements Disposable {
    private static final int INITIAL_ANIMAL_COUNT = 10;

    private final Array<AnimalEntity> animals = new Array<>();
    private final Array<AnimalEntity.Species> renderableSpecies = new Array<>();
    private final ModelBatch modelBatch;
    private final Environment environment;

    public EntityManager() {
        modelBatch = new ModelBatch();
        environment = new Environment();
        environment.set(new ColorAttribute(ColorAttribute.AmbientLight, 0.72f, 0.72f, 0.72f, 1f));
        environment.add(new DirectionalLight().set(0.65f, 0.65f, 0.65f, -0.5f, -1.0f, -0.4f));
    }

    public void spawnInitialAnimals(World world, Vector3 playerPos) {
        if (animals.size > 0) return;

        // Load/check every supplied animal glTF once. A broken or unsupported model must
        // not prevent the world from starting, especially on the GWT backend.
        for (AnimalEntity.Species species : AnimalEntity.Species.values()) {
            float sx = playerPos.x + MathUtils.random(-22f, 22f);
            float sz = playerPos.z + MathUtils.random(-22f, 22f);
            float sy = world.getSpawnY((int) Math.floor(sx), (int) Math.floor(sz));
            AnimalEntity animal = createAnimalSafely(species, sx, sy, sz);
            if (animal != null && animal.hasRenderableGeometry()) {
                renderableSpecies.add(species);
                animals.add(animal);
                Gdx.app.log("VOXENFALL", "Loaded animal model: " + species.fileName);
            } else {
                if (animal != null) animal.dispose();
                Gdx.app.error("VOXENFALL", species.fileName +
                    " has no usable renderable geometry; skipping it.");
            }
        }

        if (renderableSpecies.size == 0) {
            Gdx.app.error("VOXENFALL", "No supplied animal glTF contains renderable geometry.");
            return;
        }

        int attempts = INITIAL_ANIMAL_COUNT * renderableSpecies.size;
        int speciesIndex = 0;
        while (animals.size < INITIAL_ANIMAL_COUNT && attempts-- > 0) {
            AnimalEntity.Species species = renderableSpecies.get(speciesIndex++ % renderableSpecies.size);
            float sx = playerPos.x + MathUtils.random(-22f, 22f);
            float sz = playerPos.z + MathUtils.random(-22f, 22f);
            float sy = world.getSpawnY((int) Math.floor(sx), (int) Math.floor(sz));
            AnimalEntity animal = createAnimalSafely(species, sx, sy, sz);
            if (animal != null && animal.hasRenderableGeometry()) animals.add(animal);
            else if (animal != null) animal.dispose();
        }
    }

    private AnimalEntity createAnimalSafely(AnimalEntity.Species species, float x, float y, float z) {
        try {
            return new AnimalEntity(species, x, y, z);
        } catch (RuntimeException | LinkageError error) {
            Gdx.app.error("VOXENFALL", "Skipping unusable animal asset: " + species.fileName, error);
            return null;
        }
    }

    public boolean tryHitAnimal(Vector3 origin, Vector3 direction, float reach) {
        AnimalEntity target = findLookedAtAnimal(origin, direction, reach);
        if (target == null) return false;
        // A hit during the 0.5 s cooldown is still an animal hit: consume the
        // attack rather than accidentally mining the block behind the animal.
        target.onHit(direction);
        return true;
    }

    public boolean tryShearSheep(Vector3 origin, Vector3 direction, float reach) {
        AnimalEntity target = findLookedAtAnimal(origin, direction, reach);
        return target != null && target.shear();
    }

    private AnimalEntity findLookedAtAnimal(Vector3 origin, Vector3 direction, float reach) {
        AnimalEntity closest = null;
        float bestDistance = reach;
        Vector3 toAnimal = new Vector3();

        for (AnimalEntity animal : animals) {
            toAnimal.set(animal.position.x, animal.position.y + animal.species.height * 0.65f,
                animal.position.z).sub(origin);
            float distance = toAnimal.len();
            if (distance <= bestDistance && distance > 0.0001f) {
                toAnimal.scl(1f / distance);
                if (toAnimal.dot(direction) > 0.86f) {
                    bestDistance = distance;
                    closest = animal;
                }
            }
        }
        return closest;
    }

    public void update(float dt, World world) {
        for (AnimalEntity animal : animals) animal.update(dt, world);
    }

    public void render(Player player) {
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
        Gdx.gl.glDisable(GL20.GL_BLEND);

        modelBatch.begin(player.camera);
        for (AnimalEntity animal : animals) {
            if (animal.hasRenderableGeometry()) modelBatch.render(animal.modelInstance, environment);
        }
        modelBatch.end();

        Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
        Gdx.gl.glDepthMask(true);
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
        Gdx.gl.glDisable(GL20.GL_BLEND);
        Gdx.gl.glEnable(GL20.GL_CULL_FACE);
        Gdx.gl.glCullFace(GL20.GL_BACK);
    }

    @Override
    public void dispose() {
        for (AnimalEntity animal : animals) animal.dispose();
        animals.clear();
        renderableSpecies.clear();
        modelBatch.dispose();
    }
}
