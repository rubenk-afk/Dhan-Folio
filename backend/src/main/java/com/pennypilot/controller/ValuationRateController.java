package com.pennypilot.controller;

import com.pennypilot.service.ValuationRateService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/fx/valuation-rates")
public class ValuationRateController {
    private final ValuationRateService service;
    public ValuationRateController(ValuationRateService service){this.service=service;}
    @GetMapping public List<ValuationRateService.Rate> history(Authentication auth){
        return service.history((Long)auth.getPrincipal());
    }
    @PostMapping public Map<String,Long> record(Authentication auth,@RequestBody ValuationRateService.Submit input){
        return Map.of("id",service.record((Long)auth.getPrincipal(),input));
    }
}
