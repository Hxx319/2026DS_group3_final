package com.example.boogle.bo;

import java.util.List;

/**
 * Breed：常見的狗、貓品種與它們的別名。
 *
 * 用途：
 *  - 搜尋字裡有品種時（例如「柴犬」「柴柴」「shiba」），自動加上一個品種關鍵字：
 *    權重 Keyword.BREED_WEIGHT，網頁裡出現任何一個別名都算一次（見 Keyword 的 aliases）
 *  - 判斷搜尋的物種：「柯基」沒有「狗」字，但也是在找狗（見 Species.wantedBy）
 *
 * 別名之間不能互相包含（例如不能同時放「布偶」和「布偶貓」），否則同一處會被算兩次。
 * 英文別名比對完整的字，大小寫不分（見 Keyword.countIn）。
 */
public final class Breed {
    private final String name;          // 畫面上顯示的名稱
    private final Species species;
    private final List<String> aliases; // 包含 name 本身

    private Breed(String name, Species species, String... otherNames) {
        this.name = name;
        this.species = species;
        java.util.List<String> all = new java.util.ArrayList<>();
        all.add(name);
        all.addAll(List.of(otherNames));
        this.aliases = List.copyOf(all);
    }

    public static final List<Breed> ALL = List.of(
            // 狗
            new Breed("柴犬", Species.DOG, "柴柴", "shiba"),
            new Breed("柯基", Species.DOG, "corgi"),
            new Breed("貴賓", Species.DOG, "泰迪", "poodle"),
            new Breed("米克斯", Species.DOG, "混種", "台灣犬", "土狗"),
            new Breed("黃金獵犬", Species.DOG, "golden retriever"),
            new Breed("拉布拉多", Species.DOG, "labrador"),
            new Breed("哈士奇", Species.DOG, "husky"),
            new Breed("博美", Species.DOG, "pomeranian"),
            new Breed("吉娃娃", Species.DOG, "chihuahua"),
            new Breed("臘腸", Species.DOG, "dachshund"),
            new Breed("法鬥", Species.DOG, "法國鬥牛犬", "french bulldog"),
            new Breed("雪納瑞", Species.DOG, "schnauzer"),
            new Breed("比熊", Species.DOG, "bichon"),
            new Breed("馬爾濟斯", Species.DOG, "maltese"),
            new Breed("邊境牧羊犬", Species.DOG, "邊牧", "border collie"),
            new Breed("西施", Species.DOG, "shih tzu"),
            new Breed("約克夏", Species.DOG, "yorkshire"),
            // 貓
            new Breed("英短", Species.CAT, "英國短毛貓", "british shorthair"),
            new Breed("美短", Species.CAT, "美國短毛貓", "american shorthair"),
            new Breed("橘貓", Species.CAT, "橘子貓"),
            new Breed("三花", Species.CAT, "calico"),
            new Breed("虎斑", Species.CAT, "tabby"),
            new Breed("黑貓", Species.CAT),
            new Breed("布偶", Species.CAT, "ragdoll"),
            new Breed("波斯貓", Species.CAT, "persian"),
            new Breed("暹羅", Species.CAT, "siamese"),
            new Breed("折耳", Species.CAT, "scottish fold"),
            new Breed("曼赤肯", Species.CAT, "短腿貓", "munchkin"));

    /** 文字裡提到的第一個品種（看名稱和所有別名）；沒有就回傳 null。 */
    public static Breed find(String text) {
        if (text == null || text.isEmpty()) return null;
        String lower = text.toLowerCase();
        for (Breed b : ALL) {
            for (String alias : b.aliases) {
                if (lower.contains(alias.toLowerCase())) return b;
            }
        }
        return null;
    }

    /** 這個詞是不是剛好就是某個品種的名稱或別名（例如「柴柴」）。 */
    public boolean isNamedBy(String word) {
        if (word == null) return false;
        for (String alias : aliases) {
            if (alias.equalsIgnoreCase(word.strip())) return true;
        }
        return false;
    }

    public String getName()          { return name; }
    public Species getSpecies()      { return species; }
    public List<String> getAliases() { return aliases; }
}
