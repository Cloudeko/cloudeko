package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.model.ResourceAddress;

public final class ApplyException extends RuntimeException {

  private final ResourceAddress address;

  public ApplyException(ResourceAddress address, Throwable cause) {
    super(address + " failed: " + cause.getMessage(), cause);
    this.address = address;
  }

  public ResourceAddress getAddress() {
    return address;
  }
}
