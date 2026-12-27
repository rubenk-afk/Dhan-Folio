package com.pennypilot.repository;

import com.pennypilot.dto.UpiCaptureDirection;
import com.pennypilot.dto.UpiCaptureStatus;
import com.pennypilot.entity.UpiCapture;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface UpiCaptureRepository extends JpaRepository<UpiCapture, Long> {
    Optional<UpiCapture> findByUser_IdAndClientEventId(Long userId, String clientEventId);
    Optional<UpiCapture> findByIdAndUser_Id(Long id, Long userId);
    Page<UpiCapture> findByUser_IdOrderByReceivedAtDesc(Long userId, Pageable pageable);
    Page<UpiCapture> findByUser_IdAndStatusOrderByReceivedAtDesc(Long userId, UpiCaptureStatus status, Pageable pageable);

    List<UpiCapture> findByUser_IdAndReferenceIdAndStatusNot(
            Long userId, String referenceId, UpiCaptureStatus excluded);

    List<UpiCapture> findByUser_IdAndDirectionAndAmountAndOccurredAtBetweenAndStatusNot(
            Long userId, UpiCaptureDirection direction, BigDecimal amount,
            Instant start, Instant end, UpiCaptureStatus excluded);

    boolean existsByLinkedTransaction_Id(Long transactionId);
    long countByUser_IdAndStatus(Long userId, UpiCaptureStatus status);
    Optional<UpiCapture> findFirstByUser_IdAndStatusInOrderByReceivedAtAsc(
            Long userId, List<UpiCaptureStatus> statuses);
    long countByUser_IdAndStatusInAndReceivedAtBefore(
            Long userId, List<UpiCaptureStatus> statuses, Instant before);
}
