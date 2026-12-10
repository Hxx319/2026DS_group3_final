package com.example.boogle.bo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;


import org.junit.jupiter.api.Test;

/** A 的驗收測試：BoManager 排名。 */

class BoManagerTest {

    private static Tree site(String name, double total) {
        Node root = Node.fixture(name, "http://" + name + "/", null,
                List.of(Keyword.fixture("送養", 2.0, (int) total)), total);
        return Tree.fixture(name, root);
    }

    @Test
    void getBoSortsByScoreDescending() {
        BoManager m = new BoManager();
        m.add(site("b", 5));
        m.add(site("a", 20));
        m.add(site("c", 1));
        m.add(site("d", 12));
        List<Tree> ranking = m.getBo();
        assertEquals("a", ranking.get(0).getName());
        assertEquals("d", ranking.get(1).getName());
        assertEquals("b", ranking.get(2).getName());
        assertEquals("c", ranking.get(3).getName());
    }

    @Test
    void clearRemovesPreviousResults() {
        BoManager m = new BoManager();
        m.add(site("a", 3));
        m.clear();
        assertEquals(0, m.getBo().size());
    }
   @Test
    void getBoBreaksTiesByBestPageOwnScore() {
        // 站點 X：總分 10，首頁 ownScore 只有 2，子頁 ownScore 為 8（全站最高單頁 8 分）
        Node rootX = Node.fixture("x", "http://x/", null,
                List.of(Keyword.fixture("送養", 2.0, 1)), 10.0);
        Node.fixture("x-sub", "http://x/sub", rootX,
                List.of(Keyword.fixture("送養", 2.0, 4)), 16.0);

        // 站點 Y：總分同樣 10，首頁 ownScore 高達 10（全站最高單頁 10 分 > 8 分）
        Node rootY = Node.fixture("y", "http://y/", null,
                List.of(Keyword.fixture("送養", 2.0, 5)), 10.0);

        BoManager m = new BoManager();
        m.add(Tree.fixture("x", rootX));
        m.add(Tree.fixture("y", rootY));

        List<Tree> ranking = m.getBo();
        assertEquals("y", ranking.get(0).getName());
        assertEquals("x", ranking.get(1).getName());
    }
}
