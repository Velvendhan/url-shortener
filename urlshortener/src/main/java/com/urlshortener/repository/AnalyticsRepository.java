package com.urlshortener.repository;

import com.urlshortener.entity.Analytics;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;

@Repository
public interface AnalyticsRepository extends JpaRepository<Analytics, Long> {

    Page<Analytics> findByShortCodeOrderByClickedAtDesc(String shortCode, Pageable pageable);

    long countByShortCode(String shortCode);

    @Query("""
        SELECT COUNT(a) FROM Analytics a
        WHERE a.shortCode = :shortCode
          AND a.clickedAt >= :from
          AND a.clickedAt <= :to
        """)
    long countByShortCodeAndDateRange(
        @Param("shortCode") String shortCode,
        @Param("from") Instant from,
        @Param("to") Instant to
    );

    @Query("""
        SELECT a.ipAddress, COUNT(a) as cnt FROM Analytics a
        WHERE a.shortCode = :shortCode
        GROUP BY a.ipAddress
        ORDER BY cnt DESC
        """)
    List<Object[]> topIpsByShortCode(@Param("shortCode") String shortCode, Pageable pageable);
}
