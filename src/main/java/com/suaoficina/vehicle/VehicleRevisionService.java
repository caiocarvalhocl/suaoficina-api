package com.suaoficina.vehicle;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;

@Service
@RequiredArgsConstructor
public class VehicleRevisionService {

    private final VehicleRepository vehicleRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public Page<VehicleRevisionResponse> findDueForRevision(Pageable pageable, boolean includeClientPhone) {
        LocalDate today = LocalDate.now(clock);
        Pageable unsorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());

        return vehicleRepository.findDueForRevision(today, unsorted)
                .map(row -> VehicleRevisionResponse.fromRow(row, today, includeClientPhone));
    }
}
