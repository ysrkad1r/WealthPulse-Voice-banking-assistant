package com.wealthpulse.voicebackend.controller;

import com.wealthpulse.voicebackend.model.AccountSummaryDto;
import com.wealthpulse.voicebackend.service.BankingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

@RestController
@RequestMapping("/api/accounts")
@RequiredArgsConstructor
public class AccountController {

    private final BankingService bankingService;

    // Sadece token'ı olanlar bu metoda girebilir (JwtAuthenticationFilter sayesinde)
    @GetMapping("/summary")
    public ResponseEntity<AccountSummaryDto> getMySummary(Principal principal) {
        // Principal, filtredeki SecurityContext'ten o anki kullanıcının adını otomatik çeker
        String username = principal.getName();

        AccountSummaryDto summary = bankingService.getAccountSummary(username);
        return ResponseEntity.ok(summary);
    }
}