package dev.cloudeko.orchestrator.provider;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.state.State;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.Map;

public interface ProviderRegistry {

  Future<Void> connect();

  Map<String, Section> getSections();

  Section getSection(String section);

  Future<Map<ResourceAddress, JsonObject>> read(State state);
}
