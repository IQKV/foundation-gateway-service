package com.iqkv.foundation.gatewayservice.plan;

/**
 * Local copy of a single per-plan metered allowance as returned by the billing service
 * {@code GET /api/v1/billing/internal/plans} endpoint under
 * {@code entitlement.meters.<metricKey>}.
 *
 * <p>Intentionally a plain record — no shared library dependency on billing service.
 *
 * @param unit   the metric unit ({@code BYTES}, {@code COUNT}, {@code DURATION_MS},
 *               {@code CURRENCY_MINOR}, {@code RATIO})
 * @param limit  allowance per period; {@code 0} means unlimited
 * @param period the allowance window ({@code MONTH}, {@code DAY}, {@code TOTAL});
 *               {@code null} means the plan's billing period
 */
public record MeterAllowance(
    String unit,
    long limit,
    String period
) {
}
