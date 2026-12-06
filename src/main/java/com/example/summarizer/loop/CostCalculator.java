package com.example.summarizer.loop;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.springframework.stereotype.Component;

import com.example.summarizer.config.SummarizerProperties;
import com.example.summarizer.config.SummarizerProperties.Rate;

/** Prices one request from its token counts, using the configured per-million rates. */
@Component
public class CostCalculator {

    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

    private final SummarizerProperties.Pricing pricing;

    public CostCalculator(SummarizerProperties properties) {
        this.pricing = properties.pricing();
    }

    /** USD, to 6 decimal places. The rate is chosen by this request's own input size. */
    public BigDecimal cost(long inputTokens, long outputTokens) {
        Rate rate = pricing.rateFor(inputTokens);
        return rate.input().multiply(BigDecimal.valueOf(inputTokens))
                .add(rate.output().multiply(BigDecimal.valueOf(outputTokens)))
                .divide(MILLION, 6, RoundingMode.HALF_UP);
    }
}
