package com.fundadvisor.review.controller;

import com.fundadvisor.review.dto.YesterdayTradeReviewResponse;
import com.fundadvisor.review.service.TradeReviewService;
import com.fundadvisor.security.CurrentUserProvider;
import com.fundadvisor.user.entity.UserEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/review")
public class TradeReviewController {
    private final TradeReviewService tradeReviewService;
    private final CurrentUserProvider currentUserProvider;

    public TradeReviewController(TradeReviewService tradeReviewService,
                                 CurrentUserProvider currentUserProvider) {
        this.tradeReviewService = tradeReviewService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/yesterday-human-vs-ai")
    public YesterdayTradeReviewResponse reviewYesterday(HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return tradeReviewService.reviewYesterday(user);
    }
}
