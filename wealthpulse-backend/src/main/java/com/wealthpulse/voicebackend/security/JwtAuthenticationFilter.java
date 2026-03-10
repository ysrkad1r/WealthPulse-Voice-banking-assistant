package com.wealthpulse.voicebackend.security; // Kendi paketine göre düzelt

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {

        final String authHeader = request.getHeader("Authorization");
        final String jwt;
        final String username;

        // 1. Kapı Kontrolü: "Authorization" başlığı yoksa veya "Bearer " ile başlamıyorsa, pas geç.
        // (Çünkü belki adam sadece Login sayfasına gidiyordur, bilet sormaya gerek yok)
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        // 2. Token'ı cımbızla al (İlk 7 karakter olan "Bearer " kısmını atıyoruz)
        jwt = authHeader.substring(7);

        // 3. Token'ın içinden kullanıcı adını çıkar (Bu işlem token sahteyse exception fırlatır)
        username = jwtService.extractUsername(jwt);

        // 4. Eğer isim boş değilse ve sistemde bu kişi henüz yetkilendirilmemişse (İlk kez kapıdan geçiyorsa)
        if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {

            // Veritabanından user'i buluyoruz
            UserDetails userDetails = this.userDetailsService.loadUserByUsername(username);

            // Token gerçekten bu adama mı ait ve süresi dolmamış mı?
            if (jwtService.isTokenValid(jwt, userDetails)) {

                // 5. Her şey mükemmelse, Spring Security'ye MÜHÜRLÜ PASAPORT veriyoruz.
                UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                        userDetails,
                        null,
                        userDetails.getAuthorities()
                );

                // İstek yapılan tarayıcı, IP adresi gibi ekstra detayları da karta işliyoruz
                authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

                // 6. Güvenlik odasına (Context) bu adamın kimliğini asıyoruz. Artık içerideki herkes bu adamın yetkili olduğunu biliyor.
                SecurityContextHolder.getContext().setAuthentication(authToken);
            }
        }

        // İşlem bitti, zincirdeki diğer filtrelere veya asıl API'ye gitmesine izin ver
        filterChain.doFilter(request, response);
    }
}