package dev.cloudeko.yaml.impl;

import dev.cloudeko.model.Resource;

interface SectionParser {

  Resource newResource(String name);

  void parseKeys(Resource resource, Node.Mapping keys, ValueParser values);
}
