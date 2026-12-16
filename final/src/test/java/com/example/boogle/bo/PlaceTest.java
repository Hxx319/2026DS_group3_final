package com.example.boogle.bo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class PlaceTest {

    private static List<String> cities(String text) {
        return Place.citiesIn(text, List.of());
    }

    @Test
    void regions() {
        assertEquals(List.of("台北", "新北"), cities("雙北領養貓"));
        assertEquals(Set.of("嘉義", "台南", "高雄", "屏東"), Set.copyOf(cities("南部")));
        assertEquals(Set.of("澎湖", "金門", "連江"), Set.copyOf(cities("離島 狗")));
    }

    @Test
    void districtsMapToTheirCounty() {
        assertEquals(List.of("新北"), cities("板橋領養狗"));
        assertEquals(List.of("台北"), cities("內湖"));
        assertEquals(List.of("高雄"), cities("鳳山區"));
        assertEquals(List.of("連江"), cities("南竿"));
    }

    @Test
    void sameNameDistrictUsesTheCountyInTheSearch() {
        assertEquals(List.of("台北"), Place.citiesIn("信義區", List.of("台北")));
        assertEquals(Set.of("台北", "基隆", "南投"), Set.copyOf(cities("信義區")));
        assertEquals(List.of("台南"), Place.citiesIn("台南東區", List.of("台南")));
        assertTrue(cities("東區").isEmpty(), "沒寫縣市的東區不知道是哪裡");
    }

    @Test
    void everydayWordsNeedTheSuffix() {
        assertTrue(cities("獅子狗").isEmpty(), "獅子狗不是屏東獅子鄉");
        assertTrue(cities("清水").isEmpty());
        assertEquals(List.of("台中"), cities("清水區"));
        assertEquals(List.of("屏東"), cities("獅子鄉"));
        assertTrue(cities("楊梅").isEmpty());
        assertEquals(List.of("桃園"), cities("楊梅區"));
    }

    @Test
    void cardsWithOnlyADistrict() {
        assertEquals("新北", Place.uniqueCityOf("布魯克 公 3歲 板橋"));
        assertNull(Place.uniqueCityOf("信義區"));                     // 好幾個縣市都有
        assertNull(Place.uniqueCityOf("很可愛"));
    }

    @Test
    void placesAreNotTopicWords() {
        assertFalse(AdoptionClassifier.topicOnly(List.of(new Keyword("板橋", 1))));
        assertFalse(AdoptionClassifier.topicOnly(List.of(new Keyword("北部", 1), new Keyword("貓", 1))));
    }
}
