package com.example.boogle.logic;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import com.example.boogle.bo.Keyword;
import com.example.boogle.bo.Tree;

/**
 * EvalRunner：收集 Precision@5 評估要用的搜尋結果（只在 eval 模式啟動，平常不會執行）。
 *
 * 啟動方式（在 final/ 底下，需要 TAVILY_API_KEY）：
 *   ./mvnw spring-boot:run -Dspring-boot.run.profiles=eval
 *
 * 讀 eval/queries.csv 的 10 個查詢，每個都用 Tavily 模式（signal T）跑一次，輸出：
 *   eval/results.csv ：每個查詢兩組前 5 名（tavily 原本的順序、boogle 重新排序後），計算時對照用
 *   eval/to-rate.csv ：給組員評分的表，同一查詢的網址合併去重、打亂順序、不寫來源
 *
 * 負責：C（搜尋流程）    詳細流程見 eval/README.md
 */
@Component
@Profile("eval")
public class EvalRunner implements CommandLineRunner {

    /** 每個來源取前幾名。 */
    static final int TOP_N = 5;

    private final Facade facade;
    private final ApplicationContext context;

    /** eval 資料夾位置；從 final/ 啟動時是上一層的 eval。 */
    @Value("${eval.dir:../eval}")
    private String evalDir;

    public EvalRunner(Facade facade, ApplicationContext context) {
        this.facade = facade;
        this.context = context;
    }

    @Override
    public void run(String... args) throws IOException {
        Path dir = Paths.get(evalDir).toAbsolutePath().normalize();
        List<String> queries = readQueries(dir.resolve("queries.csv"));
        System.out.println("[eval] 共 " + queries.size() + " 個查詢，資料夾：" + dir);

        List<String[]> results = new ArrayList<>();
        // 查詢 → 這個查詢出現過的網址 → 標題（合併兩個來源、去重）
        Map<String, Map<String, String>> pool = new LinkedHashMap<>();

        for (int i = 0; i < queries.size(); i++) {
            String q = queries.get(i);
            System.out.println("[eval] (" + (i + 1) + "/" + queries.size() + ") " + q);
            Report r = facade.execute(Facade.SIGNAL_TAVILY, toKeywords(q));
            if (r.getSource().contains(TavilySearchCommand.UNAVAILABLE)) {
                System.err.println("[eval] 停止：" + r.getSource());
                exit(1);
                return;
            }

            Map<String, String> urls = pool.computeIfAbsent(q, k -> new LinkedHashMap<>());
            List<Seed> original = r.getOriginalOrder();
            for (int k = 0; k < Math.min(TOP_N, original.size()); k++) {
                Seed s = original.get(k);
                results.add(new String[]{q, "tavily", String.valueOf(k + 1), s.getUrl(), s.getName()});
                urls.putIfAbsent(s.getUrl(), s.getName());
            }
            List<Tree> ranking = r.getRanking();
            for (int k = 0; k < Math.min(TOP_N, ranking.size()); k++) {
                Tree t = ranking.get(k);
                String url = t.getRoot().getUrl();
                results.add(new String[]{q, "boogle", String.valueOf(k + 1), url, t.getName()});
                urls.putIfAbsent(url, t.getName());
            }
            System.out.println("[eval]   完成，耗時 " + r.getElapsedMs() / 1000.0 + " 秒，需評分 " + urls.size() + " 個網址");
        }

        writeCsv(dir.resolve("results.csv"), new String[]{"query", "source", "rank", "url", "title"}, results);

        // 評分表：打亂順序（固定亂數種子，重跑結果一樣），不寫來源和名次
        List<String[]> toRate = new ArrayList<>();
        Random rnd = new Random(2026);
        for (Map.Entry<String, Map<String, String>> e : pool.entrySet()) {
            List<Map.Entry<String, String>> list = new ArrayList<>(e.getValue().entrySet());
            Collections.shuffle(list, rnd);
            for (Map.Entry<String, String> u : list) {
                toRate.add(new String[]{e.getKey(), "", "", u.getKey(), "", "", u.getValue()});
            }
        }
        writeCsv(dir.resolve("to-rate.csv"),
                new String[]{"query", "source", "rank", "url", "rater", "relevant", "title"}, toRate);

        System.out.println("[eval] 已寫入 results.csv（" + results.size() + " 列）與 to-rate.csv（" + toRate.size() + " 列）");
        exit(0);
    }

    /** 查詢字串照網頁的切法：空白分隔，每個詞套用預設權重。 */
    static Keyword[] toKeywords(String query) {
        List<Keyword> list = new ArrayList<>();
        for (String token : query.trim().split("\\s+")) {
            if (!token.isEmpty()) list.add(Keyword.parse(token));
        }
        return list.toArray(new Keyword[0]);
    }

    /** 讀 queries.csv（id,query），回傳查詢字串。 */
    static List<String> readQueries(Path file) throws IOException {
        List<String> queries = new ArrayList<>();
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        for (int i = 1; i < lines.size(); i++) {           // 第一列是標題
            String line = lines.get(i).replace("﻿", "").trim();
            if (line.isEmpty()) continue;
            int comma = line.indexOf(',');
            queries.add(comma >= 0 ? line.substring(comma + 1).trim() : line);
        }
        return queries;
    }

    /** 寫 UTF-8 CSV，開頭加 BOM，Excel 打開中文才不會亂碼。 */
    static void writeCsv(Path file, String[] header, List<String[]> rows) throws IOException {
        StringBuilder sb = new StringBuilder("﻿");
        sb.append(csvLine(header));
        for (String[] row : rows) sb.append(csvLine(row));
        Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
    }

    static String csvLine(String[] cells) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) sb.append(',');
            String c = cells[i] == null ? "" : cells[i].replace('\n', ' ').replace('\r', ' ');
            if (c.contains(",") || c.contains("\"")) {
                c = "\"" + c.replace("\"", "\"\"") + "\"";
            }
            sb.append(c);
        }
        return sb.append('\n').toString();
    }

    private void exit(int code) {
        System.exit(SpringApplication.exit(context, () -> code));
    }
}
