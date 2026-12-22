package com.example.boogle.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 網站部署到網路上時的保護（在本機執行、沒設定環境變數時都不會擋）：
 *  1. 密碼：設定 BOOGLE_PASSWORD 後，打開網站要先輸入密碼（使用者名稱隨意）
 *  2. Tavily 搜尋次數上限：見 SearchLimiter，數字由 BOOGLE_TAVILY_PER_HOUR、BOOGLE_TAVILY_PER_DAY 設定
 * /healthz 不檢查，給雲端主機確認網站是否還活著。
 */
@Component
public class AccessFilter implements Filter {

    private final String password;
    private final SearchLimiter limiter;

    public AccessFilter(@Value("${boogle.password:}") String password,
                        @Value("${boogle.tavily-per-hour:100}") int perHour,
                        @Value("${boogle.tavily-per-day:500}") int perDay) {
        this.password = password == null ? "" : password;
        this.limiter = new SearchLimiter(perHour, perDay);
    }

    @Override
    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest request = (HttpServletRequest) req;
        HttpServletResponse response = (HttpServletResponse) res;
        String path = request.getRequestURI();

        if (!"/healthz".equals(path) && !BasicAuth.accepts(request.getHeader("Authorization"), password)) {
            response.setHeader("WWW-Authenticate", "Basic realm=\"Boogle\", charset=\"UTF-8\"");
            reply(response, HttpServletResponse.SC_UNAUTHORIZED, "需要密碼才能使用 Boogle。");
            return;
        }

        // 每次搜尋都會呼叫 Tavily，所以都算次數；沒輸入關鍵字的不算
        String q = request.getParameter("q");
        if ("/search".equals(path) && q != null && !q.isBlank()) {
            SearchLimiter.Result r = limiter.tryAcquire(clientIp(request), System.currentTimeMillis());
            if (!r.allowed()) {
                reply(response, 429, r.reason());
                return;
            }
        }
        chain.doFilter(req, res);
    }

    /** 雲端主機前面有代理伺服器，真正的使用者 IP 在 X-Forwarded-For 的最後一個（前面的可能是使用者自己填的）。 */
    static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String[] parts = forwarded.split(",");
            return parts[parts.length - 1].trim();
        }
        return request.getRemoteAddr();
    }

    private static void reply(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("text/html; charset=UTF-8");
        String html = "<!DOCTYPE html><meta charset=\"UTF-8\"><title>Boogle</title>"
                + "<div style=\"font-family:sans-serif;max-width:560px;margin:80px auto;line-height:1.8\">"
                + "<h2>Boogle</h2><p>" + message + "</p><p><a href=\"/\">回首頁</a></p></div>";
        response.getOutputStream().write(html.getBytes(StandardCharsets.UTF_8));
    }
}
