package com.gtnewhorizons.horizonqa.client;

import org.lwjgl.opengl.Display;

/** Keep remapped LWJGL 2 display calls outside the @Lwjgl3Aware SDL event code */
final class SdlMainInput implements LwjglInput.Backend {

    @Override
    public void isolate() {
        SdlInput.begin();
    }

    @Override
    public void restore() {
        SdlInput.end();
    }

    @Override
    public void move(int x, int y, int heldButton, boolean drag) {
        float scale = Display.getPixelScaleFactor();
        SdlInput.move(
            SdlInput.mainWindowId(),
            LwjglInput.logicalPixel(x, scale),
            LwjglInput.logicalPixel(Display.getHeight() - y, scale),
            drag);
    }

    @Override
    public void applyPointer(int heldButton) {
        SdlInput.applyMainState();
    }

    @Override
    public void button(int button, boolean down) {
        SdlInput.button(SdlInput.mainWindowId(), button, down);
    }

    @Override
    public void scroll(int wheelDelta) {
        SdlInput.scroll(SdlInput.mainWindowId(), wheelDelta);
    }

    @Override
    public void key(int key, char character, boolean down) {
        SdlInput.key(SdlInput.mainWindowId(), key, character, down);
    }

    @Override
    public void withInputIsolation(Runnable action) {
        SdlInput.withMainKeyboard(action);
    }

    @Override
    public void release() {
        SdlInput.release();
    }
}
