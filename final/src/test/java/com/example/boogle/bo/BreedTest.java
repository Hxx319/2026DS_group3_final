package com.example.boogle.bo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** 品種清單、別名與物種判斷。 */
class BreedTest {

    @Test
    void findsBreedsByNameOrAlias() {
        assertEquals("柴犬", Breed.find("柴柴").getName());
        assertEquals("柴犬", Breed.find("台北 Shiba 領養").getName());
        assertEquals("英短", Breed.find("英國短毛貓").getName());
        assertNull(Breed.find("領養 狗"));
        assertTrue(Breed.find("柴犬領養").isNamedBy("柴犬"));
        assertFalse(Breed.find("柴犬領養").isNamedBy("柴犬領養"));
    }

    @Test
    void aliasesNeverContainEachOther() {
        // 別名互相包含的話，網頁上同一處會被算兩次
        for (Breed b : Breed.ALL) {
            List<String> a = b.getAliases();
            for (int i = 0; i < a.size(); i++) {
                for (int j = 0; j < a.size(); j++) {
                    if (i != j) assertFalse(a.get(i).toLowerCase().contains(a.get(j).toLowerCase()),
                            b.getName() + "：" + a.get(i) + " 包含 " + a.get(j));
                }
            }
        }
    }

    @Test
    void breedTellsWhichSpeciesIsWanted() {
        assertEquals(Set.of(Species.DOG), Species.wantedBy(List.of(new Keyword("柯基", 1))));
        assertEquals(Set.of(Species.CAT), Species.wantedBy(List.of(new Keyword("英短", 1))));
    }
}
