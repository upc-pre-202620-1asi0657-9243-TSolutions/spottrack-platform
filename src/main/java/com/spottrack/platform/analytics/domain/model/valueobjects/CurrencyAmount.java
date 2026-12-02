package com.spottrack.platform.analytics.domain.model.valueobjects;

import java.math.BigDecimal;

/** An amount in one currency; amounts of different currencies are never added together. */
public record CurrencyAmount(String currency, BigDecimal amount) {
}
