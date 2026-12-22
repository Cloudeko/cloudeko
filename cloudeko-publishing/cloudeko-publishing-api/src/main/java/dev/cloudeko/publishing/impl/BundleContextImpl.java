package dev.cloudeko.publishing.impl;

import dev.cloudeko.model.Project;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.Target;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundleEntry;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class BundleContextImpl implements BundleContext {

  private final Vertx vertx;
  private final Project project;
  private final Environment environment;
  private final BundlePacker packer;
  private final Target target;
  private final String distributionFolder;
  private final String folder;
  private final Map<String, BundleEntry> entriesByPath = new LinkedHashMap<>();

  public BundleContextImpl(Vertx vertx, Project project, Environment environment, Target target,
      String distributionFolder, String folder) {
    this.vertx = vertx;
    this.project = project;
    this.environment = environment;
    this.packer = new BundlePacker(project, environment);
    this.target = target;
    this.distributionFolder = distributionFolder;
    this.folder = Path.of(folder).toAbsolutePath().normalize().toString();
  }

  @Override
  public Vertx getVertx() {
    return vertx;
  }

  @Override
  public Project getProject() {
    return project;
  }

  @Override
  public Environment getEnvironment() {
    return environment;
  }

  @Override
  public Target getTarget() {
    return target;
  }

  @Override
  public String getDistributionFolder() {
    return distributionFolder;
  }

  @Override
  public String getFolder() {
    return folder;
  }

  @Override
  public List<BundleEntry> getEntries() {
    return List.copyOf(entriesByPath.values());
  }

  @Override
  public BundleContext add(BundleEntry entry) {
    if (entriesByPath.putIfAbsent(entry.path(), entry) != null) {
      throw new IllegalArgumentException("The bundle already holds " + entry.path() + ".");
    }
    return this;
  }

  @Override
  public BundleContext replace(BundleEntry entry, BundleEntry with) {
    if (!entry.equals(entriesByPath.get(entry.path()))) {
      throw new IllegalArgumentException("The bundle holds no entry " + entry.path() + " to replace.");
    }
    entriesByPath.remove(entry.path());
    if (entriesByPath.putIfAbsent(with.path(), with) != null) {
      entriesByPath.put(entry.path(), entry);
      throw new IllegalArgumentException("The bundle already holds " + with.path() + ".");
    }
    return this;
  }

  @Override
  public Future<Plan> plan() {
    return packer.plan();
  }

  @Override
  public Future<Map<String, String>> pack(String section) {
    return packer.pack(section);
  }
}
