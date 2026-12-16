package com.example.boogle.bo;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Place：比縣市更大或更小的地名 → 縣市。
 *  - 大區域：北部、中部、南部、東部、離島、雙北、桃竹苗、中彰投、雲嘉南、高屏、花東…
 *  - 行政區／鄉鎮市（368 個）：板橋 → 新北、內湖 → 台北、鳳山 → 高雄
 *
 * 收容所的動物都在縣市的收容所，所以「板橋」就找新北的動物；行政區本身也照常當關鍵字計分。
 *
 * 用到的資料結構：HashMap（地名 → 縣市清單），查一次 O(1)；比對時掃過所有地名找出現在文字裡的。
 *
 * 容易誤會的地方：
 *  - 有些行政區名稱也是一般的詞（獅子、牡丹、清水、觀音、三星、大樹…），沒寫「區、鄉、鎮、市」就不算
 *    （「獅子狗」不是屏東獅子鄉）。
 *  - 同名的行政區（信義區在台北、基隆、南投都有）：搜尋字裡有縣市時只取那個縣市，沒有就都算。
 *  - 和縣市同名的（桃園區、苗栗市…）交給 City，這裡不列。
 */
public final class Place {
    private Place() {}

    /** 大區域 → 縣市。 */
    static final Map<String, List<String>> REGIONS = new LinkedHashMap<>();
    /** 行政區名稱（不含區鄉鎮市）→ 縣市（同名的有好幾個）。 */
    static final Map<String, List<String>> DISTRICTS = new HashMap<>();
    /** 一定要寫「區、鄉、鎮、市」才算的名稱：本身是一般的詞、或在別的地方很常見。 */
    static final Set<String> NEEDS_SUFFIX = Set.of(
            "太平", "和平", "大同", "信義", "中正", "中山", "仁愛", "光復", "復興", "永安", "新興", "安定", "大安",
            "東山", "成功", "安樂", "白沙", "金沙", "金城", "高樹", "內門", "湖內", "橋頭", "龍井", "龍潭", "莒光",
            "小港", "大內", "山上", "新市", "公館", "西湖", "大村", "大城", "竹田", "中埔", "大埔", "長治", "吉安",
            "新城", "東河", "潮州", "岡山", "獅子", "牡丹", "春日", "清水", "觀音", "三星", "琉球", "滿州", "大樹",
            "將軍", "田中", "水上", "萬里", "新屋", "北門", "大社", "金山", "石門", "東勢", "中和", "三民", "福興",
            "大湖", "南化", "玉井", "前金", "新化", "七股", "林園", "大雅", "中西", "暖暖", "楊梅", "關西", "峨眉",
            "香山", "造橋", "銅鑼", "泰安", "大肚", "和美", "花壇", "北斗", "魚池", "虎尾", "布袋", "鹽水", "彌陀",
            "燕巢", "桃源");

