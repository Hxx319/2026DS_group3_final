package com.example.boogle.service;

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
    /** 一次最多取幾筆（最新的在前面）。12/16 從 300 降到 100：回應小、比較快，也不會超過大小上限被截斷。 */
    static final int TOP = 100;
    /** 卡片連到的查詢頁。 */
    public static final String SEARCH_PAGE = "https://www.pet.gov.tw/AnimalApp/AnnounceMent.aspx?PageType=Adopt";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * 縣市 → 開放資料的縣市代碼（animal_area_pkid）。新竹、嘉義有縣也有市，所以是兩個代碼。
     * 用 HashMap 查，O(1)。代碼如果不對，查回來的動物不在這個縣市，fetch() 會改用備用做法，不會出錯。
     */
    static final Map<String, List<Integer>> AREA_CODES = new HashMap<>();
    static {
        Object[][] table = {
                {"台北", 2}, {"新北", 3}, {"基隆", 4}, {"宜蘭", 5}, {"桃園", 6}, {"新竹", 7, 8}, {"苗栗", 9},
                {"台中", 10}, {"彰化", 11}, {"南投", 12}, {"雲林", 13}, {"嘉義", 14, 15}, {"台南", 16},
                {"高雄", 17}, {"屏東", 18}, {"花蓮", 19}, {"台東", 20}, {"澎湖", 21}, {"金門", 22}, {"連江", 23}};
        for (Object[] row : table) {
            List<Integer> codes = new ArrayList<>();
            for (int i = 1; i < row.length; i++) codes.add((Integer) row[i]);
            AREA_CODES.put((String) row[0], codes);
        }
    }
    /** 全國資料第一頁的網址。 */
    static final String BASE = API + "&$top=" + TOP;

    /** 背景預先抓取要抓的網址：全國第一頁＋每個縣市代碼一頁（搜尋時用的就是這些網址，抓過就在快取裡）。 */
    public static List<String> warmUrls() {
        List<String> urls = new ArrayList<>();
        urls.add(BASE);
        for (List<Integer> codes : AREA_CODES.values()) {
            for (int code : codes) urls.add(BASE + "&animal_area_pkid=" + code);
        }
        return urls;
    }

    /** 指定縣市卻查不到時，最多再往後翻幾頁全國資料（每頁 TOP 筆）來找。 */
    static final int MAX_PAGES = 3;

    /** 只找一種動物時只查那一種；出錯或抓不到時回傳空清單，不影響搜尋。 */
    public static List<Animal> fetch(HTMLHandler h, Set<Species> wanted) {
        return fetch(h, wanted, List.<String>of());
    }

    /**
     * 有指定縣市（例如「桃園領養狗」）時，只要那個縣市的動物：
     *  1. 先用縣市代碼直接查（最快）
     *  2. 查不到（代碼不對或 API 不支援）就翻全國資料前幾頁，自己挑出地址在那個縣市的
     * 不先篩縣市的話，全國最新的 300 筆裡可能一隻桃園的都沒有，結果頁就沒有卡片。
     */
    public static List<Animal> fetch(HTMLHandler h, Set<Species> wanted, String city) {
        return fetch(h, wanted, city == null ? List.of() : List.of(city));
    }

    /** 好幾個縣市（「北部」「雙北」）：每個縣市各查一次，合在一起。 */
    public static List<Animal> fetch(HTMLHandler h, Set<Species> wanted, List<String> cities) {
        // 狗貓一起抓、之後由 AnimalRanker 篩：網址比較少，背景預先抓取（Warmup）才抓得完
        String base = BASE;
        try {
            if (cities.isEmpty()) return log(parse(download(h, base)), "全國", wanted);
            List<Animal> found = new ArrayList<>();
            for (String city : cities) {
                for (int code : AREA_CODES.getOrDefault(city, List.of())) {
                    found.addAll(inCity(parse(download(h, base + "&animal_area_pkid=" + code)), cities));
                }
            }
            for (int page = 0; found.isEmpty() && page < MAX_PAGES; page++) {
                Page p = download(h, base + "&$skip=" + page * TOP);
                if (p.json().isEmpty()) break;                    // 連不上就不用再翻頁
                found.addAll(inCity(parse(p), cities));
            }
            return log(found, String.join("、", cities), wanted);
        } catch (RuntimeException e) {
            System.err.println("[開放資料失敗] " + e.getMessage());
            return new ArrayList<>();
        }
    }

    /** 下載一頁；沒有回應（逾時、被擋、網址錯）時在終端機留一行紀錄，方便找問題。 */
    /** 即時查詢連不上之後，這段時間內直接用備份（不用每次搜尋都先等逾時）。 */
    static final long LIVE_RETRY_MS = 10 * 60 * 1000L;
    /** 到這個時間之前不連即時查詢（0 = 正常連）。 */
    static volatile long liveDownUntil = 0;

    private static Page download(HTMLHandler h, String url) {
        String backup0 = System.currentTimeMillis() < liveDownUntil ? snapshot(url) : "";
        if (!backup0.isEmpty()) return new Page(backup0, true);        // 剛剛才連不上：直接用備份
        String json = h.getData(url);
        if (json != null && !json.isEmpty()) {
            liveDownUntil = 0;
            return new Page(json, false);
        }
        liveDownUntil = System.currentTimeMillis() + LIVE_RETRY_MS;
        String backup = snapshot(url);
        if (!backup.isEmpty()) {
            System.err.println("[開放資料] 連不上，改用備份：" + url);
            return new Page(backup, true);
        }
        System.err.println("[開放資料] 沒有回應（逾時、被擋或連不上），也沒有備份：" + url);
        return new Page("", false);
    }

    /** 一頁開放資料；backup = 這頁是備份（不是即時抓的）。 */
    record Page(String json, boolean backup) {}

    /**
     * 開放資料備份：在台灣的電腦上執行 tools/opendata-snapshot.sh，把全國和各縣市的資料存到 resources/opendata/。
     * 主機在國外（例如 Render）連不上開放資料時，改用這份備份，毛孩卡片才不會不見。備份不會自動更新。
     */
    static String snapshotFile(String url) {
        if (url.equals(BASE)) return "all.json";
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile(java.util.regex.Pattern.quote(BASE) + "&animal_area_pkid=(\\d+)").matcher(url);
        return m.matches() ? "area-" + m.group(1) + ".json" : null;
    }

    private static final Map<String, String> SNAPSHOTS = new java.util.concurrent.ConcurrentHashMap<>();

    /** 測試用：關掉備份，測「連不上」時的行為。 */
    static boolean snapshotsEnabled = true;

    static String snapshot(String url) {
        if (!snapshotsEnabled) return "";
        String file = snapshotFile(url);
        if (file == null) return "";
        return SNAPSHOTS.computeIfAbsent(file, f -> {
            try (java.io.InputStream in = AdoptOpenData.class.getResourceAsStream("/opendata/" + f)) {
                return in == null ? "" : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            } catch (java.io.IOException e) {
                return "";
            }
        });
    }

    static List<Animal> parse(Page p) {
        List<Animal> animals = parse(p.json());
        if (!p.backup()) return animals;
        List<Animal> marked = new ArrayList<>();          // 卡片來源標上「（備份）」，不讓人以為是即時資料
        for (Animal a : animals) {
            marked.add(new Animal(a.getName(), a.getSpecies(), a.getSex(), a.getAge(), a.getCity(), a.getPhoto(),
                    a.getLink(), a.getSource() + "（備份）", a.getText()));
        }
        return marked;
    }

    private static List<Animal> log(List<Animal> animals, String where, Set<Species> wanted) {
        System.out.println("[開放資料] " + where + " " + (wanted == null ? "" : wanted) + "：找到 " + animals.size() + " 隻待認養");
        return animals;
    }

    /** 只留下收容所在這個縣市的動物。 */
    static List<Animal> inCity(List<Animal> animals, String city) {
        return inCity(animals, List.of(city));
    }

    /** 只留下收容所在這些縣市的動物。 */
    static List<Animal> inCity(List<Animal> animals, List<String> cities) {
        List<Animal> kept = new ArrayList<>();
        for (Animal a : animals) {
            if (cities.contains(a.getCity())) kept.add(a);
        }
        return kept;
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
