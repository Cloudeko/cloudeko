package dev.cloudeko.orchestrator.evaluation;

import io.vertx.core.json.Json;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.crypto.Mac;
import javax.crypto.SecretKey;

final class KeyDigest {

  private final SecretKey key;

  KeyDigest(SecretKey key) {
    this.key = key;
  }

  String digest(Object value, Map<String, String> contentDigests) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(key);
      mac.update(Json.encode(sorted(value)).getBytes(StandardCharsets.UTF_8));
      contentDigests.forEach((address, digest) -> mac.update(("\n" + address + " " + digest).getBytes(
          StandardCharsets.UTF_8)));
      return "hmac-sha256:" + HexFormat.of().formatHex(mac.doFinal());
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  private Object sorted(Object value) {
    return switch (value) {
      case Map<?, ?> map -> {
        Map<String, Object> keys = new TreeMap<>();
        map.forEach((name, entry) -> keys.put(String.valueOf(name), sorted(entry)));
        yield keys;
      }
      case JsonObject object -> sorted(object.getMap());
      case List<?> list -> list.stream().map(this::sorted).toList();
      case JsonArray array -> sorted(array.getList());
      default -> value;
    };
  }
}
