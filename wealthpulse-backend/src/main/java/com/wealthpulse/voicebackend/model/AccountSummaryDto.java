package com.wealthpulse.voicebackend.model;

import java.math.BigDecimal;
import java.util.Map;

public record AccountSummaryDto(
        Map<String, BigDecimal> balances,
        Map<String, BigDecimal> exchangeRates
) {}