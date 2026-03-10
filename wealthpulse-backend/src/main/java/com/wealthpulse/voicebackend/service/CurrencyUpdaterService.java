package com.wealthpulse.voicebackend.service;

import com.wealthpulse.voicebackend.model.ExchangeRateResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Random;

@Service
@RequiredArgsConstructor
public class CurrencyUpdaterService {

    private final RedisService redisService;
    private final RestTemplate restTemplate;

    // Frankfurter API (Ücretsiz): USD'nin TRY karşılığı
    private final String USD_API_URL = "https://api.frankfurter.app/latest?from=USD&to=TRY";

    // Frankfurter API (Ücretsiz): EUR'nun TRY karşılığı
    private final String EUR_API_URL = "https://api.frankfurter.app/latest?from=EUR&to=TRY";

    // 1 Dakikada bir çalış (60.000 ms)
    @Scheduled(fixedRate = 60000)
    public void updateRates() {
        System.out.println("🌍 [CANLI KUR] Piyasalar kontrol ediliyor...");

        updateUSD();
        updateEUR();
        updateGoldSimulation(); // Altın API'si paralı olduğu için simüle ediyoruz
    }

    private void updateUSD() {
        try {
            // API'ye İstek At
            ExchangeRateResponse response = restTemplate.getForObject(USD_API_URL, ExchangeRateResponse.class);

            if (response != null && response.getRates().containsKey("TRY")) {
                BigDecimal rate = response.getRates().get("TRY");
                redisService.saveExchangeRate("USD", rate);
            }
        } catch (Exception e) {
            System.err.println("❌ USD güncellenemedi: " + e.getMessage());
        }
    }

    private void updateEUR() {
        try {
            ExchangeRateResponse response = restTemplate.getForObject(EUR_API_URL, ExchangeRateResponse.class);

            if (response != null && response.getRates().containsKey("TRY")) {
                BigDecimal rate = response.getRates().get("TRY");
                redisService.saveExchangeRate("EUR", rate);
            }
        } catch (Exception e) {
            System.err.println("❌ EUR güncellenemedi: " + e.getMessage());
        }
    }

    // Altın için küçük bir yapay zeka :)
    // Mevcut değeri alıp %0.5 aşağı veya yukarı oynatır.
    private void updateGoldSimulation() {
        BigDecimal currentGold = redisService.getExchangeRate("XAU");
        if (currentGold == null) currentGold = new BigDecimal("7000.00");

        // -15 TL ile +15 TL arasında rastgele değişim
        double change = (new Random().nextDouble() * 30) - 15;
        BigDecimal newPrice = currentGold.add(BigDecimal.valueOf(change)).setScale(2, RoundingMode.HALF_UP);

        redisService.saveExchangeRate("XAU", newPrice);
    }
}