package com.xiaofeiwu.cookbook;

import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

/**
 * The game's font, drawn without its shadow. A text field always asks for the shadow, and dark ink with a dark shadow
 * beside it on pale paper reads as a double image; the book's search field is given this font instead. Everything is
 * passed on to the real font, so it measures and draws exactly as that one does.
 */
final class PlainFont extends Font {

    private final Font real;

    PlainFont(Font real) {
        super(name -> {
            throw new IllegalStateException("the plain font draws through the real one");
        }, false);
        this.real = real;
    }

    @Override
    public int drawInBatch(String text, float x, float y, int color, boolean shadow, Matrix4f pose, MultiBufferSource buffers, DisplayMode mode, int background, int light) {
        return real.drawInBatch(text, x, y, color, false, pose, buffers, mode, background, light);
    }

    @Override
    public int drawInBatch(String text, float x, float y, int color, boolean shadow, Matrix4f pose, MultiBufferSource buffers, DisplayMode mode, int background, int light,
                           boolean bidirectional) {
        return real.drawInBatch(text, x, y, color, false, pose, buffers, mode, background, light, bidirectional);
    }

    @Override
    public int drawInBatch(net.minecraft.network.chat.Component text, float x, float y, int color, boolean shadow, Matrix4f pose, MultiBufferSource buffers, DisplayMode mode,
                           int background, int light) {
        return real.drawInBatch(text, x, y, color, false, pose, buffers, mode, background, light);
    }

    @Override
    public int drawInBatch(FormattedCharSequence text, float x, float y, int color, boolean shadow, Matrix4f pose, MultiBufferSource buffers, DisplayMode mode, int background,
                           int light) {
        return real.drawInBatch(text, x, y, color, false, pose, buffers, mode, background, light);
    }

    @Override
    public int width(String text) {
        return real.width(text);
    }

    @Override
    public int width(FormattedText text) {
        return real.width(text);
    }

    @Override
    public int width(FormattedCharSequence text) {
        return real.width(text);
    }

    @Override
    public String plainSubstrByWidth(String text, int width) {
        return real.plainSubstrByWidth(text, width);
    }

    @Override
    public String plainSubstrByWidth(String text, int width, boolean fromTail) {
        return real.plainSubstrByWidth(text, width, fromTail);
    }

    @Override
    public boolean isBidirectional() {
        return real.isBidirectional();
    }
}
