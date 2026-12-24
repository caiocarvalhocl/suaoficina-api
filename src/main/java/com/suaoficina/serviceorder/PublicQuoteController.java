package com.suaoficina.serviceorder;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/public/quotes/{token}")
public class PublicQuoteController {
    private final QuoteLinkService links;

    @GetMapping
    public PublicQuoteResponse get(@PathVariable String token) {
        return links.get(token);
    }

    @PostMapping("/approve")
    public PublicQuoteResponse approve(@PathVariable String token) {
        return links.decide(token, ServiceOrderDecisionType.APPROVED, null);
    }

    @PostMapping("/reject")
    public PublicQuoteResponse reject(@PathVariable String token,
                                      @Valid @RequestBody(required = false) ServiceOrderRejectionRequest body) {
        return links.decide(token, ServiceOrderDecisionType.REJECTED, body == null ? null : body.reason());
    }
}
