package com.wealthpulse.voicebackend.repository;

import com.wealthpulse.voicebackend.entities.User;
import com.wealthpulse.voicebackend.model.Beneficiary;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface BeneficiaryRepository  extends JpaRepository<Beneficiary, Long> {

    // "Benim (User) rehberimde, şu lakaplı (Nickname) biri var mı?"
    Optional<Beneficiary> findByOwnerAndNicknameIgnoreCase(User owner, String nickname);

}
