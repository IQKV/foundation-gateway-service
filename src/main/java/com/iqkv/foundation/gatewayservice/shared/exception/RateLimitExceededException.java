package com.iqkv.foundation.gatewayservice.shared.exception;

/**
 * Thrown when a client exceeds the allowed request rate.
 * Mapped to HTTP 429 Too Many Requests by {@link GlobalExceptionHandler}.
 */
public class RateLimitExceededException extends GatewayServiceException {

  public RateLimitExceededException(final String clientId) {
    super("Rate limit exceeded for client: " + clientId);
  }

  public RateLimitExceededException(final String message, final Throwable cause) {
    super(message, cause);
  }
}
