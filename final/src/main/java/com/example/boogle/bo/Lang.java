package com.example.boogle.bo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lang：把英文、簡體中文、日文、韓文、emoji 的搜尋字轉成繁體中文關鍵字（🐶 → 狗、🐱 → 貓）。
 * 台灣的領養網站幾乎都是繁體中文，用 "adopt dog" 直接比對會全部 0 分，
 * 所以在切關鍵字之前先轉成「領養 狗」。
 *
 * 用到的資料結構：
 *  - HashMap SIMPLIFIED：簡體字 → 繁體字，一個字查一次 O(1)
 *  - HashMap PHRASES：外文詞 → 中文詞；比對時「長的詞先比」（golden retriever 要先於 golden），
 *    所以把所有詞照長度排序後組成一個正規表示式
 *  - Set STOP_WORDS：英文的虛詞（a、the、to…），查到就丟掉
 * 權重寫法（adopt:3）不受影響：只換冒號前面的字。
 */
public final class Lang {

    private Lang() {}

    /** 簡體 → 繁體：只收搜尋領養時會用到的字，其他字照原樣。 */
    private static final Map<Character, Character> SIMPLIFIED = new HashMap<>();
    static {
        String s = "领养猫宠认动学须买卖价区东湾爱们么带种资讯说应条准备骤项懒觉儿乡县门龙岁饲护医疗笼尔关读专页";
        String t = "領養貓寵認動學須買賣價區東灣愛們麼帶種資訊說應條準備驟項懶覺兒鄉縣門龍歲飼護醫療籠爾關讀專頁";
        for (int i = 0; i < s.length(); i++) SIMPLIFIED.put(s.charAt(i), t.charAt(i));
    }

    /** 外文 → 中文。簡體已先轉成繁體，所以日文的「猫」在這裡寫成「貓」。 */
    private static final Map<String, String> PHRASES = new LinkedHashMap<>();
    static {
        // 英文：領養意圖
        put("領養", "adopt", "adopts", "adopted", "adopting", "adoption", "adoptions", "adoptable");
        put("送養", "rehome", "rehoming", "for adoption", "up for adoption");
        put("流浪", "stray", "strays", "rescue", "rescues", "rescued", "homeless");
        put("收容", "shelter", "shelters", "animal shelter", "pound");
        put("中途", "foster", "fostering");
        put("動物之家", "animal home");
        // 英文：動物（單數、複數、幼犬幼貓都對到同一個詞）
        put("狗", "dog", "dogs", "puppy", "puppies", "pup", "pups", "doggy", "doggo");
        put("貓", "cat", "cats", "kitten", "kittens", "kitty", "kitties");
        put("寵物", "pet", "pets");
        // 英文：想看教學文章
        put("指南", "guide", "guides", "tips");
        put("教學", "tutorial", "tutorials");
        put("如何", "how", "how to");
        put("流程", "process", "steps");
        put("須知", "faq", "requirements", "checklist");
        put("新手", "beginner", "beginners", "first time");
        // 英文：買賣
        put("購買", "buy", "buying", "purchase");
        put("價格", "price", "prices", "cost");
        put("寵物店", "pet shop", "pet store");
        // 英文：縣市
        put("新北", "new taipei");
        put("台北", "taipei");
        put("基隆", "keelung");
        put("桃園", "taoyuan");
        put("新竹", "hsinchu");
        put("苗栗", "miaoli");
        put("台中", "taichung");
        put("彰化", "changhua");
        put("南投", "nantou");
        put("雲林", "yunlin");
        put("嘉義", "chiayi");
        put("台南", "tainan");
        put("高雄", "kaohsiung");
        put("屏東", "pingtung");
        put("宜蘭", "yilan");
        put("花蓮", "hualien");
        put("台東", "taitung");
        put("澎湖", "penghu");
        put("金門", "kinmen");
        // 英文品種：直接用 Breed 的別名（shiba → 柴犬、golden retriever → 黃金獵犬）
        for (Breed b : Breed.ALL) {
            for (String alias : b.getAliases()) {
                if (alias.chars().allMatch(c -> c < 128)) put(b.getName(), alias);
            }
        }
        // emoji（長的組合要先比：🐕‍🦺 先於 🐕）
        put("狗", "🐶", "🐕", "🐕\u200D🦺");          // 🐕‍🦺 服務犬也當一般的狗
        put("貴賓 狗", "🐩");                          // 🐩 Poodle → 貴賓（品種，會加權）
        put("導盲犬", "🦮");                           // 🦮 Guide Dog（退役導盲犬也開放認養）
        put("黑色 貓", "🐈\u200D⬛");
        put("貓", "🐱", "🐈", "😺", "😸", "😹", "😻", "😼", "😽", "🙀", "😿", "😾");
        put("寵物", "🐾");
        put("領養", "🏠", "🏡");
        // 顏色 emoji → 毛色（開放資料的動物名稱寫成「黑色混種貓」「橘色混種貓」，所以轉成「黑色」比對得到）
        // 🖤🐱 → 黑色 貓、🧡🐶 → 橘色 狗；紅色 ❤️ 常只是裝飾，不轉
        put("黑色", "🖤", "⚫", "⬛", "◼");
        put("白色", "🤍", "⚪", "⬜", "◻");
        put("橘色", "🧡", "🟠", "🟧");
        put("黃色", "💛", "🟡", "🟨");
        put("咖啡色", "🤎", "🟤", "🟫");
        put("灰色", "🩶");
        // 日文
        put("領養", "里親", "里親募集", "譲渡", "引き取り");
        put("流浪狗", "保護犬");
        put("流浪貓", "保護貓");
        put("幼犬", "子犬");
        put("幼貓", "子貓");
        put("指南", "ガイド");
        put("狗", "いぬ", "イヌ");
        put("貓", "ねこ", "ネコ");
        // 韓文
        put("領養", "입양", "분양");
        put("流浪狗", "유기견");
        put("流浪貓", "유기묘");
        put("收容", "보호소");
        put("狗", "강아지", "개");
        put("貓", "고양이");
        put("指南", "가이드");
    }

