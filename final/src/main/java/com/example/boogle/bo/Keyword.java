package com.example.boogle.bo;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Keyword：代表單一關鍵字，每個 Node 各持有一份自己的計數。
 *
 * 負責：A（計分核心）    對應報告：3.3 Business Object › Keyword
 *
 * TODO(A)
 *  [ ] parse()：解析「送養:2」「"流浪 動物":1.5」，冒號半形、全形都要支援，權重可為負
 *  [ ] countIn()：計算 name 在文字中出現幾次（不重疊，英文不分大小寫）
 *  [ ] 寫測試：countIn("送養送養狗") → 送養 = 2
 */
public class Keyword {

    /** 沒寫權重時的預設值；不在表裡的詞為 1.0。 */
    public static final Map<String, Double> DEFAULT_WEIGHTS = Map.of(
            "狗", 1.0,
            "犬", 1.0,
            "送養", 2.0,
            "動物之家", 2.0,
            "收容", 1.5,
            "流浪動物", 1.5);

    // 關鍵字名稱；引號片語視為一個關鍵字
    private final String name;
    // 權重，可為負數（例如 販售:-1 扣分）
    private final double weight;
    // 在單一網頁中出現的次數
    private int count;
    // 品種、縣市關鍵字的所有別名（含 name）；一般關鍵字為空清單
    private final List<String> aliases;
    // 一般、品種、縣市
    private final Kind kind;

    /** 關鍵字的種類：品種和縣市是程式從搜尋字辨識出來的，結果頁會特別標示。 */
    public enum Kind { PLAIN, BREED, CITY }

    /** 搜尋字是縣市、而且沒有自己寫權重時，縣市關鍵字的權重。 */
    public static final double CITY_WEIGHT = 4.0;

    /** 搜尋字是品種、而且沒有自己寫權重時，品種關鍵字的權重。 */
    public static final double BREED_WEIGHT = 4.0;

    public Keyword(String name, double weight) {
        this(name, weight, List.of());
    }

    /** 品種關鍵字：網頁裡出現任何一個別名都算一次（例如「柴犬」「柴柴」「shiba」）。 */
    public Keyword(String name, double weight, List<String> aliases) {
        this(name, weight, aliases, aliases == null || aliases.isEmpty() ? Kind.PLAIN : Kind.BREED);
    }

    public Keyword(String name, double weight, List<String> aliases, Kind kind) {
        this.name = name;
        this.weight = weight;
        this.aliases = aliases == null ? List.of() : List.copyOf(aliases);
        this.kind = kind == null ? Kind.PLAIN : kind;
    }

    /** 品種關鍵字（畫面上會標示各網站提到幾次）。 */
    public static Keyword breed(Breed b, double weight) {
        return new Keyword(b.getName(), weight, b.getAliases(), Kind.BREED);
    }

    /** 縣市關鍵字：「台中」「臺中」都算。 */
    public static Keyword city(City c, double weight) {
        return new Keyword(c.getName(), weight, c.getAliases(), Kind.CITY);
    }

    /** 把「送養:2」轉成 Keyword，沒寫權重時套用 DEFAULT_WEIGHTS。 */
   public static Keyword parse(String token) {
        String raw = token.trim();
        int colonIdx = Math.max(raw.lastIndexOf(':'), raw.lastIndexOf('：'));

        String rawName = raw;
        Double parsedWeight = null;

        if (colonIdx > 0 && colonIdx < raw.length() - 1) {
            String candidateName = raw.substring(0, colonIdx).trim();
            String weightStr = raw.substring(colonIdx + 1).trim();
            if (!weightStr.isEmpty()) {
                try {
                    parsedWeight = Double.parseDouble(weightStr);
                    rawName = candidateName;
                } catch (NumberFormatException ignored) {
                    // 冒號後方不是合法數字（例如 "流浪:動物"），保留整段字串作為關鍵字
                }
            }
        }

        // 去除前後成對雙引號，例如 "\"流浪 動物\"" -> "流浪 動物"
        if (rawName.length() >= 2 && rawName.startsWith("\"") && rawName.endsWith("\"")) {
            rawName = rawName.substring(1, rawName.length() - 1).trim();
        }

        double weight = (parsedWeight != null)
                ? parsedWeight
                : DEFAULT_WEIGHTS.getOrDefault(rawName, 1.0);

        return new Keyword(rawName, weight);
    }
    /** 計算 name 在文字中出現幾次，存入 count（不重疊、英文不分大小寫）。 */
    public void countIn(String text) {
        if (text == null || name == null || name.isEmpty()) {
            count = 0;
            return;
        }
        if (!aliases.isEmpty()) {
            count = countAliases(text);
            return;
        }

        Pattern flexible = flexiblePattern(name);
        if (flexible != null) {                         // iphone18 也比對得到「iPhone 18」
            int n = 0;
            java.util.regex.Matcher m = flexible.matcher(text);
            while (m.find()) n++;
            this.count = n;
            return;
        }

        String lowerText = text.toLowerCase();
        String lowerName = name.toLowerCase();

        int total = 0;
        int fromIndex = 0;
        while ((fromIndex = lowerText.indexOf(lowerName, fromIndex)) != -1) {
            total++;
            fromIndex += lowerName.length();
        }
        this.count = total;
    }

