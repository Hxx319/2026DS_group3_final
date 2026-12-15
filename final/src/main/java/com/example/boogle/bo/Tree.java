package com.example.boogle.bo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.function.Consumer;

import com.example.boogle.service.HTMLHandler;

/**
 * Tree：建立整棵樹，Root 為網站首頁。
 *
 * 負責：A（計分核心）    對應報告：3.3 Business Object › Tree
 */
public class Tree {
    // 網站名稱（搜尋結果沒有名稱時，用首頁標題）
    private final String name;
    // 首頁節點
    private final Node root;
    // 已加入的網址，避免重複或連回首頁
    private final Set<String> visited = new HashSet<>();
    // 只往下展開一層
    private int maxDepth = 1;
    // 首頁 + 最多 5 個子頁
    private int maxPages = 6;

    private final List<Keyword> keywords;

    public Tree(String name, String rootUrl, List<Keyword> keywords) {
        this.name = name;
        this.keywords = keywords;
        this.root = new Node(rootUrl, null, keywords);
        visited.add(rootUrl);
    }

    private Tree(String name, Node root) {
        this.name = name;
        this.root = root;
        this.keywords = root.getKeywords();
        visited.add(root.getUrl());
    }

    /** 只給 mock 模式和測試用：用已建好的節點組成一棵樹，不連網。請不要刪。 */
    public static Tree fixture(String name, Node root) {
        return new Tree(name, root);
    }

    /** 新增子節點；網址已在 visited 中就不加入，回傳 false。 */
    public boolean append(Node parent, Node child) {
        if (child == null || child.getUrl() == null || !visited.add(child.getUrl())) {
            return false;
        }
        parent.addChild(child);
        return true;
    }

    /** 以佇列做 BFS 展開子頁，最後呼叫 setCount()。 */
    public void buildTree(HTMLHandler h) {
        root.buildKeywords(h);

        Queue<Node> queue = new ArrayDeque<>();
        queue.offer(root);

        while (!queue.isEmpty() && visited.size() < maxPages) {
            Node current = queue.poll();
            if (current.getLevel() >= maxDepth) {
                continue;
            }

            // 先同時下載這一層會用到的子頁，再一頁一頁建節點（建節點時直接從快取拿，不用再等）
            List<String> toFetch = new ArrayList<>();
            for (String subUrl : current.getSubLinks()) {
                if (visited.size() + toFetch.size() >= maxPages) break;
                if (!visited.contains(subUrl) && !toFetch.contains(subUrl)) toFetch.add(subUrl);
            }
            h.prefetch(toFetch);

            for (String subUrl : current.getSubLinks()) {
                if (visited.size() >= maxPages) {
                    break;
                }
                Node child = new Node(subUrl, current, keywords);
                if (append(current, child)) {
                    child.buildKeywords(h);
                    queue.offer(child);
                }
            }
        }

        setCount();
    }

    /** 前序走訪。 */
    public void preOrderTraverse(Consumer<Node> visit) {
        preOrder(root, visit);
    }

    private void preOrder(Node node, Consumer<Node> visit) {
        if (node == null) return;
        visit.accept(node);
        for (Node child : node.getChildren()) {
            preOrder(child, visit);
        }
    }

    /** 後序走訪。 */
    public void postOrderTraverse(Consumer<Node> visit) {
        postOrder(root, visit);
    }

    private void postOrder(Node node, Consumer<Node> visit) {
        if (node == null) return;
        for (Node child : node.getChildren()) {
            postOrder(child, visit);
        }
        visit.accept(node);
    }

    /** 以後序走訪，由葉節點往上呼叫 calculateSum()。 */
    public void setCount() {
        postOrderTraverse(Node::calculateSum);
    }

    /** 網站總分 = root 的 sum。 */
    public double getScore() {
        return root.getSum();
    }

    /** ownScore 最高、最相關的一頁。 */
    public Node bestPage() {
        Node best = root;
        for (Node page : toList()) {
            if (page.ownScore() > best.ownScore()) {
                best = page;
            }
        }
        return best;
    }

    /** 某個關鍵字在這個網站各頁加起來出現幾次（實際次數，不受每頁 10 次上限影響）。 */
    public int mentionCount(String keywordName) {
        int total = 0;
        for (Node page : toList()) {
            for (Keyword k : page.getKeywords()) {
                if (k.getName().equals(keywordName)) total += k.getCount();
            }
        }
        return total;
    }

    /** 各頁找到的動物，來源標成這個網站的名稱。首頁是文章或新聞的網站不算。 */
    public List<Animal> getAnimals() {
        List<Animal> all = new ArrayList<>();
        if (root.isDiscountedArticle()) return all;
        for (Node page : toList()) {
            for (Animal a : page.getAnimals()) {
                a.setSource(name);
                all.add(a);
            }
        }
        return all;
    }

    /** 各頁裡最高的領養等級（0～3），給結果頁顯示提示用。 */
    public int getAdoptionLevel() {
        int level = 0;
        for (Node page : toList()) level = Math.max(level, page.getAdoptionLevel());
        return level;
    }

    /** 結果頁每個網站最多顯示幾張縮圖。 */
    public static final int PREVIEW_IMAGES = 4;

    /**
     * 結果頁的縮圖網址，最多 PREVIEW_IMAGES 張。只用來顯示，不影響分數與排名。
     * 依搜尋的物種挑圖（看圖片的 alt 文字與檔名）：
     *  1. 先放「看得出是要找的物種」的圖，例如搜貓時 alt 有「貓」或檔名有 cat
     *  2. 再放看不出物種的圖
     *  3. 看得出是「另一種」動物的圖不放，例如搜貓時不放 alt 寫「狗」的圖
     * 每一層都從最相關那一頁（bestPage）開始，再依前序走訪補其他頁，網址重複只留一張。
     */
    public List<String> getPreviewImages() {
        Set<Species> wanted = Species.wantedBy(keywords);
        List<Node> pages = new ArrayList<>();
        pages.add(bestPage());
        pages.addAll(toList());

        Set<String> matched = new LinkedHashSet<>();
        Set<String> unknown = new LinkedHashSet<>();
        for (Node page : pages) {
            for (HTMLHandler.PageImage img : page.getImages()) {
                Set<Species> shown = Species.mentionedIn(img.alt() + " " + fileName(img.url()));
                if (shown.isEmpty()) {
                    unknown.add(img.url());
                } else if (shown.stream().anyMatch(wanted::contains)) {
                    matched.add(img.url());
                }   // 只看得出是別的物種：不放
            }
        }
        List<String> result = new ArrayList<>();
        for (String url : matched) if (result.size() < PREVIEW_IMAGES) result.add(url);
        for (String url : unknown) if (result.size() < PREVIEW_IMAGES && !result.contains(url)) result.add(url);
        return result;
    }

    /** 網址最後一段（檔名），例如 .../pets/cat_01.jpg → cat_01.jpg。 */
    private static String fileName(String url) {
        String path = url.split("[?#]", 2)[0];
        return path.substring(path.lastIndexOf('/') + 1);
    }

    /** 前序走訪轉成 List，供前端顯示各頁明細。 */
    public List<Node> toList() {
        List<Node> list = new ArrayList<>();
        preOrderTraverse(list::add);
        return list;
    }

    public String getName() {
        return (name != null && !name.isBlank()) ? name : root.getName();
    }

    public Node getRoot() { return root; }
}