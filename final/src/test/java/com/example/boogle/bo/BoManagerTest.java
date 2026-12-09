package com.example.boogle.bo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/** A 的驗收測試：BoManager 排名。 */
@Disabled("A：完成 BoManager.getBo() 後刪掉這行")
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
}
