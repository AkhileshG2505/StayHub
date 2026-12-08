package com.codingshuttle.projects.airBnbApp.service;

import com.codingshuttle.projects.airBnbApp.entity.RefundRequest;
import com.codingshuttle.projects.airBnbApp.entity.enums.RefundStatus;
import com.codingshuttle.projects.airBnbApp.repository.RefundRequestRepository;
import com.stripe.exception.StripeException;
import com.stripe.model.Refund;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.param.RefundCreateParams;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Sends refunds to Stripe.
 *
 * Each refund is handled in three steps, with the Stripe call OUTSIDE any database transaction:
 *   1. short transaction: lock the row, mark it PROCESSING and give it a short "lease"
 *   2. no transaction: call Stripe, using an idempotency key so a retry can never refund twice
 *   3. short transaction: save the result
 *
 * TransactionTemplate is used instead of @Transactional because processSingleRefund is called from
 * inside this class, where Spring's proxy (and so @Transactional) would be skipped.
 */
@Service
@Slf4j
public class RefundService {

    private static final int MAX_RETRIES = 5;
    // While a refund is PROCESSING nobody else picks it up. If the app crashes mid-way, it is
    // retried after this many minutes (safe: the Stripe idempotency key returns the same refund).
    private static final int LEASE_MINUTES = 5;

    private final RefundRequestRepository refundRequestRepository;
    private final TransactionTemplate tx;

    public RefundService(RefundRequestRepository refundRequestRepository,
                         PlatformTransactionManager transactionManager) {
        this.refundRequestRepository = refundRequestRepository;
        this.tx = new TransactionTemplate(transactionManager);
    }

    private record RefundJob(Long id, String paymentIntentId, String paymentSessionId, long amountMinor) {}

    private record Outcome(String paymentIntentId, String stripeRefundId, boolean duplicate, String error) {}

    @Scheduled(fixedRate = 60000) // Run every minute
    public void processPendingRefunds() {
        List<RefundRequest> pendingRefunds = refundRequestRepository.findPendingRefundsForRetry(
                List.of(RefundStatus.PENDING, RefundStatus.PROCESSING),
                LocalDateTime.now()
        );

        for (RefundRequest refundRequest : pendingRefunds) {
            try {
                processSingleRefund(refundRequest.getId());
            } catch (Exception e) {
                log.error("Failed to process refund request ID: {}", refundRequest.getId(), e);
            }
        }
    }

    public void processSingleRefund(Long refundId) {
        RefundJob job = tx.execute(status -> claim(refundId));
        if (job == null) {
            return;
        }

        Outcome outcome = callStripe(job);

        tx.executeWithoutResult(status -> recordOutcome(refundId, outcome));
    }

    // Step 1
    private RefundJob claim(Long refundId) {
        RefundRequest refund = refundRequestRepository.findByIdWithLock(refundId)
                .orElseThrow(() -> new IllegalStateException("Refund request not found: " + refundId));

        RefundStatus status = refund.getStatus();
        if (status == RefundStatus.COMPLETED || status == RefundStatus.DUPLICATE || status == RefundStatus.FAILED) {
            log.info("Refund request {} is already {}", refund.getId(), status);
            return null;
        }

        LocalDateTime now = LocalDateTime.now();
        if (refund.getNextRetryAt() != null && refund.getNextRetryAt().isAfter(now)) {
            return null; // not due yet, or leased by another worker
        }

        if (refund.getRetryCount() >= MAX_RETRIES) {
            log.error("Refund request {} exceeded max retry count, marking as failed", refund.getId());
            refund.setStatus(RefundStatus.FAILED);
            refund.setErrorMessage("Exceeded maximum retry count");
            refund.setNextRetryAt(null);
            refundRequestRepository.save(refund);
            return null;
        }

        refund.setStatus(RefundStatus.PROCESSING);
        refund.setNextRetryAt(now.plusMinutes(LEASE_MINUTES));
        refundRequestRepository.save(refund);

        long amountMinor = refund.getAmount()
                .setScale(2, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100))
                .longValueExact();

