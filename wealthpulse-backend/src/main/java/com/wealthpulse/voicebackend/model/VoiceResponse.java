package com.wealthpulse.voicebackend.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class VoiceResponse {
    private String message; // Örn: "İşleminiz başarıyla gerçekleşti."
}