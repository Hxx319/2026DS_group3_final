package com.example.boogle.bo;

/**
 * Animal：一隻可以領養的動物（結果頁上的一張卡片）。
 * 來源可能是搜尋到的網站（AnimalFinder 從網頁裡找出來的），或農業部的開放資料。
 */
public class Animal {
    private final String name;
    private final String species;   // "狗"、"貓"，看不出來是 null
    private final String sex;       // "公"、"母"，看不出來是 null
    private final String age;       // 例如 "2歲"、"幼年"，看不出來是 null
    private final String city;      // 例如 "台中"，看不出來是 null
    private final String photo;     // 照片網址，可能是 null
    private final String link;      // 點卡片要去的網址
    private String source;          // 來源網站或收容所名稱
    private String text;            // 計分用的文字（卡片內容＋所在網頁標題＋來源）
    private double score;

    public Animal(String name, String species, String sex, String age, String city,
                  String photo, String link, String source, String text) {
        this.name = name;
        this.species = species;
        this.sex = sex;
        this.age = age;
        this.city = city;
        this.photo = photo;
        this.link = link;
        this.source = source;
        this.text = text == null ? "" : text;
    }

    public String getName()    { return name; }
    public String getSpecies() { return species; }
    public String getSex()     { return sex; }
    public String getAge()     { return age; }
    public String getCity()    { return city; }
    public String getPhoto()   { return photo; }
    public String getLink()    { return link; }
    public String getSource()  { return source; }
    public String getText()    { return text; }
    public double getScore()   { return score; }
    void setScore(double s)    { score = s; }

    /** 由 Tree 補上來源網站名稱（也加進計分文字）。 */
    void setSource(String s) {
        if (s == null || s.equals(source)) return;
        source = s;
        text = text + " " + s;
    }

    /** 卡片上的小字，例如「公・2歲・台中」。 */
    public String getSummary() {
        StringBuilder sb = new StringBuilder();
        for (String s : new String[]{species, sex, age, city}) {
            if (s != null && !s.isBlank()) {
                if (sb.length() > 0) sb.append("・");
                sb.append(s);
            }
        }
        return sb.toString();
    }

    @Override
    public String toString() {
        return name + "(" + getSummary() + ")=" + score;
    }
}
