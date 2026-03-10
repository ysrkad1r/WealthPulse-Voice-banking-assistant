package com.wealthpulse.voicebackend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wealthpulse.voicebackend.entities.Account;
import com.wealthpulse.voicebackend.entities.Transaction;
import com.wealthpulse.voicebackend.entities.User;
import com.wealthpulse.voicebackend.model.*;
import com.wealthpulse.voicebackend.repository.AccountRepository;
import com.wealthpulse.voicebackend.repository.BeneficiaryRepository;
import com.wealthpulse.voicebackend.repository.TransactionRepository;
import com.wealthpulse.voicebackend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class BankingService {

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final UserRepository userRepository;
    private final BeneficiaryRepository beneficiaryRepository;
    private final RedisService redisService;

    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;

    /**
     * RabbitMQ'dan gelen emri işleyen ana metot
     */
    @Transactional // Hata olursa işlemi geri al (Rollback)
    public void processCommand(VoiceCommand command ,String username) {
        System.out.println("⚙️ [SERVICE] İşlem Başlatılıyor: " + command.getOperationType());

        User user = userRepository.findByUsername(username).orElseThrow(() -> new RuntimeException("Kullanıcı bulunamadı!"));

        switch (command.getOperationType()) {
            case "VARLIK_ALIS_SATIS":
                executeBuySell(user, command);
                break;
            case "PARA_TRANSFERI":
                executeTransfer(user, command);
                break;
            case "BAKIYE_SORGULAMA":
                checkBalance(user, command);
                break;
            case "SOHBET":
                System.out.println("💬 [SOHBET MODU] Asistan cevap veriyor...");
                sendResponse(command.getAssistantResponse());
                break;
            default:
                System.out.println("❌ Bilinmeyen işlem tipi: " + command.getOperationType());
        }
    }

    // Alım-Satım Mantığı (TRY -> USD veya TRY -> ALTIN)
    @Transactional
    public void executeBuySell(User user, VoiceCommand command) {
        // 1. Hesapları ve Kuru Getir
        Currency sourceCurr = Currency.valueOf(command.getSourceCurrency());
        Currency targetCurr = Currency.valueOf(command.getTargetCurrency());

        Account sourceAccount = getAccountOrThrow(user, sourceCurr);
        Account targetAccount = getAccountOrThrow(user, targetCurr);

        BigDecimal exchangeRate = getExchangeRate(sourceCurr, targetCurr);

        // 2. Hesaplardan Düşecek (Debit) ve Eklenecek (Credit) Tutarları Belirle
        BigDecimal amountToDebit;
        BigDecimal amountToCredit;

        // Eğer kullanıcı "Hesabımda X lira kalsın" dediyse
        if (command.getRemainingBalance() != null && command.getRemainingBalance().compareTo(BigDecimal.ZERO) > 0) {

            // Mantık: Mevcut Bakiye - Bırakılmak İstenen Bakiye = İşleme Girecek Para
            BigDecimal availableToSpend = sourceAccount.getBalance().subtract(command.getRemainingBalance());

            if (availableToSpend.compareTo(BigDecimal.ZERO) <= 0) {
                throw new RuntimeException("Hesabınızda bırakmak istediğiniz tutardan daha fazla veya eşit para bulunmuyor!");
            }

            amountToDebit = availableToSpend;
            amountToCredit = convertCurrency(amountToDebit, sourceCurr, targetCurr, exchangeRate);

        }

        else if (command.isSellAllMode()) {
            // SENARYO: "Hepsini Sat" -> Kaynak hesabı boşalt
            amountToDebit = sourceAccount.getBalance();
            amountToCredit = convertCurrency(amountToDebit, sourceCurr, targetCurr, exchangeRate);
        } else {
            // SENARYO: Belirli Miktar -> Birime göre hesapla
            BigDecimal reqAmount = command.getAmount();
            String reqUnit = command.getAmountCurrency(); // Kullanıcının telaffuz ettiği birim

            if (reqUnit.equals(sourceCurr.name())) {
                // Kaynak Bazlı (Örn: "100 Dolar Sat" -> Kaynak: USD, Birim: USD)
                amountToDebit = reqAmount;
                amountToCredit = convertCurrency(amountToDebit, sourceCurr, targetCurr, exchangeRate);
            } else {
                // Hedef Bazlı (Örn: "100 TL'lik Dolar Sat" -> Kaynak: USD, Birim: TRY)
                // Hedef hesaba girmesi istenen net tutar bellidir.
                amountToCredit = reqAmount;
                amountToDebit = calculateDebitFromCredit(reqAmount, sourceCurr, targetCurr, exchangeRate);
            }
        }

        // 3. Bakiye Kontrolü
        if (sourceAccount.getBalance().compareTo(amountToDebit) < 0) {
            String msg = "\"Yetersiz bakiye. İşleminiz gerçekleştirilemedi.\"";
            sendResponse(msg);
            throw new RuntimeException(msg);
        }

        // 4. Transferi Gerçekleştir
        sourceAccount.setBalance(sourceAccount.getBalance().subtract(amountToDebit));
        targetAccount.setBalance(targetAccount.getBalance().add(amountToCredit));

        accountRepository.save(sourceAccount);
        accountRepository.save(targetAccount);

        // 5. Kayıt ve Bildirim
        saveTransaction(sourceAccount, targetAccount, amountToDebit, exchangeRate, TransactionType.VARLIK_ALIS_SATIS);

        String responseMsg = String.format("İşlem başarılı. %s %s karşılığında, %s %s alındı.",
                amountToDebit, sourceCurr, amountToCredit, targetCurr);
        sendResponse(responseMsg);
    }

    // --- YARDIMCI METOTLAR (Kod tekrarını önlemek için) ---

    private Account getAccountOrThrow(User user, Currency currency) {
        return accountRepository.findByUserId(user.getId()).stream()
                .filter(acc -> acc.getCurrency() == currency)
                .findFirst()
                .orElseThrow(() -> new RuntimeException("Hesap bulunamadı: " + currency));
    }

    private BigDecimal getExchangeRate(Currency source, Currency target) {
        if (source == target) return BigDecimal.ONE;

        // TRY -> Yabancı (Alış) ise Hedefin kurunu al (USD kaç TL?)
        // Yabancı -> TRY (Satış) ise Kaynağın kurunu al
        String key = (source == Currency.TRY) ? target.name() : source.name();

        BigDecimal rate = redisService.getExchangeRate(key);
        if (rate == null) throw new RuntimeException("Kur bilgisi alınamadı: " + key);
        return rate;
    }

    // Parayı çevirir (Çarpma veya Bölme)
    private BigDecimal convertCurrency(BigDecimal amount, Currency from, Currency to, BigDecimal rate) {
        if (from == Currency.TRY) {
            // TL verip Döviz alıyoruz -> BÖL (3500 TL / 35 Kur = 100 USD)
            return amount.divide(rate, 2, RoundingMode.HALF_DOWN);
        } else {
            // Döviz verip TL alıyoruz -> ÇARP (100 USD * 35 Kur = 3500 TL)
            return amount.multiply(rate);
        }
    }

    // Hedeflenen tutara ulaşmak için ne kadar kaynak gerektiğini hesaplar
    private BigDecimal calculateDebitFromCredit(BigDecimal targetAmount, Currency from, Currency to, BigDecimal rate) {
        if (from == Currency.TRY) {
            // Hedef Döviz belli (100 USD almak istiyorum), kaç TL çıkar? -> ÇARP
            return targetAmount.multiply(rate);
        } else {
            // Hedef TL belli (100 TL almak istiyorum), kaç Dolar bozdurmalıyım? -> BÖL
            return targetAmount.divide(rate, 4, RoundingMode.HALF_DOWN);
        }
    }

    private void saveTransaction(Account src, Account dest, BigDecimal amt, BigDecimal rate, TransactionType type) {
        Transaction tx = new Transaction();
        tx.setSourceAccount(src);
        tx.setTargetAccount(dest);
        tx.setAmount(amt);
        tx.setExchangeRate(rate);
        tx.setType(type);
        tx.setDescription(type.name());
        transactionRepository.save(tx);
    }

    private void executeTransfer(User sender, VoiceCommand command) {
        String nickname = command.getRecipientName(); // "Ahmet"

        System.out.println("🔄 [TRANSFER] Rehberde aranıyor: " + nickname);

        // 1. GÜVENLİ ARAMA: Sadece kullanıcının kendi kayıtlı alıcılarına bak!
        Beneficiary beneficiary = beneficiaryRepository.findByOwnerAndNicknameIgnoreCase(sender, nickname)
                .orElseThrow(() -> new RuntimeException("Kayıtlı alıcılarınızda '" + nickname + "' bulunamadı!"));

        // 2. Hedef Hesabı Bul (IBAN/Hesap No üzerinden)
        Account targetAccount = accountRepository.findByAccountNumber(beneficiary.getTargetAccountNumber())
                .orElseThrow(() -> new RuntimeException("Hedef hesap numarası sistemde bulunamadı!"));

        Account senderAccount = accountRepository.findByUserId(sender.getId()).stream()
                .filter(a -> a.getCurrency() == Currency.TRY)
                .findFirst()
                .orElseThrow(() -> new RuntimeException("TRY Hesabınız yok!"));

        // ==========================================
        // YENİ: DİNAMİK TRANSFER MİKTARI HESAPLAMA
        // ==========================================
        BigDecimal amountToTransfer;

        // Senaryo 1: "Hesabımda X lira kalsın, kalanını gönder"
        if (command.getRemainingBalance() != null && command.getRemainingBalance().compareTo(BigDecimal.ZERO) > 0) {
            amountToTransfer = senderAccount.getBalance().subtract(command.getRemainingBalance());

            if (amountToTransfer.compareTo(BigDecimal.ZERO) <= 0) {
                String msg = "❌ Hesabınızda bırakmak istediğiniz tutardan artan bir para bulunmuyor!";
                sendResponse(msg);
                throw new RuntimeException(msg);
            }
        }
        // Senaryo 2: "Bütün paramı Ahmet'e gönder" (Hazır el atmışken bunu da ekleyelim)
        else if (command.isSellAllMode()) {
            amountToTransfer = senderAccount.getBalance();
        }
        // Senaryo 3: Klasik "Ahmet'e 100 TL gönder"
        else {
            amountToTransfer = command.getAmount();
        }

        // 3. Bakiye Kontrol
        if (senderAccount.getBalance().compareTo(amountToTransfer) < 0) {
            String msg = "❌ Yetersiz Bakiye!";
            sendResponse(msg);
            throw new RuntimeException(msg);
        }

        // 4. İşlemi Yap
        senderAccount.setBalance(senderAccount.getBalance().subtract(amountToTransfer));
        targetAccount.setBalance(targetAccount.getBalance().add(amountToTransfer));

        accountRepository.save(senderAccount);
        accountRepository.save(targetAccount);

        // 5. Kayıt
        Transaction tx = new Transaction();
        tx.setType(TransactionType.PARA_TRANSFERI);
        tx.setAmount(amountToTransfer);
        tx.setSourceAccount(senderAccount);
        tx.setTargetAccount(targetAccount);
        tx.setDescription("Transfer: " + sender.getFullName() + " -> " + beneficiary.getNickname());

        transactionRepository.save(tx);

        String responseMessage = String.format("Transfer tamamlandı. %s kişisine %s TL gönderildi. Kalan bakiyeniz %s TL.",
                beneficiary.getNickname(), amountToTransfer, senderAccount.getBalance());

        sendResponse(responseMessage);

        System.out.println("✅ [GÜVENLİ TRANSFER BAŞARILI]");
        System.out.println("📤 Gönderilen: " + amountToTransfer + " TL");
        System.out.println("📥 Alıcı: " + beneficiary.getNickname() + " (" + targetAccount.getAccountNumber() + ")");
    }

    private void sendResponse(String text) {
        try {
            VoiceResponse response = new VoiceResponse(text);
            // Nesneyi JSON stringine çevir
            String jsonMessage = objectMapper.writeValueAsString(response);

            // "ai_voice_responses" kuyruğuna at
            rabbitTemplate.convertAndSend("ai_voice_responses", jsonMessage);

            System.out.println("🗣️ [RABBITMQ] Cevap gönderildi: " + text);
        } catch (Exception e) {
            System.err.println("❌ Cevap gönderilemedi: " + e.getMessage());
        }
    }

    private void checkBalance(User user, VoiceCommand command) {
        // Hangi para birimi soruluyor? (Prompt'tan gelen kaynak_hesap_tipi)
        String requestedCurrency = command.getSourceCurrency();

        List<Account> accounts = accountRepository.findByUserId(user.getId());
        StringBuilder responseBuilder = new StringBuilder();

        if (requestedCurrency == null || requestedCurrency.equals("HEPSI")) {
            // TÜM BAKİYELERİ SÖYLE
            responseBuilder.append("Hesap özetiniz: ");
            for (Account acc : accounts) {
                // Bakiyesi 0 olanları söylemesin (Kalabalık yapmasın)
                if (acc.getBalance().compareTo(BigDecimal.ZERO) > 0) {
                    responseBuilder.append(acc.getBalance())
                            .append(" ")
                            .append(acc.getCurrency())
                            .append(". ");
                }
            }
        } else {
            // SPESİFİK BAKİYE SÖYLE (Örn: Sadece USD)
            try {
                Currency currencyEnum = Currency.valueOf(requestedCurrency);
                Account acc = accounts.stream()
                        .filter(a -> a.getCurrency() == currencyEnum)
                        .findFirst()
                        .orElse(null);

                if (acc != null) {
                    responseBuilder.append("Mevcut ")
                            .append(currencyEnum)
                            .append(" bakiyeniz: ")
                            .append(acc.getBalance());
                } else {
                    responseBuilder.append(currencyEnum).append(" hesabınız bulunmamaktadır.");
                }
            } catch (IllegalArgumentException e) {
                responseBuilder.append("Bilinmeyen para birimi: ").append(requestedCurrency);
            }
        }

        // Eğer hiçbir hesapta para yoksa
        if (responseBuilder.length() == 0) {
            responseBuilder.append("Hesaplarınızda bakiye bulunmamaktadır.");
        }

        // RabbitMQ'ya Cevap Dön
        sendResponse(responseBuilder.toString());
    }

    public AccountSummaryDto getAccountSummary(String username) {
        // 1. Kullanıcıyı bul
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("Kullanıcı bulunamadı"));

        // 2. Kullanıcının tüm hesaplarını (TRY, USD, ALTIN vs.) bul ve bir Map'e (Sözlüğe) çevir
        List<Account> accounts = accountRepository.findByUserId(user.getId());
        Map<String, BigDecimal> balances = new HashMap<>();
        for (Account acc : accounts) {
            balances.put(acc.getCurrency().name(), acc.getBalance());
        }

        // 3. Redis'ten güncel kurları çek (Sisteminde hangi kurlar varsa onları ekle)
        Map<String, BigDecimal> rates = new HashMap<>();

        // Eğer redis'te kur yoksa diye null kontrolü yapıyoruz ki sistem çökmesin
        BigDecimal usdRate = redisService.getExchangeRate("USD");
        if (usdRate != null) rates.put("USD", usdRate);

        BigDecimal xauRate = redisService.getExchangeRate("XAU");
        if (xauRate != null) rates.put("XAU", xauRate);

        // 4. Hepsini DTO'ya koy ve fırlat
        return new AccountSummaryDto(balances, rates);
    }
}