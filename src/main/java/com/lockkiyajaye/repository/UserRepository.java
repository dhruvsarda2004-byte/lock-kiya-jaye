package com.lockkiyajaye.repository;

import com.lockkiyajaye.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {
}

