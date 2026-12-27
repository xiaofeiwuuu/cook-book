package com.xiaofeiwu.cookbook;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TableCheckTest {

    private static final Set<String> MODS = Set.of("minecraft", "farmersdelight");
    private static final Set<String> ITEMS = Set.of("minecraft:bread", "farmersdelight:tomato");

    private static TableCheck.Report check(String... ids) {
        return TableCheck.check(List.of(ids), MODS::contains, ITEMS::contains);
    }

    @Test
    void whatTheGameHasIsNotReported() {
        TableCheck.Report r = check("minecraft:bread", "farmersdelight:tomato");
        assertTrue(r.stale().isEmpty());
        assertTrue(r.absentMods().isEmpty());
    }

    @Test
    void anItemItsModNoLongerHasIsStale() {
        TableCheck.Report r = check("farmersdelight:tomato", "farmersdelight:tomatoe", "minecraft:old_bread");
        assertEquals(List.of("farmersdelight:tomatoe", "minecraft:old_bread"), r.stale());
        assertTrue(r.absentMods().isEmpty());
    }

    @Test
    void aModThatIsNotInstalledIsCountedAndNotCalledStale() {
        TableCheck.Report r = check("crockpot:avaj", "crockpot:bone_soup", "starcatcher:eel");
        assertTrue(r.stale().isEmpty());
        assertEquals(Map.of("crockpot", 2, "starcatcher", 1), r.absentMods());
    }

    @Test
    void anIdWithoutANamespaceIsVanilla() {
        assertEquals(List.of("old_bread"), check("old_bread").stale());
    }
}
