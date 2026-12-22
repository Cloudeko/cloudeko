package dev.cloudeko.orchestrator.state;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.plan.PackageChange;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record State(long serial, Map<ResourceAddress, ResourceState> resourcesByAddress,
    Map<String, PackageState> packagesByName) {

  public State put(ResourceAddress address, ResourceState resource) {
    Map<ResourceAddress, ResourceState> resources = new LinkedHashMap<>(resourcesByAddress);
    resources.put(address, resource);
    return new State(serial + 1, resources, packagesByName);
  }

  public State remove(ResourceAddress address) {
    Map<ResourceAddress, ResourceState> resources = new LinkedHashMap<>(resourcesByAddress);
    resources.remove(address);
    return new State(serial + 1, resources, packagesByName);
  }

  public State install(List<PackageChange> changes) {
    Map<String, PackageState> packages = new LinkedHashMap<>(packagesByName);
    for (PackageChange change : changes) {
      PackageState installed = packages.get(change.getName());
      packages.put(change.getName(), new PackageState(change.getVersion(), change.getUrl(), change.getDigest(),
          installed == null ? null : new PackageState(installed.version(), installed.url(), installed.digest(), null)));
    }
    return new State(serial + 1, resourcesByAddress, packages);
  }
}
