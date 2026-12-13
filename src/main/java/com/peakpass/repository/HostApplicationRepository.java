package com.peakpass.repository;

import com.peakpass.entity.HostApplication;
import com.peakpass.enums.HostApplicationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface HostApplicationRepository extends JpaRepository<HostApplication, Long> {

    boolean existsByUserIdAndStatus(Long userId, HostApplicationStatus status);

    @Query("""
            SELECT ha FROM HostApplication ha
            JOIN FETCH ha.user
            LEFT JOIN FETCH ha.reviewedBy
            WHERE ha.user.id = :userId
            ORDER BY ha.createdAt DESC, ha.id DESC
            """)
    List<HostApplication> findAllByUserIdOrderByCreatedAtDesc(@Param("userId") Long userId);

    @Query("""
            SELECT ha FROM HostApplication ha
            JOIN FETCH ha.user
            LEFT JOIN FETCH ha.reviewedBy
            ORDER BY ha.createdAt DESC, ha.id DESC
            """)
    List<HostApplication> findAllWithDetailsOrderByCreatedAtDesc();

    @Query("""
            SELECT ha FROM HostApplication ha
            JOIN FETCH ha.user
            LEFT JOIN FETCH ha.reviewedBy
            WHERE ha.status = :status
            ORDER BY ha.createdAt DESC, ha.id DESC
            """)
    List<HostApplication> findByStatusWithDetailsOrderByCreatedAtDesc(@Param("status") HostApplicationStatus status);

    @Query("""
            SELECT ha FROM HostApplication ha
            JOIN FETCH ha.user
            LEFT JOIN FETCH ha.reviewedBy
            WHERE ha.id = :id
            """)
    Optional<HostApplication> findWithDetailsById(@Param("id") Long id);

    long countByStatus(HostApplicationStatus status);
}
