package com.example.boogle.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.example.boogle.bo.Animal;
import com.example.boogle.bo.City;
import com.example.boogle.bo.Species;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * AdoptOpenData：搜尋時即時查詢農業部「動物認領養」開放資料（全台公立收容所的待認養動物）。
 * https://data.gov.tw/dataset/85903 ，政府資料開放授權條款，每天更新。
 *
 * 透過 HTMLHandler 下載，所以一樣有快取（10 分鐘）、大小上限、部署時擋內部網路。
 * 開放資料沒有單隻動物的網頁網址，卡片連到全國動物收容系統的認養查詢頁，並顯示收容編號。
 */
public final class AdoptOpenData {
    private AdoptOpenData() {}

    static final String API = "https://data.moa.gov.tw/Service/OpenData/TransService.aspx?UnitId=QcbUEzN6E6DL";
    /** 一次最多取幾筆（最新的在前面）。 */
    static final int TOP = 300;
    /** 卡片連到的查詢頁。 */
    public static final String SEARCH_PAGE = "https://www.pet.gov.tw/AnimalApp/AnnounceMent.aspx?PageType=Adopt";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** 只找一種動物時只查那一種；出錯或抓不到時回傳空清單，不影響搜尋。 */
    public static List<Animal> fetch(HTMLHandler h, Set<Species> wanted) {
        String url = API + "&$top=" + TOP;
        if (wanted != null && wanted.size() == 1) {
            String kind = wanted.contains(Species.DOG) ? "狗" : "貓";
            url += "&animal_kind=" + URLEncoder.encode(kind, StandardCharsets.UTF_8);
        }
        try {
            return parse(h.getHTML(url));
        } catch (RuntimeException e) {
            System.err.println("[開放資料失敗] " + e.getMessage());
            return new ArrayList<>();
        }
    }

    /** JSON 陣列 → 動物清單。 */
    static List<Animal> parse(String json) {
        List<Animal> animals = new ArrayList<>();
        if (json == null || json.isBlank()) return animals;
        JsonNode root = JSON.readTree(json);
        if (root == null || !root.isArray()) return animals;
        for (JsonNode item : root) {
            Map<String, String> record = new HashMap<>();
            for (Map.Entry<String, JsonNode> e : item.properties()) {
                JsonNode v = e.getValue();
                record.put(e.getKey(), v == null || v.isNull() ? "" : v.asString().trim());
            }
            Animal a = fromRecord(record);
            if (a != null) animals.add(a);
        }
        return animals;
    }

    /** 一筆開放資料 → 一隻動物；不是開放認養中（animal_status 不是 OPEN）的不要。 */
    public static Animal fromRecord(Map<String, String> r) {
        if (!"OPEN".equalsIgnoreCase(r.getOrDefault("animal_status", ""))) return null;
        String kind = r.getOrDefault("animal_kind", "");
        String species = kind.contains("狗") || kind.contains("犬") ? "狗" : kind.contains("貓") ? "貓" : null;
        String variety = r.getOrDefault("animal_Variety", "").trim();
        String colour = r.getOrDefault("animal_colour", "");
        String name = (colour.isBlank() ? "" : colour) + (variety.isBlank() ? (species == null ? "動物" : species) : variety);
        String sex = switch (r.getOrDefault("animal_sex", "")) {
            case "M" -> "公";
            case "F" -> "母";
            default -> null;
        };
        String age = switch (r.getOrDefault("animal_age", "")) {
            case "CHILD" -> "幼年";
            case "ADULT" -> "成年";
            default -> null;
        };
        String body = switch (r.getOrDefault("animal_bodytype", "")) {
            case "SMALL" -> "小型";
            case "MEDIUM" -> "中型";
            case "BIG" -> "大型";
            default -> "";
        };
        String shelter = r.getOrDefault("shelter_name", "");
        String address = r.getOrDefault("shelter_address", "");
        City city = City.find(address + " " + shelter + " " + r.getOrDefault("animal_place", ""));
        String photo = r.getOrDefault("album_file", "");
        String subid = r.getOrDefault("animal_subid", "");
        // 計分文字：把所有看得懂的欄位放進來（收容所名稱常有「動物之家」「收容」，備註可能寫品種、個性）
        String text = String.join(" ", name, species == null ? "" : species, sex == null ? "" : sex,
                age == null ? "" : age, body, shelter, address, r.getOrDefault("animal_place", ""),
                r.getOrDefault("animal_remark", ""), r.getOrDefault("animal_caption", ""),
                "收容編號 " + subid, "待認養 開放認養");
        return new Animal(name + (subid.isBlank() ? "" : "（" + subid + "）"), species, sex, age,
                city == null ? null : city.getName(), photo.isBlank() ? null : photo, SEARCH_PAGE,
                shelter.isBlank() ? "全國動物收容系統" : shelter, text);
    }
}
