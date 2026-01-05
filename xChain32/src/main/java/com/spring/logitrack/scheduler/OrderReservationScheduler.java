package com.spring.logitrack.scheduler;

import com.spring.logitrack.service.SalesOrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class OrderReservationScheduler {

    private final SalesOrderService salesOrderService;

    /**
     * Runs every hour to release reservations that have not been confirmed within 24 hours.
     */
    @Scheduled(cron = "0 0 * * * *")
    public void cleanupExpiredReservations() {
        log.info("Starting scheduled cleanup of expired reservations...");
        try {
            salesOrderService.releaseExpiredReservations();
            log.info("Cleaned up expired reservations successfully.");
        } catch (Exception e) {
            log.error("Error occurred during expired reservations cleanup: {}", e.getMessage(), e);
        }
    }
}
