package com.example.boogle.bo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** 不同語言的搜尋字都要轉成同一組繁體中文關鍵字。 */
class LangTest {

    @Test
    void traditionalChineseStaysTheSame() {
        assertEquals("台北領養狗", Lang.toChinese("台北領養狗"));
        assertEquals("送養:3 \"流浪 動物\" 販售:-1", Lang.toChinese("送養:3 \"流浪 動物\" 販售:-1"));
        assertEquals("收養 貓", Lang.toChinese("收養 貓"));
        assertFalse(Lang.changes("領養  狗"));
    }

    @Test
    void english() {
        assertEquals("領養 狗", Lang.toChinese("adopt dog"));
        assertEquals("領養 貓", Lang.toChinese("Adopt a Kitten"));
        assertEquals("如何 領養 狗", Lang.toChinese("how to adopt a dog"));
        assertEquals("台北 貓 領養 指南", Lang.toChinese("Taipei cat adoption guide"));
        assertEquals("新北 流浪 狗", Lang.toChinese("new taipei rescue puppies"));
        assertEquals("黃金獵犬 領養", Lang.toChinese("golden retriever adoption"));
        assertEquals("柴犬", Lang.toChinese("Shiba"));
        assertTrue(Lang.changes("adopt dog"));
    }

    @Test
    void englishWeightsAreKept() {
        assertEquals("領養:3 狗 購買:-1", Lang.toChinese("adopt:3 dog buy:-1"));
    }

    @Test
    void englishWordsInsideOtherWordsAreNotTranslated() {
        assertEquals("category 領養", Lang.toChinese("category adopt"));
        assertEquals("catalog", Lang.toChinese("catalog"));
    }

    @Test
    void simplifiedChinese() {
        assertEquals("台北領養貓", Lang.toChinese("台北领养猫"));
        assertEquals("領養狗流程須知", Lang.toChinese("领养狗流程须知"));
        assertEquals("寵物店 價格", Lang.toChinese("宠物店 价格"));
    }

    @Test
    void japanese() {
        assertEquals("領養 貓", Lang.toChinese("里親 猫"));
        assertEquals("流浪狗 領養", Lang.toChinese("保護犬 譲渡"));
        assertEquals("幼貓", Lang.toChinese("子猫"));
    }

    @Test
    void korean() {
        assertEquals("狗 領養", Lang.toChinese("강아지 입양"));
        assertEquals("流浪貓", Lang.toChinese("유기묘"));
        assertEquals("소개", Lang.toChinese("소개"));       // 「개」在別的字裡面不算狗
    }

    @Test
    void mixedLanguages() {
        assertEquals("台中 領養 柴犬", Lang.toChinese("台中 adopt shiba"));
        assertEquals("高雄 領養 貓", Lang.toChinese("kaohsiung 领养 猫"));
    }

    @Test
    void emoji() {
        assertEquals("狗", Lang.toChinese("🐶"));
        assertEquals("台北 領養 貓", Lang.toChinese("台北 領養 🐱"));
        assertEquals("狗 領養", Lang.toChinese("🐕‍🦺領養"));               // 服務犬（ZWJ 組合）
        assertEquals("黑色 貓", Lang.toChinese("🐈‍⬛"));                    // 黑貓（ZWJ 組合）
        assertEquals("領養 狗", Lang.toChinese("領養 🐶❤️✨"));             // 對不到的 emoji 拿掉
        assertEquals("", Lang.toChinese("❤️"));
        assertTrue(Lang.changes("🐶"));
    }

    @Test
    void colourEmojiBecomeCoatColours() {
        assertEquals("黑色 貓", Lang.toChinese("🖤🐱"));
        assertEquals("橘色 貓 領養", Lang.toChinese("🧡🐱 領養"));
        assertEquals("白色 狗", Lang.toChinese("🤍🐶"));
        assertEquals("咖啡色 狗", Lang.toChinese("🟤🐕"));
        assertEquals("領養 狗", Lang.toChinese("領養 🐶❤️"));               // 紅心只是裝飾，拿掉
    }

    @Test
    void specificDogEmojiKeepTheirMeaning() {
        assertEquals("貴賓 狗 領養", Lang.toChinese("🐩 領養"));
        assertEquals("導盲犬 領養", Lang.toChinese("🦮 領養"));
        assertEquals("狗", Lang.toChinese("🐕‍🦺"));
    }

    @Test
    void wordAndNumberStayTogether() {
        assertEquals("iPhone18", Lang.toChinese("iPhone 18"));
        assertEquals("iphone18 狗", Lang.toChinese("iphone18 dog"));
        assertEquals("領養:3 狗", Lang.toChinese("adopt:3 dog"));
    }
}
