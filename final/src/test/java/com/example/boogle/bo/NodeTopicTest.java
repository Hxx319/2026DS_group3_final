package com.example.boogle.bo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

/** 搜「iphone18」這類題目字：要同一頁同時提到 iphone18 和貓狗才照常計分。 */
class NodeTopicTest {

    private static List<Keyword> counted(int topic, int dog) {
        return List.of(Keyword.fixture("iphone18", 3, topic), Keyword.fixture("狗", 1, dog), Keyword.fixture("貓", 1, 0));
    }

    @Test
    void bothMentionedScoresNormally() {
        assertEquals(1.0, Node.topicFactor(counted(2, 5)));
    }

    @Test
    void onlyOneSideIsDiscounted() {
        assertEquals(Node.TOPIC_ALONE_FACTOR, Node.topicFactor(counted(4, 0)));   // 只講手機
        assertEquals(Node.TOPIC_ALONE_FACTOR, Node.topicFactor(counted(0, 9)));   // 只講狗
    }

    @Test
    void normalSearchesAreUnaffected() {
        assertEquals(1.0, Node.topicFactor(List.of(Keyword.fixture("領養", 1, 0), Keyword.fixture("狗", 1, 3))));
    }
}
