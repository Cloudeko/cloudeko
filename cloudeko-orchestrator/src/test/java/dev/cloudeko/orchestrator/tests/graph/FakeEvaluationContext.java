package dev.cloudeko.orchestrator.tests.graph;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluation;
import dev.cloudeko.orchestrator.graph.EvaluationContext;
import dev.cloudeko.orchestrator.provider.ProviderRegistry;
import dev.cloudeko.orchestrator.provider.ProviderRegistryImpl;
import dev.cloudeko.orchestrator.provider.Section;
import dev.cloudeko.orchestrator.state.ResourceState;
import dev.cloudeko.orchestrator.tests.RecordingProgress;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class FakeEvaluationContext implements EvaluationContext {

  private final Map<String, Section> sections = new HashMap<>();
  private final Map<ResourceAddress, ResourceState> state = new HashMap<>();
  private final Map<ResourceAddress, JsonObject> attributes = new HashMap<>();
  private final Map<ResourceAddress, KeyEvaluation> evaluations = new HashMap<>();
  private final Map<ResourceAddress, ProjectException> failures = new HashMap<>();
  private final Map<ResourceAddress, String> fingerprints = new HashMap<>();
  private final Map<ResourceAddress, Map<ResourceAddress, Location>> dependencies = new HashMap<>();
  private final List<ResourceChange> changes = new ArrayList<>();
  private final Map<ResourceAddress, ResourceState> written = new HashMap<>();
  private final List<String> writes = new ArrayList<>();
  private final RecordingProgress progress = new RecordingProgress();
  private boolean isWriteFailing;

  FakeEvaluationContext section(FakeProvider provider) {
    ProviderRegistry registry = new ProviderRegistryImpl(List.of(provider));
    registry.connect();
    sections.put(provider.getType().getSection(), registry.getSection(provider.getType().getSection()));
    return this;
  }

  FakeEvaluationContext state(String address, ResourceState resource) {
    state.put(new ResourceAddress(address), resource);
    return this;
  }

  FakeEvaluationContext attributes(String address, JsonObject known) {
    attributes.put(new ResourceAddress(address), known);
    return this;
  }

  FakeEvaluationContext evaluation(String address, KeyEvaluation evaluation) {
    evaluations.put(new ResourceAddress(address), evaluation);
    return this;
  }

  FakeEvaluationContext failure(String address, ProjectException failure) {
    failures.put(new ResourceAddress(address), failure);
    return this;
  }

  FakeEvaluationContext failWrites() {
    isWriteFailing = true;
    return this;
  }

  List<ResourceChange> getChanges() {
    return changes;
  }

  Map<ResourceAddress, ResourceState> getWritten() {
    return written;
  }

  List<String> getWrites() {
    return writes;
  }

  @Override
  public RecordingProgress getProgressHandler() {
    return progress;
  }

  @Override
  public Section getSection(ResourceAddress address) {
    return sections.get(address.getSection());
  }

  @Override
  public ResourceState getState(ResourceAddress address) {
    return state.get(address);
  }

  @Override
  public JsonObject getAttributes(ResourceAddress address) {
    return attributes.get(address);
  }

  FakeEvaluationContext dependency(String address, String dependency) {
    dependencies.computeIfAbsent(new ResourceAddress(address), _ -> new LinkedHashMap<>()).put(new ResourceAddress(
        dependency), null);
    return this;
  }

  FakeEvaluationContext change(ResourceChange change) {
    changes.add(change);
    return this;
  }

  @Override
  public ResourceChange getChange(ResourceAddress address) {
    return changes.stream().filter(change -> change.getAddress().equals(address)).reduce((_, last) -> last).orElse(
        null);
  }

  @Override
  public Map<ResourceAddress, Location> findDependencies(Resource resource) {
    return dependencies.getOrDefault(resource.getAddress(), Map.of());
  }

  Map<ResourceAddress, String> getFingerprints() {
    return fingerprints;
  }

  @Override
  public void setFingerprint(ResourceAddress address, String fingerprint) {
    fingerprints.put(address, fingerprint);
  }

  @Override
  public void setAttributes(ResourceAddress address, JsonObject known) {
    if (known == null) {
      attributes.remove(address);
    } else {
      attributes.put(address, known);
    }
  }

  @Override
  public KeyEvaluation evaluate(Resource resource) {
    if (failures.containsKey(resource.getAddress())) {
      throw failures.get(resource.getAddress());
    }
    return evaluations.get(resource.getAddress());
  }

  @Override
  public void addChange(ResourceChange change) {
    changes.add(change);
  }

  @Override
  public Future<Void> write(ResourceAddress address, ResourceState resource) {
    if (isWriteFailing) {
      return Future.failedFuture(new IllegalStateException("the fake fails to write " + address));
    }
    writes.add((resource == null ? "remove " : "write ") + address);
    if (resource == null) {
      written.remove(address);
    } else {
      written.put(address, resource);
    }
    return Future.succeededFuture();
  }
}
