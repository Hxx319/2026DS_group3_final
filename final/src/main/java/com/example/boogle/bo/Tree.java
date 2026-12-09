package com.example.boogle.bo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import com.example.boogle.service.HTMLHandler;

/**
 * Tree：建立整棵樹，Root 為網站首頁。
 *
 * 負責：A（計分核心）    對應報告：3.3 Business Object › Tree
 *
 * TODO(A)
 *  [ ] append()：網址已在 visited 中就不加入，回傳 false
 *  [ ] buildTree()：用佇列做 BFS，深度 ≤ maxDepth、頁數 ≤ maxPages，最後呼叫 setCount()
 *  [ ] preOrderTraverse() / postOrderTraverse()：走訪整棵樹
 *  [ ] bestPage()：回傳 ownScore 最高的頁面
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
        // TODO(A)：先檢查 visited
        parent.addChild(child);
        return true;
    }

    /** 以佇列做 BFS 展開子頁，最後呼叫 setCount()。 */
    public void buildTree(HTMLHandler h) {
        // TODO(A)：目前只抓首頁；改成 BFS，用 append() 把 subLinks 加為子節點
        root.buildKeywords(h);
        setCount();
    }

    /** 前序走訪。 */
    public void preOrderTraverse(Consumer<Node> visit) {
        // TODO(A)：遞迴走訪子節點
        visit.accept(root);
    }

    /** 後序走訪。 */
    public void postOrderTraverse(Consumer<Node> visit) {
        // TODO(A)：先走訪子節點，再走訪自己
        visit.accept(root);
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
        // TODO(A)：從 toList() 找 ownScore 最高的頁面
        return root;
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
