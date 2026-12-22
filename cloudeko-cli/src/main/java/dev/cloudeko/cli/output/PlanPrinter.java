package dev.cloudeko.cli.output;

import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.ResourceChange;
import io.vertx.core.json.Json;
import io.vertx.core.json.JsonObject;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.aesh.command.invocation.CommandInvocation;

final class PlanPrinter {

  private static final String KEY_INDENT = "      ";
  private static final String NONE = "(none)";

  private final CommandInvocation invocation;
  private final TextStyle style;

  PlanPrinter(CommandInvocation invocation, TextStyle style) {
    this.invocation = invocation;
    this.style = style;
  }

  void print(Plan plan) {
    if (plan.getChanges().isEmpty()) {
      invocation.println("No changes.");
      return;
    }
    Map<ChangeAction, Integer> counts = new EnumMap<>(ChangeAction.class);
    for (ResourceChange change : plan.getChanges()) {
      counts.merge(change.getAction(), 1, Integer::sum);
      print(change);
    }
    List<String> summary = new ArrayList<>();
    counts.forEach((action, count) -> summary.add(count + " to " + action.name().toLowerCase(Locale.ROOT)));
    invocation.println("Plan for " + plan.getEnvironment() + ": " + String.join(", ", summary));
  }

  private void print(ResourceChange change) {
    String line = "  " + symbol(change.getAction()) + " " + change.getAddress();
    String depends = change.getAction() == ChangeAction.RESTART ? "depends on " : "";
    invocation.println(change.getReasons().isEmpty() ? line
        : line + " (" + depends + String.join(", ", change.getReasons()) + ")");
    JsonObject after = change.getAfter();
    switch (change.getAction()) {
      case CREATE -> {
        if (after != null) {
          after.forEach(entry -> invocation.println(KEY_INDENT + entry.getKey() + ": " + text(entry.getValue())));
        }
      }
      case UPDATE, REPLACE -> change.getReasons().forEach(key -> invocation.println(KEY_INDENT + key + ": " + text(
          change.getBefore(), key) + " -> " + text(after, key)));
      case RESTART, DELETE -> {
      }
    }
  }

  private String text(JsonObject keys, String key) {
    return keys == null || !keys.containsKey(key) ? NONE : text(keys.getValue(key));
  }

  private String text(Object value) {
    return value instanceof String text && !text.contains("\n") ? text : Json.encode(value);
  }

  private String symbol(ChangeAction action) {
    return switch (action) {
      case CREATE -> style.paint(Color.GREEN, "+");
      case UPDATE -> style.paint(Color.YELLOW, "~");
      case REPLACE -> style.paint(Color.MAGENTA, "-/+");
      case RESTART -> style.paint(Color.CYAN, "r");
      case DELETE -> style.paint(Color.RED, "-");
    };
  }
}
