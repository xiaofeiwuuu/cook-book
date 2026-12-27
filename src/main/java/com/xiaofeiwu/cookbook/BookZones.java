package com.xiaofeiwu.cookbook;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.List;

/**
 * The parts of the right page that answer to the mouse. The page is drawn afresh every frame, and what is drawn says
 * where it is as it goes: an icon that opens its item, text that copies itself, a row that does something, a spot that
 * explains itself. A click or a hover then only has to ask what lies under the mouse. Client only.
 */
final class BookZones {

    record Zone<T>(int x, int y, int w, int h, T what) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final List<Zone<Item>> icons = new ArrayList<>();
    private final List<Zone<String>> copies = new ArrayList<>();
    private final List<Zone<Runnable>> actions = new ArrayList<>();
    private final List<Zone<Component>> hints = new ArrayList<>();

    /** A new frame: nothing is anywhere yet. */
    void clear() {
        icons.clear();
        copies.clear();
        actions.clear();
        hints.clear();
    }

    void icon(int x, int y, int w, int h, Item item) {
        icons.add(new Zone<>(x, y, w, h, item));
    }

    void copy(Zone<String> zone) {
        copies.add(zone);
    }

    void action(int x, int y, int w, int h, Runnable run) {
        actions.add(new Zone<>(x, y, w, h, run));
    }

    void hint(int x, int y, int w, int h, Component text) {
        hints.add(new Zone<>(x, y, w, h, text));
    }

    /** What was scrolled out of the page, above {@code top} or below {@code bottom}, cannot be clicked. */
    void clip(int top, int bottom) {
        icons.removeIf(z -> z.y() + z.h() <= top || z.y() >= bottom);
        copies.removeIf(z -> z.y() + z.h() <= top || z.y() >= bottom);
        actions.removeIf(z -> z.y() + z.h() <= top || z.y() >= bottom);
    }

    private static <T> T at(List<Zone<T>> zones, double mx, double my) {
        for (Zone<T> z : zones) {
            if (z.contains(mx, my)) {
                return z.what();
            }
        }
        return null;
    }

    /** The item whose icon is under the mouse, or null. */
    Item iconAt(double mx, double my) {
        return at(icons, mx, my);
    }

    /** The text that a click here copies, or null. */
    String copyAt(double mx, double my) {
        return at(copies, mx, my);
    }

    /** What a click here does, or null. Of two that overlap, the one that was said first. */
    Runnable actionAt(double mx, double my) {
        return at(actions, mx, my);
    }

    /** What the spot under the mouse has to say for itself, or null; only between {@code top} and {@code bottom}. */
    Component hintAt(double mx, double my, int top, int bottom) {
        return my >= top && my < bottom ? at(hints, mx, my) : null;
    }
}
