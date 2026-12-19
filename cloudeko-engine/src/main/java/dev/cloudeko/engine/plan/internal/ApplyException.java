package dev.cloudeko.engine.plan.internal;

/**
 * The failure of one resource during an apply.
 */
public final class ApplyException extends RuntimeException {

  private final String address;

  public ApplyException(String address, Throwable cause) {
    super(address + " failed: " + cause.getMessage(), cause);
    this.address = address;
  }

  public String getAddress() {
    return address;
  }
}
