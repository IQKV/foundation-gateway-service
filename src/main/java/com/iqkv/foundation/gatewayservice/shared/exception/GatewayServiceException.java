package com.iqkv.foundation.gatewayservice.shared.exception;

/**
 * Abstract base for all gateway-service exceptions.
 * Subclasses map to specific HTTP status codes via {@link GlobalExceptionHandler}.
 */
public abstract class GatewayServiceException extends RuntimeException {

  protected GatewayServiceException(final String message) {
    super(message);
  }

  protected GatewayServiceException(final String message, final Throwable cause) {
    super(message, cause);
  }
}
