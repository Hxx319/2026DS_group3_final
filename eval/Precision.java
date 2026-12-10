import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Precision：用評分結果算出 Tavily 與 Boogle 各自的 Precision@5。
 *
 * 在 repo 最上層執行（JDK 21 可以直接跑單一 .java 檔，不用編譯）：
 *   java eval/Precision.java
 *
 * 讀 eval/results.csv（EvalRunner 產生）和 eval/judgments.csv（組員評分），
 * 在畫面印出結果，並寫成 eval/precision.md，可以直接貼進報告。
 *
 * 一個網址的最終判定：
 *   - 有 rater = final 的列 → 用它（兩人意見不同、討論後的結果）
 *   - 否則所有評分者一致 → 用該分數
 *   - 意見不同又沒有 final → 列在「待討論」，暫時算 0
 *   - 沒人評過 → 列在「未評分」，暫時算 0
 *
 * 負責：C（搜尋流程）
 */
public class Precision {

    static final int TOP_N = 5;

    public static void main(String[] args) throws IOException {
        Path dir = Paths.get(args.length > 0 ? args[0] : "eval");
        List<Map<String, String>> results = readCsv(dir.resolve("results.csv"));
        List<Map<String, String>> judgments = readCsv(dir.resolve("judgments.csv"));

        // (查詢, 網址) → 評分者 → 分數
        Map<String, Map<String, Integer>> votes = new LinkedHashMap<>();
        for (Map<String, String> j : judgments) {
            String rel = j.getOrDefault("relevant", "").trim();
            if (!rel.equals("0") && !rel.equals("1")) continue;     // 空白或打錯的列略過
            String rater = j.getOrDefault("rater", "").trim();
            if (rater.isEmpty()) rater = "?";
            votes.computeIfAbsent(key(j.get("query"), j.get("url")), k -> new LinkedHashMap<>())
                 .put(rater.toLowerCase(Locale.ROOT), Integer.parseInt(rel));
        }

        // 算最終判定與評分者一致率
        Map<String, Integer> verdict = new LinkedHashMap<>();
        List<String> disputed = new ArrayList<>();
        Set<String> disputedKeys = new LinkedHashSet<>();
        int pairs = 0, agreed = 0;
        for (Map.Entry<String, Map<String, Integer>> e : votes.entrySet()) {
            Map<String, Integer> v = new LinkedHashMap<>(e.getValue());
            Integer fin = v.remove("final");
            Set<Integer> distinct = new LinkedHashSet<>(v.values());
            if (v.size() >= 2) {
                pairs++;
                if (distinct.size() == 1) agreed++;
            }
            if (fin != null) {
                verdict.put(e.getKey(), fin);
            } else if (distinct.size() == 1) {
                verdict.put(e.getKey(), distinct.iterator().next());
            } else if (distinct.size() > 1) {
                disputed.add(e.getKey().replace("\t", "  ") + "  " + v);
                disputedKeys.add(e.getKey());
            }
        }

        // 查詢 → 來源 → 前 5 名網址
        Map<String, Map<String, String[]>> top = new LinkedHashMap<>();
        for (Map<String, String> r : results) {
            int rank;
            try { rank = Integer.parseInt(r.getOrDefault("rank", "").trim()); } catch (NumberFormatException ex) { continue; }
            if (rank < 1 || rank > TOP_N) continue;
            top.computeIfAbsent(r.get("query"), k -> new LinkedHashMap<>())
               .computeIfAbsent(r.get("source"), k -> new String[TOP_N])[rank - 1] = r.get("url");
        }

        Set<String> unrated = new LinkedHashSet<>();
        StringBuilder md = new StringBuilder();
        md.append("# Precision@5：Tavily 原始排名 vs. Boogle 重新排名\n\n");
        md.append("| 查詢 | Tavily | Boogle | 差 |\n|---|:-:|:-:|:-:|\n");
        double sumT = 0, sumB = 0;
        int n = 0;
        for (Map.Entry<String, Map<String, String[]>> e : top.entrySet()) {
            String q = e.getKey();
            double pt = precision(q, e.getValue().get("tavily"), verdict, disputedKeys, unrated);
            double pb = precision(q, e.getValue().get("boogle"), verdict, disputedKeys, unrated);
            sumT += pt;
            sumB += pb;
            n++;
            md.append(String.format("| %s | %.1f | %.1f | %+.1f |%n", q, pt, pb, pb - pt));
        }
        if (n == 0) {
            System.out.println("results.csv 沒有資料，請先跑 EvalRunner（見 eval/README.md）");
            return;
        }
        md.append(String.format("| **平均** | **%.2f** | **%.2f** | **%+.2f** |%n", sumT / n, sumB / n, (sumB - sumT) / n));
        md.append("\n");
        if (pairs > 0) {
            md.append(String.format("評分者一致率：%d / %d = %.0f%%（兩人以上評過的網址中，分數相同的比例）%n%n",
                    agreed, pairs, 100.0 * agreed / pairs));
        }
        if (!disputed.isEmpty()) {
            md.append("## 待討論（意見不同，還沒有 final）\n\n");
            for (String d : disputed) md.append("- ").append(d).append('\n');
            md.append('\n');
        }
        if (!unrated.isEmpty()) {
            md.append("## 未評分（暫時算 0）\n\n");
            for (String u : unrated) md.append("- ").append(u.replace("\t", "  ")).append('\n');
            md.append('\n');
        }
        if (disputed.isEmpty() && unrated.isEmpty()) {
            md.append("所有網址都已有最終判定。\n");
        } else {
            md.append("**還有網址沒有最終判定，上面的分數還不是最後結果。**\n");
        }

        Files.writeString(dir.resolve("precision.md"), md.toString(), StandardCharsets.UTF_8);
        System.out.print(md);
        System.out.println("\n已寫入 " + dir.resolve("precision.md"));
    }

