package com.agentic.orchestrator.chat;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Serves the Thymeleaf chat page. */
@Controller
public class UiController {

    @GetMapping("/")
    public String index() {
        return "index";
    }
}