package com.codingshuttle.projects.airBnbApp.config;

import com.stripe.Stripe;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

@Configuration
@Slf4j
public class StripeConfig {

    public StripeConfig(@Value("${stripe.secret.key:}") String stripeSecretKey,
                        @Value("${stripe.webhook.secret:}") String webhookSecret) {
        Stripe.apiKey = stripeSecretKey;
        if (stripeSecretKey == null || stripeSecretKey.isBlank()) {
            log.warn("STRIPE_SECRET_KEY is not set: payments and refunds will fail until it is configured");
        }
        if (webhookSecret == null || webhookSecret.isBlank()) {
            log.warn("STRIPE_WEBHOOK_SECRET is not set: the payment webhook will reject all calls until it is configured");
        }
    }
}
