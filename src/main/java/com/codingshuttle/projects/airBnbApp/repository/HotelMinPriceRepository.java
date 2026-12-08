package com.codingshuttle.projects.airBnbApp.repository;

import com.codingshuttle.projects.airBnbApp.dto.HotelPriceDto;
import com.codingshuttle.projects.airBnbApp.entity.Hotel;
import com.codingshuttle.projects.airBnbApp.entity.HotelMinPrice;
import com.codingshuttle.projects.airBnbApp.entity.Inventory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;

public interface HotelMinPriceRepository extends JpaRepository<HotelMinPrice, Long> {

    @Query(value = """
            SELECT new com.codingshuttle.projects.airBnbApp.dto.HotelPriceDto(hmp.hotel, AVG(hmp.price))
            FROM HotelMinPrice hmp
            WHERE hmp.hotel.city = :city
                AND hmp.date >= :startDate AND hmp.date < :endDate
                AND hmp.hotel.active = true
                AND EXISTS (
                    SELECT 1
                    FROM Inventory inv
                    WHERE inv.hotel = hmp.hotel
                        AND inv.date >= :startDate AND inv.date < :endDate
                        AND inv.closed = false
                        AND (inv.totalCount - inv.bookedCount - inv.reservedCount) >= :roomsCount
                    GROUP BY inv.room
                    HAVING COUNT(inv.date) = :dateCount
                )
            GROUP BY hmp.hotel
            """,
            countQuery = """
                SELECT COUNT(DISTINCT hmp.hotel)
                FROM HotelMinPrice hmp
                WHERE hmp.hotel.city = :city
                    AND hmp.date >= :startDate AND hmp.date < :endDate
                    AND hmp.hotel.active = true
                    AND EXISTS (
                        SELECT 1
                        FROM Inventory inv
                        WHERE inv.hotel = hmp.hotel
                            AND inv.date >= :startDate AND inv.date < :endDate
                            AND inv.closed = false
                            AND (inv.totalCount - inv.bookedCount - inv.reservedCount) >= :roomsCount
                        GROUP BY inv.room
                        HAVING COUNT(inv.date) = :dateCount
                    )
            """)
    Page<HotelPriceDto> findHotelsWithAvailableInventory(
            @Param("city") String city,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("roomsCount") Integer roomsCount,
            @Param("dateCount") Long dateCount,
            Pageable pageable
    );

    Optional<HotelMinPrice> findByHotelAndDate(Hotel hotel, LocalDate date);
}
