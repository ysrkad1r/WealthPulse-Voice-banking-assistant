package com.wealthpulse.voicebackend.controller; // Kendi paketine göre düzelt

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

@RestController
@RequestMapping("/api/test")
public class TestController {

    // Spring Security, Principal nesnesinin içine giriş yapan kullanıcının kimliğini otomatik koyar.
    // Bunu JwtAuthenticationFilter sınıfında "SecurityContextHolder" diyerek biz asmıştık hatırlarsan.
    @GetMapping("/hello")
    public ResponseEntity<String> sayHello(Principal principal) {
        String mesaj = "Tebrikler " + principal.getName() + "! Korumalı VIP odaya başarıyla girdin. Sistem seni tanıyor.";
        return ResponseEntity.ok(mesaj);
    }
}