package com.pennypilot.controller;

import com.pennypilot.security.JwtService;
import com.pennypilot.security.LoginMfa;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class LoginMfaController {
    private final LoginMfa challenges;
    private final JwtService jwt;
    private final SessionController devices;
    public LoginMfaController(LoginMfa challenges,JwtService jwt,SessionController devices){
        this.challenges=challenges;this.jwt=jwt;this.devices=devices;}
    record Proof(@NotBlank String mfaToken,@NotBlank String code){}
    @PostMapping("/api/auth/mfa")
    public Map<String,String> complete(@Valid @RequestBody Proof input,HttpServletResponse response){
        var granted=challenges.complete(input.mfaToken(),input.code());
        if(granted==null)throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Authenticator challenge invalid, expired, or blocked");
        if("legacy".equals(granted.client()))return Map.of("accessToken",jwt.generateVerifiedToken(granted.user()),"tokenType","Bearer");
        return devices.issueVerified(granted.user(),granted.client(),response);
    }
}
