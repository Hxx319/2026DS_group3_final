package com.example.boogle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.example.boogle.bo.Animal;

class AdoptOpenDataTest {

    private static Map<String, String> record(String status) {
        Map<String, String> r = new HashMap<>();
        r.put("animal_status", status);
        r.put("animal_kind", "狗");
        r.put("animal_Variety", "混種狗");
        r.put("animal_colour", "黑色");
        r.put("animal_sex", "F");
        r.put("animal_age", "ADULT");
        r.put("animal_bodytype", "MEDIUM");
        r.put("animal_subid", "1152128");
        r.put("shelter_name", "臺中市動物之家南屯園區");
        r.put("shelter_address", "臺中市南屯區中台路601號");
        r.put("album_file", "https://www.pet.gov.tw/upload/pic/1.png");
        return r;
    }

    @Test
    void mapsAnOpenRecordToAnAnimal() {
        Animal a = AdoptOpenData.fromRecord(record("OPEN"));
        assertEquals("黑色混種狗（1152128）", a.getName());
        assertEquals("狗・母・成年・台中", a.getSummary());
        assertEquals(AdoptOpenData.SEARCH_PAGE, a.getLink());
        assertEquals("臺中市動物之家南屯園區", a.getSource());
        assertTrue(a.getText().contains("動物之家"));
    }

    @Test
    void skipsAnimalsThatAreNotOpenForAdoption() {
        assertNull(AdoptOpenData.fromRecord(record("ADOPTED")));
    }

    @Test
    void parsesTheApiJson() {
        String json = "[{\"animal_id\":1,\"animal_subid\":\"X1\",\"animal_kind\":\"貓\",\"animal_Variety\":\"混種貓   \","
                + "\"animal_sex\":\"M\",\"animal_age\":\"CHILD\",\"animal_status\":\"OPEN\",\"shelter_name\":\"金門縣動物收容中心\","
                + "\"shelter_address\":\"金門縣金湖鎮\",\"album_file\":\"\"},{\"animal_status\":\"NONE\"}]";
        List<Animal> animals = AdoptOpenData.parse(json);
        assertEquals(1, animals.size());
        assertEquals("混種貓（X1）", animals.get(0).getName());
        assertEquals("金門", animals.get(0).getCity());
        assertNull(animals.get(0).getPhoto());
    }
}
