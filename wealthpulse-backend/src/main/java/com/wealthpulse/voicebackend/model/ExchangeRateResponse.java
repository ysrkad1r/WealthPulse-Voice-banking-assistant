package com.wealthpulse.voicebackend.model;

import lombok.Data;
import java.math.BigDecimal;
import java.util.Map;

@Data
public class ExchangeRateResponse {
    private BigDecimal amount;
    private String base;
    private String date;
    private Map<String, BigDecimal> rates; // ex: "TRY": 32.50
}