package com.fundadvisor.common.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class UiController {

    @GetMapping("/")
    public String index() {
        return "index";
    }

    @GetMapping("/positions")
    public String positions() {
        return "redirect:/";
    }

    @GetMapping("/sim")
    public String sim() {
        return "sim";
    }

    @GetMapping("/review")
    public String review() {
        return "review";
    }

    @GetMapping("/insights")
    public String insights() {
        return "insights";
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    @GetMapping("/sectors")
    public String sectors() {
        return "sectors";
    }
}
