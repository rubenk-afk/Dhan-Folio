package com.pennypilot.controller;

import com.pennypilot.service.FxTransferService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/fx/transfers")
public class FxTransferController {
    private final FxTransferService service;
    public FxTransferController(FxTransferService service){this.service=service;}
    @GetMapping public List<FxTransferService.Transfer> history(Authentication auth){return service.history((Long)auth.getPrincipal());}
    @GetMapping("/fees") public List<FxTransferService.FeeTotal> fees(@RequestParam int year,@RequestParam int month,Authentication auth){
        return service.monthlyFees((Long)auth.getPrincipal(),year,month);
    }
    @PostMapping public Map<String,Long> create(@RequestBody FxTransferService.Request request,Authentication auth){
        return Map.of("id",service.create((Long)auth.getPrincipal(),request));
    }
}
