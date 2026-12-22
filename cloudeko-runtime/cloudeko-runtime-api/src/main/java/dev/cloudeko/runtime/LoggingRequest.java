package dev.cloudeko.runtime;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.runtime.workload.LogStream;
import java.util.Set;

/**
 * A request to read the output of a workload: the last lines that the provider keeps, the lines that the workload
 * writes next, or both, from one stream or both.
 */
public final class LoggingRequest {

  private ResourceAddress address;
  private Set<LogStream> streams = Set.of();
  private int lastLines;
  private boolean isFollowed;

  public ResourceAddress getAddress() {
    return address;
  }

  public LoggingRequest setAddress(ResourceAddress address) {
    this.address = address;
    return this;
  }

  /**
   * @return the streams to read, one or both
   */
  public Set<LogStream> getStreams() {
    return streams;
  }

  public LoggingRequest setStreams(Set<LogStream> streams) {
    this.streams = Set.copyOf(streams);
    return this;
  }

  /**
   * @return the number of kept lines that come first, or 0 for none
   */
  public int getLastLines() {
    return lastLines;
  }

  public LoggingRequest setLastLines(int lastLines) {
    this.lastLines = lastLines;
    return this;
  }

  /**
   * @return {@code true} when the stream goes on with each line that the workload writes next, until the stream is
   * closed or the process ends, and {@code false} when the stream ends after the kept lines
   */
  public boolean isFollowed() {
    return isFollowed;
  }

  public LoggingRequest setFollowed(boolean isFollowed) {
    this.isFollowed = isFollowed;
    return this;
  }
}
