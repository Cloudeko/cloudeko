package dev.cloudeko.orchestrator.state;

import dev.cloudeko.plan.PackageChange;

public record PackageState(String version, String url, String digest, PackageState previous) {

  public PackageChange toChange(String name, String installed) {
    return new PackageChange().setName(name).setVersion(version).setPreviousVersion(installed).setUrl(url).setDigest(
        digest);
  }
}
