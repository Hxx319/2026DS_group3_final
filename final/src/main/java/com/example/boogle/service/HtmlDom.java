package com.example.boogle.service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * HtmlDom：把 HTML 原始碼建成一棵樹（DOM tree），給 AnimalFinder 找動物卡片用。
 *
 * 資料結構：
 *  - 用「堆疊」建樹：遇到開始標籤就建節點、接到堆疊頂端節點的子節點，再把它推進堆疊；
 *    遇到結束標籤就一路 pop 到對應的節點。<img>、<br> 這類不會有結束標籤的元素不推進堆疊。
 *  - 網頁常有沒關好的標籤：結束標籤找不到對應的開始標籤就忽略；
 *    <li>、<p>、<option>、<tr>、<td> 遇到同名的新標籤時，自動把前一個關掉。
 *  - <script>、<style> 的內容整段跳過，註解也跳過。
 */
public final class HtmlDom {

    /** 樹上的一個節點：元素（tag 是小寫標籤名）或文字（tag 是 "#text"）。 */
    public static final class Node {
        public final String tag;
        public final Map<String, String> attrs;
        public final List<Node> children = new ArrayList<>();
        public final Node parent;
        final String text;   // 只有文字節點有

        Node(String tag, Map<String, String> attrs, Node parent, String text) {
            this.tag = tag;
            this.attrs = attrs;
            this.parent = parent;
            this.text = text;
        }

        public boolean isText()           { return "#text".equals(tag); }
        public String attr(String name)   { return attrs == null ? null : attrs.get(name); }

        /** 這個節點底下所有文字，連續空白縮成一個。 */
        public String text() {
            StringBuilder sb = new StringBuilder();
            collectText(this, sb);
            return sb.toString().replaceAll("\\s+", " ").trim();
        }

        private static void collectText(Node n, StringBuilder sb) {
            // 用堆疊做深度優先走訪（不用遞迴，很深的網頁也不會 StackOverflow）
            Deque<Node> stack = new ArrayDeque<>();
            stack.push(n);
            while (!stack.isEmpty()) {
                Node cur = stack.pop();
                if (cur.isText()) {
                    sb.append(cur.text).append(' ');
                } else {
                    for (int i = cur.children.size() - 1; i >= 0; i--) stack.push(cur.children.get(i));
                }
            }
        }

        /** 深度優先找出底下所有指定標籤的元素（包含自己）。 */
        public List<Node> find(String tagName) {
            List<Node> found = new ArrayList<>();
            Deque<Node> stack = new ArrayDeque<>();
            stack.push(this);
            while (!stack.isEmpty()) {
                Node cur = stack.pop();
                if (tagName.equals(cur.tag)) found.add(cur);
                for (int i = cur.children.size() - 1; i >= 0; i--) stack.push(cur.children.get(i));
            }
            return found;
        }
    }

    private HtmlDom() {}