    static {
        region("北部", "台北", "新北", "基隆", "桃園", "新竹", "宜蘭");
        region("中部", "苗栗", "台中", "彰化", "南投", "雲林");
        region("南部", "嘉義", "台南", "高雄", "屏東");
        region("東部", "花蓮", "台東");
        region("離島", "澎湖", "金門", "連江");
        region("外島", "澎湖", "金門", "連江");
        region("雙北", "台北", "新北");
        region("大台北", "台北", "新北");
        region("北北基", "台北", "新北", "基隆");
        region("北北桃", "台北", "新北", "桃園");
        region("桃竹苗", "桃園", "新竹", "苗栗");
        region("竹竹苗", "新竹", "苗栗");
        region("中彰投", "台中", "彰化", "南投");
        region("雲嘉南", "雲林", "嘉義", "台南");
        region("高屏", "高雄", "屏東");
        region("花東", "花蓮", "台東");
        region("宜花東", "宜蘭", "花蓮", "台東");

        districts("台北", "中正 大同 中山 松山 大安 萬華 信義 士林 北投 內湖 南港 文山");
        districts("新北", "板橋 三重 中和 永和 新莊 新店 樹林 鶯歌 三峽 淡水 汐止 瑞芳 土城 蘆洲 五股 泰山 林口 深坑 "
                + "石碇 坪林 三芝 石門 八里 平溪 雙溪 貢寮 金山 萬里 烏來");
        districts("基隆", "中正 七堵 暖暖 仁愛 中山 安樂 信義");
        districts("桃園", "中壢 大溪 楊梅 蘆竹 大園 龜山 八德 龍潭 平鎮 新屋 觀音 復興");
        districts("新竹", "竹北 竹東 新埔 關西 湖口 新豐 芎林 橫山 北埔 寶山 峨眉 尖石 五峰 東區 北區 香山");
        districts("苗栗", "頭份 竹南 後龍 通霄 苑裡 卓蘭 造橋 西湖 頭屋 公館 銅鑼 三義 大湖 獅潭 三灣 南庄 泰安");
        districts("台中", "中區 東區 南區 西區 北區 北屯 西屯 南屯 太平 大里 霧峰 烏日 豐原 后里 石岡 東勢 和平 新社 "
                + "潭子 大雅 神岡 大肚 沙鹿 龍井 梧棲 清水 大甲 外埔 大安");
        districts("彰化", "鹿港 和美 線西 伸港 福興 秀水 花壇 芬園 員林 溪湖 田中 大村 埔鹽 埔心 永靖 社頭 二水 北斗 "
                + "二林 田尾 埤頭 芳苑 大城 竹塘 溪州");
        districts("南投", "埔里 草屯 竹山 集集 名間 鹿谷 中寮 魚池 國姓 水里 信義 仁愛");
        districts("雲林", "斗六 斗南 虎尾 西螺 土庫 北港 古坑 大埤 莿桐 林內 二崙 崙背 麥寮 東勢 褒忠 臺西 台西 元長 "
                + "四湖 口湖 水林");
        districts("嘉義", "太保 朴子 布袋 大林 民雄 溪口 新港 六腳 東石 義竹 鹿草 水上 中埔 竹崎 梅山 番路 大埔 阿里山 "
                + "東區 西區");
        districts("台南", "中西 東區 南區 北區 安平 安南 永康 歸仁 新化 左鎮 玉井 楠西 南化 仁德 關廟 龍崎 官田 麻豆 "
                + "佳里 西港 七股 將軍 學甲 北門 新營 後壁 白河 東山 六甲 下營 柳營 鹽水 善化 大內 山上 新市 安定");
        districts("高雄", "楠梓 左營 鼓山 三民 鹽埕 前金 新興 苓雅 前鎮 旗津 小港 鳳山 大寮 鳥松 林園 仁武 大樹 大社 "
                + "岡山 路竹 橋頭 梓官 彌陀 永安 燕巢 田寮 阿蓮 茄萣 湖內 旗山 美濃 內門 杉林 甲仙 六龜 茂林 桃源 那瑪夏");
        districts("屏東", "潮州 東港 恆春 萬丹 長治 麟洛 九如 里港 鹽埔 高樹 萬巒 內埔 竹田 新埤 枋寮 新園 崁頂 林邊 "
                + "南州 佳冬 琉球 車城 滿州 枋山 霧台 瑪家 泰武 來義 春日 獅子 牡丹 三地門");
        districts("宜蘭", "羅東 蘇澳 頭城 礁溪 壯圍 員山 冬山 五結 三星 大同 南澳");
        districts("花蓮", "鳳林 玉里 新城 吉安 壽豐 光復 豐濱 瑞穗 富里 秀林 萬榮 卓溪");
        districts("台東", "成功 關山 卑南 大武 太麻里 東河 長濱 鹿野 池上 綠島 延平 海端 達仁 金峰 蘭嶼");
        districts("澎湖", "馬公 湖西 白沙 西嶼 望安 七美");
        districts("金門", "金城 金湖 金沙 金寧 烈嶼 烏坵");
        districts("連江", "南竿 北竿 莒光 東引");
    }

    private static void region(String name, String... cities) {
        REGIONS.put(name, List.of(cities));
    }

    private static void districts(String city, String names) {
        for (String n : names.split(" ")) {
            DISTRICTS.computeIfAbsent(n, k -> new ArrayList<>()).add(city);
        }
    }

    /** 文字裡的大區域和行政區對到哪些縣市（不含文字裡直接寫的縣市，那個交給 City）。 */
    public static List<String> citiesIn(String text, Collection<String> explicitCities) {
        Set<String> out = new LinkedHashSet<>();
        if (text == null || text.isEmpty()) return new ArrayList<>(out);
        for (Map.Entry<String, List<String>> r : REGIONS.entrySet()) {
            if (text.contains(r.getKey())) out.addAll(r.getValue());
        }
        for (Map.Entry<String, List<String>> d : DISTRICTS.entrySet()) {
            if (!mentions(text, d.getKey())) continue;
            List<String> candidates = d.getValue();
            List<String> chosen = new ArrayList<>();
            for (String c : candidates) if (explicitCities.contains(c)) chosen.add(c);   // 台北 信義區 → 只算台北
            if (chosen.isEmpty() && d.getKey().endsWith("區")) continue;   // 東區、北區…沒寫縣市就不知道是哪裡
            out.addAll(chosen.isEmpty() ? candidates : chosen);
        }
        return new ArrayList<>(out);
    }

    /** 文字裡有沒有大區域或行政區（給「題目字」判斷用：地名不算無關的字）。 */
    public static boolean isPlace(String text) {
        return !citiesIn(text, List.of()).isEmpty();
    }

    /** 只對到一個縣市的行政區（給網站卡片用：「板橋」→ 新北）；對不到或有好幾個時回傳 null。 */
    public static String uniqueCityOf(String text) {
        List<String> cities = new ArrayList<>();
        if (text == null) return null;
        for (Map.Entry<String, List<String>> d : DISTRICTS.entrySet()) {
            if (d.getKey().endsWith("區")) continue;
            if (mentions(text, d.getKey()) && d.getValue().size() == 1 && !cities.contains(d.getValue().get(0))) {
                cities.add(d.getValue().get(0));
            }
        }
        return cities.size() == 1 ? cities.get(0) : null;
    }

    /** 「內湖」「內湖區」都算；容易誤會的名稱一定要有區、鄉、鎮、市。 */
    static boolean mentions(String text, String district) {
        if (district.endsWith("區")) return text.contains(district);        // 東區、中區…本身就有「區」
        for (String suffix : new String[] {"區", "鄉", "鎮", "市"}) {
            if (text.contains(district + suffix)) return true;
        }
        return !NEEDS_SUFFIX.contains(district) && text.contains(district);
    }
}
