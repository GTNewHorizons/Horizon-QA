package com.gtnewhorizons.horizonqa.client;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.ARBBufferObject;
import org.lwjgl.opengl.ARBFramebufferObject;
import org.lwjgl.opengl.ContextCapabilities;
import org.lwjgl.opengl.EXTFramebufferObject;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

/** Reads a completed display frame on the render thread and encodes its artifact off-thread */
public final class FrameCapture {

    private static final int[] PACK_PARAMETERS = { GL11.GL_PACK_ALIGNMENT, GL11.GL_PACK_ROW_LENGTH,
        GL11.GL_PACK_SKIP_ROWS, GL11.GL_PACK_SKIP_PIXELS, GL11.GL_PACK_SWAP_BYTES };

    private final File directory;
    private final Consumer<File> onWritten;
    private final List<CompletableFuture<File>> writes = new ArrayList<>();

    public FrameCapture(File directory, Consumer<File> onWritten) {
        this.directory = directory;
        this.onWritten = onWritten;
    }

    public static void validateCheckpoint(String checkpoint) {
        if (checkpoint == null || !checkpoint.matches("[a-zA-Z0-9][a-zA-Z0-9._-]*")) {
            throw new IllegalArgumentException("Checkpoint must be a simple artifact name");
        }
    }

    public CompletableFuture<File> capture(String checkpoint) {
        Minecraft mc = Minecraft.getMinecraft();
        return capture(checkpoint, mc.displayWidth, mc.displayHeight);
    }

    /** Reads the completed back buffer of the current window using its actual pixel dimensions */
    public CompletableFuture<File> capture(String checkpoint, int width, int height) {
        validateCheckpoint(checkpoint);
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Framebuffer dimensions must be positive");
        IntBuffer pixels = BufferUtils.createIntBuffer(Math.multiplyExact(width, height));
        readBackBuffer(width, height, pixels);
        CompletableFuture<File> write = CompletableFuture.supplyAsync(() -> {
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            int[] row = new int[width];
            for (int y = 0; y < height; y++) {
                pixels.get(row);
                image.setRGB(0, height - y - 1, width, 1, row, 0, width);
            }
            File file = new File(directory, checkpoint + ".png");
            try {
                Files.createDirectories(directory.toPath());
                if (!ImageIO.write(image, "png", file)) throw new IllegalStateException("PNG encoder unavailable");
            } catch (IOException e) {
                throw new IllegalStateException("Cannot write screenshot " + file, e);
            }
            return file;
        });
        return trackWrite(write);
    }

    CompletableFuture<File> trackWrite(CompletableFuture<File> write) {
        CompletableFuture<File> recorded = write.thenApply(file -> {
            onWritten.accept(file);
            return file;
        });
        writes.removeIf(CompletableFuture::isDone);
        writes.add(recorded);
        // Only expose a dependent stage: cancelling it must not mark the encoder as finished
        return recorded.thenApply(file -> file);
    }

    CompletableFuture<Void> pendingWrites() {
        // Completed captures already delivered their result to the owning step
        writes.removeIf(CompletableFuture::isDone);
        return CompletableFuture.allOf(writes.toArray(new CompletableFuture<?>[0]));
    }

    private static void readBackBuffer(int width, int height, IntBuffer pixels) {
        ContextCapabilities caps = GLContext.getCapabilities();
        boolean separateRead = caps.OpenGL30 || caps.GL_ARB_framebuffer_object || caps.GL_EXT_framebuffer_blit;
        int target = separateRead ? GL30.GL_READ_FRAMEBUFFER : GL30.GL_FRAMEBUFFER;
        int previous = separateRead || caps.GL_EXT_framebuffer_object
            ? GL11.glGetInteger(separateRead ? GL30.GL_READ_FRAMEBUFFER_BINDING : GL30.GL_FRAMEBUFFER_BINDING)
            : 0;
        if (previous != 0) bindFramebuffer(caps, target, 0);
        try {
            int readBuffer = GL11.glGetInteger(GL11.GL_READ_BUFFER);
            int packBuffer = caps.OpenGL21 || caps.GL_ARB_pixel_buffer_object
                ? GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING)
                : 0;
            int[] previousPack = new int[PACK_PARAMETERS.length];
            for (int i = 0; i < previousPack.length; i++) previousPack[i] = GL11.glGetInteger(PACK_PARAMETERS[i]);
            try {
                if (packBuffer != 0) bindPackBuffer(caps, 0);
                GL11.glReadBuffer(GL11.GL_BACK);
                for (int parameter : PACK_PARAMETERS) {
                    GL11.glPixelStorei(parameter, parameter == GL11.GL_PACK_ALIGNMENT ? 4 : 0);
                }
                GL11.glReadPixels(0, 0, width, height, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
            } finally {
                for (int i = 0; i < previousPack.length; i++) GL11.glPixelStorei(PACK_PARAMETERS[i], previousPack[i]);
                if (packBuffer != 0) bindPackBuffer(caps, packBuffer);
                GL11.glReadBuffer(readBuffer);
            }
        } finally {
            if (previous != 0) bindFramebuffer(caps, target, previous);
        }
    }

    private static void bindFramebuffer(ContextCapabilities caps, int target, int id) {
        if (caps.OpenGL30) GL30.glBindFramebuffer(target, id);
        else if (caps.GL_ARB_framebuffer_object) ARBFramebufferObject.glBindFramebuffer(target, id);
        else EXTFramebufferObject.glBindFramebufferEXT(target, id);
    }

    private static void bindPackBuffer(ContextCapabilities caps, int id) {
        if (caps.OpenGL15) GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, id);
        else ARBBufferObject.glBindBufferARB(GL21.GL_PIXEL_PACK_BUFFER, id);
    }
}
