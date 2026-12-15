package com.example.boogle.web;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * 判斷瀏覽器送來的 HTTP Basic 驗證有沒有帶對密碼（使用者名稱不檢查，填什麼都可以）。
 * 與 PasswordFilter 分開，方便不用啟動伺服器就能測試。
 */
public final class BasicAuth {
    private BasicAuth() {}

    /** authorization 是 HTTP 標頭 "Authorization" 的值，例如 "Basic Ym9vZ2xlOjEyMzQ="。 */
    public static boolean accepts(String authorization, String password) {
        if (password == null || password.isEmpty()) return true;          // 沒設定密碼：不保護
        if (authorization == null || !authorization.regionMatches(true, 0, "Basic ", 0, 6)) return false;
        String decoded;
        try {
            decoded = new String(Base64.getDecoder().decode(authorization.substring(6).trim()), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return false;
        }
        int colon = decoded.indexOf(':');
        if (colon < 0) return false;
        byte[] given = decoded.substring(colon + 1).getBytes(StandardCharsets.UTF_8);
        // 固定時間比對，避免從回應時間猜出密碼
        return MessageDigest.isEqual(given, password.getBytes(StandardCharsets.UTF_8));
    }
}
