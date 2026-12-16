package com.example.boogle.bo;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Coat：毛色篩選。搜尋字有「黑色」「白貓」「橘色」（或 🖤🐱，Lang 會轉成「黑色 貓」）時，
 * 毛孩卡片只顯示確定是這個顏色的；看不出毛色的不顯示（和縣市、年齡一樣）。
 *
 * 怎麼看動物的毛色：開放資料的名稱寫成「黑色混種貓」「黑白色混種貓」，網站卡片常寫「小黑」「黑貓」。
 * 所以顏色字後面接「色、貓、狗、犬、毛、白、黑、灰、底」，或動物名字裡有這個顏色字，就算這個顏色。
 * 「黑白色」黑色、白色都算。「虎斑色」不算任何一種（要找虎斑請直接打「虎斑」，那是品種詞）。
 */
public final class Coat {
    private Coat() {}

    /** 搜尋字裡的顏色：黑色、白貓、橘狗、咖啡色… → 顏色字（咖啡、棕都算咖啡）。 */
    private static final Pattern WANT = Pattern.compile("(黑|白|橘|黃|咖啡|棕|灰)(?:色|貓|狗|犬)");

    /** 想找的顏色（顏色字）；沒指定回傳空集合。 */
    public static Set<String> wanted(Collection<Keyword> keywords) {
        Set<String> colours = new LinkedHashSet<>();
        for (Keyword k : keywords) {
            if (k.getWeight() <= 0) continue;
            Matcher m = WANT.matcher(k.getName());
            while (m.find()) colours.add(normalize(m.group(1)));
        }
        return colours;
    }

    /** 動物是這些顏色的其中一種嗎；沒指定顏色時都算。 */
    public static boolean ok(Animal a, Set<String> wanted) {
        if (wanted.isEmpty()) return true;
        for (String c : wanted) {
            if (has(a, c)) return true;
        }
        return false;
    }

    static boolean has(Animal a, String colour) {
        String alt = colour.equals("咖啡") ? "咖啡|棕|褐" : colour;
        Pattern inText = Pattern.compile("(?:" + alt + ")(?:色|貓|狗|犬|毛|白|黑|灰|底)");
        if (a.getText() != null && inText.matcher(a.getText()).find()) return true;
        return a.getName() != null && Pattern.compile(alt).matcher(a.getName()).find();
    }

    private static String normalize(String c) {
        return c.equals("棕") ? "咖啡" : c;
    }
}
