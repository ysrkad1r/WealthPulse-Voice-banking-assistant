package com.wealthpulse.voicebackend.repository;

import com.wealthpulse.voicebackend.entities.Transaction;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransactionRepository extends JpaRepository<Transaction, Long> {



}