    /** 英文虛詞：單獨出現時丟掉（"how to adopt a dog" → 如何 領養 狗）。 */
    private static final Set<String> STOP_WORDS = Set.of(
            "a", "an", "the", "to", "for", "in", "of", "at", "near", "on", "and", "or", "with",
            "i", "me", "my", "we", "want", "wanna", "would", "like", "please", "find", "looking",
            "is", "are", "can", "do", "does", "where", "some", "any", "from", "taiwan");

    private static void put(String chinese, String... foreign) {
        for (String f : foreign) PHRASES.put(f.toLowerCase(Locale.ROOT), chinese);
    }

    /** 所有外文詞照長度由長到短排好，組成一個正規表示式；英文、韓文要是完整的字（cat 不會比對到 category）。 */
    private static final Pattern PHRASE_PATTERN;
    static {
        List<String> keys = new ArrayList<>(PHRASES.keySet());
        keys.sort((a, b) -> b.length() - a.length());
        StringBuilder sb = new StringBuilder();
        for (String k : keys) {
            if (sb.length() > 0) sb.append('|');
            sb.append(Pattern.quote(k).replace(" ", "\\E\\s+\\Q"));
        }
        PHRASE_PATTERN = Pattern.compile("(?<![\\p{IsLatin}\\p{IsHangul}])(?:" + sb + ")(?![\\p{IsLatin}\\p{IsHangul}])",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    /** 對不到中文的 emoji 和它的組合字元（膚色、變體選擇字元、ZWJ）：直接拿掉，不要變成搜尋字。 */
    private static final Pattern LEFTOVER_EMOJI = Pattern.compile(
            "[\\p{So}\\x{200D}\\x{FE0F}\\x{1F3FB}-\\x{1F3FF}]");

    private static final Pattern WORD = Pattern.compile("(?<![\\p{IsLatin}])([A-Za-z]+)(?![\\p{IsLatin}])");

    /**
     * 把搜尋字轉成繁體中文：簡體字 → 繁體字，外文詞 → 中文詞，英文虛詞拿掉。
     * 原本就是繁體中文的搜尋字不會改變。轉完的詞之間用空白隔開，之後照常切關鍵字。
     */
    public static String toChinese(String text) {
        if (text == null || text.isEmpty()) return text;
        StringBuilder sb = new StringBuilder(text.length());
        for (char c : text.toCharArray()) sb.append(SIMPLIFIED.getOrDefault(c, c));

        Matcher m = PHRASE_PATTERN.matcher(sb.toString());
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String zh = PHRASES.get(m.group().toLowerCase(Locale.ROOT).replaceAll("\\s+", " "));
            m.appendReplacement(out, Matcher.quoteReplacement(" " + zh + " "));
        }
        m.appendTail(out);

        Matcher w = WORD.matcher(LEFTOVER_EMOJI.matcher(out.toString()).replaceAll(" "));
        StringBuilder noStop = new StringBuilder();
        while (w.find()) {
            String word = w.group(1).toLowerCase(Locale.ROOT);
            w.appendReplacement(noStop, STOP_WORDS.contains(word) ? " " : Matcher.quoteReplacement(w.group(1)));
        }
        w.appendTail(noStop);

        // 「 領養 :3」這種情況（adopt:3）要把冒號接回去；多個空白合成一個
        // 「iPhone 18」「PS 5」：英文後面直接接數字的當成同一個詞（不然「18」會變成一個單獨的搜尋字）
        return noStop.toString().replaceAll("\\s+([:：])", "$1").replaceAll("\\s+", " ")
                .replaceAll("(?<![A-Za-z])([A-Za-z]+) (\\d+)(?![\\d:：歲個週年])", "$1$2").strip();
    }

    /** 搜尋字有沒有被轉換過（結果頁用來提示「已當成 … 搜尋」）。 */
    public static boolean changes(String text) {
        return text != null && !text.strip().replaceAll("\\s+", " ").equals(toChinese(text));
    }
}
