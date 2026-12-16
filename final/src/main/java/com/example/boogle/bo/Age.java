package com.example.boogle.bo;

import java.time.Year;
import java.util.Collection;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Age：動物的年紀和「想找幾歲的」。
 *
 * 動物的年紀寫法很多：「9歲」「3個月」「2歲5個月」「8週」「2020年出生」「幼犬」，開放資料只有「幼年」「成年」。
 * 先盡量換成歲數（years），換不出來再看字分組：
 *   幼年 = 未滿 1 歲、成年 = 1～7 歲、老年 = 8 歲以上
 *
 * 想找的年紀從搜尋字來（結果頁的「年齡」選單也是在搜尋字後面補上「幼年」「成年」「老年」）：
 *   幼犬、幼貓、幼年 → 幼年；成犬、成貓、成年 → 成年；老犬、老貓、老狗、老年、高齡、銀髮 → 老年
 *   「3歲以下」「3歲以內」→ 0～3 歲；「8歲以上」→ 8 歲以上；「2歲」→ 2～3 歲
 * 有指定年紀時，看不出年紀的動物不顯示（和縣市一樣）。
 */
public final class Age {
    private Age() {}

    public enum Group {
        YOUNG(0, 1), ADULT(1, 8), SENIOR(8, Double.POSITIVE_INFINITY);
        final double min;   // 包含
        final double max;   // 不包含
        Group(double min, double max) { this.min = min; this.max = max; }
    }

    /** 想找的年紀：[min, max) 歲。 */
    public record Range(double min, double max) {
        boolean contains(double years) { return years >= min && years < max; }
        boolean covers(Group g) { return g.min >= min && g.max <= max; }
    }

    private static final Pattern YEARS = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*歲");
    private static final Pattern MONTHS = Pattern.compile("(\\d+)\\s*(?:個月|月大)");
    private static final Pattern WEEKS = Pattern.compile("(\\d+)\\s*週");
    private static final Pattern BORN = Pattern.compile("((?:19|20)\\d{2})\\s*年\\s*(?:出生|生)");
    private static final Pattern YOUNG_WORDS = Pattern.compile("幼犬|幼貓|幼年|幼齡|幼崽");
    private static final Pattern ADULT_WORDS = Pattern.compile("成犬|成貓|成年");
    private static final Pattern SENIOR_WORDS = Pattern.compile("老犬|老貓|老狗|老年|高齡|銀髮");
    /** 搜尋字的「3歲以下」「8歲以上」。 */
    private static final Pattern WANT_RANGE = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*歲\\s*(以下|以內|以上)?");

    /** 動物的歲數；看不出來是 null。 */
    public static Double yearsOf(String age) {
        if (age == null || age.isBlank()) return null;
        Matcher born = BORN.matcher(age);
        if (born.find()) return (double) Math.max(0, Year.now().getValue() - Integer.parseInt(born.group(1)));
        Double y = null;
        Matcher m = YEARS.matcher(age);
        if (m.find()) y = Double.parseDouble(m.group(1));
        Matcher mo = MONTHS.matcher(age);
        if (mo.find()) y = (y == null ? 0 : y) + Integer.parseInt(mo.group(1)) / 12.0;
        if (y == null) {
            Matcher w = WEEKS.matcher(age);
            if (w.find()) y = Integer.parseInt(w.group(1)) / 52.0;
        }
        return y;
    }

    /** 動物屬於哪一組；看不出來是 null。 */
    public static Group groupOf(String age) {
        Double y = yearsOf(age);
        if (y != null) {
            for (Group g : Group.values()) if (y >= g.min && y < g.max) return g;
        }
        if (age == null) return null;
        if (YOUNG_WORDS.matcher(age).find()) return Group.YOUNG;
        if (SENIOR_WORDS.matcher(age).find()) return Group.SENIOR;
        if (ADULT_WORDS.matcher(age).find()) return Group.ADULT;
        return null;
    }

    /** 從搜尋字找出想要的年紀；沒指定回傳 null。 */
    public static Range wanted(Collection<Keyword> keywords) {
        for (Keyword k : keywords) {
            if (k.getWeight() <= 0) continue;
            String n = k.getName();
            Matcher m = WANT_RANGE.matcher(n);
            if (m.find()) {
                double v = Double.parseDouble(m.group(1));
                if ("以上".equals(m.group(2))) return new Range(v, Double.POSITIVE_INFINITY);
                if (m.group(2) != null) return new Range(0, v + 1);       // 3歲以下：3 歲也算
                return new Range(v, v + 1);                                // 2歲：2～3 歲
            }
            if (YOUNG_WORDS.matcher(n).find()) return range(Group.YOUNG);
            if (SENIOR_WORDS.matcher(n).find()) return range(Group.SENIOR);
            if (ADULT_WORDS.matcher(n).find()) return range(Group.ADULT);
        }
        return null;
    }

    private static Range range(Group g) {
        return new Range(g.min, g.max);
    }

    /** 動物符不符合想要的年紀：知道歲數就直接比；只知道分組時，整組都在範圍內才算。 */
    public static boolean ok(Animal a, Range want) {
        if (want == null) return true;
        Double y = yearsOf(a.getAge());
        if (y != null) return want.contains(y);
        Group g = groupOf(a.getAge());
        return g != null && want.covers(g);
    }

    /** 結果頁「年齡」選單的值 → 補在搜尋字後面的詞。 */
    public static String wordFor(String option) {
        if (option == null) return null;
        return switch (option) {
            case "young" -> "幼年";
            case "adult" -> "成年";
            case "senior" -> "老年";
            default -> null;
        };
    }
}
