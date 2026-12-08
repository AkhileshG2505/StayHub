package com.codingshuttle.projects.airBnbApp.repository;

import com.codingshuttle.projects.airBnbApp.entity.Room;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RoomRepository extends JpaRepository<Room, Long> {

    @Query(value = "SELECT r.id FROM Room r ORDER BY r.id", countQuery = "SELECT COUNT(r) FROM Room r")
    Page<Long> findAllIds(Pageable pageable);
}
