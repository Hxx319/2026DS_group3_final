package com.example.boogle.bo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** A 的驗收測試：Keyword。完成 parse() 與 countIn() 後，刪掉 @Disabled 那一行。 */

class KeywordTest {

    @Test
    void parseReadsWeightAfterColon() {
        Keyword k = Keyword.parse("送養:3");
        assertEquals("送養", k.getName());
        assertEquals(3.0, k.getWeight(), 1e-9);
    }

    @Test
    void parseAcceptsFullWidthColonAndNegativeWeight() {
        Keyword k = Keyword.parse("販售：-1");
        assertEquals("販售", k.getName());
        assertEquals(-1.0, k.getWeight(), 1e-9);
    }

    @Test
    void parseKeepsQuotedPhraseAsOneKeyword() {
        Keyword k = Keyword.parse("\"流浪 動物\":1.5");
        assertEquals("流浪 動物", k.getName());
        assertEquals(1.5, k.getWeight(), 1e-9);
    }

    @Test
    void parseUsesDefaultWeightWhenMissing() {
        assertEquals(2.0, Keyword.parse("送養").getWeight(), 1e-9);
        assertEquals(1.0, Keyword.parse("柴犬").getWeight(), 1e-9);
    }

    @Test
    void countInCountsNonOverlappingOccurrences() {
        Keyword k = new Keyword("送養", 2.0);
        k.countIn("送養送養狗，歡迎送養");
        assertEquals(3, k.getCount());
        assertEquals(6.0, k.getScore(), 1e-9);
    }

    @Test
    void scoreCountsAtMostTenTimesPerPage() {
        Keyword k = new Keyword("領養", 1.0);
        k.countIn("領養".repeat(50));
        assertEquals(50, k.getCount());                  // 次數照實記錄
        assertEquals(Keyword.MAX_COUNTED * 1.0, k.getScore(), 1e-9);
    }

    @Test
    void breedKeywordCountsEveryAliasButOnlyWholeEnglishWords() {
        Keyword k = Keyword.breed(Breed.find("柴犬"), Keyword.BREED_WEIGHT);
        k.countIn("柴犬小黑、柴柴阿福，還有 Shiba；shibainu 不算");
        assertEquals(3, k.getCount());
        assertTrue(k.isBreed());
        assertTrue(k.copy().isBreed());                       // 複製給每一頁時別名要保留
        Keyword plain = new Keyword("柴犬", 1);
        plain.countIn("柴犬 柴柴");
        assertEquals(1, plain.getCount());                    // 一般關鍵字不看別名
    }

    @Test
    void countInIgnoresEnglishCase() {
        Keyword k = new Keyword("Dog", 1.0);
        k.countIn("dog DOG Dog");
        assertEquals(3, k.getCount());
    }

    @Test
    void countInResetsBetweenCalls() {
        Keyword k = new Keyword("狗", 1.0);
        k.countIn("狗狗狗");
        k.countIn("狗");
        assertEquals(1, k.getCount());
    }
    @Test
    void countInConsecutiveKeywords() {
        Keyword k = new Keyword("送養", 2.0);
        k.countIn("送養送養狗");
        assertEquals(2, k.getCount());
    }
    @Test
void parseKeepsFullNameWhenSuffixIsNotNumeric() {
    Keyword kw = Keyword.parse("流浪:動物");
    assertEquals("流浪:動物", kw.getName());
    assertEquals(1.0, kw.getWeight(), 1e-9);
}

    @Test
    void lettersAndDigitsMatchWithOrWithoutSpace() {
        Keyword k = new Keyword("iphone18", 1);
        k.countIn("新款 iPhone 18 和 iPhone18 Pro，還有 IPHONE  18");
        assertEquals(3, k.getCount());
        Keyword plain = new Keyword("iphone", 1);
        plain.countIn("iPhone 18");
        assertEquals(1, plain.getCount());
    }
}
