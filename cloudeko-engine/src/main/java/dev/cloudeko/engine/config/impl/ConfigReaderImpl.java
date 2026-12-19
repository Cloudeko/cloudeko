package dev.cloudeko.engine.config.impl;

import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.ConfigReader;
import dev.cloudeko.engine.config.internal.Location;
import dev.cloudeko.engine.config.internal.Node;
import dev.cloudeko.engine.config.internal.Select;
import dev.cloudeko.engine.config.internal.SelectEntry;
import io.vertx.core.Future;
import io.vertx.core.file.FileSystem;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.composer.Composer;
import org.snakeyaml.engine.v2.constructor.StandardConstructor;
import org.snakeyaml.engine.v2.exceptions.Mark;
import org.snakeyaml.engine.v2.exceptions.MarkedYamlEngineException;
import org.snakeyaml.engine.v2.nodes.MappingNode;
import org.snakeyaml.engine.v2.nodes.NodeTuple;
import org.snakeyaml.engine.v2.nodes.ScalarNode;
import org.snakeyaml.engine.v2.nodes.SequenceNode;
import org.snakeyaml.engine.v2.nodes.Tag;
import org.snakeyaml.engine.v2.parser.ParserImpl;
import org.snakeyaml.engine.v2.scanner.StreamReader;
import org.snakeyaml.engine.v2.schema.CoreSchema;

public final class ConfigReaderImpl implements ConfigReader {

  private final FileSystem fileSystem;
  private final LoadSettings settings = LoadSettings.builder().setSchema(new CoreSchema()).setAllowNonScalarKeys(true)
      .build();

  public ConfigReaderImpl(FileSystem fileSystem) {
    this.fileSystem = fileSystem;
  }

  @Override
  public Future<Config> read(String file) {
    return fileSystem.readFile(file).compose(content -> {
      try {
        return Future.succeededFuture(new ConfigParser().parse(parse(file, content.toString())));
      } catch (ConfigException e) {
        return Future.failedFuture(e);
      }
    });
  }

  @Override
  public Future<Map<String, Node>> readValues(String file) {
    return fileSystem.readFile(file).compose(content -> {
      try {
        return Future.succeededFuture(parse(file, content.toString()).asMapping(file.substring(file.lastIndexOf('/')
            + 1)).entries());
      } catch (ConfigException e) {
        return Future.failedFuture(e);
      }
    });
  }

  private Node parse(String file, String content) {
    Optional<org.snakeyaml.engine.v2.nodes.Node> document;
    try {
      document = new Composer(settings, new ParserImpl(settings, new StreamReader(settings, content))).getSingleNode();
    } catch (MarkedYamlEngineException e) {
      Mark mark = e.getProblemMark().or(e::getContextMark).orElseThrow(() -> e);
      String problem = e.getContext() == null ? e.getProblem() : e.getContext() + ", " + e.getProblem();
      throw new ConfigException(new Location(file, mark.getLine() + 1, mark.getColumn() + 1), problem + ".");
    }
    if (document.isEmpty()) {
      throw new ConfigException(new Location(file, 1, 1), file.substring(file.lastIndexOf('/') + 1) + " is empty.");
    }
    return convert(file, document.get(), new StandardConstructor(settings));
  }

  private Node convert(String file, org.snakeyaml.engine.v2.nodes.Node node, StandardConstructor constructor) {
    Mark mark = node.getStartMark().orElseThrow();
    Location location = new Location(file, mark.getLine() + 1, mark.getColumn() + 1);
    return switch (node) {
      case ScalarNode scalar when scalar.getTag().equals(Tag.NULL) -> throw new ConfigException(location,
          "a value is missing.");
      case ScalarNode scalar -> new Node.Scalar(scalar.getValue(), constructor.constructSingleDocument(Optional.of(
          scalar)), location);
      case SequenceNode sequence -> new Node.Sequence(sequence.getValue().stream().map(item -> convert(file, item,
          constructor)).toList(), location);
      case MappingNode mapping -> convertMapping(file, mapping, constructor, location);
      default -> throw new ConfigException(location, "a value is neither text, a list nor a mapping.");
    };
  }

  private Node convertMapping(String file, MappingNode node, StandardConstructor constructor, Location location) {
    Map<String, Node> entries = new LinkedHashMap<>();
    for (NodeTuple tuple : node.getValue()) {
      Node key = convert(file, tuple.getKeyNode(), constructor);
      String text = key.asText("a key");
      if (entries.put(text, convert(file, tuple.getValueNode(), constructor)) != null) {
        throw new ConfigException(key.location(), "the key " + text + " appears twice.");
      }
    }
    if (!entries.containsKey("select")) {
      return new Node.Mapping(entries, location);
    }
    if (entries.size() > 1) {
      throw new ConfigException(location, "select must be the only key of its mapping.");
    }
    List<SelectEntry> selectEntries = new ArrayList<>();
    Node fallback = null;
    List<Node> items = entries.get("select").asSequence("select").items();
    if (items.isEmpty()) {
      throw new ConfigException(location, "select has no entries.");
    }
    for (Node item : items) {
      Node.Mapping entry = item.asMapping("an entry of select");
      if (!entry.entries().containsKey("default")) {
        entry.checkKeys(Set.of("when", "value"), "an entry of select");
        selectEntries.add(new SelectEntry(entry.require("when", "an entry of select").asMapping("when")
            .toSelector(), entry.require("value", "an entry of select")));
      } else if (fallback == null) {
        entry.checkKeys(Set.of("default"), "the default entry of select");
        fallback = entry.entries().get("default");
      } else {
        throw new ConfigException(entry.location(), "select has a second default.");
      }
    }
    return new Select(selectEntries, fallback, location);
  }
}
