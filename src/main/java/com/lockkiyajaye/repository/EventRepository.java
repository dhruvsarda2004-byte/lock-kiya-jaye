package com.lockkiyajaye.repository;

import com.lockkiyajaye.entity.Event;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventRepository extends JpaRepository<Event, Long> {
}

