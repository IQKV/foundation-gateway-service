/*
 * Copyright 2026 iQKV Foundation Team.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.iqkv.foundation.gatewayservice.plan;

import java.util.Collections;
import java.util.Map;

/**
 * Local copy of the plan feature set as returned by the billing service
 * {@code GET /api/v1/billing/internal/plans} endpoint.
 *
 * <p>Intentionally a plain record — no shared library dependency on billing service.
 * Only the fields the gateway actually needs for enforcement are mapped;
 * unknown JSON fields are ignored by the Jackson deserializer.
 *
 * <p>{@code maxUsers} and {@code maxProjects} are kept as typed {@code int} fields
 * for compile-time safety. The {@code features} map carries display-oriented and
 * boolean entitlement flags keyed by feature code — O(1) lookup, insertion order
 * preserved (Spring Boot binds YAML maps as {@code LinkedHashMap}).
 *
 * <p>{@code maxUsers} and {@code maxProjects} use {@code 0} to mean "unlimited".
 *
 * <p>The {@code meters} map carries per-plan metered allowances keyed by metric key,
 * mirroring the billing service shape. Absent values are treated as an empty map.
 */
public record PlanEntitlement(
    int maxUsers,
    int maxProjects,
    Map<String, PlanFeature> features,
    String pricingModel,
    Map<String, MeterAllowance> meters
) {

  /**
   * Safe fallback used when the plan code is unknown or the cache is empty.
   */
  public static final PlanEntitlement NONE = new PlanEntitlement(1, 1, Collections.emptyMap(), null, Collections.emptyMap());

  public PlanEntitlement {
    meters = meters != null ? Collections.unmodifiableMap(meters) : Collections.emptyMap();
  }

  /**
   * Returns {@code true} if the feature map contains an entry for the given code
   * whose value is {@code "true"} (case-insensitive). O(1) lookup.
   *
   * @param code the feature code (e.g. {@code "priority_support"})
   */
  public boolean has(final String code) {
    if (code == null || code.isBlank()) {
      return false;
    }
    final PlanFeature feature = features.get(code);
    return feature != null && "true".equalsIgnoreCase(feature.value());
  }

  /**
   * Returns {@code true} if the plan uses per-seat pricing.
   * Falls back to {@code false} (flat) when {@code pricingModel} is absent — safe for
   * existing plans that pre-date the per-seat billing feature.
   */
  public boolean isPerSeat() {
    return "PER_SEAT".equalsIgnoreCase(pricingModel);
  }

  /**
   * Returns {@code true} if the plan uses flat pricing.
   * {@code null} or unrecognized values are treated as flat — safe for existing plans
   * that pre-date the per-seat billing feature.
   */
  public boolean isFlatPricing() {
    return !isPerSeat();
  }
}
