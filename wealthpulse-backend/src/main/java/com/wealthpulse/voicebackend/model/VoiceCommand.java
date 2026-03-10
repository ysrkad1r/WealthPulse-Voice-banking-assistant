package com.wealthpulse.voicebackend.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import java.math.BigDecimal;

@Data
public class VoiceCommand {

    @JsonProperty("islem_tipi")
    private String operationType;

    @JsonProperty("kaynak_hesap_tipi")
    private String sourceCurrency; // TRY, USD, XAU...

    @JsonProperty("hedef_hesap_tipi")
    private String targetCurrency; // TRY, USD, XAU...

    @JsonProperty("islem_miktari")
    private BigDecimal amount;

    @JsonProperty("miktar_cinsi")
    private String amountCurrency; // Kullanıcının söylediği birim (TRY mi, USD mi?)

    @JsonProperty("hepsi_modu")
    private boolean sellAllMode; // "Tümünü sat" flag'i

    @JsonProperty("alici_isim")
    private String recipientName;

    @JsonProperty("token")
    private String token;

    @JsonProperty("command_id")
    private String commandId;

    @JsonProperty("birakilacak_bakiye")
    private BigDecimal remainingBalance;

    @JsonProperty("asistan_cevabi")
    private String assistantResponse;
}