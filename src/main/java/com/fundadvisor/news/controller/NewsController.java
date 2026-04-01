package com.fundadvisor.news.controller;

import com.fundadvisor.news.dto.NewsResponse;
import com.fundadvisor.news.service.NewsService;
import com.fundadvisor.security.CurrentUserProvider;
import com.fundadvisor.user.entity.UserEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/news")
public class NewsController {
    private final NewsService newsService;
    private final CurrentUserProvider currentUserProvider;

    public NewsController(NewsService newsService, CurrentUserProvider currentUserProvider) {
        this.newsService = newsService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public NewsResponse getNews(HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return newsService.list(user);
    }
}
