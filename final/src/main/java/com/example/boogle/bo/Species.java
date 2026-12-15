package com.example.boogle.bo;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Species：判斷一段文字講的是狗還是貓。
 * 用在兩個地方：
 *  - AbstractCommand：依搜尋字決定計分時要補哪些領養關鍵字（搜貓就不加「狗、犬」）
 *  - Tree.getPreviewImages()：依圖片的 alt 文字與檔名挑縮圖（搜貓就不放狗的照片）
 */
public enum Species {
    DOG(List.of("狗", "犬"), "dog|dogs|puppy|puppies"),
    CAT(List.of("貓", "喵"), "cat|cats|kitten|kittens|kitty");

    // 中文字直接比對是否包含
    private final List<String> chinese;
    // 英文要是完整的字：避免 "category"、"location" 被當成 cat
    private final Pattern english;

    Species(List<String> chinese, String english) {
        this.chinese = chinese;
        this.english = Pattern.compile("(?i)(?<![a-z])(?:" + english + ")(?![a-z])");
    }

    /** 這段文字提到哪些物種（可能兩種都有，也可能都沒有）。 */
    public static Set<Species> mentionedIn(String text) {
        Set<Species> found = EnumSet.noneOf(Species.class);
        if (text == null || text.isEmpty()) return found;
        for (Species s : values()) {
            boolean hit = s.english.matcher(text).find();
            for (String word : s.chinese) {
                if (text.contains(word)) hit = true;
            }
            if (hit) found.add(s);
        }
        return found;
    }

    /** 這段文字提到這個物種幾次（中文字與英文字分別計算後相加）。 */
    public int countIn(String text) {
        if (text == null || text.isEmpty()) return 0;
        int n = 0;
        for (String word : chinese) {
            for (int i = text.indexOf(word); i >= 0; i = text.indexOf(word, i + word.length())) n++;
        }
        java.util.regex.Matcher m = english.matcher(text);
        while (m.find()) n++;
        return n;
    }

    /** 使用者在找哪些物種：只看正權重的關鍵字；兩種都沒提到時，當作兩種都找。 */
    public static Set<Species> wantedBy(List<Keyword> keywords) {
        Set<Species> wanted = EnumSet.noneOf(Species.class);
        for (Keyword k : keywords) {
            if (k.getWeight() <= 0) continue;
            wanted.addAll(mentionedIn(k.getName()));
            Breed breed = Breed.find(k.getName());          // 「柯基」「英短」沒有狗、貓字，但也知道在找哪一種
            if (breed != null) wanted.add(breed.getSpecies());
        }
        return wanted.isEmpty() ? EnumSet.allOf(Species.class) : wanted;
    }
}
