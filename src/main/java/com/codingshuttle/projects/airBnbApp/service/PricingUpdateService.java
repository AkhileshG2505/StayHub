package com.codingshuttle.projects.airBnbApp.service;

import com.codingshuttle.projects.airBnbApp.entity.Hotel;
import com.codingshuttle.projects.airBnbApp.entity.HotelMinPrice;
import com.codingshuttle.projects.airBnbApp.entity.Inventory;
import com.codingshuttle.projects.airBnbApp.entity.Room;
import com.codingshuttle.projects.airBnbApp.repository.HotelMinPriceRepository;
import com.codingshuttle.projects.airBnbApp.repository.HotelRepository;
import com.codingshuttle.projects.airBnbApp.repository.InventoryRepository;
import com.codingshuttle.projects.airBnbApp.repository.RoomRepository;
import com.codingshuttle.projects.airBnbApp.strategy.PricingService;
import com.codingshuttle.projects.airBnbApp.strategy.PricingStrategy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class PricingUpdateService {

    // Scheduler to update the inventory and HotelMinPrice tables every hour

    private final HotelRepository hotelRepository;
    private final InventoryRepository inventoryRepository;
    private final HotelMinPriceRepository hotelMinPriceRepository;
    private final PricingService pricingService;
    private final RoomRepository roomRepository;
    private final InventoryService inventoryService;

    @org.springframework.beans.factory.annotation.Value("${inventory.horizon.days:365}")
    private int inventoryHorizonDays;

//    @Scheduled(cron = "*/5 * * * * *")
@Scheduled(cron = "0 0 * * * *")
    public void updatePrices() {
        int page = 0;
        int batchSize = 100;

        while(true) {
            Page<Hotel> hotelPage = hotelRepository.findAll(PageRequest.of(page, batchSize));
            if(hotelPage.isEmpty()) {
                break;
            }
            hotelPage.getContent().forEach(this::updateHotelPrices);

            page++;
        }
    }

    public void refreshHotelPrices(Hotel hotel) {
        log.info("Refreshing prices for hotel ID: {}", hotel.getId());
        updateHotelPrices(hotel);
    }

    /**
     * Keeps a rolling one-year window of inventory. Runs every day at 01:00 (server time, UTC)
     * so the bookable window never shrinks, and is also called once at startup (see
     * StartupJobsRunner) so a missed run is caught up. It is safe to run repeatedly because
     * only missing dates are created.
     *
     * NOT_SUPPORTED: no outer transaction, so each room is topped up in its own transaction
     * and one failing room cannot roll back the rest.
     */
    @Scheduled(cron = "0 0 1 * * *")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void dailyInventoryTopUp() {
        log.info("Running daily inventory top-up job");

        int page = 0;
        int batchSize = 100;
        LocalDate startDate = LocalDate.now();
        LocalDate endDate = startDate.plusYears(1);

        while (true) {
            Page<Long> roomIdPage = roomRepository.findAllIds(PageRequest.of(page, batchSize));
            if (roomIdPage.isEmpty()) {
                break;
            }

            for (Long roomId : roomIdPage.getContent()) {
                try {
                    inventoryService.topUpRoomIfHotelActive(roomId, startDate, endDate);
                } catch (Exception e) {
                    log.error("Failed to top up inventory for room ID: {}", roomId, e);
                }
            }

            if (!roomIdPage.hasNext()) {
                break;
            }
            page++;
        }

        log.info("Daily inventory top-up completed");
    }

    private void updateHotelPrices(Hotel hotel) {
        log.info("Updating hotel prices for hotel ID: {}", hotel.getId());
        LocalDate startDate = LocalDate.now();
        LocalDate endDate = LocalDate.now().plusYears(1);

        List<Inventory> inventoryList = inventoryRepository.findByHotelAndDateBetween(hotel, startDate, endDate);

        updateInventoryPrices(inventoryList);

        updateHotelMinPrice(hotel, inventoryList, startDate, endDate);
    }

    private void updateHotelMinPrice(Hotel hotel, List<Inventory> inventoryList, LocalDate startDate, LocalDate endDate) {
        // Filter out closed inventory - minimum price should only reflect bookable rooms
        List<Inventory> availableInventory = inventoryList.stream()
                .filter(inv -> !inv.getClosed())
                .collect(Collectors.toList());
        
        // Compute minimum price per day for the hotel from available inventory only
        Map<LocalDate, BigDecimal> dailyMinPrices = availableInventory.stream()
                .collect(Collectors.groupingBy(
                        Inventory::getDate,
                        Collectors.mapping(Inventory::getPrice, Collectors.minBy(Comparator.naturalOrder()))
                ))
                .entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().orElse(BigDecimal.ZERO)));

        // Prepare HotelPrice entities in bulk
        List<HotelMinPrice> hotelPrices = new ArrayList<>();
        dailyMinPrices.forEach((date, price) -> {
            HotelMinPrice hotelPrice = hotelMinPriceRepository.findByHotelAndDate(hotel, date)
                    .orElse(new HotelMinPrice(hotel, date));
            hotelPrice.setPrice(price);
            hotelPrices.add(hotelPrice);
        });

        // Save all HotelPrice entities in bulk
        hotelMinPriceRepository.saveAll(hotelPrices);
    }

    private void updateInventoryPrices(List<Inventory> inventoryList) {
        inventoryList.forEach(inventory -> {
            BigDecimal dynamicPrice = pricingService.calculateDynamicPricing(inventory);
            inventory.setPrice(dynamicPrice);
        });
        inventoryRepository.saveAll(inventoryList);
    }

}
