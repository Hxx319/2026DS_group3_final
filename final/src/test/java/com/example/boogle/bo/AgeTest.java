package com.example.boogle.bo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Year;
import java.util.List;

import org.junit.jupiter.api.Test;

class AgeTest {

    private static Animal withAge(String age) {
        return new Animal("x", "狗", null, age, null, null, "https://x/" + age, "s", "狗");
    }

    @Test
    void yearsFromDifferentWritings() {
        assertEquals(9.0, Age.yearsOf("9歲"));
        assertEquals(0.25, Age.yearsOf("3個月"));
        assertEquals(2.5, Age.yearsOf("2歲6個月"));
        assertEquals(8 / 52.0, Age.yearsOf("8週"));
        assertEquals((double) (Year.now().getValue() - 2020), Age.yearsOf("2020年出生"));
        assertNull(Age.yearsOf("幼年"));
        assertNull(Age.yearsOf(null));
    }

    @Test
    void groups() {
        assertEquals(Age.Group.YOUNG, Age.groupOf("3個月"));
        assertEquals(Age.Group.ADULT, Age.groupOf("3歲"));
        assertEquals(Age.Group.SENIOR, Age.groupOf("12歲"));
        assertEquals(Age.Group.YOUNG, Age.groupOf("幼年"));          // 開放資料
        assertEquals(Age.Group.ADULT, Age.groupOf("成年"));
        assertEquals(Age.Group.SENIOR, Age.groupOf("老犬"));
        assertNull(Age.groupOf("很可愛"));
    }

    @Test
    void wantedFromSearchWords() {
        assertNull(Age.wanted(List.of(new Keyword("領養", 1))));
        Age.Range young = Age.wanted(List.of(new Keyword("台北領養幼犬", 1)));
        assertTrue(Age.ok(withAge("3個月"), young));
        assertFalse(Age.ok(withAge("2歲"), young));
        Age.Range under3 = Age.wanted(List.of(new Keyword("3歲以下", 1)));
        assertTrue(Age.ok(withAge("3歲"), under3));
        assertTrue(Age.ok(withAge("幼年"), under3));                 // 幼年整組都在 0～3 歲
        assertFalse(Age.ok(withAge("成年"), under3));                // 成年是 1～7 歲，不一定在 3 歲以下
        Age.Range over8 = Age.wanted(List.of(new Keyword("8歲以上", 1)));
        assertTrue(Age.ok(withAge("12歲"), over8));
        assertFalse(Age.ok(withAge("成年"), over8));
        assertTrue(Age.ok(withAge("老貓"), Age.wanted(List.of(new Keyword("老年", 1)))));
    }

    @Test
    void unknownAgeIsHiddenOnlyWhenAnAgeIsWanted() {
        assertTrue(Age.ok(withAge(null), null));
        assertFalse(Age.ok(withAge(null), Age.wanted(List.of(new Keyword("成年", 1)))));
    }

    @Test
    void menuOptions() {
        assertEquals("幼年", Age.wordFor("young"));
        assertEquals("老年", Age.wordFor("senior"));
        assertNull(Age.wordFor(""));
        assertNull(Age.wordFor("whatever"));
    }

    @Test
    void ageWordsAreNotTopicWords() {
        assertFalse(AdoptionClassifier.topicOnly(List.of(new Keyword("幼年", 1))));
        assertFalse(AdoptionClassifier.topicOnly(List.of(new Keyword("3歲以下", 1), new Keyword("狗", 1))));
    }
}
