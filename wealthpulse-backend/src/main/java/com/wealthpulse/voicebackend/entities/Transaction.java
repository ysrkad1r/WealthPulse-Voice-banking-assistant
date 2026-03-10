package com.wealthpulse.voicebackend.entities;

import com.wealthpulse.voicebackend.model.TransactionType;
import jakarta.persistence.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "transactions")
@Data
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    private TransactionType type; // TRANSFER, ALIS_SATIS

    private BigDecimal amount; // Ne kadar?

    // Altın/Döviz alırken o anki kur neydi?
    private BigDecimal exchangeRate;

    // Hangi hesaptan çıktı?
    @ManyToOne
    @JoinColumn(name = "source_account_id")
    private Account sourceAccount;

    // Hangi hesaba girdi? (Opsiyonel, sadece alım satım veya transferde dolar)
    @ManyToOne
    @JoinColumn(name = "target_account_id")
    private Account targetAccount;

    private String description; // "Maaşım yatınca..." gibi notlar için

    private LocalDateTime transactionDate;

    @PrePersist
    protected void onCreate() {
        transactionDate = LocalDateTime.now();
    }
}