    /** 前 5 名中相關的筆數 ÷ 5。不足 5 筆時，缺的位置算不相關。 */
    static double precision(String q, String[] urls, Map<String, Integer> verdict, Set<String> disputed, Set<String> unrated) {
        if (urls == null) return 0;
        int hit = 0;
        for (String u : urls) {
            if (u == null) continue;
            Integer v = verdict.get(key(q, u));
            if (v == null && !disputed.contains(key(q, u))) unrated.add(key(q, u));
            else if (v != null) hit += v;
        }
        return (double) hit / TOP_N;
    }

    static String key(String query, String url) {
        return (query == null ? "" : query.trim()) + "\t" + (url == null ? "" : url.trim());
    }

    /** 讀 CSV（支援引號、去掉 Excel 的 BOM），每列轉成「欄名 → 值」。 */
    static List<Map<String, String>> readCsv(Path file) throws IOException {
        List<Map<String, String>> rows = new ArrayList<>();
        if (!Files.exists(file)) {
            System.out.println("找不到 " + file);
            return rows;
        }
        String text = Files.readString(file, StandardCharsets.UTF_8).replace("﻿", "");
        List<List<String>> table = parse(text);
        if (table.isEmpty()) return rows;
        List<String> header = table.get(0);
        for (int i = 1; i < table.size(); i++) {
            List<String> cells = table.get(i);
            if (cells.size() == 1 && cells.get(0).isBlank()) continue;
            Map<String, String> row = new LinkedHashMap<>();
            for (int c = 0; c < header.size(); c++) {
                row.put(header.get(c).trim(), c < cells.size() ? cells.get(c) : "");
            }
            rows.add(row);
        }
        return rows;
    }

    static List<List<String>> parse(String text) {
        List<List<String>> table = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch == '"' && i + 1 < text.length() && text.charAt(i + 1) == '"') { cell.append('"'); i++; }
                else if (ch == '"') quoted = false;
                else cell.append(ch);
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == ',') {
                row.add(cell.toString()); cell.setLength(0);
            } else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(cell.toString()); cell.setLength(0);
                table.add(row); row = new ArrayList<>();
            } else {
                cell.append(ch);
            }
        }
        if (cell.length() > 0 || !row.isEmpty()) { row.add(cell.toString()); table.add(row); }
        return table;
    }
}
