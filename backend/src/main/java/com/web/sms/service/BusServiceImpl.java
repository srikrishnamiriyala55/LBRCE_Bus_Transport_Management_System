package com.web.sms.service;

import com.web.sms.dto.request.CreateBusRequest;
import com.web.sms.dto.response.BoardingPointResponse;
import com.web.sms.dto.response.BusResponse;
import com.web.sms.entity.Bus;
import com.web.sms.enums.EntityStatus;
import com.web.sms.exception.ResourceNotFoundException;
import com.web.sms.exception.BadRequestException;
import com.web.sms.repository.BoardingPointsRepository;
import com.web.sms.repository.BusRepository;
import com.web.sms.repository.TransportAllocationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class BusServiceImpl implements BusService {
    @org.springframework.beans.factory.annotation.Autowired
    private BusCapacityService capacity;

    private final BusRepository busRepository;
    private final BoardingPointsRepository boardingPointsRepository;
    private final TransportAllocationRepository transportAllocationRepository;

    public BusServiceImpl(BusRepository busRepository,
                          BoardingPointsRepository boardingPointsRepository,
                          TransportAllocationRepository transportAllocationRepository) {
        this.busRepository = busRepository;
        this.boardingPointsRepository = boardingPointsRepository;
        this.transportAllocationRepository = transportAllocationRepository;
    }

    @Override
    public List<BusResponse> getAllActiveBuses() {
        return busRepository.findByStatus(EntityStatus.ACTIVE).stream()
                .map(bus -> {
                    long occupied = capacity.occupied(bus.getId());
                    return capacity.response(bus);
                })
                .collect(Collectors.toList());
    }

    @Override
    public BusResponse getBusById(Long busId) {
        Bus bus = busRepository.findById(busId)
                .orElseThrow(() -> new ResourceNotFoundException("Bus not found with id: " + busId));
        long occupied = capacity.occupied(bus.getId());
        return capacity.response(bus);
    }

    @Override
    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public BusResponse createBus(CreateBusRequest req) {
        String busNumber=req.getBusNumber().trim().toUpperCase();
        if (busRepository.existsByBusNumber(busNumber)) {
            throw new BadRequestException("Bus number already exists");
        }
        Bus bus = new Bus();
        bus.setBusNumber(busNumber);
        bus.setTotalSeats(req.getTotalSeats());
        bus.setAvailableSeats(req.getTotalSeats());
        bus.setStartingPoint(canonicalStartingPoint(req.getStartingPoint()));
        bus.setEndingPoint(req.getEndingPoint().trim());
        bus.setStatus(EntityStatus.ACTIVE);
        bus.setCreatedAt(LocalDateTime.now());

        Bus saved = busRepository.save(bus);
        return capacity.response(saved);
    }

    @Override
    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public BusResponse updateBus(Long busId, CreateBusRequest req) {
        Bus bus = busRepository.findByIdForUpdate(busId)
                .orElseThrow(() -> new ResourceNotFoundException("Bus not found with id: " + busId));

        if (req.getBusNumber() != null && busRepository.findByBusNumber(req.getBusNumber().trim().toUpperCase())
                .filter(existing -> !existing.getId().equals(busId)).isPresent()) {
            throw new BadRequestException("Bus number already exists");
        }

        if (req.getBusNumber() != null) bus.setBusNumber(req.getBusNumber().trim().toUpperCase());
        if (req.getTotalSeats() != null) {
            long occupied = capacity.occupied(busId);
            if (req.getTotalSeats() < occupied) {
                throw new BadRequestException("Capacity cannot be lower than the current occupied seat count");
            }
            bus.setTotalSeats(req.getTotalSeats());
            bus.setAvailableSeats(req.getTotalSeats() - (int) occupied);
        }
        if (req.getStartingPoint() != null) bus.setStartingPoint(canonicalStartingPoint(req.getStartingPoint()));
        if (req.getEndingPoint() != null) bus.setEndingPoint(req.getEndingPoint().trim());

        bus.setUpdatedAt(LocalDateTime.now());
        Bus saved = busRepository.save(bus);
        return capacity.response(saved);
    }

    @Override
    public List<BoardingPointResponse> getBoardingPointsByBusId(Long busId) {
        return boardingPointsRepository.findByBusIdAndStatusOrderByOrderIndexAscStationNameAsc(busId, EntityStatus.ACTIVE).stream()
                .map(BoardingPointResponse::fromBoardingPoint)
                .collect(Collectors.toList());
    }

    private String canonicalStartingPoint(String startingPoint) {
        String trimmed = startingPoint.trim();
        return boardingPointsRepository.findFirstByStationNameIgnoreCase(trimmed)
                .map(point -> point.getStationName().trim())
                .orElse(trimmed);
    }
}