        return new RefundJob(refund.getId(), refund.getPaymentIntentId(), refund.getPaymentSessionId(), amountMinor);
    }

    // Step 2: no database transaction is open here.
    private Outcome callStripe(RefundJob job) {
        String paymentIntentId = job.paymentIntentId();
        try {
            if (paymentIntentId == null || paymentIntentId.isBlank()) {
                if (job.paymentSessionId() == null || job.paymentSessionId().isBlank()) {
                    throw new IllegalStateException("Refund has neither a payment intent nor a payment session id");
                }
                Session session = Session.retrieve(job.paymentSessionId());
                paymentIntentId = session.getPaymentIntent();
                if (paymentIntentId == null) {
                    throw new IllegalStateException("Stripe session " + job.paymentSessionId() + " has no payment intent (not paid?)");
                }
            }

            RefundCreateParams params = RefundCreateParams.builder()
                    .setPaymentIntent(paymentIntentId)
                    .setAmount(job.amountMinor())
                    .build();

            // Same key on every attempt for this refund, so Stripe returns the first result
            // instead of creating a second refund.
            RequestOptions options = RequestOptions.builder()
                    .setIdempotencyKey("refund-request-" + job.id())
                    .build();

            Refund stripeRefund = Refund.create(params, options);
            return new Outcome(paymentIntentId, stripeRefund.getId(), false, null);

        } catch (StripeException e) {
            if ("charge_already_refunded".equals(e.getCode())
                    || (e.getMessage() != null && e.getMessage().contains("already been refunded"))) {
                return new Outcome(paymentIntentId, null, true, "Refund already processed in Stripe");
            }
            return new Outcome(paymentIntentId, null, false, String.valueOf(e.getMessage()));
        } catch (Exception e) {
            return new Outcome(paymentIntentId, null, false, e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    // Step 3
    private void recordOutcome(Long refundId, Outcome outcome) {
        RefundRequest refund = refundRequestRepository.findByIdWithLock(refundId)
                .orElseThrow(() -> new IllegalStateException("Refund request not found: " + refundId));

        if (refund.getStatus() == RefundStatus.COMPLETED || refund.getStatus() == RefundStatus.DUPLICATE) {
            return;
        }

        if (outcome.paymentIntentId() != null) {
            refund.setPaymentIntentId(outcome.paymentIntentId());
        }

        if (outcome.stripeRefundId() != null) {
            refund.setStatus(RefundStatus.COMPLETED);
            refund.setStripeRefundId(outcome.stripeRefundId());
            refund.setErrorMessage(null);
            refund.setNextRetryAt(null);
            refundRequestRepository.save(refund);
            log.info("Successfully processed refund request {} (booking ID: {})",
                    refund.getId(), refund.getBooking().getId());
            return;
        }

        if (outcome.duplicate()) {
            refund.setStatus(RefundStatus.DUPLICATE);
            refund.setErrorMessage(outcome.error());
            refund.setNextRetryAt(null);
            refundRequestRepository.save(refund);
            log.info("Refund request {} marked as duplicate - payment already refunded", refund.getId());
            return;
        }

        String error = outcome.error() == null ? "Unknown error" : outcome.error();
        refund.setErrorMessage(error.length() > 1000 ? error.substring(0, 1000) : error);
        refund.setRetryCount(refund.getRetryCount() + 1);

        if (refund.getRetryCount() >= MAX_RETRIES) {
            refund.setStatus(RefundStatus.FAILED);
            refund.setNextRetryAt(null);
            log.error("Refund request {} failed {} times, marked FAILED. Manual intervention required: {}",
                    refund.getId(), refund.getRetryCount(), error);
        } else {
            // Exponential backoff: 2, 4, 8, 16 minutes
            long backoffMinutes = (long) Math.pow(2, refund.getRetryCount());
            refund.setStatus(RefundStatus.PENDING);
            refund.setNextRetryAt(LocalDateTime.now().plusMinutes(backoffMinutes));
            log.warn("Refund request {} failed, retrying in {} minutes: {}", refund.getId(), backoffMinutes, error);
        }
        refundRequestRepository.save(refund);
    }
}
