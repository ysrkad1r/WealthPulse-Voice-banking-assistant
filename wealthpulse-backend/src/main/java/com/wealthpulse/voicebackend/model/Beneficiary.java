package com.wealthpulse.voicebackend.model;

import com.wealthpulse.voicebackend.entities.User;
import jakarta.persistence.*;
import lombok.Data;

@Entity
@Table(name = "beneficiaries")
@Data
public class Beneficiary {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Sesli komutta söylediğin isim (Örn: "Ev Sahibi", "Ahmet", "Babam")
    private String nickname;

    // Paranın gideceği asıl hedef hesap numarası (IBAN)
    @Column(nullable = false)
    private String targetAccountNumber;

    // Bu kayıt kime ait? (Senin rehberin başkasını ilgilendirmez)
    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User owner;

}
