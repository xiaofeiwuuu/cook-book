package com.xiaofeiwu.cookbook;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the book writes down about one world, because the game's statistics do not: the foods that were seen in the
 * player's hands (the statistics miss what came out of a chest or from a villager), when each food was first eaten, and
 * the dishes the player wants to make next. Keys are item ids. No game classes here.
 */
final class Journal {

    /** Marks a food that had already been eaten when the book first looked: nobody knows when. */
    static final long BEFORE = 0L;

    private final Set<String> seen = new LinkedHashSet<>();
    private final Map<String, Long> eaten = new LinkedHashMap<>();
    private final List<String> wishes = new ArrayList<>();
    private String tracked;
    private boolean dirty;

    /** @return true if this is news */
    boolean see(String id) {
        boolean added = seen.add(id);
        dirty |= added;
        return added;
    }

    boolean seen(String id) {
        return seen.contains(id);
    }

    /** Notes that a food was eaten, at {@code when} (milliseconds), unless that is already written down. @return true if it was news */
    boolean ate(String id, long when) {
        if (eaten.containsKey(id)) {
            return false;
        }
        eaten.put(id, when);
        dirty = true;
        return true;
    }

    boolean ate(String id) {
        return eaten.containsKey(id);
    }

    /** When it was first eaten, {@link #BEFORE} if that was before the book kept track, null if never. */
    Long firstEaten(String id) {
        return eaten.get(id);
    }

    /** The foods whose first bite the book witnessed, the latest first, no more than {@code max}. */
    List<String> latest(int max) {
        List<String> ids = new ArrayList<>();
        for (Map.Entry<String, Long> e : eaten.entrySet()) {
            if (e.getValue() != BEFORE) {
                ids.add(e.getKey());
            }
        }
        ids.sort((a, b) -> Long.compare(eaten.get(b), eaten.get(a)));
        return ids.size() > max ? new ArrayList<>(ids.subList(0, max)) : ids;
    }

    List<String> wishes() {
        return java.util.Collections.unmodifiableList(wishes);
    }

    boolean wished(String id) {
        return wishes.contains(id);
    }

    /** Puts a dish on the list of wishes, or takes it off. @return true if it is on the list now */
    boolean toggleWish(String id) {
        dirty = true;
        if (wishes.remove(id)) {
            return false;
        }
        wishes.add(id);
        return true;
    }

    boolean dropWish(String id) {
        boolean removed = wishes.remove(id);
        dirty |= removed;
        return removed;
    }

    /** The collection the player is working on (see {@code FoodSets.FoodSet.id}), null if none. */
    String tracked() {
        return tracked;
    }

    /** Follows this collection instead of whichever was followed, or none with null. */
    void track(String id) {
        if (!java.util.Objects.equals(tracked, id)) {
            tracked = id;
            dirty = true;
        }
    }

    /** True if something changed since it was last written; asking clears it. */
    boolean takeDirty() {
        boolean was = dirty;
        dirty = false;
        return was;
    }

    JsonObject toJson() {
        JsonObject o = new JsonObject();
        JsonArray s = new JsonArray();
        seen.stream().sorted().forEach(s::add);
        o.add("seen", s);
        JsonObject e = new JsonObject();
        eaten.forEach(e::addProperty);
        o.add("eaten", e);
        JsonArray w = new JsonArray();
        wishes.forEach(w::add);
        o.add("wishes", w);
        if (tracked != null) {
            o.addProperty("tracked", tracked);
        }
        return o;
    }

    /** Reads what {@link #toJson} wrote; anything that is missing or of the wrong kind is simply not there. */
    static Journal fromJson(JsonObject o) {
        Journal j = new Journal();
        if (o == null) {
            return j;
        }
        if (o.has("seen") && o.get("seen").isJsonArray()) {
            for (JsonElement e : o.getAsJsonArray("seen")) {
                j.seen.add(e.getAsString());
            }
        }
        if (o.has("eaten") && o.get("eaten").isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("eaten").entrySet()) {
                try {
                    j.eaten.put(e.getKey(), e.getValue().getAsLong());
                } catch (RuntimeException ignored) {
                    // not a time: as if it had not been written
                }
            }
        }
        if (o.has("wishes") && o.get("wishes").isJsonArray()) {
            for (JsonElement e : o.getAsJsonArray("wishes")) {
                if (!j.wishes.contains(e.getAsString())) {
                    j.wishes.add(e.getAsString());
                }
            }
        }
        if (o.has("tracked") && o.get("tracked").isJsonPrimitive()) {
            j.tracked = o.get("tracked").getAsString();
        }
        return j;
    }
}
