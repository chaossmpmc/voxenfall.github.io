package com.game.voxenfall.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import com.game.voxenfall.player.Player;

public class TouchControlsRenderer implements Disposable {
    public enum Control {
        FORWARD, BACKWARD, LEFT, RIGHT, JUMP, BREAK, PLACE, SHEAR, LOOK
    }

    private final ShapeRenderer shapes = new ShapeRenderer();
    private final SpriteBatch batch = new SpriteBatch();
    private final BitmapFont font = new BitmapFont();
    private final GlyphLayout layout = new GlyphLayout();
    private final ScreenViewport viewport = new ScreenViewport();

    public TouchControlsRenderer() {
        viewport.update(Gdx.graphics.getWidth(), Gdx.graphics.getHeight(), true);
    }

    public static Control getControlAt(int x, int y) {
        float size = buttonSize();
        float gap = 6f;
        float bottom = controlBottom();
        float left = 18f;
        float right = Gdx.graphics.getWidth() - 18f - (size * 2f + gap);

        if (inside(x, y, left + size + gap, bottom + size + gap, size, size)) return Control.FORWARD;
        if (inside(x, y, left + size + gap, bottom, size, size)) return Control.BACKWARD;
        if (inside(x, y, left, bottom + size, size, size)) return Control.LEFT;
        if (inside(x, y, left + (size + gap) * 2f, bottom + size, size, size)) return Control.RIGHT;
        if (inside(x, y, right, bottom + size + gap, size, size)) return Control.JUMP;
        if (inside(x, y, right + size + gap, bottom + size + gap, size, size)) return Control.BREAK;
        if (inside(x, y, right, bottom, size, size)) return Control.PLACE;
        if (inside(x, y, right + size + gap, bottom, size, size)) return Control.SHEAR;
        return null;
    }

    public static int getHotbarSlot(int x, int y) {
        float scale = Math.max(2f, Math.round(Gdx.graphics.getHeight() / 320f));
        float barWidth = 182f * scale;
        float barX = (Gdx.graphics.getWidth() - barWidth) / 2f;
        float barY = 8f * scale;
        if (y < barY - scale || y > barY + 25f * scale || x < barX || x >= barX + barWidth) return -1;
        return Math.min(Player.HOTBAR_SIZE - 1, (int) ((x - barX) / (20f * scale)));
    }

    private static float buttonSize() {
        return Math.max(46f, Math.min(60f, Gdx.graphics.getHeight() * 0.075f));
    }

    private static float controlBottom() {
        float scale = Math.max(2f, Math.round(Gdx.graphics.getHeight() / 320f));
        return 34f * scale;
    }

    private static boolean inside(float x, float y, float left, float bottom, float width, float height) {
        return x >= left && x <= left + width && y >= bottom && y <= bottom + height;
    }

    public void resize(int width, int height) {
        viewport.update(width, height, true);
    }

    public void render(Player player) {
        float size = buttonSize();
        float gap = 6f;
        float bottom = controlBottom();
        float left = 18f;
        float right = Gdx.graphics.getWidth() - 18f - (size * 2f + gap);

        viewport.apply();
        shapes.setProjectionMatrix(viewport.getCamera().combined);
        batch.setProjectionMatrix(viewport.getCamera().combined);
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST);
        Gdx.gl.glDisable(GL20.GL_CULL_FACE);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        drawButton(left + size + gap, bottom + size + gap, size,
            player.isTouchControlPressed(Control.FORWARD));
        drawButton(left + size + gap, bottom, size,
            player.isTouchControlPressed(Control.BACKWARD));
        drawButton(left, bottom + size, size, player.isTouchControlPressed(Control.LEFT));
        drawButton(left + (size + gap) * 2f, bottom + size, size,
            player.isTouchControlPressed(Control.RIGHT));
        drawButton(right, bottom + size + gap, size, player.isTouchControlPressed(Control.JUMP));
        drawButton(right + size + gap, bottom + size + gap, size,
            player.isTouchControlPressed(Control.BREAK));
        drawButton(right, bottom, size, player.isTouchControlPressed(Control.PLACE));
        drawButton(right + size + gap, bottom, size, player.isTouchControlPressed(Control.SHEAR));
        drawArrow(left + size + gap, bottom + size + gap, size, 0);
        drawArrow(left + size + gap, bottom, size, 1);
        drawArrow(left, bottom + size, size, 2);
        drawArrow(left + (size + gap) * 2f, bottom + size, size, 3);

        shapes.end();
        batch.begin();
        font.setColor(Color.WHITE);
        font.getData().setScale(Math.max(0.52f, size / 78f));
        drawLabel(right, bottom + size + gap, size, "SALTA");
        drawLabel(right + size + gap, bottom + size + gap, size, "ROMPI");
        drawLabel(right, bottom, size, "PIAZZA");
        drawLabel(right + size + gap, bottom, size, "TOSA");
        font.getData().setScale(1f);
        batch.end();
        Gdx.gl.glDisable(GL20.GL_BLEND);
    }

    private void drawButton(float x, float y, float size, boolean pressed) {
        shapes.setColor(pressed ? 0.22f : 0f, pressed ? 0.48f : 0f, pressed ? 0.22f : 0f, 0.72f);
        shapes.rect(x, y, size, size);
        shapes.setColor(0.82f, 0.82f, 0.82f, 0.88f);
        shapes.rect(x + 2f, y + 2f, size - 4f, 2f);
        shapes.rect(x + 2f, y + size - 4f, size - 4f, 2f);
        shapes.rect(x + 2f, y + 4f, 2f, size - 8f);
        shapes.rect(x + size - 4f, y + 4f, 2f, size - 8f);
    }

    private void drawArrow(float x, float y, float size, int direction) {
        float centerX = x + size / 2f;
        float centerY = y + size / 2f;
        float radius = size * 0.25f;
        shapes.setColor(0.95f, 0.95f, 0.95f, 1f);
        if (direction == 0) shapes.triangle(centerX, centerY + radius, centerX - radius, centerY - radius,
            centerX + radius, centerY - radius);
        else if (direction == 1) shapes.triangle(centerX, centerY - radius, centerX - radius, centerY + radius,
            centerX + radius, centerY + radius);
        else if (direction == 2) shapes.triangle(centerX - radius, centerY, centerX + radius, centerY + radius,
            centerX + radius, centerY - radius);
        else shapes.triangle(centerX + radius, centerY, centerX - radius, centerY + radius,
            centerX - radius, centerY - radius);
    }

    private void drawLabel(float x, float y, float size, String text) {
        layout.setText(font, text);
        font.draw(batch, text, x + (size - layout.width) / 2f,
            y + (size + layout.height) / 2f);
    }

    @Override
    public void dispose() {
        shapes.dispose();
        batch.dispose();
        font.dispose();
    }
}
