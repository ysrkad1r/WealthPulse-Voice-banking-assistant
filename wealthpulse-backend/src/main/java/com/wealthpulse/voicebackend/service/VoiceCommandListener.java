package com.wealthpulse.voicebackend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wealthpulse.voicebackend.model.VoiceCommand;
import com.wealthpulse.voicebackend.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VoiceCommandListener {

    private final ObjectMapper objectMapper;
    private final BankingService bankingService;
    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;
    private final RedisService redisService;

    @RabbitListener(queues = "ai_voice_commands")
    public void listen(String message) {
        try {
            System.out.println("🎧 [RABBITMQ] Ham Mesaj: " + message);

            // 1. Türkçe JSON'u Java Nesnesine çevir
            VoiceCommand command = objectMapper.readValue(message, VoiceCommand.class);
            String commandId = command.getCommandId();

            if (redisService.isCommandAlreadyProcessed(commandId)) {
                System.err.println("⏳ [REDIS BLOKAJI] Tekrarlayan istek engellendi! Fiş No: " + commandId);
                return; // İŞLEMİ ANINDA ÇÖPE AT!
            }

            String token = command.getToken();

            if (token == null || token.isBlank()) {
                System.err.println("❌ GÜVENLİK İHLALİ: Mesajda token bulunamadı! İşlem reddedildi.");
                return; // Metodu sonlandır, işlemi iptal et
            }

            // Token'dan kullanıcı adını (username) çıkar
            String username = jwtService.extractUsername(token);

            // Kullanıcıyı veritabanından bul
            UserDetails userDetails = userDetailsService.loadUserByUsername(username);

            // Token gerçekten bu kullanıcıya mı ait ve süresi geçerli mi?
            if (jwtService.isTokenValid(token, userDetails)) {
                System.out.println("✅ Kimlik Doğrulandı! Komut sahibi: " + username);

                // GÜVENLİK BAŞARILI: Asıl bankacılık işlemini tetikle
                // NOT: İlerleyen aşamalarda bankingService'e işlemi KİMİN (username)
                // yaptığını da göndermemiz gerekecek. Şimdilik mevcut metodunu çağırıyoruz.
                bankingService.processCommand(command, username);

            } else {
                System.err.println("❌ GÜVENLİK İHLALİ: Token geçersiz veya süresi dolmuş! İşlem reddedildi.");
            }

        } catch (Exception e) {
            // Eğer JWT imzası sahteyse (hacker kendi token'ını üretmişse) jwtService direkt exception fırlatır ve buraya düşer.
            System.err.println("❌ Mesaj işlenirken veya token doğrulanırken hata oluştu: Bozuk/Sahte Token!" + e.getMessage());
            e.printStackTrace();
        }
    }
}