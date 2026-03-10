package com.wealthpulse.voicebackend.config;

import com.wealthpulse.voicebackend.entities.Account;
import com.wealthpulse.voicebackend.entities.User;
import com.wealthpulse.voicebackend.model.Beneficiary;
import com.wealthpulse.voicebackend.model.Currency;
import com.wealthpulse.voicebackend.repository.AccountRepository;
import com.wealthpulse.voicebackend.repository.BeneficiaryRepository;
import com.wealthpulse.voicebackend.repository.UserRepository;
import com.wealthpulse.voicebackend.service.RedisService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Arrays;

@Component
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {

    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final BeneficiaryRepository beneficiaryRepository;
    private final RedisService redisService;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) throws Exception {
        // --- REDIS BAŞLANGIÇ AYARLARI ---
        System.out.println("🚀 [DATA SEEDER] Redis Kurları Yükleniyor...");
        redisService.saveExchangeRate("USD", new BigDecimal("36.20")); // Dolar arttı :)
        redisService.saveExchangeRate("EUR", new BigDecimal("39.50"));
        redisService.saveExchangeRate("XAU", new BigDecimal("7000.00"));

        // Eğer veritabanında hiç kullanıcı yoksa, varsayılan kullanıcıyı oluştur
        if (userRepository.count() == 0) {
            System.out.println("🚀 [DATA SEEDER] Veritabanı boş, sanal veriler yükleniyor...");

            // 1. Kullanıcıyı Oluştur
            User user = new User();
            user.setTcKimlik("11111111111"); // Varsayılan TC
            user.setFullName("Abdulkadir Yaşar"); // Senin ismin :)
            user.setEmail("kadir@wealthpulse.com");
            //user.setPasswordHash("hashlenmis_guvenli_sifre"); // Şimdilik dummy
            user.setUsername("admin");
            user.setPassword(passwordEncoder.encode("admin"));
            userRepository.save(user);

            // 2. Hesapları Oluştur
            // TRY Hesabı (100.000 TL bakiye)
            Account tryAccount = new Account();
            tryAccount.setAccountNumber("TR00001");
            tryAccount.setCurrency(Currency.TRY);
            tryAccount.setBalance(BigDecimal.valueOf(100000)); // 100 Bin TL
            tryAccount.setUser(user);

            // USD Hesabı (Boş)
            Account usdAccount = new Account();
            usdAccount.setAccountNumber("US00001");
            usdAccount.setCurrency(Currency.USD);
            usdAccount.setBalance(BigDecimal.ZERO);
            usdAccount.setUser(user);

            // Altın Hesabı (Boş)
            Account xauAccount = new Account();
            xauAccount.setAccountNumber("GLD0001");
            xauAccount.setCurrency(Currency.XAU);
            xauAccount.setBalance(BigDecimal.ZERO);
            xauAccount.setUser(user);

            accountRepository.saveAll(Arrays.asList(tryAccount, usdAccount, xauAccount));

            System.out.println("✅ [DATA SEEDER] Kullanıcı ve 100.000 TL bakiye tanımlandı!");

            // --- AHMET'İ OLUŞTURUYORUZ ---
            User ahmet = new User();
            ahmet.setTcKimlik("22222222222");
            ahmet.setFullName("Ahmet Yılmaz");
            ahmet.setEmail("ahmet@gmail.com");
            //ahmet.setPasswordHash("hash");
            ahmet.setUsername("ahmet");
            ahmet.setPassword(passwordEncoder.encode("password"));
            userRepository.save(ahmet);

            // Ahmet'in TRY Hesabı (Bakiyesi 0 olsun)
            Account ahmetAccount = new Account();
            ahmetAccount.setAccountNumber("TR_AHMET_01"); // Hedef IBAN bu
            ahmetAccount.setCurrency(Currency.TRY);
            ahmetAccount.setBalance(BigDecimal.ZERO);
            ahmetAccount.setUser(ahmet);
            accountRepository.save(ahmetAccount);

            // --- SENİN REHBERİNE AHMET'İ EKLİYORUZ ---
            // Sen ona "Ahmet" diye sesleneceksin, sistem "TR_AHMET_01" hesabına yollayacak.
            Beneficiary rehberKaydi = new Beneficiary();
            rehberKaydi.setNickname("Ahmet");
            rehberKaydi.setTargetAccountNumber("TR_AHMET_01");
            rehberKaydi.setOwner(user); // Bu kayıt SENİN rehberinde

            // Eğer BeneficiaryRepository import edilmemişse DataSeeder'a import et
            // private final BeneficiaryRepository beneficiaryRepository; (Constructor'a da ekle)
            beneficiaryRepository.save(rehberKaydi);

            System.out.println("✅ [DATA SEEDER] Ahmet hesabı ve Rehber kaydı oluşturuldu!");
        }
    }


}