    private static final java.util.Map<String, Pattern> FLEXIBLE = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Pattern LETTER_DIGIT = Pattern.compile("[A-Za-z]\\d|\\d[A-Za-z]");

    /**
     * 英文字母和數字連在一起的詞（iphone18、ps5）：比對時中間可以有空白也可以沒有，大小寫不分。
     * 其他詞回傳 null，照一般方式比對。
     */
    static Pattern flexiblePattern(String name) {
        if (!LETTER_DIGIT.matcher(name).find()) return null;
        return FLEXIBLE.computeIfAbsent(name, n -> {
            StringBuilder sb = new StringBuilder();
            for (String part : n.split("(?<=[A-Za-z])(?=\\d)|(?<=\\d)(?=[A-Za-z])")) {
                if (sb.length() > 0) sb.append("\\s*");
                sb.append(Pattern.quote(part));
            }
            return Pattern.compile(sb.toString(), Pattern.CASE_INSENSITIVE);
        });
    }

    /** 只給 mock 模式和測試用：直接指定次數。請不要刪。 */
    public static Keyword fixture(String name, double weight, int count) {
        Keyword k = new Keyword(name, weight);
        k.count = count;
        return k;
    }

    /**
     * 同一個詞在一頁裡最多算幾次。
     * 不設上限的話，一直重複同一個詞的頁面（例如字典把「領養」寫了上百次）會贏過
     * 真正在講領養動物、但每個詞只出現幾次的頁面。
     */
    public static final int MAX_COUNTED = 10;

    /** 單一關鍵字分數 = min(count, MAX_COUNTED) × weight；畫面上的次數仍顯示實際次數。 */
    public double getScore() {
        return Math.min(count, MAX_COUNTED) * weight;
    }

    /** 複製一份同名、同權重、次數歸零的 Keyword，讓每個 Node 各自計數。 */
    public Keyword copy() {
        return new Keyword(name, weight, aliases, kind);
    }

    /** 每個別名各算一次再相加；英文別名要是完整的字（避免 "persian" 以外的字被誤算）。 */
    private int countAliases(String text) {
        String lowerText = text.toLowerCase();
        int total = 0;
        for (String alias : aliases) {
            String a = alias.toLowerCase();
            if (a.chars().allMatch(c -> c < 128)) {
                java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("(?<![a-z])" + java.util.regex.Pattern.quote(a) + "(?![a-z])")
                        .matcher(lowerText);
                while (m.find()) total++;
            } else {
                for (int i = lowerText.indexOf(a); i >= 0; i = lowerText.indexOf(a, i + a.length())) total++;
            }
        }
        return total;
    }

    public String getName()   { return name; }
    public double getWeight() { return weight; }
    public int getCount()     { return count; }
    public boolean isBreed()  { return kind == Kind.BREED; }
    public boolean isCity()   { return kind == Kind.CITY; }
    public Kind getKind()     { return kind; }
    public List<String> getAliases() { return aliases; }

    @Override
    public String toString() {
        return name + "=" + count;
    }
}
