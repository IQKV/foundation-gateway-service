package com.iqkv.foundation.gatewayservice.shared.exception;

/**
 * Thrown when a required claim cannot be extracted from a validated JWT.
 * Mapped to HTTP 401 by {@link GlobalExceptionHandler}.
 */
public class JwtClaimExtractionException extends GatewayServiceException {

  public JwtClaimExtractionException(final String claimName) {
    super("Required JWT claim missing or invalid: " + claimName);
  }

  public JwtClaimExtractionException(final String message, final Throwable cause) {
    super(message, cause);
  }
}
