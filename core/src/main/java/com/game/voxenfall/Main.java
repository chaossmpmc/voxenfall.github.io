package com.game.voxenfall;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.game.voxenfall.entities.EntityManager;
import com.game.voxenfall.player.Player;
import com.game.voxenfall.ui.HandRenderer;
import com.game.voxenfall.ui.HudRenderer;
import com.game.voxenfall.ui.TouchControlsRenderer;
import com.game.voxenfall.ui.TextureAtlas;
import com.game.voxenfall.world.World;

public class Main extends ApplicationAdapter {
    private TextureAtlas atlas;
    private World world;
    private Player player;
    private EntityManager entities;
    private HandRenderer handRenderer;
    private HudRenderer hudRenderer;
    private TouchControlsRenderer touchControlsRenderer;
    private ShaderProgram shader;
    private ShapeRenderer worldOutlineRenderer;

    @Override
    public void create() {
        atlas = new TextureAtlas();
        world = new World(atlas, 2026L);

        int startX = 8;
        int startZ = 8;
        int startY = world.getSpawnY(startX, startZ);

        player = new Player(startX, startY, startZ, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        world.updateAroundPlayer(player.position);

        entities = new EntityManager();
        entities.spawnInitialAnimals(world, player.position);

        handRenderer = new HandRenderer(atlas);
        hudRenderer = new HudRenderer(atlas);
        touchControlsRenderer = new TouchControlsRenderer();
        shader = createTexturedShader();
        worldOutlineRenderer = new ShapeRenderer();

        if (Gdx.app.getType() == Application.ApplicationType.Desktop) {
            Gdx.input.setCursorCatched(true);
        }
    }

    @Override
    public void render() {
        float dt = Math.min(Gdx.graphics.getDeltaTime(), 0.05f);

        handleSystemInput();

        player.update(dt, world, entities, handRenderer);

        world.updateAroundPlayer(player.position);
        entities.update(dt, world);

        int width = Gdx.graphics.getBackBufferWidth();
        int height = Gdx.graphics.getBackBufferHeight();

        Gdx.gl.glViewport(0, 0, width, height);
        if (player.eyesUnderWater) {
            Gdx.gl.glClearColor(0.12f, 0.36f, 0.72f, 1f);
        } else {
            Gdx.gl.glClearColor(0.45f, 0.78f, 0.98f, 1f);
        }
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
        Gdx.gl.glEnable(GL20.GL_CULL_FACE);

        shader.bind();
        shader.setUniformMatrix("u_projTrans", player.camera.combined);
        world.render(shader);

        entities.render(player);
        drawTargetBlockOutline();

        handRenderer.render(
            player.hotbarBlocks[player.selectedSlot],
            player.hotbarCounts[player.selectedSlot],
            atlas
        );

        hudRenderer.render(player);
        if (Gdx.input.isPeripheralAvailable(Input.Peripheral.MultitouchScreen) ||
            !Gdx.input.isCursorCatched()) {
            touchControlsRenderer.render(player);
        }
    }

    private void handleSystemInput() {
        if (!Gdx.input.isCursorCatched() && Gdx.input.isButtonJustPressed(Input.Buttons.LEFT)) {
            Gdx.input.setCursorCatched(true);
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) {
            if (Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)) {
                Gdx.app.exit();
            } else {
                Gdx.input.setCursorCatched(!Gdx.input.isCursorCatched());
            }
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.R)) {
            player.respawn();
        }
    }

    private void drawTargetBlockOutline() {
        if (player.currentTarget == null) return;

        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
        worldOutlineRenderer.setProjectionMatrix(player.camera.combined);
        worldOutlineRenderer.begin(ShapeRenderer.ShapeType.Line);
        worldOutlineRenderer.setColor(Color.BLACK);

        float pad = 0.002f;
        float x0 = player.currentTarget.blockX - pad;
        float y0 = player.currentTarget.blockY - pad;
        float z0 = player.currentTarget.blockZ - pad;
        float x1 = player.currentTarget.blockX + 1f + pad;
        float y1 = player.currentTarget.blockY + 1f + pad;
        float z1 = player.currentTarget.blockZ + 1f + pad;

        // Bottom ring (4 edges).
        worldOutlineRenderer.line(x0, y0, z0, x1, y0, z0);
        worldOutlineRenderer.line(x1, y0, z0, x1, y0, z1);
        worldOutlineRenderer.line(x1, y0, z1, x0, y0, z1);
        worldOutlineRenderer.line(x0, y0, z1, x0, y0, z0);

        // Top ring (4 edges).
        worldOutlineRenderer.line(x0, y1, z0, x1, y1, z0);
        worldOutlineRenderer.line(x1, y1, z0, x1, y1, z1);
        worldOutlineRenderer.line(x1, y1, z1, x0, y1, z1);
        worldOutlineRenderer.line(x0, y1, z1, x0, y1, z0);

        // Four vertical edges: exactly 12 unique cube edges in total.
        worldOutlineRenderer.line(x0, y0, z0, x0, y1, z0);
        worldOutlineRenderer.line(x1, y0, z0, x1, y1, z0);
        worldOutlineRenderer.line(x1, y0, z1, x1, y1, z1);
        worldOutlineRenderer.line(x0, y0, z1, x0, y1, z1);

        worldOutlineRenderer.end();
    }

    private ShaderProgram createTexturedShader() {
        String vert =
            "attribute vec4 a_position;\n" +
                "attribute vec4 a_color;\n" +
                "attribute vec2 a_texCoord0;\n" +
                "uniform mat4 u_projTrans;\n" +
                "uniform vec2 u_uvOffset;\n" +
                "varying vec4 v_color;\n" +
                "varying vec2 v_texCoords;\n" +
                "void main() {\n" +
                "   v_color = a_color;\n" +
                "   v_texCoords = a_texCoord0 + u_uvOffset;\n" +
                "   gl_Position = u_projTrans * a_position;\n" +
                "}";
        String frag =
            "#ifdef GL_ES\n" +
                "precision mediump float;\n" +
                "#endif\n" +
                "varying vec4 v_color;\n" +
                "varying vec2 v_texCoords;\n" +
                "uniform sampler2D u_texture;\n" +
                "void main() {\n" +
                "   vec4 texColor = texture2D(u_texture, v_texCoords);\n" +
                "   if (texColor.a < 0.5) discard;\n" +
                "   gl_FragColor = v_color * texColor;\n" +
                "}";
        ShaderProgram.pedantic = false;
        return new ShaderProgram(vert, frag);
    }

    @Override
    public void resize(int width, int height) {
        player.resize(width, height);
        handRenderer.resize(width, height);
        hudRenderer.resize(width, height);
        touchControlsRenderer.resize(width, height);
    }

    @Override
    public void dispose() {
        world.dispose();
        entities.dispose();
        handRenderer.dispose();
        hudRenderer.dispose();
        touchControlsRenderer.dispose();
        atlas.dispose();
        shader.dispose();
        worldOutlineRenderer.dispose();
    }
}
