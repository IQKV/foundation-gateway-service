package com.iqkv.foundation.gatewayservice.shared.exception;

/**
 * Thrown when no gateway route matches the incoming request path.
 * Mapped to HTTP 404 by {@link GlobalExceptionHandler}.
 */
public class RouteNotFoundException extends GatewayServiceException {

  public RouteNotFoundException(final String path) {
    super("No route found for path: " + path);
  }

  public RouteNotFoundException(final String message, final Throwable cause) {
    super(message, cause);
  }
}
