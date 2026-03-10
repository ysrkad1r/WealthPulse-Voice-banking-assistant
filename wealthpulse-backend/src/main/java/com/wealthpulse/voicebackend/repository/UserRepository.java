package com.wealthpulse.voicebackend.repository;

import com.wealthpulse.voicebackend.entities.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User,Long> {

    Optional<User> findByTcKimlik(String tcKimlik);

    //("SELECT * FROM users WHERE username = ?")
    Optional<User> findByUsername(String username);
}
