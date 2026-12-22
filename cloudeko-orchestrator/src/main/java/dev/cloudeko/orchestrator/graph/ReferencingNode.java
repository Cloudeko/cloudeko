package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.model.Resource;

interface ReferencingNode extends GraphNode {

  Resource getResource();
}
