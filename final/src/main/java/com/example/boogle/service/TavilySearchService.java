package com.example.boogle.service;

import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

/**
 * TavilySearchService：呼叫 Tavily API 搜尋，回傳「網址 → 標題」，順序就是 Tavily 的排名。
 * 從 HW8 搬過來；HW8 用「標題 → 網址」，不同網站同標題時結果會被蓋掉，所以改成以網址當 key。
 *
 * 快取：同一個查詢（忽略大小寫與多餘空白）只呼叫 Tavily 一次，結果存在 HashMap，省免費額度。
 * 只快取成功且有結果的查詢；失敗不快取，下次會重試。
 *
 * 錯誤：沒有金鑰、金鑰錯、額度用完、連不上時，丟出 TavilyUnavailableException，訊息是中文說明，
 * 由 TavilySearchCommand 接住並顯示「搜尋服務暫時無法使用」。
 *
 * 負責：C（搜尋流程）
 *
 * TODO(C)
 *  [x] 快取相同查詢的結果（HashMap），省 Tavily 額度
 *  [x] 沒有 API key 或 Tavily 連不上時，丟出清楚的錯誤訊息，讓畫面顯示「搜尋服務暫時無法使用」
 */
@Service
public class TavilySearchService {

    /** Tavily 無法使用時丟出的例外，訊息可以直接顯示給使用者。 */
    public static class TavilyUnavailableException extends RuntimeException {
        public TavilyUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private static final String ENDPOINT = "https://api.tavily.com/search";
    /** 快取最多存幾個查詢，超過就清空重來（Demo 用不到這麼多）。 */
    private static final int CACHE_LIMIT = 200;

    @Value("${tavily.enabled:false}")
    private boolean enabled;

    @Value("${tavily.apiKey:}")
    private String apiKey;

    private final RestTemplate restTemplate;

    // 查詢 → 搜尋結果。網頁可能同時有多人搜尋，所以用 ConcurrentHashMap（HashMap 的多執行緒版本）
    private final Map<String, Map<String, String>> cache = new ConcurrentHashMap<>();

    public TavilySearchService() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(12));   // 原本 20 秒；Tavily 通常 1～3 秒就回應
        this.restTemplate = new RestTemplate(factory);
    }

    /** 搜尋 query，回傳「網址 → 標題」（不可修改），順序即 Tavily 的排名。 */
    public Map<String, String> search(String query) {
        if (!enabled) {
            return Collections.emptyMap();
        }
        if (apiKey == null || apiKey.isBlank()) {
            throw new TavilyUnavailableException("沒有設定 TAVILY_API_KEY，請先在終端機設定金鑰再啟動", null);
        }

        String key = normalize(query);
        Map<String, String> cached = cache.get(key);
        if (cached != null) {
            return cached;
        }

        Map<String, String> results = Collections.unmodifiableMap(callTavily(query));
        if (!results.isEmpty()) {
            if (cache.size() >= CACHE_LIMIT) cache.clear();
            cache.put(key, results);
        }
        return results;
    }

    /** 只給測試用：不透過 Spring 設定開關與金鑰。 */
    void configure(boolean enabled, String apiKey) {
        this.enabled = enabled;
        this.apiKey = apiKey;
    }

    /** 清空快取（測試或想強制重抓時用）。 */
    public void clearCache() {
        cache.clear();
    }

    /** 快取的 key：去頭尾空白、連續空白變一個、英文轉小寫。 */
    static String normalize(String query) {
        return query == null ? "" : query.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> callTavily(String query) {
        Map<String, String> results = new LinkedHashMap<>();

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(apiKey);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", query);
        body.put("max_results", 10);

        HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);

        ResponseEntity<Map<String, Object>> resp;
        try {
            resp = restTemplate.postForEntity(ENDPOINT, request, (Class<Map<String, Object>>) (Class<?>) Map.class);
        } catch (RestClientResponseException e) {
            throw new TavilyUnavailableException(describeStatus(e.getStatusCode().value()), e);
        } catch (ResourceAccessException e) {
            throw new TavilyUnavailableException("連不上 Tavily（網路中斷或逾時）", e);
        } catch (RestClientException e) {
            throw new TavilyUnavailableException("Tavily 回應無法解析：" + e.getMessage(), e);
        }

        Map<String, Object> respBody = resp.getBody();
        if (respBody == null) {
            return results;
        }

        Object itemsObj = respBody.get("results");
        if (itemsObj instanceof List) {
            List<?> items = (List<?>) itemsObj;
            for (Object itemObj : items) {
                if (itemObj instanceof Map) {
                    Map<String, Object> item = (Map<String, Object>) itemObj;
                    Object titleObj = item.get("title");
                    Object urlObj = item.get("url");
                    String title = titleObj == null ? null : titleObj.toString();
                    String url = urlObj == null ? null : urlObj.toString();
                    if (title != null && !title.isEmpty() && url != null && !url.isEmpty()) {
                        results.putIfAbsent(url, title);   // 同一網址出現兩次時保留排名較前的
                    }
                }
            }
        }

        return results;
    }

    /** 把 HTTP 狀態碼轉成看得懂的原因。 */
    static String describeStatus(int status) {
        switch (status) {
            case 401: return "Tavily 金鑰錯誤或已作廢（401）";
            case 429: return "Tavily 請求太頻繁，請稍後再試（429）";
            case 432: case 433: return "Tavily 免費額度已用完（" + status + "）";
            default:
                if (status >= 500) return "Tavily 伺服器暫時故障（" + status + "）";
                return "Tavily 回傳錯誤（" + status + "）";
        }
    }
}
