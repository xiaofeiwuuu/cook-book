package com.xiaofeiwu.cookbook;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JournalTest {

    @Test
    void theFirstBiteIsTheOneThatIsKept() {
        Journal j = new Journal();
        assertTrue(j.ate("a:bread", 100));
        assertFalse(j.ate("a:bread", 200));
        assertEquals(100L, j.firstEaten("a:bread"));
        assertNull(j.firstEaten("a:cake"));
    }

    @Test
    void theLatestLeaveOutWhatWasEatenBeforeTheBookLooked() {
        Journal j = new Journal();
        j.ate("a:old", Journal.BEFORE);
        j.ate("a:one", 10);
        j.ate("a:three", 30);
        j.ate("a:two", 20);
        assertEquals(List.of("a:three", "a:two"), j.latest(2));
        assertEquals(3, j.latest(10).size());
    }

    @Test
    void aWishIsPutOnAndTakenOff() {
        Journal j = new Journal();
        assertTrue(j.toggleWish("a:stew"));
        assertTrue(j.wished("a:stew"));
        assertFalse(j.toggleWish("a:stew"));
        assertFalse(j.dropWish("a:stew"));
    }

    @Test
    void itSaysOnceThatItChanged() {
        Journal j = new Journal();
        assertFalse(j.takeDirty());
        j.see("a:bread");
        assertTrue(j.takeDirty());
        assertFalse(j.takeDirty());
        j.see("a:bread");
        assertFalse(j.takeDirty());
    }

    @Test
    void itComesBackFromItsFileAsItWas() {
        Journal j = new Journal();
        j.see("a:bread");
        j.ate("a:bread", 42);
        j.toggleWish("a:stew");
        Journal back = Journal.fromJson(j.toJson());
        assertTrue(back.seen("a:bread"));
        assertEquals(42L, back.firstEaten("a:bread"));
        assertEquals(List.of("a:stew"), back.wishes());
        assertFalse(back.takeDirty());
        assertFalse(Journal.fromJson(null).seen("a:bread"));
    }

    @Test
    void theFollowedCollectionIsKeptAndCanBeDropped() {
        Journal j = new Journal();
        assertNull(j.tracked());
        j.takeDirty();
        j.track("set/mod/Farmer's Delight");
        assertTrue(j.takeDirty());
        j.track("set/mod/Farmer's Delight");
        assertFalse(j.takeDirty(), "following the same one again changes nothing");
        Journal back = Journal.fromJson(j.toJson());
        assertEquals("set/mod/Farmer's Delight", back.tracked());
        back.track(null);
        assertNull(Journal.fromJson(back.toJson()).tracked());
    }
}
