package com.peakpass.service;

import com.peakpass.dto.CreateTicketTypeRequest;
import com.peakpass.dto.TicketTypeResponse;
import com.peakpass.entity.TicketType;
import com.peakpass.exception.DuplicateResourceException;
import com.peakpass.repository.TicketTypeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class TicketTypeService {

    private final TicketTypeRepository ticketTypeRepository;

    @Transactional
    public TicketTypeResponse createTicketType(CreateTicketTypeRequest request) {
        String normalizedName = request.name().trim();
        if (ticketTypeRepository.existsByNameIgnoreCase(normalizedName)) {
            throw new DuplicateResourceException("Ticket type already exists with name: " + normalizedName);
        }

        TicketType ticketType = TicketType.builder()
                .name(normalizedName)
                .description(request.description() != null ? request.description().trim() : null)
                .active(true)
                .build();

        TicketType saved = ticketTypeRepository.save(ticketType);
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<TicketTypeResponse> getAllTicketTypes() {
        return ticketTypeRepository.findAll().stream()
                .filter(TicketType::isActive)
                .map(this::toResponse)
                .toList();
    }

    public TicketTypeResponse toResponse(TicketType ticketType) {
        return new TicketTypeResponse(
                ticketType.getId(),
                ticketType.getName(),
                ticketType.getDescription(),
                ticketType.isActive(),
                ticketType.getCreatedAt(),
                ticketType.getUpdatedAt()
        );
    }
}
