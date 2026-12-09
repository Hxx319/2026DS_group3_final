package com.example.boogle.controller;

import com.example.boogle.service.TavilySearchService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Map;

@Controller
public class SearchController {

    private final TavilySearchService searchService;

    public SearchController(TavilySearchService searchService) {
        this.searchService = searchService;
    }

    @GetMapping("/")
    public String home() {
        return "index";
    }

    @GetMapping("/search")
    public String search(@RequestParam(defaultValue = "") String q, Model model) {
        model.addAttribute("q", q);

        if (q.isBlank()) {
            return "index";
        }

        try {
            Map<String, String> results = searchService.search(q);
            model.addAttribute("results", results);
        } catch (Exception e) {
            model.addAttribute("error", "搜尋時發生問題，請稍後再試。");
        }
        return "result";
    }
}