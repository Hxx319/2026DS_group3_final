package com.example.boogle.bo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class AnimalRankerTest {

    private static Animal dog(String name, String city, String source, String text) {
        return new Animal(name, "狗", "公", "2歲", city, "p.jpg", "https://x/" + name, source, text);
    }

    private static List<String> names(List<Animal> as) {
        List<String> out = new ArrayList<>();
        for (Animal a : as) out.add(a.getName());
        return out;
    }

    @Test
    void higherWeightedMatchesComeFirst() {
        List<Keyword> kws = List.of(Keyword.breed(Breed.find("柴犬"), 4), new Keyword("送養", 2));
        List<Animal> all = List.of(
                dog("米克斯", null, "a", "米克斯 送養"),                 // 2
                dog("柴柴", null, "b", "柴柴 送養"),                     // 4 + 2 = 6
                dog("小柴", null, "c", "柴犬 柴犬 送養 送養"));          // 8 + 4 = 12
        assertEquals(List.of("小柴", "柴柴"), names(AnimalRanker.rank(all, kws, 12)));   // 搜柴犬：米克斯不列
        assertEquals(12.0, AnimalRanker.rank(all, kws, 1).get(0).getScore(), 1e-9);
    }

    @Test
    void filtersSpeciesCityAndNegativeScores() {
        List<Keyword> kws = List.of(new Keyword("狗", 1), Keyword.city(City.find("台中"), 4), new Keyword("價格", -2));
        Animal cat = new Animal("咪咪", "貓", "母", null, null, null, "https://x/c", "s", "貓");
        Animal taipei = dog("台北狗", "台北", "s", "狗");
        Animal unknownCity = dog("某狗", null, "s", "狗");
        Animal shop = dog("店狗", null, "s", "狗 價格 價格");
        Animal taichung = dog("台中狗", "台中", "s", "狗 台中");
        List<String> got = names(AnimalRanker.rank(List.of(cat, taipei, unknownCity, shop, taichung), kws, 12));
        assertEquals(List.of("台中狗"), got);          // 不知道在哪個縣市的「某狗」也不顯示
    }

    @Test
    void unknownSpeciesIsHiddenWhenOneSpeciesIsWanted() {
        Animal unknown = new Animal("布魯克", null, "公", "9歲", null, null, "https://x/b", "PACK", "布魯克 公 9歲");
        Animal cat = new Animal("咪咪", "貓", "母", null, null, null, "https://x/c", "s", "貓");
        assertEquals(List.of("咪咪"), names(AnimalRanker.rank(List.of(unknown, cat), List.of(new Keyword("貓", 1)), 12)));
        // 狗貓都找（或都沒寫）時照樣顯示
        assertEquals(2, AnimalRanker.rank(List.of(unknown, cat), List.of(new Keyword("領養", 1)), 12).size());
    }

    @Test
    void oneSourceCannotFillAllCards() {
        List<Animal> all = new ArrayList<>();
        for (int i = 0; i < AnimalRanker.MAX_PER_SOURCE + 5; i++) all.add(dog("A" + i, null, "同一個網站", "送養 送養"));
        all.add(dog("B", null, "另一個網站", "送養"));
        List<Animal> top = AnimalRanker.rank(all, List.of(new Keyword("送養", 2)), AnimalRanker.TOP_K);
        assertEquals(AnimalRanker.MAX_PER_SOURCE + 1, top.size());
        assertTrue(names(top).contains("B"));
    }

    @Test
    void eachBatchMixesSources() {
        List<Animal> sorted = new ArrayList<>();
        for (int i = 0; i < 12; i++) sorted.add(dog("開放" + i, null, "開放資料", "狗"));
        for (int i = 0; i < 4; i++) sorted.add(dog("PACK" + i, null, "PACK", "狗"));
        List<Animal> out = AnimalRanker.toBatches(sorted);
        assertEquals(16, out.size());
        long packInFirst = out.subList(0, AnimalRanker.BATCH_SIZE).stream().filter(a -> a.getSource().equals("PACK")).count();
        assertEquals(4L, packInFirst);                                   // 第一批不會被開放資料佔滿
        assertEquals("開放0", out.get(0).getName());                    // 分數最高的還是排第一
    }

    @Test
    void batchesAreFilledEvenWithOneSource() {
        List<Animal> sorted = new ArrayList<>();
        for (int i = 0; i < 13; i++) sorted.add(dog("A" + i, null, "只有一個來源", "狗"));
        List<Animal> out = AnimalRanker.toBatches(sorted);
        assertEquals(names(sorted), names(out));                        // 只有一個來源時照原順序
    }

    @Test
    void ageFilter() {
        Animal puppy = new Animal("小黑", "狗", null, "3個月", null, null, "https://x/1", "s", "狗");
        Animal adult = new Animal("大黃", "狗", null, "5歲", null, null, "https://x/2", "s", "狗");
        Animal unknown = new Animal("不知道", "狗", null, null, null, null, "https://x/3", "s", "狗");
        assertEquals(List.of("小黑"), names(AnimalRanker.rank(List.of(puppy, adult, unknown), List.of(new Keyword("幼犬", 1)), 12)));
        assertEquals(3, AnimalRanker.rank(List.of(puppy, adult, unknown), List.of(new Keyword("狗", 1)), 12).size());
    }

    @Test
    void severalCitiesFromARegion() {
        Animal taipei = dog("台北狗", "台北", "s", "狗");
        Animal newTaipei = dog("新北狗", "新北", "s", "狗");
        Animal kaohsiung = dog("高雄狗", "高雄", "s", "狗");
        List<Keyword> kws = List.of(new Keyword("狗", 1), Keyword.city(City.find("台北"), 4), Keyword.city(City.find("新北"), 4));
        assertEquals(Set.of("台北狗", "新北狗"), Set.copyOf(names(AnimalRanker.rank(List.of(taipei, newTaipei, kaohsiung), kws, 12))));
    }

    @Test
    void breedSearchesOnlyShowThatBreed() {
        Animal shiba = dog("小柴", null, "s", "狗 柴犬 2歲");
        Animal mix = dog("小黃", null, "s", "狗 混種");
        Keyword breed = Keyword.breed(Breed.find("柴犬"), Keyword.BREED_WEIGHT);
        assertEquals(List.of("小柴"), names(AnimalRanker.rank(List.of(shiba, mix), List.of(breed, new Keyword("狗", 1)), 12)));
    }
}
