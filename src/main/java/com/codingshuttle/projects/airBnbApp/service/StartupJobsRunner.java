package com.codingshuttle.projects.airBnbApp.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Runs once after the application has fully started.
 *
 * It used to be a @PostConstruct inside PricingUpdateService. That runs while the bean is
 * still being built, before Spring wraps it in its transaction proxy, so loading
 * inventory.getRoom() failed with a lazy-loading error. ApplicationReadyEvent fires after
 * everything is ready, and the calls below go through the proxied services, so each one gets
 * its transaction.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class StartupJobsRunner {

    private final PricingUpdateService pricingUpdateService;

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        // 1. Catch up on inventory (covers a missed daily job or a long downtime)
        try {
            pricingUpdateService.dailyInventoryTopUp();
        } catch (Exception e) {
            log.error("Startup inventory top-up failed", e);
        }

        // 2. Then compute prices, so newly created dates are priced too
        try {
            log.info("Initializing HotelMinPrice on application startup");
            pricingUpdateService.updatePrices();
            log.info("Successfully initialized HotelMinPrice on startup");
        } catch (Exception e) {
            log.error("Failed to initialize HotelMinPrice on startup", e);
        }
    }
}
