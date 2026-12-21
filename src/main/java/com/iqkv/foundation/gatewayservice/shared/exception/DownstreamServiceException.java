package com.iqkv.foundation.gatewayservice.shared.exception;

/**
 * Thrown when a downstream service is unreachable or returns an unexpected error.
 * Mapped to HTTP 502 Bad Gateway by {@link GlobalExceptionHandler}.
 */
public class DownstreamServiceException extends GatewayServiceException {

  public DownstreamServiceException(final String serviceName) {
    super("Downstream service unavailable: " + serviceName);
  }

  public DownstreamServiceException(final String message, final Throwable cause) {
    super(message, cause);
  }
}
