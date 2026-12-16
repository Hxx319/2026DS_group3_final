package com.example.boogle;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "boogle.warmup=false")   // 測試時不要在背景爬網站
class BoogleApplicationTests {

	@Test
	void contextLoads() {
	}

}
