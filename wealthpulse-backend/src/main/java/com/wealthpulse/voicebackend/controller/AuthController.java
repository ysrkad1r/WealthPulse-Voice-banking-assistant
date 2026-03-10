package com.wealthpulse.voicebackend.controller; // Kendi paketine göre düzelt

import com.wealthpulse.voicebackend.service.AuthenticationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    // Controller sadece Servis'i tanır. Başka hiçbir şey umrunda değildir.
    private final AuthenticationService authenticationService;

    public record LoginRequest(String username, String password) {}
    public record AuthResponse(String token) {}

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@RequestBody LoginRequest request) {
        return ResponseEntity.ok(authenticationService.authenticate(request));
    }
}