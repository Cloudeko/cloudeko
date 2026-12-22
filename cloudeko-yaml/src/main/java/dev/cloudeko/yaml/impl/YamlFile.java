package dev.cloudeko.yaml.impl;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.ProjectException;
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

final class YamlFile {

  private static final String SELECT = "select";
  private static final String SELECT_ENTRY = "an entry of select";
  private static final String DEFAULT = "default";

  private final LoadSettings settings = LoadSettings.builder()
      .setSchema(new CoreSchema())
      .setAllowNonScalarKeys(true)
      .build();
  private final StandardConstructor constructor = new StandardConstructor(settings);
  private final String file;

  YamlFile(String file) {
    this.file = file;
  }

  Node parse(String content) {
    Optional<org.snakeyaml.engine.v2.nodes.Node> document;
    try {
      document = new Composer(settings, new ParserImpl(settings, new StreamReader(settings, content))).getSingleNode();
    } catch (MarkedYamlEngineException e) {
      Mark mark = e.getProblemMark().or(e::getContextMark).orElseThrow(() -> e);
      String problem = e.getContext() == null ? e.getProblem() : e.getContext() + ", " + e.getProblem();
      throw new ProjectException(new Location(file, mark.getLine() + 1, mark.getColumn() + 1), problem + ".");
    }
    if (document.isEmpty()) {
      throw new ProjectException(new Location(file, 1, 1), file.substring(file.lastIndexOf('/') + 1) + " is empty.");
    }
    return convert(document.get());
  }

  private Node convert(org.snakeyaml.engine.v2.nodes.Node node) {
    Mark mark = node.getStartMark().orElseThrow();
    Location location = new Location(file, mark.getLine() + 1, mark.getColumn() + 1);
    return switch (node) {
      case ScalarNode scalar when scalar.getTag().equals(Tag.NULL) -> throw new ProjectException(location,
          "a value is missing.");
      case ScalarNode scalar -> new Node.Scalar(scalar.getValue(), constructor.constructSingleDocument(Optional.of(
          scalar)), switch (scalar.getScalarStyle()) {
            case DOUBLE_QUOTED, SINGLE_QUOTED -> new Location(file, location.line(), location.column() + 1);
            default -> location;
          });
      case SequenceNode sequence -> new Node.Sequence(sequence.getValue().stream().map(this::convert).toList(),
          location);
      case MappingNode mapping -> convertMapping(mapping, location);
      default -> throw new ProjectException(location, "a value is neither text, a list nor a mapping.");
    };
  }

  private Node convertMapping(MappingNode node, Location location) {
    Map<String, Node> entries = new LinkedHashMap<>();
    for (NodeTuple tuple : node.getValue()) {
      Node key = convert(tuple.getKeyNode());
      String text = key.asText("a key");
      if (entries.put(text, convert(tuple.getValueNode())) != null) {
        throw new ProjectException(key.location(), "the key " + text + " appears twice.");
      }
    }
    return entries.containsKey(SELECT) ? convertSelection(entries, location) : new Node.Mapping(entries, location);
  }

  private Node convertSelection(Map<String, Node> entries, Location location) {
    if (entries.size() > 1) {
      throw new ProjectException(location, "select must be the only key of its mapping.");
    }
    List<Node> items = entries.get(SELECT).asSequence(SELECT).items();
    if (items.isEmpty()) {
      throw new ProjectException(location, "select has no entries.");
    }
    List<Node.Option> options = new ArrayList<>();
    List<Node.Mapping> defaults = new ArrayList<>();
    for (Node item : items) {
      Node.Mapping entry = item.asMapping(SELECT_ENTRY);
      if (entry.entries().containsKey(DEFAULT)) {
        entry.checkKeys(Set.of(DEFAULT), "the default entry of select");
        defaults.add(entry);
      } else {
        entry.checkKeys(Set.of("when", "value"), SELECT_ENTRY);
        Node when = entry.require("when", SELECT_ENTRY);
        options.add(new Node.Option(when.asMapping("when"), entry.require("value", SELECT_ENTRY)));
      }
    }
    if (defaults.size() > 1) {
      throw new ProjectException(defaults.get(1).location(), "select has a second default.");
    }
    return new Node.Selection(options, defaults.isEmpty() ? null : defaults.getFirst().entries().get(DEFAULT),
        location);
  }
}
