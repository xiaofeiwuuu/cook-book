package com.xiaofeiwu.cookbook;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PinyinTest {

    private static final Map<Character, String[]> TABLE = new HashMap<>();

    static {
        TABLE.put('面', new String[]{"mian"});
        TABLE.put('包', new String[]{"bao", "pao", "fu"});
        TABLE.put('糖', new String[]{"tang"});
        TABLE.put('醋', new String[]{"cu"});
        TABLE.put('绿', new String[]{"lv", "lu"});
        TABLE.put('茶', new String[]{"cha"});
        TABLE.put('行', new String[]{"xing", "hang"});
        TABLE.put('乐', new String[]{"le", "yue"});
        TABLE.put('银', new String[]{"yin"});
        TABLE.put('快', new String[]{"kuai"});
    }

    private static boolean finds(String name, String query) {
        return Pinyin.matches(Pinyin.keys(name, TABLE), query);
    }

    @Test
    void fullSpellingFindsTheName() {
        assertTrue(finds("面包", "mianbao"));
        assertTrue(finds("面包", "mian"));
        assertTrue(finds("面包", "ianba"));
    }

    @Test
    void firstLettersFindTheName() {
        assertTrue(finds("面包", "mb"));
        assertTrue(finds("糖醋", "tc"));
        assertTrue(finds("绿茶", "lc"));
    }

    @Test
    void aWrongSpellingFindsNothing() {
        assertFalse(finds("面包", "mianbei"));
        assertFalse(finds("面包", "xyz"));
        assertFalse(finds("面包", "bm"));        // the letters must be in order
    }

    @Test
    void capitalsAndSpacesInTheQueryAreIgnored() {
        assertTrue(finds("面包", "Mian Bao"));
        assertTrue(finds("面包", "MB"));
    }

    @Test
    void uAndVAreTheSameLetterSoLuAndLvBothFindGreen() {
        assertTrue(finds("绿茶", "lvcha"));
        assertTrue(finds("绿茶", "lucha"));
    }

    @Test
    void aCharacterWithSeveralReadingsCanBeSpelledEitherWay() {
        assertTrue(finds("银行", "yinxing"));
        assertTrue(finds("银行", "yinhang"));
        assertTrue(finds("面包", "mianpao"));     // 包 is also read pao
        assertTrue(finds("快乐", "kuaile"));
        assertTrue(finds("快乐", "kuaiyue"));
        assertTrue(finds("快乐", "ky"));          // the first letters follow the other reading too
    }

    @Test
    void manyReadingsDoNotMakeTheSearchSlowOrEndless() {
        // a long name of characters with two readings each: the number of spellings stays small, and the first reading still works
        String name = "行乐行乐行乐行乐行乐行乐行乐行乐";
        assertTrue(finds(name, "xingle"));
    }

    @Test
    void latinLettersStayAsTheyAreAndOnlyTheFirstOfAWordIsAnInitial() {
        assertTrue(finds("Java茶", "javacha"));
        assertTrue(finds("Java茶", "jc"));
        assertFalse(finds("Java茶", "jjc"));
    }

    @Test
    void anEmptyQueryMatchesNothingHere() {
        assertFalse(finds("面包", ""));
        assertFalse(finds("面包", "   "));
    }

    @Test
    void symbolsAndCharactersWithoutAReadingAreSkipped() {
        assertTrue(finds("面·包", "mianbao"));
        assertTrue(finds("面?包", "mb"));
    }
}
