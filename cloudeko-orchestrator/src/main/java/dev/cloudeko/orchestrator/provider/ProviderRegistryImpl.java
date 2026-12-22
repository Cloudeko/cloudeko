package dev.cloudeko.orchestrator.provider;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.state.State;
import dev.cloudeko.runtime.Provider;
import dev.cloudeko.runtime.ReadRequest;
import dev.cloudeko.runtime.ReadResponse;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ProviderRegistryImpl implements ProviderRegistry {

  private final List<Provider<?, ?, ?>> providers;
  private final Map<String, Section> sections = new LinkedHashMap<>();

  public ProviderRegistryImpl(List<Provider<?, ?, ?>> providers) {
    this.providers = providers;
  }

  @Override
  public Future<Void> connect() {
    for (Provider<?, ?, ?> provider : providers) {
      String section = provider.getType().getSection();
      if (sections.containsKey(section)) {
        return Future.failedFuture(new IllegalStateException("Two providers own the section " + section + "."));
      }
      sections.put(section, new SectionImpl<>(provider));
    }
    return Future.succeededFuture();
  }

  @Override
  public Map<String, Section> getSections() {
    return sections;
  }

  @Override
  public Section getSection(String section) {
    Section found = sections.get(section);
    if (found == null) {
      throw new IllegalArgumentException("No provider owns the section " + section + ".");
    }
    return found;
  }

  @Override
  public Future<Map<ResourceAddress, JsonObject>> read(State state) {
    List<ResourceAddress> addresses = List.copyOf(state.resourcesByAddress().keySet());
    List<Future<ReadResponse<JsonObject>>> reads = addresses.stream()
        .map(address -> getSection(state.resourcesByAddress().get(address).section())
            .read(new ReadRequest<JsonObject>()
                .setAddress(address)
                .setPrior(state.resourcesByAddress().get(address).attributes())))
        .toList();
    return Future.all(reads).map(_ -> {
      Map<ResourceAddress, JsonObject> current = new HashMap<>();
      for (int index = 0; index < addresses.size(); index++) {
        JsonObject attributes = reads.get(index).result().getStatus();
        if (attributes != null) {
          current.put(addresses.get(index), attributes);
        }
      }
      return current;
    });
  }
}
