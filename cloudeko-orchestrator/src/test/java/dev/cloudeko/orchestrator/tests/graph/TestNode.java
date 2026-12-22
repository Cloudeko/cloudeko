package dev.cloudeko.orchestrator.tests.graph;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.graph.GraphNode;

record TestNode(ResourceAddress address) implements GraphNode {

  TestNode(String address) {
    this(new ResourceAddress(address));
  }

  @Override
  public ResourceAddress getAddress() {
    return address;
  }
}
