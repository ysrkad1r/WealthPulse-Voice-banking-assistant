package com.wealthpulse.voicebackend.service; // Kendi paketine göre düzelt

import com.wealthpulse.voicebackend.controller.AuthController.LoginRequest; // DTO'larını ayrı pakete alabilirsin ileride
import com.wealthpulse.voicebackend.controller.AuthController.AuthResponse;
import com.wealthpulse.voicebackend.repository.UserRepository;
import com.wealthpulse.voicebackend.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthenticationService {

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final JwtService jwtService;

    // Sadece iş mantığı! HTTP ile ilgili hiçbir şey (ResponseEntity vs.) yok.
    public AuthResponse authenticate(LoginRequest request) {

        // 1. Şifre doğrulama
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.username(), request.password())
        );

        // 2. Kullanıcıyı bul
        var user = userRepository.findByUsername(request.username())
                .orElseThrow(() -> new RuntimeException("Kullanıcı bulunamadı"));

        // 3. Token üret
        var jwtToken = jwtService.generateToken(user);

        // 4. Cevabı dön
        return new AuthResponse(jwtToken);
    }
}