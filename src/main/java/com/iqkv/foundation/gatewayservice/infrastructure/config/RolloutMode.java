package com.iqkv.foundation.gatewayservice.infrastructure.config;

/**
 * Defines the platform-wide operational mode.
 * This mode must be consistent across all core services (IAM, Billing, Gateway).
 */
public enum RolloutMode {
  /**
   * Multi-tenant mode: each user signup creates a new tenant.
   * Tenant context is required on all authenticated requests.
   */
  MULTI_TENANT,

  /**
   * Single-tenant mode: all users join a pre-provisioned default tenant.
   * The gateway auto-injects the default tenant key when no tenant context is present.
   */
  SINGLE_TENANT
}
