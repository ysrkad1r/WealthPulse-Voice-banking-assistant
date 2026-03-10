package com.wealthpulse.voicebackend.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class RedisService {

    private final StringRedisTemplate redisTemplate;

    // 3. IDEMPOTENCY KONTROLÜ (ÇİFT ÇEKİM ENGELLEYİCİ)
    public boolean isCommandAlreadyProcessed(String commandId) {
        if (commandId == null || commandId.isEmpty()) return false;

        String key = "CMD_" + commandId;

        // setIfAbsent: Eğer bu key Redis'te YOKSA, "PROCESSED" yaz ve 5 dakika sonra sil (TTL). Ve TRUE dön.
        // Eğer bu key Redis'te ZATEN VARSA, hiçbir şey yapma ve FALSE dön.
        Boolean isNewCommand = redisTemplate.opsForValue().setIfAbsent(key, "PROCESSED", 5, TimeUnit.MINUTES);

        // Eğer isNewCommand FALSE ise, bu komut daha önce işlenmiş demektir!
        return Boolean.FALSE.equals(isNewCommand);
    }

    // 1. DÖVİZ KURU KAYDET (SET)
    // Örn: Key="RATE_USD", Value="35.50"
    public void saveExchangeRate(String currency, BigDecimal rate) {
        String key = "RATE_" + currency.toUpperCase();
        redisTemplate.opsForValue().set(key, rate.toString());

        System.out.println("💾 [REDIS] Kur Güncellendi: " + currency + " -> " + rate);
    }

    // 2. DÖVİZ KURU OKU (GET)
    public BigDecimal getExchangeRate(String currency) {
        String key = "RATE_" + currency.toUpperCase();
        String value = redisTemplate.opsForValue().get(key);

        if (value == null) {
            System.err.println("⚠️ [REDIS] Kur bulunamadı: " + currency);
            return null;
        }

        return new BigDecimal(value);
    }
}