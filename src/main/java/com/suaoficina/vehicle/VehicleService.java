package com.suaoficina.vehicle;

import com.suaoficina.client.Client;
import com.suaoficina.client.ClientRepository;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.ResourceNotFoundException;
import com.suaoficina.shared.DatePeriod;
import com.suaoficina.shared.SortableFields;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class VehicleService {
    private static final SortableFields SORTABLE_FIELDS = SortableFields.of("id", "licensePlate", "brand", "model",
            "year", "color", "currentMileage", "active", "createdAt", "client.name");

    private final VehicleRepository vehicleRepository;
    private final ClientRepository clientRepository;

    @Transactional(readOnly = true)
    public Page<VehicleResponse> findAll(VehicleFilter filter, Pageable pageable) {
        Pageable sortedPageable = SORTABLE_FIELDS.apply(pageable);
        DatePeriod created = DatePeriod.of(filter.createdFrom(), filter.createdTo(), "cadastro");
        String term = Objects.requireNonNullElse(filter.search(), "").trim();

        Page<Vehicle> vehicles = vehicleRepository.search(term, term.replace("-", ""), filter.active(),
                filter.clientId(), blankToNull(filter.brand()), blankToNull(filter.model()),
                blankToNull(filter.year()), created.start(), created.endExclusive(), sortedPageable);

        return vehicles.map(VehicleResponse::fromEntity);
    }

    @Transactional(readOnly = true)
    public VehicleResponse findById(Long id) {
        return VehicleResponse.fromEntity(vehicleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Veículo", id)));
    }

    @Transactional(readOnly = true)
    public VehicleResponse findByLicensePlate(String licensePlate) {
        return VehicleResponse.fromEntity(vehicleRepository
                .findByLicensePlate(licensePlate.toUpperCase().replace("-", ""))
                .orElseThrow(
                        () -> new ResourceNotFoundException("Veículo não encontrado com a placa: " + licensePlate)));
    }

    @Transactional(readOnly = true)
    public List<VehicleResponse> findByClient(Long clientId, boolean includeInactive) {
        List<Vehicle> vehicles = includeInactive
                ? vehicleRepository.findByClientId(clientId)
                : vehicleRepository.findByClientIdAndActiveTrue(clientId);
        return vehicles.stream().map(VehicleResponse::fromEntity).collect(Collectors.toList());
    }

    @Transactional
    public VehicleResponse create(VehicleRequest request) {
        Client client = clientRepository.findById(request.clientId())
                .orElseThrow(() -> new ResourceNotFoundException("Cliente", request.clientId()));

        if (!client.getActive()) throw new BusinessException("Cliente está inativo");

        String plate = request.licensePlate().toUpperCase().replace("-", "");
        if (vehicleRepository.existsByLicensePlate(plate)) {
            throw new BusinessException("Um veículo com esta placa já existe");
        }
        if (request.chassisNumber() != null && !request.chassisNumber().isBlank()
                && vehicleRepository.existsByChassisNumber(request.chassisNumber())) {
            throw new BusinessException("Um veículo com este número de chassi já existe");
        }
        Vehicle vehicle = Vehicle.builder()
                .client(client).licensePlate(plate).brand(request.brand())
                .model(request.model()).year(request.year()).color(request.color())
                .chassisNumber(request.chassisNumber()).currentMileage(request.currentMileage())
                .revisionIntervalMonths(request.revisionIntervalMonths())
                .revisionIntervalKm(request.revisionIntervalKm())
                .notes(request.notes()).build();
        return VehicleResponse.fromEntity(vehicleRepository.save(vehicle));
    }

    @Transactional
    public VehicleResponse update(Long id, VehicleRequest request) {
        Vehicle vehicle = vehicleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Veículo", id));

        Client client = clientRepository.findById(request.clientId())
                .orElseThrow(() -> new ResourceNotFoundException("Cliente", request.clientId()));

        if (!client.getActive() && !client.getId().equals(vehicle.getClient().getId())) {
            throw new BusinessException("Cliente está inativo");
        }

        String plate = request.licensePlate().toUpperCase().replace("-", "");
        if (!plate.equals(vehicle.getLicensePlate()) && vehicleRepository.existsByLicensePlate(plate)) {
            throw new BusinessException("Um veículo com esta placa já existe");
        }
        if (request.chassisNumber() != null && !request.chassisNumber().isBlank()
                && !request.chassisNumber().equals(vehicle.getChassisNumber())) {
            if (vehicleRepository.existsByChassisNumber(request.chassisNumber())) {
                throw new BusinessException("Um veículo com este número de chassi já existe");
            }
        }
        vehicle.setClient(client);
        vehicle.setLicensePlate(plate);
        vehicle.setBrand(request.brand());
        vehicle.setModel(request.model());
        vehicle.setYear(request.year());
        vehicle.setColor(request.color());
        vehicle.setChassisNumber(request.chassisNumber());
        vehicle.setCurrentMileage(request.currentMileage());
        vehicle.setRevisionIntervalMonths(request.revisionIntervalMonths());
        vehicle.setRevisionIntervalKm(request.revisionIntervalKm());
        vehicle.setNotes(request.notes());
        return VehicleResponse.fromEntity(vehicleRepository.save(vehicle));
    }

    @Transactional
    public VehicleResponse toggleStatus(Long id) {
        Vehicle vehicle = vehicleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Veículo", id));
        vehicle.setActive(!vehicle.getActive());
        return VehicleResponse.fromEntity(vehicleRepository.save(vehicle));
    }

    @Transactional(readOnly = true)
    public Long countVehicles() {
        return vehicleRepository.countActiveVehicles();
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
