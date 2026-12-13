package com.peakpass.repository;

import com.peakpass.entity.TicketType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TicketTypeRepository extends JpaRepository<TicketType, Long> {

    boolean existsByNameIgnoreCase(String name);

    Optional<TicketType> findByNameIgnoreCase(String name);
}
