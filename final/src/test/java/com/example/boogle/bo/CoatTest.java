package com.example.boogle.bo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class CoatTest {

    private static Animal cat(String name) {
        return new Animal(name, "貓", null, null, null, null, "https://x/" + name, "s", name + " 貓");
    }

    @Test
    void wantedColoursFromSearchWords() {
        assertEquals(Set.of("黑"), Coat.wanted(List.of(new Keyword("黑色", 1), new Keyword("貓", 1))));
        assertEquals(Set.of("白"), Coat.wanted(List.of(new Keyword("領養白貓", 1))));
        assertEquals(Set.of("咖啡"), Coat.wanted(List.of(new Keyword("棕色", 1))));
        assertTrue(Coat.wanted(List.of(new Keyword("領養", 1), new Keyword("貓", 1))).isEmpty());
        assertTrue(Coat.wanted(List.of(new Keyword("黑色", -1))).isEmpty());
    }

    @Test
    void blackCatsOnly() {
        Set<String> black = Set.of("黑");
        assertTrue(Coat.ok(cat("黑色混種貓（VAAAG1）"), black));       // 開放資料
        assertTrue(Coat.ok(cat("黑白色混種貓（VAAAG2）"), black));     // 黑白也算黑
        assertTrue(Coat.ok(cat("小黑"), black));                       // 名字裡有黑
        assertFalse(Coat.ok(cat("虎斑色混種貓（VAAAG3）"), black));
        assertFalse(Coat.ok(cat("橘子"), black));                      // 看不出毛色
        assertTrue(Coat.ok(cat("橘子"), Set.of()));                    // 沒指定顏色都算
    }

    @Test
    void rankerKeepsOnlyTheWantedColour() {
        List<Animal> all = List.of(cat("虎斑色混種貓（A）"), cat("黑色混種貓（B）"), cat("月月"));
        List<Animal> got = AnimalRanker.rank(all, List.of(new Keyword("領養", 1), new Keyword("黑色", 1), new Keyword("貓", 1)), 12);
        assertEquals(1, got.size());
        assertEquals("黑色混種貓（B）", got.get(0).getName());
    }
}