    /** 沒有結束標籤的元素。 */
    private static final Set<String> VOID = Set.of(
            "area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "source", "track", "wbr");
    /** 遇到同名新標籤就自動關掉前一個的元素。 */
    private static final Set<String> AUTO_CLOSE = Set.of("li", "p", "option", "tr", "td", "th", "dt", "dd");
    /** 內容整段跳過的元素。 */
    private static final Set<String> RAW = Set.of("script", "style", "noscript", "template");

    private static final Pattern TAG = Pattern.compile("<(/?)([a-zA-Z][a-zA-Z0-9:-]*)([^>]*)>");
    private static final Pattern ATTR = Pattern.compile(
            "([a-zA-Z_:][a-zA-Z0-9_:.-]*)(?:\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+)))?");

    /** 把 HTML 建成樹，回傳根節點（標籤名 "#root"）。 */
    public static Node parse(String html) {
        Node root = new Node("#root", Map.of(), null, null);
        if (html == null || html.isEmpty()) return root;
        String src = html.replaceAll("(?s)<!--.*?-->", " ").replaceAll("(?is)<!\\[CDATA\\[.*?]]>", " ");
        // 找 </script> 用；先轉一次小寫，不要每次都轉（長度不同時就不用，改成逐一比對）
        String lower = src.toLowerCase(java.util.Locale.ROOT);
        if (lower.length() != src.length()) lower = null;
        Deque<Node> stack = new ArrayDeque<>();
        stack.push(root);

        Matcher m = TAG.matcher(src);
        int pos = 0;
        while (m.find(pos)) {
            addText(stack.peek(), src.substring(pos, m.start()));
            pos = m.end();
            boolean closing = !m.group(1).isEmpty();
            String tag = m.group(2).toLowerCase();
            String rest = m.group(3);

            if (closing) {
                closeTo(stack, tag);
                continue;
            }
            if (RAW.contains(tag)) {                          // 跳到 </script> 之後
                int end = lower != null ? lower.indexOf("</" + tag, pos) : indexOfIgnoreCase(src, "</" + tag, pos);
                if (end < 0) break;
                int gt = src.indexOf('>', end);
                pos = gt < 0 ? src.length() : gt + 1;
                continue;
            }
            if (AUTO_CLOSE.contains(tag) && tag.equals(stack.peek().tag)) stack.pop();
            Node node = new Node(tag, parseAttrs(rest), stack.peek(), null);
            stack.peek().children.add(node);
            boolean selfClosing = rest.trim().endsWith("/");
            if (!VOID.contains(tag) && !selfClosing) stack.push(node);
        }
        addText(stack.peek(), src.substring(pos));
        return root;
    }

    private static int indexOfIgnoreCase(String s, String what, int from) {
        for (int i = from; i + what.length() <= s.length(); i++) {
            if (s.regionMatches(true, i, what, 0, what.length())) return i;
        }
        return -1;
    }

    /** 一路 pop 到同名的元素；堆疊裡沒有這個元素就忽略這個結束標籤。 */
    private static void closeTo(Deque<Node> stack, String tag) {
        boolean open = false;
        for (Node n : stack) {
            if (tag.equals(n.tag)) { open = true; break; }
        }
        if (!open) return;
        while (stack.size() > 1) {
            Node popped = stack.pop();
            if (tag.equals(popped.tag)) return;
        }
    }

    private static void addText(Node parent, String raw) {
        if (raw.isBlank()) return;
        String t = decode(raw);
        if (!t.isBlank()) parent.children.add(new Node("#text", null, parent, t));
    }

    private static Map<String, String> parseAttrs(String s) {
        Map<String, String> attrs = new HashMap<>();
        Matcher a = ATTR.matcher(s);
        while (a.find()) {
            String v = a.group(2) != null ? a.group(2) : a.group(3) != null ? a.group(3) : a.group(4);
            attrs.putIfAbsent(a.group(1).toLowerCase(), v == null ? "" : decode(v));
        }
        return attrs;
    }

    private static final Pattern ENTITY = Pattern.compile("&(#x[0-9a-fA-F]+|#\\d+|amp|lt|gt|quot|apos|nbsp);");

    /** 常見的 HTML 字元實體（&amp;、&#8226;…）換回文字。 */
    static String decode(String s) {
        if (s.indexOf('&') < 0) return s;
        Matcher m = ENTITY.matcher(s);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String e = m.group(1);
            String r;
            try {
                r = switch (e) {
                    case "amp" -> "&";
                    case "lt" -> "<";
                    case "gt" -> ">";
                    case "quot" -> "\"";
                    case "apos" -> "'";
                    case "nbsp" -> " ";
                    default -> new String(Character.toChars(e.startsWith("#x")
                            ? Integer.parseInt(e.substring(2), 16) : Integer.parseInt(e.substring(1))));
                };
            } catch (IllegalArgumentException ex) {
                r = m.group();
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(r));
        }
        m.appendTail(sb);
        return sb.toString();
    }
}
